package com.screentranslate.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager

/**
 * 屏幕采集管理器（MediaProjection）。
 *
 * 单例持有 MediaProjection 与 VirtualDisplay + ImageReader，
 * 供 OCR 兜底与选区翻译抓取屏幕帧。
 *
 * 重要权限/版本差异：
 *  - 每次采集都需要用户在系统弹窗中明确授权（resultCode + data Intent）；
 *  - Android 14（API 34）起，每次授权只能用于一次采集会话，
 *    且前台服务必须声明 foregroundServiceType="mediaProjection"；
 *  - Android 10+ 对后台启动 MediaProjection 有额外限制，本应用通过前台服务规避。
 */
object ScreenCaptureManager {

    private var projection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var width = 0
    private var height = 0
    private var densityDpi = 0

    val isRunning: Boolean get() = projection != null

    /**
     * 用 MediaProjection 授权结果初始化采集管线。
     * @return 是否初始化成功。
     */
    fun start(context: Context, resultCode: Int, data: Intent): Boolean {
        stop()
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = mpm.getMediaProjection(resultCode, data) ?: return false

        val metrics = context.resources.displayMetrics
        width = metrics.widthPixels
        height = metrics.heightPixels
        densityDpi = metrics.densityDpi

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val vd = p.createVirtualDisplay(
            "screen-translate",
            width, height, densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface, null, null
        )

        projection = p
        imageReader = reader
        virtualDisplay = vd
        return true
    }

    fun stop() {
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { projection?.stop() }
        virtualDisplay = null
        imageReader = null
        projection = null
    }

    /** 屏幕尺寸（px），用于 OCR 坐标换算 */
    val screenWidth: Int get() = width
    val screenHeight: Int get() = height

    /**
     * 抓取最新一帧。返回 null 表示尚无可用帧。
     * 调用方负责在子线程执行，并注意及时 recycle。
     */
    fun captureFrame(): Bitmap? {
        val reader = imageReader ?: return null
        val image = reader.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * width
            val bitmapWidth = width + rowPadding / pixelStride
            val bmp = Bitmap.createBitmap(bitmapWidth, height, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buffer)
            // 裁掉行尾填充，得到与屏幕一致的尺寸
            Bitmap.createBitmap(bmp, 0, 0, width, height)
        } finally {
            image.close()
        }
    }
}

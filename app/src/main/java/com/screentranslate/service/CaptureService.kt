package com.screentranslate.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.screentranslate.capture.ScreenCaptureManager
import com.screentranslate.core.AppConstants
import com.screentranslate.core.Notifications
import com.screentranslate.core.SettingsStore
import com.screentranslate.engine.TranslationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * MediaProjection 屏幕采集前台服务。
 *
 * 负责：
 *  - 持有 MediaProjection（由 MainActivity 授权后通过 intent 传入）；
 *  - 周期性抓帧，交给 [TranslationEngine] 做 OCR 兜底（图片/游戏/视频等无文本节点场景）。
 *
 * 权限/版本差异：
 *  - 每次启动都需要用户在系统弹窗中重新授权（MediaProjection 令牌一次性使用）；
 *  - Android 14（API 34）：前台服务必须声明 mediaProjection 类型，
 *    且必须立即 startForeground。
 */
class CaptureService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notifications.captureNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // mediaProjection 类型自 API 29 引入
            ServiceCompat.startForeground(
                this,
                AppConstants.NOTIF_CAPTURE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            ServiceCompat.startForeground(this, AppConstants.NOTIF_CAPTURE, notification, 0)
        }

        // 从 intent 读取 MediaProjection 授权结果并初始化采集管线
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        val data: Intent? = intent?.let {
            if (Build.VERSION.SDK_INT >= 33) it.getParcelableExtra(EXTRA_DATA, Intent::class.java)
            else @Suppress("DEPRECATION") it.getParcelableExtra(EXTRA_DATA)
        }
        if (resultCode != -1 && data != null) {
            ScreenCaptureManager.start(this, resultCode, data)
        }

        startOcrLoop()
        return START_STICKY
    }

    private fun startOcrLoop() {
        loopJob?.cancel()
        loopJob = scope.launch {
            while (isActive) {
                delay(AppConstants.OCR_FALLBACK_INTERVAL_MS)
                val s = SettingsStore.get(this@CaptureService)
                if (!s.enabled || s.paused) continue
                if (s.mode == SettingsStore.TranslateMode.SELECTION) continue
                if (!s.ocrFallbackEnabled) continue
                if (!ScreenCaptureManager.isRunning) continue
                val frame = ScreenCaptureManager.captureFrame() ?: continue
                TranslationEngine.onBitmapCaptured(frame)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        ScreenCaptureManager.stop()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"
    }
}

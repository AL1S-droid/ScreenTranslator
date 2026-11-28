package com.screentranslate.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.screentranslate.core.AppConstants
import com.screentranslate.core.Notifications
import com.screentranslate.engine.TranslationEngine

/**
 * 悬浮窗 + 翻译编排前台服务。
 *
 * 作为悬浮窗与翻译引擎的生命周期宿主：服务启动即显示控制球，
 * 服务销毁即移除所有悬浮层。
 *
 * 前台服务类型：specialUse（Android 14+ 需在 manifest 声明并附子类型说明）。
 */
class OverlayService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 立即进入前台，否则 Android 14+ 会抛 ForegroundServiceDidNotStartInTimeException
        val notification = Notifications.overlayNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                AppConstants.NOTIF_OVERLAY,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            ServiceCompat.startForeground(this, AppConstants.NOTIF_OVERLAY, notification, 0)
        }
        TranslationEngine.start()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        TranslationEngine.stop()
        super.onDestroy()
    }
}

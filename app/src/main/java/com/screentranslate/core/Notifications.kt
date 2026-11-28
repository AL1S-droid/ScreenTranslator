package com.screentranslate.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.screentranslate.MainActivity
import com.screentranslate.R

/**
 * 通知渠道与前台服务通知构造。
 *
 * Android 8.0+ 必须创建通知渠道；Android 13+ 还需 POST_NOTIFICATIONS 运行时权限，
 * 但前台服务的常驻通知不受该权限阻断（系统仍会显示，只是用户可关闭通知显示）。
 */
object Notifications {

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    AppConstants.CHANNEL_OVERLAY,
                    context.getString(R.string.channel_overlay_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = context.getString(R.string.notif_overlay_title) }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    AppConstants.CHANNEL_CAPTURE,
                    context.getString(R.string.channel_capture_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = context.getString(R.string.notif_capture_title) }
            )
        }
    }

    fun overlayNotification(context: Context): Notification {
        val intent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, AppConstants.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_translate)
            .setContentTitle(context.getString(R.string.notif_overlay_title))
            .setContentText(context.getString(R.string.notif_overlay_text))
            .setOngoing(true)
            .setContentIntent(intent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun captureNotification(context: Context): Notification {
        val intent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, AppConstants.CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_translate)
            .setContentTitle(context.getString(R.string.notif_capture_title))
            .setContentText(context.getString(R.string.notif_capture_text))
            .setOngoing(true)
            .setContentIntent(intent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}

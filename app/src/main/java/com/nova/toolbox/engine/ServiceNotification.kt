package com.nova.toolbox.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.nova.toolbox.MainActivity
import com.nova.toolbox.R

/**
 * Ongoing foreground notification for the VPN service. The notification never
 * contains node credentials or configuration details, only the profile name.
 */
object ServiceNotification {
    const val CHANNEL_ID = "nova_vpn"
    const val NOTIFICATION_ID = 1001

    private const val REQUEST_CONTENT = 1
    private const val REQUEST_STOP = 2

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Nova VPN",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Nova 连接状态"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun pendingFlags(): Int {
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags = flags or PendingIntent.FLAG_IMMUTABLE
        }
        return flags
    }

    fun build(context: Context, title: String, text: String, showStopAction: Boolean): Notification {
        ensureChannel(context)
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_CONTENT,
            Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            pendingFlags(),
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(contentIntent)
        if (showStopAction) {
            val stopIntent = PendingIntent.getService(
                context,
                REQUEST_STOP,
                Intent(context, NovaVpnService::class.java).setAction(NovaVpnService.ACTION_STOP),
                pendingFlags(),
            )
            builder.addAction(0, "断开", stopIntent)
        }
        return builder.build()
    }

    /** Enters the foreground with the systemExempted type declared in the manifest. */
    fun startForeground(service: Service, notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        ServiceCompat.startForeground(service, NOTIFICATION_ID, notification, type)
    }

    fun stopForeground(service: Service) {
        ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }
}

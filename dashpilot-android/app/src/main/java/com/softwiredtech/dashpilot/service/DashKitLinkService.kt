package com.softwiredtech.dashpilot.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.softwiredtech.dashpilot.MainActivity
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datasource.ConnectionStatus

/**
 * Keeps DashPilot running while a DashKit session is open and the app is not on screen, so the BLE link, its
 * keepalive and auto-reconnect carry on. It holds no connection of its own: the
 * ConnectionViewModel starts it with a DashKit session and stops it when the session ends. Swiping DashPilot away
 * from Recents ends it too. The notification reads like a car app's: "DashKit" and Connected / Connecting /
 * Disconnected, following the BLE link (setStatus).
 */
class DashKitLinkService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(this),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
            )
        } catch (e: Exception) {
            // No Bluetooth permission, or Android refused a foreground service right now.
            Log.w(TAG, "could not start in the foreground: ${e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        // stop() came before we were in the foreground: stopping then would crash with "did not call startForeground"
        if (!wanted) stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        stopSelf()
    }

    companion object {
        private const val TAG = "DashKitLinkService"
        private const val CHANNEL_ID = "dashkit_link"
        private const val NOTIFICATION_ID = 7101

        @Volatile private var running = false
        @Volatile private var wanted = false
        @Volatile private var status: ConnectionStatus = ConnectionStatus.Connecting

        /** The DashKit link's state, shown as the notification's text while the service runs. */
        fun setStatus(context: Context, st: ConnectionStatus) {
            if (st == status) return
            status = st
            if (!running) return
            val ctx = context.applicationContext
            try {
                ctx.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(ctx))
            } catch (e: SecurityException) {
                Log.w(TAG, "notification update refused")
            }
        }

        private fun notification(ctx: Context): Notification {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, ctx.getString(R.string.link_service_channel), NotificationManager.IMPORTANCE_LOW)
                        .apply { setShowBadge(false) }
                )
            }
            val open = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_car)
                .setContentTitle(ctx.getString(R.string.link_service_title))
                .setContentText(ctx.getString(when (status) {
                    ConnectionStatus.Connected -> R.string.link_status_connected
                    ConnectionStatus.Connecting -> R.string.link_status_connecting
                    else -> R.string.link_status_disconnected
                }))
                .setContentIntent(open)
                .setOngoing(true)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }

        fun start(context: Context) {
            status = ConnectionStatus.Connecting  // a new session; the BLE state follows through setStatus
            wanted = true
            try {
                ContextCompat.startForegroundService(context, Intent(context, DashKitLinkService::class.java))
            } catch (e: Exception) {
                // Started from the background (a reconnect while the app is closed) is refused on Android 12+.
                Log.w(TAG, "start refused: ${e.javaClass.simpleName}")
            }
        }

        fun stop(context: Context) {
            wanted = false
            if (running) context.stopService(Intent(context, DashKitLinkService::class.java))
        }
    }
}

package com.sentinel.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.sentinel.agent.R
import com.sentinel.agent.SentinelApplication
import com.sentinel.agent.ui.MainActivity

/**
 * Keeps the autonomous agent execution loop alive across app transitions
 * and provides persistent Pause/Resume & Emergency Stop notification actions.
 */
class AgentForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val status = intent?.getStringExtra(EXTRA_STATUS) ?: "Sentinel Agent running"
        val notification = buildNotification(this, status)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "sentinel_execution_channel"
        private const val NOTIFICATION_ID = 4201
        private const val EXTRA_STATUS = "extra_status"
        const val ACTION_STOP = "com.sentinel.agent.ACTION_STOP"
        const val ACTION_PAUSE_RESUME = "com.sentinel.agent.ACTION_PAUSE_RESUME"

        fun start(context: Context, status: String) {
            val intent = Intent(context, AgentForegroundService::class.java)
                .putExtra(EXTRA_STATUS, status)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun updateStatus(context: Context, status: String) {
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(context, status))
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AgentForegroundService::class.java))
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.notification_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = context.getString(R.string.notification_channel_desc)
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        private fun buildNotification(context: Context, status: String): Notification {
            val openIntent = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val pauseIntent = PendingIntent.getBroadcast(
                context,
                2,
                Intent(context, AgentActionReceiver::class.java).setAction(ACTION_PAUSE_RESUME),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val stopIntent = PendingIntent.getBroadcast(
                context,
                3,
                Intent(context, AgentActionReceiver::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_sentinel_notification)
                .setContentTitle("Sentinel Agent Active")
                .setContentText(status)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent)
                .addAction(0, "Pause / Resume", pauseIntent)
                .addAction(0, "Stop", stopIntent)
                .build()
        }
    }
}

class AgentActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? SentinelApplication ?: return
        when (intent.action) {
            AgentForegroundService.ACTION_STOP -> app.orchestrator.stop("Stopped from notification")
            AgentForegroundService.ACTION_PAUSE_RESUME -> app.orchestrator.togglePause()
        }
    }
}

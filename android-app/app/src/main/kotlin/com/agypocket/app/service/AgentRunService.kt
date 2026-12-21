package com.agypocket.app.service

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
import androidx.core.app.NotificationCompat
import com.agypocket.app.MainActivity
import com.agypocket.app.R

/**
 * Lightweight Foreground Service that keeps long Antigravity CLI streams alive when
 * the phone is locked or switched to another app, shows live step progress in the
 * status bar, and fires a high-priority alert notification when the task finishes.
 */
class AgentRunService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        when (intent?.action) {
            ACTION_START, ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Antigravity 正在执行任务"
                val detail = intent.getStringExtra(EXTRA_DETAIL) ?: "云端任务运行中，切后台不会断连..."
                val notif = buildProgressNotification(this, title, detail)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIF_ID_RUNNING,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(NOTIF_ID_RUNNING, notif)
                    }
                } catch (_: Exception) {
                    // Android 12+ background start restrictions: fall back quietly without crashing
                }
            }
            ACTION_FINISH -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Antigravity 任务已完成"
                val detail = intent.getStringExtra(EXTRA_DETAIL) ?: "点击查看回复结果"
                val isError = intent.getBooleanExtra(EXTRA_IS_ERROR, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                postCompletionNotification(this, title, detail, isError)
                stopSelf()
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_RUNNING = "agy_running_v1"
        private const val CHANNEL_DONE = "agy_done_v1"
        private const val NOTIF_ID_RUNNING = 4001
        private const val NOTIF_ID_DONE = 4002
        private const val NOTIF_ID_ACTION_NEEDED = 4003

        private const val ACTION_START = "com.agypocket.action.START"
        private const val ACTION_UPDATE = "com.agypocket.action.UPDATE"
        private const val ACTION_FINISH = "com.agypocket.action.FINISH"
        private const val ACTION_STOP = "com.agypocket.action.STOP"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_DETAIL = "extra_detail"
        private const val EXTRA_IS_ERROR = "extra_is_error"

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            if (nm.getNotificationChannel(CHANNEL_RUNNING) == null) {
                val running = NotificationChannel(
                    CHANNEL_RUNNING,
                    "任务执行进度",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "后台保活并实时展示 Antigravity 执行步骤"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(running)
            }
            if (nm.getNotificationChannel(CHANNEL_DONE) == null) {
                val done = NotificationChannel(
                    CHANNEL_DONE,
                    "任务完成提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Antigravity 完成任务或出错时的弹窗与震动提醒"
                    enableVibration(true)
                }
                nm.createNotificationChannel(done)
            }
        }

        private fun mainPendingIntent(context: Context): PendingIntent {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(
                context,
                100,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun buildProgressNotification(context: Context, title: String, detail: String): Notification {
            return NotificationCompat.Builder(context, CHANNEL_RUNNING)
                .setSmallIcon(R.drawable.ic_antigravity_logo)
                .setContentTitle(title)
                .setContentText(detail)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(0, 0, true)
                .setContentIntent(mainPendingIntent(context))
                .build()
        }

        private fun postCompletionNotification(context: Context, title: String, detail: String, isError: Boolean) {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val notif = NotificationCompat.Builder(context, CHANNEL_DONE)
                    .setSmallIcon(R.drawable.ic_antigravity_logo)
                    .setContentTitle(title)
                    .setContentText(detail)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                    .setAutoCancel(true)
                    .setPriority(if (isError) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(mainPendingIntent(context))
                    .build()
                nm.notify(NOTIF_ID_DONE, notif)
            } catch (_: Exception) {
                // Ignore if POST_NOTIFICATIONS not granted
            }
        }

        fun start(context: Context, title: String, detail: String) {
            runCatching {
                ensureChannels(context)
                val intent = Intent(context, AgentRunService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_DETAIL, detail)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun update(context: Context, title: String, detail: String) {
            runCatching {
                ensureChannels(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                nm.notify(NOTIF_ID_RUNNING, buildProgressNotification(context, title, detail))
            }
        }

        fun alertActionNeeded(context: Context, title: String, detail: String) {
            runCatching {
                ensureChannels(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val notif = NotificationCompat.Builder(context, CHANNEL_DONE)
                    .setSmallIcon(R.drawable.ic_antigravity_logo)
                    .setContentTitle(title)
                    .setContentText(detail)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setContentIntent(mainPendingIntent(context))
                    .build()
                nm.notify(NOTIF_ID_ACTION_NEEDED, notif)
            }
        }

        fun clearActionAlert(context: Context) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                nm.cancel(NOTIF_ID_ACTION_NEEDED)
            }
        }

        fun finish(context: Context, title: String, detail: String, isError: Boolean = false) {
            clearActionAlert(context)
            runCatching {
                ensureChannels(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIF_ID_RUNNING)
                postCompletionNotification(context, title, detail, isError)
                // stopService() is always permitted from background on Android 12+ (unlike startService)
                context.stopService(Intent(context, AgentRunService::class.java))
            }
        }

        fun stop(context: Context) {
            clearActionAlert(context)
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIF_ID_RUNNING)
                context.stopService(Intent(context, AgentRunService::class.java))
            }
        }
    }
}

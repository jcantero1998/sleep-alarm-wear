package com.sleepalarm.wear.receiver

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.ui.MainActivity

class BedtimeReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val container = (appContext as SleepAlarmApplication).container

        goAsyncWithTimeout(container.applicationScope, TAG) {
            when (intent.action) {
                ACTION_BEDTIME_QUICK_ARM -> {
                    dismissNotification(appContext)
                    if (hasActivityPermission(appContext)) {
                        container.coordinator.armAlarm()
                    } else {
                        appContext.startActivity(
                            Intent(appContext, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    }
                }

                else -> {
                    val state = container.repository.getCurrentState()
                    if (state.bedtimeReminderEnabled && state.status == AlarmStatus.IDLE) {
                        postReminderNotification(appContext)
                    }
                    container.coordinator.scheduleNextBedtimeReminderIfEnabled()
                }
            }
        }
    }

    private fun postReminderNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.bedtime_notification_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(context.getString(R.string.bedtime_notification_title))
            .setContentText(context.getString(R.string.bedtime_notification_text))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)

        if (hasActivityPermission(context)) {
            val quickArmIntent = Intent(context, BedtimeReminderReceiver::class.java).apply {
                action = ACTION_BEDTIME_QUICK_ARM
            }
            val quickArmPendingIntent = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_QUICK_ARM,
                quickArmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, context.getString(R.string.action_create_alarm), quickArmPendingIntent)
        }

        try {
            manager.notify(NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin permiso para notificación de recordatorio nocturno", e)
        }
    }

    private fun hasActivityPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACTIVITY_RECOGNITION
        ) == PackageManager.PERMISSION_GRANTED

    private fun dismissNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_ID)
    }

    companion object {
        const val ACTION_BEDTIME_QUICK_ARM = "com.sleepalarm.wear.ACTION_BEDTIME_QUICK_ARM"

        private const val TAG = "BedtimeReminderReceiver"
        private const val CHANNEL_ID = "bedtime_reminder_channel"
        private const val NOTIFICATION_ID = 2010
        private const val REQUEST_CODE_OPEN_APP = 2011
        private const val REQUEST_CODE_QUICK_ARM = 2012
    }
}

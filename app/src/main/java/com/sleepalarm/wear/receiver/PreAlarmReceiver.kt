package com.sleepalarm.wear.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import com.sleepalarm.wear.R
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.ui.MainActivity
import com.sleepalarm.wear.ui.TimeFormatters

class PreAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val container = (appContext as SleepAlarmApplication).container

        goAsyncWithTimeout(container.applicationScope, TAG) {
            when (intent.action) {
                ACTION_PRE_ALARM_CANCEL -> {
                    dismissNotification(appContext)
                    container.coordinator.cancelAlarm()
                }

                ACTION_PRE_ALARM_SHOW -> {
                    val state = container.repository.getCurrentState()
                    val wakeUpInstant = when (state.status) {
                        AlarmStatus.ARMED -> state.fallbackInstant
                        AlarmStatus.SLEEP_DETECTED -> state.finalWakeUpInstant
                        AlarmStatus.IDLE -> null
                    }
                    if (wakeUpInstant != null) {
                        showPreAlarmNotification(
                            appContext,
                            TimeFormatters.formatInstant(wakeUpInstant)
                        )
                    }
                }
            }
        }
    }

    private fun showPreAlarmNotification(context: Context, wakeUpTimeText: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.pre_alarm_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(context, PreAlarmReceiver::class.java).apply {
            action = ACTION_PRE_ALARM_CANCEL
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_CANCEL,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(context.getString(R.string.pre_alarm_title_format, wakeUpTimeText))
            .setContentText(context.getString(R.string.pre_alarm_text))
            .setSilent(true)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent)
            .addAction(0, context.getString(R.string.action_cancel), cancelPendingIntent)
            .build()

        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Sin permiso para mostrar notificación de próxima alarma", e)
        }
    }

    companion object {
        const val ACTION_PRE_ALARM_SHOW = "com.sleepalarm.wear.ACTION_PRE_ALARM_SHOW"
        const val ACTION_PRE_ALARM_CANCEL = "com.sleepalarm.wear.ACTION_PRE_ALARM_CANCEL"
        const val NOTIFICATION_ID = 2020

        private const val TAG = "PreAlarmReceiver"
        private const val CHANNEL_ID = "pre_alarm_channel"
        private const val REQUEST_CODE_OPEN_APP = 2022
        private const val REQUEST_CODE_CANCEL = 2021

        fun dismissNotification(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID)
        }
    }
}

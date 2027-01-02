package com.sleepalarm.wear.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.receiver.AlarmTriggerReceiver
import com.sleepalarm.wear.receiver.BedtimeReminderReceiver
import com.sleepalarm.wear.receiver.PreAlarmReceiver
import com.sleepalarm.wear.receiver.SleepFlushReceiver
import com.sleepalarm.wear.receiver.SmartWakeWindowReceiver
import com.sleepalarm.wear.service.AlarmRingingService
import com.sleepalarm.wear.service.SmartWakeWindowService
import com.sleepalarm.wear.ui.MainActivity
import java.time.Instant

class AlarmScheduler(private val context: Context) : AlarmScheduling {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun scheduleAlarm(triggerAt: Instant) {
        val triggerIntent = Intent(appContext, AlarmTriggerReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGERED
        }
        val alarmPendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_ALARM,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val showPendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_CODE_SHOW_APP,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val info = AlarmManager.AlarmClockInfo(triggerAt.toEpochMilli(), showPendingIntent)
        alarmManager.setAlarmClock(info, alarmPendingIntent)
    }

    override fun cancelAlarm() {
        val triggerIntent = Intent(appContext, AlarmTriggerReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGERED
        }
        val existing = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_ALARM,
            triggerIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    override fun triggerAlarmImmediately() {
        cancelAlarm()
        cancelPreAlarm()
        cancelSmartWakeWindow()
        cancelSleepFlush()
        try {
            ContextCompat.startForegroundService(
                appContext,
                AlarmRingingService.createStartIntent(appContext)
            )
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo arrancar AlarmRingingService; reprogramando en 1s", error)
            scheduleAlarm(Instant.now().plusSeconds(1))
        }
    }

    override fun schedulePreAlarm(triggerAt: Instant) {
        val intent = Intent(appContext, PreAlarmReceiver::class.java).apply {
            action = PreAlarmReceiver.ACTION_PRE_ALARM_SHOW
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_PRE_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt.toEpochMilli(),
            pendingIntent
        )
    }

    override fun cancelPreAlarm() {
        val intent = Intent(appContext, PreAlarmReceiver::class.java).apply {
            action = PreAlarmReceiver.ACTION_PRE_ALARM_SHOW
        }
        val existing = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_PRE_ALARM,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
        PreAlarmReceiver.dismissNotification(appContext)
    }

    override fun scheduleSmartWakeWindow(windowStart: Instant, deadline: Instant) {
        val intent = Intent(appContext, SmartWakeWindowReceiver::class.java).apply {
            action = SmartWakeWindowReceiver.ACTION_SMART_WAKE_START
            putExtra(SmartWakeWindowReceiver.EXTRA_DEADLINE_EPOCH_MILLIS, deadline.toEpochMilli())
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_SMART_WAKE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            windowStart.toEpochMilli(),
            pendingIntent
        )
    }

    override fun cancelSmartWakeWindow() {
        val intent = Intent(appContext, SmartWakeWindowReceiver::class.java).apply {
            action = SmartWakeWindowReceiver.ACTION_SMART_WAKE_START
        }
        val existing = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_SMART_WAKE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
        appContext.stopService(SmartWakeWindowService.createStopIntent(appContext))
    }

    override fun scheduleSleepFlush(triggerAt: Instant) {
        val intent = Intent(appContext, SleepFlushReceiver::class.java).apply {
            action = SleepFlushReceiver.ACTION_SLEEP_FLUSH
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_SLEEP_FLUSH,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt.toEpochMilli(),
            pendingIntent
        )
    }

    override fun cancelSleepFlush() {
        val intent = Intent(appContext, SleepFlushReceiver::class.java).apply {
            action = SleepFlushReceiver.ACTION_SLEEP_FLUSH
        }
        val existing = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_SLEEP_FLUSH,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    override fun scheduleBedtimeReminder(triggerAt: Instant) {
        val intent = Intent(appContext, BedtimeReminderReceiver::class.java).apply {
            action = ACTION_BEDTIME_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_BEDTIME_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt.toEpochMilli(),
            pendingIntent
        )
    }

    override fun cancelBedtimeReminder() {
        val intent = Intent(appContext, BedtimeReminderReceiver::class.java).apply {
            action = ACTION_BEDTIME_REMINDER
        }
        val existing = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_BEDTIME_REMINDER,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    companion object {
        private const val TAG = "AlarmScheduler"
        const val ACTION_ALARM_TRIGGERED = "com.sleepalarm.wear.ACTION_ALARM_TRIGGERED"
        const val ACTION_BEDTIME_REMINDER = "com.sleepalarm.wear.ACTION_BEDTIME_REMINDER"
        private const val REQUEST_CODE_ALARM = 1001
        private const val REQUEST_CODE_SHOW_APP = 1002
        private const val REQUEST_CODE_BEDTIME_REMINDER = 1003
        private const val REQUEST_CODE_PRE_ALARM = 1004
        private const val REQUEST_CODE_SMART_WAKE = 1005
        private const val REQUEST_CODE_SLEEP_FLUSH = 1006
    }
}

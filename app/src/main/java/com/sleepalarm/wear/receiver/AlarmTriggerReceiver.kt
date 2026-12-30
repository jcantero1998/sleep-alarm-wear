package com.sleepalarm.wear.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.service.AlarmRingingService
import com.sleepalarm.wear.service.SleepOnsetMonitoringService
import com.sleepalarm.wear.service.SmartWakeWindowService

class AlarmTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SleepAlarm:AlarmTrigger"
        ).apply {
            setReferenceCounted(false)
            acquire(TRIGGER_WAKE_LOCK_MS)
        }

        try {
            PreAlarmReceiver.dismissNotification(context)
            context.stopService(SmartWakeWindowService.createStopIntent(context))
            context.stopService(SleepOnsetMonitoringService.createStopIntent(context))
            ContextCompat.startForegroundService(
                context,
                AlarmRingingService.createStartIntent(context)
            )
        } finally {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    private companion object {
        const val TRIGGER_WAKE_LOCK_MS = 10_000L
    }
}

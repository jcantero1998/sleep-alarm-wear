package com.sleepalarm.wear.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.service.SmartWakeWindowService

class SmartWakeWindowReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SMART_WAKE_START) return
        val appContext = context.applicationContext
        val container = (appContext as SleepAlarmApplication).container
        val intentDeadline = intent.getLongExtra(EXTRA_DEADLINE_EPOCH_MILLIS, 0L)

        goAsyncWithTimeout(
            scope = container.applicationScope,
            tag = TAG,
            timeoutMs = RECEIVER_TIMEOUT_MS
        ) {
            val state = container.repository.getCurrentState()
            if (state.status == AlarmStatus.IDLE || state.isNapMode || !state.isSmartWakeEnabled) {
                return@goAsyncWithTimeout
            }

            val deadlineMillis = when {
                intentDeadline > 0L -> intentDeadline
                else -> (state.finalWakeUpInstant ?: state.fallbackInstant)?.toEpochMilli() ?: 0L
            }
            val nowMillis = container.clock.instant().toEpochMilli()
            if (deadlineMillis <= nowMillis) {
                return@goAsyncWithTimeout
            }

            try {
                ContextCompat.startForegroundService(
                    appContext,
                    SmartWakeWindowService.createStartIntent(appContext, deadlineMillis)
                )
            } catch (error: Exception) {
                Log.w(TAG, "No se pudo iniciar la ventana inteligente", error)
            }
        }
    }

    companion object {
        const val ACTION_SMART_WAKE_START = "com.sleepalarm.wear.ACTION_SMART_WAKE_START"
        const val EXTRA_DEADLINE_EPOCH_MILLIS = "extra_deadline_epoch_millis"
        private const val TAG = "SmartWakeWindowReceiver"
        private const val RECEIVER_TIMEOUT_MS = 8_000L
    }
}

package com.sleepalarm.wear.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sleepalarm.wear.SleepAlarmApplication

class SleepFlushReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SLEEP_FLUSH) return
        val appContainer = (context.applicationContext as SleepAlarmApplication).container
        goAsyncWithTimeout(appContainer.applicationScope, TAG) {
            appContainer.coordinator.onPeriodicSleepFlush()
        }
    }

    companion object {
        const val ACTION_SLEEP_FLUSH = "com.sleepalarm.wear.ACTION_SLEEP_FLUSH"
        private const val TAG = "SleepFlushReceiver"
    }
}

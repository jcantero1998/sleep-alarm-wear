package com.sleepalarm.wear.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sleepalarm.wear.SleepAlarmApplication

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }

        val appContainer = (context.applicationContext as SleepAlarmApplication).container
        goAsyncWithTimeout(appContainer.applicationScope, TAG) {
            appContainer.coordinator.restoreAfterBoot()
        }
    }

    private companion object {
        const val TAG = "BootCompletedReceiver"
    }
}

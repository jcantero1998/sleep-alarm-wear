package com.sleepalarm.wear.service

import android.util.Log
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState
import com.sleepalarm.wear.SleepAlarmApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class SleepDetectionService : PassiveListenerService() {

    override fun onUserActivityInfoReceived(info: UserActivityInfo) {
        if (info.userActivityState != UserActivityState.USER_ACTIVITY_ASLEEP) {
            return
        }

        val appContainer = (applicationContext as SleepAlarmApplication).container
        // Usa estrictamente info.stateChangeTime como hora real de inicio del sueño.
        try {
            runBlocking(Dispatchers.IO) {
                withTimeout(CALLBACK_TIMEOUT_MS) {
                    appContainer.coordinator.onSleepDetected(info.stateChangeTime)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error procesando evento de sueño", e)
        }
    }

    private companion object {
        const val TAG = "SleepDetectionService"
        const val CALLBACK_TIMEOUT_MS = 15_000L
    }
}

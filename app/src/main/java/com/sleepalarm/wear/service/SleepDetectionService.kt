package com.sleepalarm.wear.service

import android.util.Log
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class SleepDetectionService : PassiveListenerService() {

    override fun onUserActivityInfoReceived(info: UserActivityInfo) {
        val appContainer = (applicationContext as SleepAlarmApplication).container
        val stateLabel = when (info.userActivityState) {
            UserActivityState.USER_ACTIVITY_ASLEEP -> "ASLEEP"
            UserActivityState.USER_ACTIVITY_PASSIVE -> "PASSIVE"
            UserActivityState.USER_ACTIVITY_EXERCISE -> "EXERCISE"
            UserActivityState.USER_ACTIVITY_UNKNOWN -> "UNKNOWN"
            else -> info.userActivityState.name
        }

        // Usa estrictamente info.stateChangeTime como hora real de inicio del sueño.
        try {
            runBlocking(Dispatchers.IO) {
                withTimeout(CALLBACK_TIMEOUT_MS) {
                    appContainer.repository.recordSensorDiagnostic(
                        SensorDiagnosticEvent(
                            receivedAtEpochMillis = appContainer.clock.instant().toEpochMilli(),
                            eventType = stateLabel,
                            stateChangeEpochMillis = info.stateChangeTime.toEpochMilli()
                        )
                    )
                    if (info.userActivityState == UserActivityState.USER_ACTIVITY_ASLEEP) {
                        appContainer.coordinator.onSleepDetected(info.stateChangeTime)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error procesando evento de sueño", e)
        }
    }

    override fun onPermissionLost() {
        val appContainer = (applicationContext as SleepAlarmApplication).container
        try {
            runBlocking(Dispatchers.IO) {
                withTimeout(PERM_LOST_TIMEOUT_MS) {
                    appContainer.repository.recordSensorDiagnostic(
                        SensorDiagnosticEvent(
                            receivedAtEpochMillis = appContainer.clock.instant().toEpochMilli(),
                            eventType = "PERM_LOST"
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error registrando pérdida de permiso", e)
        }
    }

    private companion object {
        const val TAG = "SleepDetectionService"
        const val CALLBACK_TIMEOUT_MS = 15_000L
        const val PERM_LOST_TIMEOUT_MS = 5_000L
    }
}

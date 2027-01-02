package com.sleepalarm.wear.service

import android.content.Context
import android.os.PowerManager
import android.util.Log
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState
import com.sleepalarm.wear.SleepAlarmApplication
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "SleepAlarm:SleepDetection"
        ).apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }

        var shouldUnregisterAsync = false
        var delegatedWakeLock = false

        try {
            // Only perform fast local DataStore + AlarmManager work inside the Health Services
            // Binder callback. Never call clearPassiveListenerServiceAsync() synchronously here,
            // as Health Services can deadlock waiting for this callback to return.
            runBlocking(Dispatchers.IO) {
                withTimeout(LOCAL_CALLBACK_TIMEOUT_MS) {
                    appContainer.repository.recordSensorDiagnostic(
                        SensorDiagnosticEvent(
                            receivedAtEpochMillis = appContainer.clock.instant().toEpochMilli(),
                            eventType = stateLabel,
                            stateChangeEpochMillis = info.stateChangeTime.toEpochMilli()
                        )
                    )
                    if (info.userActivityState == UserActivityState.USER_ACTIVITY_ASLEEP) {
                        appContainer.coordinator.onSleepDetected(
                            sleepStart = info.stateChangeTime,
                            deferUnregister = true
                        )
                    }
                    shouldUnregisterAsync =
                        appContainer.repository.getCurrentState().status != AlarmStatus.ARMED
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error procesando evento de sueño", e)
            appContainer.applicationScope.launch {
                try {
                    appContainer.repository.recordSensorDiagnostic(
                        SensorDiagnosticEvent(
                            receivedAtEpochMillis = appContainer.clock.instant().toEpochMilli(),
                            eventType = "SLEEP_ERR",
                            detail = e.javaClass.simpleName
                        )
                    )
                } catch (_: Exception) {
                }
            }
        } finally {
            if (shouldUnregisterAsync) {
                delegatedWakeLock = true
                appContainer.applicationScope.launch {
                    try {
                        if (appContainer.repository.getCurrentState().status != AlarmStatus.ARMED) {
                            appContainer.sleepMonitorManager.unregisterSleepListener()
                        }
                    } finally {
                        if (wakeLock.isHeld) {
                            wakeLock.release()
                        }
                    }
                }
            }
            if (!delegatedWakeLock && wakeLock.isHeld) {
                wakeLock.release()
            }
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
        const val LOCAL_CALLBACK_TIMEOUT_MS = 5_000L
        const val WAKE_LOCK_TIMEOUT_MS = 10_000L
        const val PERM_LOST_TIMEOUT_MS = 5_000L
    }
}

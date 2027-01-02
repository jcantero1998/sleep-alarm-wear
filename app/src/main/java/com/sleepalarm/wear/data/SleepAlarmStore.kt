package com.sleepalarm.wear.data

import com.sleepalarm.wear.domain.AlarmProfile
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.SleepHistoryEntry
import com.sleepalarm.wear.domain.VibrationPattern
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface SleepAlarmStore {
    val state: Flow<SleepAlarmState>
    val history: Flow<List<SleepHistoryEntry>>
    val sensorDiagnostics: Flow<List<SensorDiagnosticEvent>>

    suspend fun getCurrentState(): SleepAlarmState
    suspend fun selectProfile(profile: AlarmProfile)
    suspend fun updateTargetDurationMinutes(minutes: Int)
    suspend fun updateFallbackTime(hour: Int, minute: Int)
    suspend fun updateVibrateOnly(enabled: Boolean)
    suspend fun updateGentleWakeUp(enabled: Boolean)
    suspend fun updateVibrationPattern(pattern: VibrationPattern)
    suspend fun updateSnoozeMinutes(minutes: Int)
    suspend fun updateBedtimeReminderEnabled(enabled: Boolean)
    suspend fun updateBedtimeReminderTime(hour: Int, minute: Int)
    suspend fun updateSmartWakeWindowMinutes(minutes: Int)
    suspend fun saveArmed(fallbackInstant: Instant, armedAtInstant: Instant = Instant.now())
    suspend fun saveArmedNap(
        napMinutes: Int,
        fallbackInstant: Instant,
        armedAtInstant: Instant = Instant.now()
    )
    suspend fun saveSleepDetected(
        sleepStart: Instant,
        finalWakeUp: Instant,
        detectionDelayMinutes: Int? = null
    )
    suspend fun saveSnoozed(snoozeWakeUp: Instant)
    suspend fun resetToIdle()
    suspend fun recordSleepSession(entry: SleepHistoryEntry)
    suspend fun clearHistory()
    suspend fun recordSensorDiagnostic(event: SensorDiagnosticEvent)
    suspend fun clearSensorDiagnostics()
}

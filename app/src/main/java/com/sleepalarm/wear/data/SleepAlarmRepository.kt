package com.sleepalarm.wear.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sleepalarm.wear.domain.AlarmProfile
import com.sleepalarm.wear.domain.AlarmStatus
import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import com.sleepalarm.wear.domain.SleepAlarmState
import com.sleepalarm.wear.domain.SleepHistoryEntry
import com.sleepalarm.wear.domain.VibrationPattern
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant

private val Context.sleepAlarmDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sleep_alarm_prefs"
)

class SleepAlarmRepository(context: Context) : SleepAlarmStore {
    private val dataStore = context.applicationContext.sleepAlarmDataStore

    private val safeData: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) {
            emit(emptyPreferences())
        } else {
            throw error
        }
    }

    override val state: Flow<SleepAlarmState> = safeData.map { prefs ->
        val status = prefs[KEY_STATUS]?.let {
            runCatching { AlarmStatus.valueOf(it) }.getOrDefault(AlarmStatus.IDLE)
        } ?: AlarmStatus.IDLE

        val activeProfile = prefs[KEY_ACTIVE_PROFILE]?.let {
            runCatching { AlarmProfile.valueOf(it) }.getOrDefault(AlarmProfile.WEEKDAY)
        } ?: AlarmProfile.WEEKDAY

        val weekdayDuration = prefs[KEY_WEEKDAY_DURATION_MINUTES]
            ?: SleepAlarmState.DEFAULT_WEEKDAY_DURATION_MINUTES
        val weekdayHour = prefs[KEY_WEEKDAY_FALLBACK_HOUR]
            ?: SleepAlarmState.DEFAULT_WEEKDAY_FALLBACK_HOUR
        val weekdayMinute = prefs[KEY_WEEKDAY_FALLBACK_MINUTE]
            ?: SleepAlarmState.DEFAULT_WEEKDAY_FALLBACK_MINUTE

        val weekendDuration = prefs[KEY_WEEKEND_DURATION_MINUTES]
            ?: SleepAlarmState.DEFAULT_WEEKEND_DURATION_MINUTES
        val weekendHour = prefs[KEY_WEEKEND_FALLBACK_HOUR]
            ?: SleepAlarmState.DEFAULT_WEEKEND_FALLBACK_HOUR
        val weekendMinute = prefs[KEY_WEEKEND_FALLBACK_MINUTE]
            ?: SleepAlarmState.DEFAULT_WEEKEND_FALLBACK_MINUTE

        val targetDuration = prefs[KEY_TARGET_DURATION_MINUTES] ?: if (activeProfile == AlarmProfile.WEEKDAY) {
            weekdayDuration
        } else {
            weekendDuration
        }
        val fallbackHour = prefs[KEY_FALLBACK_HOUR] ?: if (activeProfile == AlarmProfile.WEEKDAY) {
            weekdayHour
        } else {
            weekendHour
        }
        val fallbackMinute = prefs[KEY_FALLBACK_MINUTE] ?: if (activeProfile == AlarmProfile.WEEKDAY) {
            weekdayMinute
        } else {
            weekendMinute
        }

        SleepAlarmState(
            status = status,
            activeProfile = activeProfile,
            targetDurationMinutes = targetDuration,
            fallbackHour = fallbackHour,
            fallbackMinute = fallbackMinute,
            weekdayDurationMinutes = weekdayDuration,
            weekdayFallbackHour = weekdayHour,
            weekdayFallbackMinute = weekdayMinute,
            weekendDurationMinutes = weekendDuration,
            weekendFallbackHour = weekendHour,
            weekendFallbackMinute = weekendMinute,
            fallbackInstant = prefs[KEY_FALLBACK_EPOCH_MILLIS]?.let(Instant::ofEpochMilli),
            armedAtInstant = prefs[KEY_ARMED_AT_EPOCH_MILLIS]?.let(Instant::ofEpochMilli),
            sleepStartInstant = prefs[KEY_SLEEP_START_EPOCH_MILLIS]?.let(Instant::ofEpochMilli),
            finalWakeUpInstant = prefs[KEY_FINAL_WAKEUP_EPOCH_MILLIS]?.let(Instant::ofEpochMilli),
            sleepDetectionDelayMinutes = prefs[KEY_SLEEP_DETECTION_DELAY_MINUTES],
            isNapMode = prefs[KEY_IS_NAP_MODE] ?: false,
            activeTargetDurationMinutes = prefs[KEY_ACTIVE_TARGET_DURATION_MINUTES],
            vibrateOnly = prefs[KEY_VIBRATE_ONLY] ?: false,
            gentleWakeUp = prefs[KEY_GENTLE_WAKE_UP] ?: true,
            vibrationPattern = prefs[KEY_VIBRATION_PATTERN]?.let {
                runCatching { VibrationPattern.valueOf(it) }.getOrDefault(VibrationPattern.STANDARD)
            } ?: VibrationPattern.STANDARD,
            snoozeMinutes = prefs[KEY_SNOOZE_MINUTES] ?: SleepAlarmState.DEFAULT_SNOOZE_MINUTES,
            bedtimeReminderEnabled = prefs[KEY_BEDTIME_REMINDER_ENABLED] ?: false,
            bedtimeReminderHour = prefs[KEY_BEDTIME_REMINDER_HOUR]
                ?: SleepAlarmState.DEFAULT_BEDTIME_REMINDER_HOUR,
            bedtimeReminderMinute = prefs[KEY_BEDTIME_REMINDER_MINUTE]
                ?: SleepAlarmState.DEFAULT_BEDTIME_REMINDER_MINUTE,
            smartWakeWindowMinutes = prefs[KEY_SMART_WAKE_WINDOW_MINUTES]
                ?: SleepAlarmState.DEFAULT_SMART_WAKE_WINDOW_MINUTES
        )
    }

    override val history: Flow<List<SleepHistoryEntry>> = safeData.map { prefs ->
        SleepHistoryCodec.decode(prefs[KEY_SLEEP_HISTORY])
    }

    override val sensorDiagnostics: Flow<List<SensorDiagnosticEvent>> = safeData.map { prefs ->
        SensorDiagnosticCodec.decode(prefs[KEY_SENSOR_DIAGNOSTICS])
    }

    override suspend fun getCurrentState(): SleepAlarmState = state.first()

    override suspend fun selectProfile(profile: AlarmProfile) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_PROFILE] = profile.name
            when (profile) {
                AlarmProfile.WEEKDAY -> {
                    prefs[KEY_TARGET_DURATION_MINUTES] = prefs[KEY_WEEKDAY_DURATION_MINUTES]
                        ?: SleepAlarmState.DEFAULT_WEEKDAY_DURATION_MINUTES
                    prefs[KEY_FALLBACK_HOUR] = prefs[KEY_WEEKDAY_FALLBACK_HOUR]
                        ?: SleepAlarmState.DEFAULT_WEEKDAY_FALLBACK_HOUR
                    prefs[KEY_FALLBACK_MINUTE] = prefs[KEY_WEEKDAY_FALLBACK_MINUTE]
                        ?: SleepAlarmState.DEFAULT_WEEKDAY_FALLBACK_MINUTE
                }

                AlarmProfile.WEEKEND -> {
                    prefs[KEY_TARGET_DURATION_MINUTES] = prefs[KEY_WEEKEND_DURATION_MINUTES]
                        ?: SleepAlarmState.DEFAULT_WEEKEND_DURATION_MINUTES
                    prefs[KEY_FALLBACK_HOUR] = prefs[KEY_WEEKEND_FALLBACK_HOUR]
                        ?: SleepAlarmState.DEFAULT_WEEKEND_FALLBACK_HOUR
                    prefs[KEY_FALLBACK_MINUTE] = prefs[KEY_WEEKEND_FALLBACK_MINUTE]
                        ?: SleepAlarmState.DEFAULT_WEEKEND_FALLBACK_MINUTE
                }
            }
        }
    }

    override suspend fun updateTargetDurationMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(
            SleepAlarmState.MIN_DURATION_MINUTES,
            SleepAlarmState.MAX_DURATION_MINUTES
        )
        val stepped = (clamped / SleepAlarmState.DURATION_STEP_MINUTES) *
            SleepAlarmState.DURATION_STEP_MINUTES
        dataStore.edit { prefs ->
            prefs[KEY_TARGET_DURATION_MINUTES] = stepped
            val activeProfile = prefs[KEY_ACTIVE_PROFILE]?.let {
                runCatching { AlarmProfile.valueOf(it) }.getOrDefault(AlarmProfile.WEEKDAY)
            } ?: AlarmProfile.WEEKDAY
            if (activeProfile == AlarmProfile.WEEKDAY) {
                prefs[KEY_WEEKDAY_DURATION_MINUTES] = stepped
            } else {
                prefs[KEY_WEEKEND_DURATION_MINUTES] = stepped
            }
        }
    }

    override suspend fun updateFallbackTime(hour: Int, minute: Int) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        dataStore.edit { prefs ->
            prefs[KEY_FALLBACK_HOUR] = safeHour
            prefs[KEY_FALLBACK_MINUTE] = safeMinute
            val activeProfile = prefs[KEY_ACTIVE_PROFILE]?.let {
                runCatching { AlarmProfile.valueOf(it) }.getOrDefault(AlarmProfile.WEEKDAY)
            } ?: AlarmProfile.WEEKDAY
            if (activeProfile == AlarmProfile.WEEKDAY) {
                prefs[KEY_WEEKDAY_FALLBACK_HOUR] = safeHour
                prefs[KEY_WEEKDAY_FALLBACK_MINUTE] = safeMinute
            } else {
                prefs[KEY_WEEKEND_FALLBACK_HOUR] = safeHour
                prefs[KEY_WEEKEND_FALLBACK_MINUTE] = safeMinute
            }
        }
    }

    override suspend fun updateVibrateOnly(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_VIBRATE_ONLY] = enabled
        }
    }

    override suspend fun updateGentleWakeUp(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_GENTLE_WAKE_UP] = enabled
        }
    }

    override suspend fun updateVibrationPattern(pattern: VibrationPattern) {
        dataStore.edit { prefs ->
            prefs[KEY_VIBRATION_PATTERN] = pattern.name
        }
    }

    override suspend fun updateSnoozeMinutes(minutes: Int) {
        val safeMinutes = if (minutes in SleepAlarmState.SNOOZE_OPTIONS) {
            minutes
        } else {
            SleepAlarmState.DEFAULT_SNOOZE_MINUTES
        }
        dataStore.edit { prefs ->
            prefs[KEY_SNOOZE_MINUTES] = safeMinutes
        }
    }

    override suspend fun updateBedtimeReminderEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BEDTIME_REMINDER_ENABLED] = enabled
        }
    }

    override suspend fun updateBedtimeReminderTime(hour: Int, minute: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_BEDTIME_REMINDER_HOUR] = hour.coerceIn(0, 23)
            prefs[KEY_BEDTIME_REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    override suspend fun updateSmartWakeWindowMinutes(minutes: Int) {
        val safeMinutes = if (minutes in SleepAlarmState.SMART_WAKE_OPTIONS) {
            minutes
        } else {
            SleepAlarmState.DEFAULT_SMART_WAKE_WINDOW_MINUTES
        }
        dataStore.edit { prefs ->
            prefs[KEY_SMART_WAKE_WINDOW_MINUTES] = safeMinutes
        }
    }

    override suspend fun saveArmed(fallbackInstant: Instant, armedAtInstant: Instant) {
        dataStore.edit { prefs ->
            prefs[KEY_STATUS] = AlarmStatus.ARMED.name
            prefs[KEY_FALLBACK_EPOCH_MILLIS] = fallbackInstant.toEpochMilli()
            prefs[KEY_ARMED_AT_EPOCH_MILLIS] = armedAtInstant.toEpochMilli()
            prefs[KEY_IS_NAP_MODE] = false
            prefs.remove(KEY_ACTIVE_TARGET_DURATION_MINUTES)
            prefs.remove(KEY_SLEEP_START_EPOCH_MILLIS)
            prefs.remove(KEY_FINAL_WAKEUP_EPOCH_MILLIS)
            prefs.remove(KEY_SLEEP_DETECTION_DELAY_MINUTES)
        }
    }

    override suspend fun saveArmedNap(
        napMinutes: Int,
        fallbackInstant: Instant,
        armedAtInstant: Instant
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_STATUS] = AlarmStatus.ARMED.name
            prefs[KEY_FALLBACK_EPOCH_MILLIS] = fallbackInstant.toEpochMilli()
            prefs[KEY_ARMED_AT_EPOCH_MILLIS] = armedAtInstant.toEpochMilli()
            prefs[KEY_IS_NAP_MODE] = true
            prefs[KEY_ACTIVE_TARGET_DURATION_MINUTES] = napMinutes
            prefs.remove(KEY_SLEEP_START_EPOCH_MILLIS)
            prefs.remove(KEY_FINAL_WAKEUP_EPOCH_MILLIS)
            prefs.remove(KEY_SLEEP_DETECTION_DELAY_MINUTES)
        }
    }

    override suspend fun saveSleepDetected(
        sleepStart: Instant,
        finalWakeUp: Instant,
        detectionDelayMinutes: Int?
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_STATUS] = AlarmStatus.SLEEP_DETECTED.name
            prefs[KEY_SLEEP_START_EPOCH_MILLIS] = sleepStart.toEpochMilli()
            prefs[KEY_FINAL_WAKEUP_EPOCH_MILLIS] = finalWakeUp.toEpochMilli()
            if (detectionDelayMinutes != null) {
                prefs[KEY_SLEEP_DETECTION_DELAY_MINUTES] = detectionDelayMinutes
            } else {
                prefs.remove(KEY_SLEEP_DETECTION_DELAY_MINUTES)
            }
        }
    }

    override suspend fun saveSnoozed(snoozeWakeUp: Instant) {
        dataStore.edit { prefs ->
            prefs[KEY_STATUS] = AlarmStatus.SLEEP_DETECTED.name
            prefs[KEY_FINAL_WAKEUP_EPOCH_MILLIS] = snoozeWakeUp.toEpochMilli()
        }
    }

    override suspend fun resetToIdle() {
        dataStore.edit { prefs ->
            prefs[KEY_STATUS] = AlarmStatus.IDLE.name
            prefs[KEY_IS_NAP_MODE] = false
            prefs.remove(KEY_ACTIVE_TARGET_DURATION_MINUTES)
            prefs.remove(KEY_FALLBACK_EPOCH_MILLIS)
            prefs.remove(KEY_ARMED_AT_EPOCH_MILLIS)
            prefs.remove(KEY_SLEEP_START_EPOCH_MILLIS)
            prefs.remove(KEY_FINAL_WAKEUP_EPOCH_MILLIS)
            prefs.remove(KEY_SLEEP_DETECTION_DELAY_MINUTES)
        }
    }

    override suspend fun recordSleepSession(entry: SleepHistoryEntry) {
        dataStore.edit { prefs ->
            val current = SleepHistoryCodec.decode(prefs[KEY_SLEEP_HISTORY])
            prefs[KEY_SLEEP_HISTORY] = SleepHistoryCodec.encode(
                SleepHistoryCodec.append(current, entry)
            )
        }
    }

    override suspend fun clearHistory() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SLEEP_HISTORY)
        }
    }

    override suspend fun recordSensorDiagnostic(event: SensorDiagnosticEvent) {
        dataStore.edit { prefs ->
            val current = SensorDiagnosticCodec.decode(prefs[KEY_SENSOR_DIAGNOSTICS])
            prefs[KEY_SENSOR_DIAGNOSTICS] = SensorDiagnosticCodec.encode(
                SensorDiagnosticCodec.append(current, event)
            )
        }
    }

    override suspend fun clearSensorDiagnostics() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SENSOR_DIAGNOSTICS)
        }
    }

    private companion object {
        val KEY_STATUS = stringPreferencesKey("status")
        val KEY_ACTIVE_PROFILE = stringPreferencesKey("active_profile")
        val KEY_TARGET_DURATION_MINUTES = intPreferencesKey("target_duration_minutes")
        val KEY_FALLBACK_HOUR = intPreferencesKey("fallback_hour")
        val KEY_FALLBACK_MINUTE = intPreferencesKey("fallback_minute")
        val KEY_WEEKDAY_DURATION_MINUTES = intPreferencesKey("weekday_duration_minutes")
        val KEY_WEEKDAY_FALLBACK_HOUR = intPreferencesKey("weekday_fallback_hour")
        val KEY_WEEKDAY_FALLBACK_MINUTE = intPreferencesKey("weekday_fallback_minute")
        val KEY_WEEKEND_DURATION_MINUTES = intPreferencesKey("weekend_duration_minutes")
        val KEY_WEEKEND_FALLBACK_HOUR = intPreferencesKey("weekend_fallback_hour")
        val KEY_WEEKEND_FALLBACK_MINUTE = intPreferencesKey("weekend_fallback_minute")
        val KEY_FALLBACK_EPOCH_MILLIS = longPreferencesKey("fallback_epoch_millis")
        val KEY_ARMED_AT_EPOCH_MILLIS = longPreferencesKey("armed_at_epoch_millis")
        val KEY_SLEEP_START_EPOCH_MILLIS = longPreferencesKey("sleep_start_epoch_millis")
        val KEY_FINAL_WAKEUP_EPOCH_MILLIS = longPreferencesKey("final_wakeup_epoch_millis")
        val KEY_SLEEP_DETECTION_DELAY_MINUTES = intPreferencesKey("sleep_detection_delay_minutes")
        val KEY_IS_NAP_MODE = booleanPreferencesKey("is_nap_mode")
        val KEY_ACTIVE_TARGET_DURATION_MINUTES = intPreferencesKey("active_target_duration_minutes")
        val KEY_VIBRATE_ONLY = booleanPreferencesKey("vibrate_only")
        val KEY_GENTLE_WAKE_UP = booleanPreferencesKey("gentle_wake_up")
        val KEY_VIBRATION_PATTERN = stringPreferencesKey("vibration_pattern")
        val KEY_SNOOZE_MINUTES = intPreferencesKey("snooze_minutes")
        val KEY_BEDTIME_REMINDER_ENABLED = booleanPreferencesKey("bedtime_reminder_enabled")
        val KEY_BEDTIME_REMINDER_HOUR = intPreferencesKey("bedtime_reminder_hour")
        val KEY_BEDTIME_REMINDER_MINUTE = intPreferencesKey("bedtime_reminder_minute")
        val KEY_SMART_WAKE_WINDOW_MINUTES = intPreferencesKey("smart_wake_window_minutes")
        val KEY_SLEEP_HISTORY = stringPreferencesKey("sleep_history_v1")
        val KEY_SENSOR_DIAGNOSTICS = stringPreferencesKey("sensor_diagnostics_v1")
    }
}

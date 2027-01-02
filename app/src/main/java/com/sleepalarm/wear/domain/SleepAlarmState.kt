package com.sleepalarm.wear.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

data class SleepAlarmState(
    val status: AlarmStatus = AlarmStatus.IDLE,
    val activeProfile: AlarmProfile = AlarmProfile.WEEKDAY,
    val targetDurationMinutes: Int = DEFAULT_WEEKDAY_DURATION_MINUTES,
    val fallbackHour: Int = DEFAULT_WEEKDAY_FALLBACK_HOUR,
    val fallbackMinute: Int = DEFAULT_WEEKDAY_FALLBACK_MINUTE,
    val weekdayDurationMinutes: Int = DEFAULT_WEEKDAY_DURATION_MINUTES,
    val weekdayFallbackHour: Int = DEFAULT_WEEKDAY_FALLBACK_HOUR,
    val weekdayFallbackMinute: Int = DEFAULT_WEEKDAY_FALLBACK_MINUTE,
    val weekendDurationMinutes: Int = DEFAULT_WEEKEND_DURATION_MINUTES,
    val weekendFallbackHour: Int = DEFAULT_WEEKEND_FALLBACK_HOUR,
    val weekendFallbackMinute: Int = DEFAULT_WEEKEND_FALLBACK_MINUTE,
    val fallbackInstant: Instant? = null,
    val armedAtInstant: Instant? = null,
    val sleepStartInstant: Instant? = null,
    val finalWakeUpInstant: Instant? = null,
    val sleepDetectionDelayMinutes: Int? = null,
    val isNapMode: Boolean = false,
    val activeTargetDurationMinutes: Int? = null,
    val vibrateOnly: Boolean = false,
    val gentleWakeUp: Boolean = true,
    val vibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
    val snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
    val bedtimeReminderEnabled: Boolean = false,
    val bedtimeReminderHour: Int = DEFAULT_BEDTIME_REMINDER_HOUR,
    val bedtimeReminderMinute: Int = DEFAULT_BEDTIME_REMINDER_MINUTE,
    val smartWakeWindowMinutes: Int = DEFAULT_SMART_WAKE_WINDOW_MINUTES
) {
    val isSmartWakeEnabled: Boolean
        get() = smartWakeWindowMinutes > 0

    val targetDuration: Duration
        get() = Duration.ofMinutes(targetDurationMinutes.toLong())

    val effectiveTargetDuration: Duration
        get() = Duration.ofMinutes((activeTargetDurationMinutes ?: targetDurationMinutes).toLong())

    val fallbackTime: LocalTime
        get() = LocalTime.of(fallbackHour.coerceIn(0, 23), fallbackMinute.coerceIn(0, 59))

    val bedtimeReminderTime: LocalTime
        get() = LocalTime.of(
            bedtimeReminderHour.coerceIn(0, 23),
            bedtimeReminderMinute.coerceIn(0, 59)
        )

    companion object {
        const val DEFAULT_TARGET_DURATION_MINUTES = 480 // 08:00
        const val DEFAULT_WEEKDAY_DURATION_MINUTES = 450 // 07:30
        const val DEFAULT_WEEKDAY_FALLBACK_HOUR = 7
        const val DEFAULT_WEEKDAY_FALLBACK_MINUTE = 30
        const val DEFAULT_WEEKEND_DURATION_MINUTES = 510 // 08:30
        const val DEFAULT_WEEKEND_FALLBACK_HOUR = 10
        const val DEFAULT_WEEKEND_FALLBACK_MINUTE = 0
        const val DEFAULT_FALLBACK_HOUR = 8
        const val DEFAULT_FALLBACK_MINUTE = 30
        const val DEFAULT_SNOOZE_MINUTES = 5
        val SNOOZE_OPTIONS = listOf(5, 10, 15)
        val NAP_OPTIONS = listOf(20, 30, 45)
        const val DEFAULT_NAP_BUFFER_MINUTES = 30
        const val DEFAULT_BEDTIME_REMINDER_HOUR = 22
        const val DEFAULT_BEDTIME_REMINDER_MINUTE = 30
        const val DEFAULT_SMART_WAKE_WINDOW_MINUTES = 0
        val SMART_WAKE_OPTIONS = listOf(0, 15, 20, 30)
        const val DURATION_STEP_MINUTES = 15
        const val MIN_DURATION_MINUTES = 60
        const val MAX_DURATION_MINUTES = 720
    }
}

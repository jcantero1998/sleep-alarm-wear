package com.sleepalarm.wear.domain

import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class WakeUpTimeCalculator(
    private val clock: Clock = Clock.systemDefaultZone()
) {
    fun calculateFallbackInstant(
        fallbackTime: LocalTime,
        now: Instant = clock.instant(),
        zoneId: ZoneId = clock.zone
    ): Instant {
        val nowZoned = now.atZone(zoneId)
        var candidate = ZonedDateTime.of(nowZoned.toLocalDate(), fallbackTime, zoneId)
        if (!candidate.isAfter(nowZoned)) {
            candidate = candidate.plusDays(1)
        }
        return candidate.toInstant()
    }

    fun calculateNapFallbackInstant(
        napMinutes: Int,
        bufferMinutes: Int = SleepAlarmState.DEFAULT_NAP_BUFFER_MINUTES,
        now: Instant = clock.instant()
    ): Instant = now.plus(Duration.ofMinutes((napMinutes + bufferMinutes).toLong()))

    fun calculateWakeUp(
        sleepStart: Instant,
        targetDuration: Duration,
        fallbackInstant: Instant,
        now: Instant = clock.instant()
    ): WakeUpCalculation {
        val targetWakeUp = sleepStart.plus(targetDuration)
        val isCappedByFallback = targetWakeUp.isAfter(fallbackInstant)
        val finalWakeUp = if (isCappedByFallback) fallbackInstant else targetWakeUp
        val shouldTriggerImmediately = !finalWakeUp.isAfter(now)

        return WakeUpCalculation(
            sleepStart = sleepStart,
            targetWakeUp = targetWakeUp,
            finalWakeUp = finalWakeUp,
            isCappedByFallback = isCappedByFallback,
            shouldTriggerImmediately = shouldTriggerImmediately
        )
    }

    fun calculateSnoozeInstant(
        snoozeDuration: Duration = Duration.ofMinutes(SleepAlarmState.DEFAULT_SNOOZE_MINUTES.toLong()),
        now: Instant = clock.instant()
    ): Instant = now.plus(snoozeDuration)

    fun calculateSleptDuration(
        sleepStart: Instant?,
        now: Instant = clock.instant()
    ): Duration? {
        if (sleepStart == null) return null
        val duration = Duration.between(sleepStart, now)
        return if (duration.isNegative) Duration.ZERO else duration
    }

    fun calculateRemainingUntil(
        target: Instant,
        now: Instant = clock.instant()
    ): Duration {
        val duration = Duration.between(now, target)
        return if (duration.isNegative) Duration.ZERO else duration
    }

    fun calculatePreAlarmInstant(
        wakeUpInstant: Instant,
        leadTime: Duration = Duration.ofMinutes(30),
        now: Instant = clock.instant()
    ): Instant? {
        val candidate = wakeUpInstant.minus(leadTime)
        return candidate.takeIf { it.isAfter(now.plus(Duration.ofMinutes(1))) }
    }

    fun calculateSmartWakeWindowStart(
        wakeUpInstant: Instant,
        windowMinutes: Int,
        now: Instant = clock.instant()
    ): Instant? {
        if (windowMinutes <= 0) return null
        val candidate = wakeUpInstant.minus(Duration.ofMinutes(windowMinutes.toLong()))
        return candidate.takeIf { it.isAfter(now.plus(Duration.ofMinutes(1))) }
    }

    fun calculateNextSleepFlushInstant(
        fallbackInstant: Instant,
        isNapMode: Boolean = false,
        now: Instant = clock.instant()
    ): Instant? {
        val interval = if (isNapMode) Duration.ofMinutes(10) else Duration.ofMinutes(30)
        val safetyMargin = if (isNapMode) Duration.ofMinutes(2) else Duration.ofMinutes(5)
        val candidate = now.plus(interval)
        val latestAllowed = fallbackInstant.minus(safetyMargin)
        return candidate.takeIf { it.isBefore(latestAllowed) }
    }

    fun calculateAverageSleptMinutes(entries: List<SleepHistoryEntry>): Int? {
        val values = entries.mapNotNull { it.sleptMinutes }
        if (values.isEmpty()) return null
        return values.average().toInt()
    }
}

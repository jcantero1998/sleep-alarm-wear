package com.sleepalarm.wear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class WakeUpTimeCalculatorTest {

    private val zoneId: ZoneId = ZoneId.of("Europe/Madrid")

    private fun calculatorAt(date: LocalDate, time: LocalTime): WakeUpTimeCalculator {
        val instant = ZonedDateTime.of(date, time, zoneId).toInstant()
        return WakeUpTimeCalculator(Clock.fixed(instant, zoneId))
    }

    private fun instantAt(date: LocalDate, time: LocalTime): Instant =
        ZonedDateTime.of(date, time, zoneId).toInstant()

    @Test
    fun normalCaseWithinWindow() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val sleepStart = instantAt(day1, LocalTime.of(23, 0))
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val calculator = calculatorAt(day1, LocalTime.of(23, 5))

        val result = calculator.calculateWakeUp(
            sleepStart = sleepStart,
            targetDuration = Duration.ofHours(8),
            fallbackInstant = fallback
        )

        assertEquals(instantAt(day2, LocalTime.of(7, 0)), result.finalWakeUp)
        assertFalse(result.isCappedByFallback)
        assertFalse(result.shouldTriggerImmediately)
    }

    @Test
    fun delayedStateChangeTimeUsesExactSleepStart() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        // Health Services entrega el evento con 30 minutos de retraso.
        val sleepStart = instantAt(day1, LocalTime.of(23, 0))
        val nowWithDelay = instantAt(day1, LocalTime.of(23, 30))
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val calculator = WakeUpTimeCalculator(Clock.fixed(nowWithDelay, zoneId))

        val result = calculator.calculateWakeUp(
            sleepStart = sleepStart,
            targetDuration = Duration.ofHours(8),
            fallbackInstant = fallback
        )

        assertEquals(instantAt(day2, LocalTime.of(7, 0)), result.finalWakeUp)
        assertEquals(sleepStart, result.sleepStart)
        assertFalse(result.isCappedByFallback)
        assertFalse(result.shouldTriggerImmediately)
    }

    @Test
    fun fallbackCapsTargetWakeUp() {
        val day2 = LocalDate.of(2026, 12, 29)
        val sleepStart = instantAt(day2, LocalTime.of(1, 30))
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val calculator = calculatorAt(day2, LocalTime.of(1, 45))

        val result = calculator.calculateWakeUp(
            sleepStart = sleepStart,
            targetDuration = Duration.ofHours(8),
            fallbackInstant = fallback
        )

        assertEquals(instantAt(day2, LocalTime.of(9, 30)), result.targetWakeUp)
        assertEquals(fallback, result.finalWakeUp)
        assertTrue(result.isCappedByFallback)
        assertFalse(result.shouldTriggerImmediately)
    }

    @Test
    fun fallbackMidnightCrossingBeforeMidnight() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val calculator = calculatorAt(day1, LocalTime.of(23, 30))

        val fallback = calculator.calculateFallbackInstant(LocalTime.of(8, 0))

        assertEquals(instantAt(day2, LocalTime.of(8, 0)), fallback)
    }

    @Test
    fun fallbackMidnightCrossingAfterMidnight() {
        val day2 = LocalDate.of(2026, 12, 29)
        val calculator = calculatorAt(day2, LocalTime.of(1, 0))

        val fallback = calculator.calculateFallbackInstant(LocalTime.of(8, 0))

        assertEquals(instantAt(day2, LocalTime.of(8, 0)), fallback)
    }

    @Test
    fun fallbackExactSameTimeMovesToNextDay() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val calculator = calculatorAt(day1, LocalTime.of(8, 0))

        val fallback = calculator.calculateFallbackInstant(LocalTime.of(8, 0))

        assertEquals(instantAt(day2, LocalTime.of(8, 0)), fallback)
    }

    @Test
    fun finalWakeUpAlreadyInPastTriggersImmediately() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        // Retraso extremo: se recibe el evento a las 07:15 cuando el objetivo era las 07:00.
        val sleepStart = instantAt(day1, LocalTime.of(23, 0))
        val fallback = instantAt(day2, LocalTime.of(8, 30))
        val calculator = calculatorAt(day2, LocalTime.of(7, 15))

        val result = calculator.calculateWakeUp(
            sleepStart = sleepStart,
            targetDuration = Duration.ofHours(8),
            fallbackInstant = fallback
        )

        assertEquals(instantAt(day2, LocalTime.of(7, 0)), result.finalWakeUp)
        assertTrue(result.shouldTriggerImmediately)
    }

    @Test
    fun napFallbackAddsBufferToNapDuration() {
        val day1 = LocalDate.of(2026, 12, 28)
        val calculator = calculatorAt(day1, LocalTime.of(15, 0))

        val fallback = calculator.calculateNapFallbackInstant(napMinutes = 20, bufferMinutes = 30)

        assertEquals(instantAt(day1, LocalTime.of(15, 50)), fallback)
    }

    @Test
    fun remainingDurationClampsToZeroWhenPast() {
        val day1 = LocalDate.of(2026, 12, 28)
        val calculator = calculatorAt(day1, LocalTime.of(8, 15))

        val remaining = calculator.calculateRemainingUntil(instantAt(day1, LocalTime.of(8, 0)))

        assertEquals(Duration.ZERO, remaining)
    }

    @Test
    fun preAlarmReturns30MinutesBeforeWhenInFuture() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val calculator = calculatorAt(day1, LocalTime.of(23, 0))

        val preAlarm = calculator.calculatePreAlarmInstant(instantAt(day2, LocalTime.of(7, 0)))

        assertEquals(instantAt(day2, LocalTime.of(6, 30)), preAlarm)
    }

    @Test
    fun preAlarmReturnsNullWhenTooClose() {
        val day2 = LocalDate.of(2026, 12, 29)
        val calculator = calculatorAt(day2, LocalTime.of(6, 45))

        val preAlarm = calculator.calculatePreAlarmInstant(instantAt(day2, LocalTime.of(7, 0)))

        assertEquals(null, preAlarm)
    }

    @Test
    fun averageSleptMinutesIgnoresNullAndComputesAverage() {
        val calculator = calculatorAt(LocalDate.of(2026, 12, 28), LocalTime.of(9, 0))
        val entries = listOf(
            SleepHistoryEntry(null, 1000L, 420, false),
            SleepHistoryEntry(null, 2000L, null, true),
            SleepHistoryEntry(null, 3000L, 480, false)
        )

        assertEquals(450, calculator.calculateAverageSleptMinutes(entries))
        assertEquals(null, calculator.calculateAverageSleptMinutes(emptyList()))
    }

    @Test
    fun smartWakeWindowStart_returnsNullWhenDisabled() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val calculator = calculatorAt(day1, LocalTime.of(23, 0))

        assertEquals(
            null,
            calculator.calculateSmartWakeWindowStart(instantAt(day2, LocalTime.of(7, 0)), windowMinutes = 0)
        )
    }

    @Test
    fun smartWakeWindowStart_returnsWindowBeforeWakeUpWhenInFuture() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val calculator = calculatorAt(day1, LocalTime.of(23, 0))

        assertEquals(
            instantAt(day2, LocalTime.of(6, 40)),
            calculator.calculateSmartWakeWindowStart(instantAt(day2, LocalTime.of(7, 0)), windowMinutes = 20)
        )
    }

    @Test
    fun smartWakeWindowStart_returnsNullWhenTooClose() {
        val day2 = LocalDate.of(2026, 12, 29)
        val calculator = calculatorAt(day2, LocalTime.of(6, 45))

        assertEquals(
            null,
            calculator.calculateSmartWakeWindowStart(instantAt(day2, LocalTime.of(7, 0)), windowMinutes = 20)
        )
    }

    @Test
    fun nextSleepFlush_schedules30MinForNightAnd10MinForNap() {
        val day1 = LocalDate.of(2026, 12, 28)
        val day2 = day1.plusDays(1)
        val calculator = calculatorAt(day1, LocalTime.of(23, 0))

        assertEquals(
            instantAt(day1, LocalTime.of(23, 30)),
            calculator.calculateNextSleepFlushInstant(instantAt(day2, LocalTime.of(8, 0)), isNapMode = false)
        )
        assertEquals(
            instantAt(day1, LocalTime.of(23, 10)),
            calculator.calculateNextSleepFlushInstant(instantAt(day1, LocalTime.of(23, 50)), isNapMode = true)
        )
    }

    @Test
    fun nextSleepFlush_returnsNullWhenTooCloseToFallback() {
        val day2 = LocalDate.of(2026, 12, 29)
        val calculator = calculatorAt(day2, LocalTime.of(7, 30))

        assertEquals(
            null,
            calculator.calculateNextSleepFlushInstant(instantAt(day2, LocalTime.of(8, 0)), isNapMode = false)
        )
    }
}

package com.sleepalarm.wear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SleepOnsetDetectorTest {

    private val baseEpochMs = Instant.parse("2026-12-30T23:00:00Z").toEpochMilli()

    private fun minuteMs(minute: Int, second: Int = 0): Long =
        baseEpochMs + minute * 60_000L + second * 1_000L

    private fun feedStillMinute(
        detector: SleepOnsetDetector,
        minute: Int,
        bpm: Float? = null
    ): SleepOnsetDecision? {
        var decision: SleepOnsetDecision? = null
        // Feed calm accelerometer samples across the minute.
        for (sec in listOf(0, 20, 40)) {
            decision = detector.onAccelerometerSample(minuteMs(minute, sec), 0f, 0f, 9.81f) ?: decision
        }
        if (bpm != null) {
            decision = detector.onHeartRateSample(minuteMs(minute, 30), bpm) ?: decision
        }
        return decision
    }

    private fun feedActiveMinute(
        detector: SleepOnsetDetector,
        minute: Int,
        activeSeconds: Int,
        bpm: Float? = null
    ): SleepOnsetDecision? {
        var decision: SleepOnsetDecision? = null
        for (sec in 0 until activeSeconds) {
            val spike = if (sec % 2 == 0) 2.6f else -2.6f
            decision = detector.onAccelerometerSample(minuteMs(minute, sec), spike, 0.8f, 9.81f) ?: decision
        }
        decision = detector.onAccelerometerSample(minuteMs(minute, 45), 0f, 0f, 9.81f) ?: decision
        if (bpm != null) {
            decision = detector.onHeartRateSample(minuteMs(minute, 50), bpm) ?: decision
        }
        return decision
    }

    @Test
    fun continuousAwakeMovement_neverTriggers() {
        val detector = SleepOnsetDetector()
        var decision: SleepOnsetDecision? = null
        for (m in 0..40) {
            decision = feedActiveMinute(detector, m, activeSeconds = 6, bpm = 72f) ?: decision
        }
        assertNull(decision)
    }

    @Test
    fun stillnessWithHeartRateDrop_confirmsAt15MinutesWithOriginalSleepStart() {
        val detector = SleepOnsetDetector()
        var decision: SleepOnsetDecision? = null

        // 4 calibration minutes with awake HR ~70 bpm (still minutes 0..3).
        for (m in 0..3) {
            decision = feedStillMinute(detector, m, bpm = 70f)
            assertNull(decision)
        }
        // Minutes 4..14 still with HR dropped to ~61 bpm (>6% and >4 bpm).
        for (m in 4..14) {
            decision = feedStillMinute(detector, m, bpm = 61f)
            assertNull(decision)
        }
        // Advancing into minute 15 finalizes minute 14 (15th still minute).
        decision = detector.onAccelerometerSample(minuteMs(15, 0), 0f, 0f, 9.81f)

        assertNotNull(decision)
        assertEquals(SleepOnsetDecision.METHOD_HR, decision!!.method)
        assertEquals(Instant.ofEpochMilli(minuteMs(0, 0)), decision.sleepStart)
        assertEquals(15, decision.stillMinutes)
        assertEquals(70, decision.baselineHrBpm)
        assertEquals(61, decision.confirmedHrBpm)
    }

    @Test
    fun stillnessWithoutHeartRateDrop_confirmsViaActigraphyAt25Minutes() {
        val detector = SleepOnsetDetector()
        var decision: SleepOnsetDecision? = null

        for (m in 0..24) {
            decision = feedStillMinute(detector, m, bpm = 62f)
            assertNull(decision)
        }
        // Finalizing minute 24 (25th still minute) triggers actigraphy fallback.
        decision = detector.onAccelerometerSample(minuteMs(25, 0), 0f, 0f, 9.81f)

        assertNotNull(decision)
        assertEquals(SleepOnsetDecision.METHOD_ACTIGRAPHY, decision!!.method)
        assertEquals(Instant.ofEpochMilli(minuteMs(0, 0)), decision.sleepStart)
        assertEquals(25, decision.stillMinutes)
    }

    @Test
    fun oneBriefPostureShift_isToleratedAndPreservesSleepStart() {
        val detector = SleepOnsetDetector()
        // Initialize gravity before active spike test.
        detector.onAccelerometerSample(minuteMs(0, 0), 0f, 0f, 9.81f)
        for (m in 0..3) {
            assertNull(feedStillMinute(detector, m, bpm = 72f))
        }
        // Minute 4: 4 active seconds (one brief roll in bed, < hardWake 8s).
        assertNull(feedActiveMinute(detector, 4, activeSeconds = 4, bpm = 70f))
        for (m in 5..15) {
            assertNull(feedStillMinute(detector, m, bpm = 62f))
        }
        // Minute 16 finalizes minute 15 -> 15 still minutes counted (minute 4 tolerated).
        val decision = detector.onAccelerometerSample(minuteMs(16, 0), 0f, 0f, 9.81f)

        assertNotNull(decision)
        assertEquals(SleepOnsetDecision.METHOD_HR, decision!!.method)
        assertEquals(Instant.ofEpochMilli(minuteMs(0, 0)), decision.sleepStart)
    }

    @Test
    fun hardWakeMovement_resetsStreak() {
        val detector = SleepOnsetDetector()
        detector.onAccelerometerSample(minuteMs(0, 0), 0f, 0f, 9.81f)
        for (m in 0..9) {
            assertNull(feedStillMinute(detector, m, bpm = 70f))
        }
        // Minute 10: hard wake movement (10 active seconds).
        assertNull(feedActiveMinute(detector, 10, activeSeconds = 10, bpm = 72f))
        for (m in 11..20) {
            assertNull(feedStillMinute(detector, m, bpm = 61f))
        }
        // Only 10 still minutes since minute 11 -> must not confirm yet.
        assertNull(detector.onAccelerometerSample(minuteMs(21, 0), 0f, 0f, 9.81f))
    }

    @Test
    fun offBodyWatch_neverConfirmsSleep() {
        val detector = SleepOnsetDetector()
        detector.onAccelerometerSample(minuteMs(0, 0), 0f, 0f, 9.81f)
        detector.onOffBodyChanged(minuteMs(0, 5), onBody = false)

        var decision: SleepOnsetDecision? = null
        for (m in 0..35) {
            decision = feedStillMinute(detector, m, bpm = null) ?: decision
        }
        assertNull(decision)
    }

    @Test
    fun screenInteractionAfterGracePeriod_resetsStreak() {
        val detector = SleepOnsetDetector()
        for (m in 0..10) {
            assertNull(feedStillMinute(detector, m, bpm = 70f))
        }
        // User wakes up and turns screen on at minute 11 (well after 60s grace period).
        detector.onScreenInteracted(minuteMs(11, 10))
        for (m in 12..20) {
            assertNull(feedStillMinute(detector, m, bpm = 61f))
        }
        // Only 9 still minutes since minute 12 -> must not confirm.
        assertNull(detector.onAccelerometerSample(minuteMs(21, 0), 0f, 0f, 9.81f))
    }

    @Test
    fun napMode_confirmsEarlierWithHeartRateDrop() {
        val detector = SleepOnsetDetector(isNapMode = true)
        for (m in 0..3) {
            assertNull(feedStillMinute(detector, m, bpm = 70f))
        }
        for (m in 4..9) {
            assertNull(feedStillMinute(detector, m, bpm = 62f))
        }
        val decision = detector.onAccelerometerSample(minuteMs(10, 0), 0f, 0f, 9.81f)

        assertNotNull(decision)
        assertEquals(SleepOnsetDecision.METHOD_HR, decision!!.method)
        assertEquals(10, decision.stillMinutes)
        assertEquals(Instant.ofEpochMilli(minuteMs(0, 0)), decision.sleepStart)
    }
}

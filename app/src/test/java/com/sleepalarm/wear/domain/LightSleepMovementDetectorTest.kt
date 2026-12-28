package com.sleepalarm.wear.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LightSleepMovementDetectorTest {

    @Test
    fun constantGravity_neverTriggers() {
        val detector = LightSleepMovementDetector()
        var triggered = false
        for (i in 0..120) {
            if (detector.onSample(timestampMs = i * 500L, x = 0f, y = 0f, z = 9.81f)) {
                triggered = true
            }
        }
        assertFalse(triggered)
    }

    @Test
    fun motionDuringInitialWarmup_isIgnored() {
        val detector = LightSleepMovementDetector(warmupMs = 10_000L)
        detector.onSample(timestampMs = 0L, x = 0f, y = 0f, z = 9.81f)

        var triggered = false
        for (sec in 1..9) {
            val spike = if (sec % 2 == 0) 3.5f else -3.5f
            if (detector.onSample(timestampMs = sec * 1_000L, x = spike, y = spike, z = 9.81f)) {
                triggered = true
            }
        }
        assertFalse(triggered)
    }

    @Test
    fun shortIsolatedTwitchAfterWarmup_isIgnored() {
        val detector = LightSleepMovementDetector(warmupMs = 10_000L, requiredActiveSeconds = 4)
        for (sec in 0..11) {
            detector.onSample(timestampMs = sec * 1_000L, x = 0f, y = 0f, z = 9.81f)
        }

        // Only 2 active seconds
        assertFalse(detector.onSample(timestampMs = 12_000L, x = 2.5f, y = 0f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 13_000L, x = -2.5f, y = 0f, z = 9.81f))
        for (sec in 14..30) {
            assertFalse(detector.onSample(timestampMs = sec * 1_000L, x = 0f, y = 0f, z = 9.81f))
        }
    }

    @Test
    fun sustainedWristMovement_triggersAfterRequiredActiveSeconds() {
        val detector = LightSleepMovementDetector(
            warmupMs = 10_000L,
            evaluationWindowMs = 20_000L,
            requiredActiveSeconds = 4
        )
        for (sec in 0..10) {
            detector.onSample(timestampMs = sec * 1_000L, x = 0f, y = 0f, z = 9.81f)
        }

        assertFalse(detector.onSample(timestampMs = 12_000L, x = 2.2f, y = 0.5f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 13_000L, x = -2.0f, y = 1.0f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 14_000L, x = 2.4f, y = -1.2f, z = 9.81f))
        assertTrue(detector.onSample(timestampMs = 15_000L, x = -2.1f, y = 1.5f, z = 9.81f))
    }

    @Test
    fun isolatedTwitchesSpacedFarApart_expireAndNeverTrigger() {
        val detector = LightSleepMovementDetector(
            warmupMs = 10_000L,
            evaluationWindowMs = 20_000L,
            requiredActiveSeconds = 4
        )
        for (sec in 0..10) {
            detector.onSample(timestampMs = sec * 1_000L, x = 0f, y = 0f, z = 9.81f)
        }

        // Single-second spikes separated by 12 seconds -> at most 2 inside any 20s window
        assertFalse(detector.onSample(timestampMs = 12_000L, x = 3.0f, y = 0f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 24_000L, x = 3.0f, y = 0f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 36_000L, x = 3.0f, y = 0f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 48_000L, x = 3.0f, y = 0f, z = 9.81f))
        assertFalse(detector.onSample(timestampMs = 60_000L, x = 3.0f, y = 0f, z = 9.81f))
    }
}

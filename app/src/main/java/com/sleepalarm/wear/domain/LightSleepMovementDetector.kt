package com.sleepalarm.wear.domain

import kotlin.math.sqrt

/**
 * Pure-Kotlin actigraphy detector that filters out gravity, startup spikes, and isolated
 * single-second twitches to detect sustained wrist movement indicative of light sleep.
 */
class LightSleepMovementDetector(
    private val gravityAlpha: Float = 0.85f,
    private val motionThresholdMs2: Float = 0.75f,
    private val warmupMs: Long = 10_000L,
    private val evaluationWindowMs: Long = 20_000L,
    private val requiredActiveSeconds: Int = 4
) {
    private var firstSampleMs: Long? = null
    private var gravityX: Float = 0f
    private var gravityY: Float = 0f
    private var gravityZ: Float = 0f
    private val activeSeconds = ArrayDeque<Long>()

    fun onSample(timestampMs: Long, x: Float, y: Float, z: Float): Boolean {
        val start = firstSampleMs
        if (start == null) {
            firstSampleMs = timestampMs
            gravityX = x
            gravityY = y
            gravityZ = z
            return false
        }

        val oneMinusAlpha = 1f - gravityAlpha
        gravityX = gravityAlpha * gravityX + oneMinusAlpha * x
        gravityY = gravityAlpha * gravityY + oneMinusAlpha * y
        gravityZ = gravityAlpha * gravityZ + oneMinusAlpha * z

        val dx = x - gravityX
        val dy = y - gravityY
        val dz = z - gravityZ
        val linearMagnitude = sqrt(dx * dx + dy * dy + dz * dz)

        if (timestampMs - start < warmupMs) {
            return false
        }

        val currentSecond = timestampMs / 1_000L
        val cutoffSecond = (timestampMs - evaluationWindowMs) / 1_000L
        while (activeSeconds.isNotEmpty() && activeSeconds.first() < cutoffSecond) {
            activeSeconds.removeFirst()
        }

        if (linearMagnitude >= motionThresholdMs2 && activeSeconds.lastOrNull() != currentSecond) {
            activeSeconds.addLast(currentSecond)
        }

        return activeSeconds.size >= requiredActiveSeconds
    }

    fun reset() {
        firstSampleMs = null
        gravityX = 0f
        gravityY = 0f
        gravityZ = 0f
        activeSeconds.clear()
    }
}

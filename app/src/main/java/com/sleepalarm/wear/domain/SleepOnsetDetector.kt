package com.sleepalarm.wear.domain

import java.time.Instant
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SleepOnsetDecision(
    val sleepStart: Instant,
    val method: String,
    val stillMinutes: Int,
    val baselineHrBpm: Int?,
    val confirmedHrBpm: Int?
) {
    companion object {
        const val METHOD_HR = "ONSET_HR"
        const val METHOD_ACTIGRAPHY = "ONSET_ACT"
    }
}

/**
 * Pure-Kotlin multimodal sleep-onset detector combining:
 * - 1-minute wrist actigraphy epochs from accelerometer (gravity-filtered EMA)
 * - Heart rate drop relative to awake bedtime baseline
 * - Off-body sensor guard (prevents false positives on nightstand)
 * - Screen-on interaction guard (resets streak if user wakes to check watch)
 */
class SleepOnsetDetector(
    private val isNapMode: Boolean = false,
    private val gravityAlpha: Float = 0.85f,
    private val motionThresholdMs2: Float = 0.65f,
    private val activeSecondsPerMinute: Int = 3,
    private val hardWakeSecondsPerMinute: Int = 8,
    private val calibrationMinutes: Int = 4,
    private val hrConfirmedStillMinutes: Int = if (isNapMode) 10 else 15,
    private val actigraphyOnlyStillMinutes: Int = if (isNapMode) 15 else 25,
    private val minHrDropBpm: Float = 4.0f,
    private val minHrDropFraction: Float = 0.06f,
    private val maxBriefDisturbances: Int = 1,
    private val screenGracePeriodMs: Long = 60_000L
) {
    private var firstSampleMs: Long? = null
    private var hasGravity = false
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 0f

    private var currentEpochIndex: Long? = null
    private var elapsedEpochs = 0
    private var isOnBody = true
    private var epochHadOffBody = false
    private var epochHadScreenInteraction = false
    private val epochActiveSeconds = mutableSetOf<Long>()
    private val epochHrSamples = mutableListOf<Float>()

    private var baselineHrSum = 0.0
    private var baselineHrCount = 0

    private var streakStartEpochIndex: Long? = null
    private var stillMinutes = 0
    private var briefDisturbances = 0
    private val recentStillHrMeans = ArrayDeque<Float>()

    fun onAccelerometerSample(epochMillis: Long, x: Float, y: Float, z: Float): SleepOnsetDecision? {
        if (firstSampleMs == null) {
            firstSampleMs = epochMillis
        }
        val decision = advanceToEpochIfNeeded(epochMillis)

        if (!hasGravity) {
            gravityX = x
            gravityY = y
            gravityZ = z
            hasGravity = true
            return decision
        }

        val oneMinusAlpha = 1f - gravityAlpha
        gravityX = gravityAlpha * gravityX + oneMinusAlpha * x
        gravityY = gravityAlpha * gravityY + oneMinusAlpha * y
        gravityZ = gravityAlpha * gravityZ + oneMinusAlpha * z

        val dx = x - gravityX
        val dy = y - gravityY
        val dz = z - gravityZ
        val linearMagnitude = sqrt(dx * dx + dy * dy + dz * dz)

        if (linearMagnitude >= motionThresholdMs2) {
            epochActiveSeconds.add(epochMillis / 1_000L)
        }
        return decision
    }

    fun onHeartRateSample(epochMillis: Long, bpm: Float): SleepOnsetDecision? {
        if (firstSampleMs == null) {
            firstSampleMs = epochMillis
        }
        val decision = advanceToEpochIfNeeded(epochMillis)
        if (bpm in MIN_VALID_HR_BPM..MAX_VALID_HR_BPM) {
            epochHrSamples.add(bpm)
        }
        return decision
    }

    fun onOffBodyChanged(epochMillis: Long, onBody: Boolean) {
        if (firstSampleMs == null) {
            firstSampleMs = epochMillis
        }
        isOnBody = onBody
        if (!onBody) {
            epochHadOffBody = true
            resetStreak()
        }
    }

    fun onScreenInteracted(epochMillis: Long) {
        val start = firstSampleMs ?: return
        if (epochMillis - start < screenGracePeriodMs) {
            return
        }
        epochHadScreenInteraction = true
        resetStreak()
    }

    fun reset() {
        firstSampleMs = null
        hasGravity = false
        gravityX = 0f
        gravityY = 0f
        gravityZ = 0f
        currentEpochIndex = null
        elapsedEpochs = 0
        isOnBody = true
        epochHadOffBody = false
        epochHadScreenInteraction = false
        epochActiveSeconds.clear()
        epochHrSamples.clear()
        baselineHrSum = 0.0
        baselineHrCount = 0
        resetStreak()
    }

    private fun advanceToEpochIfNeeded(epochMillis: Long): SleepOnsetDecision? {
        val nextEpoch = epochMillis / EPOCH_MS
        val activeEpoch = currentEpochIndex
        if (activeEpoch == null) {
            currentEpochIndex = nextEpoch
            return null
        }
        if (nextEpoch <= activeEpoch) {
            return null
        }

        val decision = finalizeEpoch(activeEpoch)
        currentEpochIndex = nextEpoch
        return decision
    }

    private fun finalizeEpoch(epochIndex: Long): SleepOnsetDecision? {
        val activeSecs = epochActiveSeconds.size
        val offBodyInEpoch = !isOnBody || epochHadOffBody
        val screenInEpoch = epochHadScreenInteraction
        val epochHrMean = if (epochHrSamples.isNotEmpty()) {
            epochHrSamples.average().toFloat()
        } else {
            null
        }

        val isStill = !offBodyInEpoch && !screenInEpoch && activeSecs < activeSecondsPerMinute
        val isHardWake = offBodyInEpoch || screenInEpoch || activeSecs >= hardWakeSecondsPerMinute

        // Update awake baseline HR during calibration or active awake minutes.
        if (epochHrMean != null && (elapsedEpochs < calibrationMinutes || (!isStill && !offBodyInEpoch))) {
            baselineHrSum += epochHrMean.toDouble()
            baselineHrCount++
        }

        elapsedEpochs++
        epochActiveSeconds.clear()
        epochHrSamples.clear()
        epochHadOffBody = false
        epochHadScreenInteraction = false

        if (isStill) {
            if (streakStartEpochIndex == null) {
                streakStartEpochIndex = epochIndex
                stillMinutes = 1
                briefDisturbances = 0
                recentStillHrMeans.clear()
            } else {
                stillMinutes++
            }
            if (epochHrMean != null) {
                if (recentStillHrMeans.size >= RECENT_HR_WINDOW_EPOCHS) {
                    recentStillHrMeans.removeFirst()
                }
                recentStillHrMeans.addLast(epochHrMean)
            }
        } else if (isHardWake) {
            resetStreak()
        } else if (stillMinutes >= MIN_STILL_BEFORE_DISTURBANCE && briefDisturbances < maxBriefDisturbances) {
            // Allow one isolated brief posture shift without losing the real sleep-onset timestamp.
            briefDisturbances++
        } else {
            resetStreak()
        }

        val startEpoch = streakStartEpochIndex ?: return null
        val baselineMean = if (baselineHrCount > 0) (baselineHrSum / baselineHrCount).toFloat() else null
        val recentHrMean = if (recentStillHrMeans.size >= MIN_RECENT_HR_EPOCHS) {
            recentStillHrMeans.average().toFloat()
        } else {
            null
        }

        val hrDropped = baselineMean != null &&
            recentHrMean != null &&
            (baselineMean - recentHrMean) >= max(minHrDropBpm, baselineMean * minHrDropFraction)

        return when {
            stillMinutes >= hrConfirmedStillMinutes &&
                baselineMean != null &&
                recentHrMean != null &&
                hrDropped -> SleepOnsetDecision(
                sleepStart = Instant.ofEpochMilli(startEpoch * EPOCH_MS),
                method = SleepOnsetDecision.METHOD_HR,
                stillMinutes = stillMinutes,
                baselineHrBpm = baselineMean.roundToInt(),
                confirmedHrBpm = recentHrMean.roundToInt()
            )

            stillMinutes >= actigraphyOnlyStillMinutes -> SleepOnsetDecision(
                sleepStart = Instant.ofEpochMilli(startEpoch * EPOCH_MS),
                method = SleepOnsetDecision.METHOD_ACTIGRAPHY,
                stillMinutes = stillMinutes,
                baselineHrBpm = baselineMean?.roundToInt(),
                confirmedHrBpm = recentHrMean?.roundToInt()
            )

            else -> null
        }
    }

    private fun resetStreak() {
        streakStartEpochIndex = null
        stillMinutes = 0
        briefDisturbances = 0
        recentStillHrMeans.clear()
    }

    private companion object {
        const val EPOCH_MS = 60_000L
        const val MIN_VALID_HR_BPM = 35f
        const val MAX_VALID_HR_BPM = 180f
        const val RECENT_HR_WINDOW_EPOCHS = 5
        const val MIN_RECENT_HR_EPOCHS = 2
        const val MIN_STILL_BEFORE_DISTURBANCE = 3
    }
}

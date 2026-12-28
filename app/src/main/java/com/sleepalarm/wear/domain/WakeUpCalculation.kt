package com.sleepalarm.wear.domain

import java.time.Instant

data class WakeUpCalculation(
    val sleepStart: Instant,
    val targetWakeUp: Instant,
    val finalWakeUp: Instant,
    val isCappedByFallback: Boolean,
    val shouldTriggerImmediately: Boolean
)

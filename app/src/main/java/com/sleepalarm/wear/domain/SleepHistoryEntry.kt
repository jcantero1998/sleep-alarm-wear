package com.sleepalarm.wear.domain

data class SleepHistoryEntry(
    val sleepStartEpochMillis: Long?,
    val wakeUpEpochMillis: Long,
    val sleptMinutes: Int?,
    val wasFallback: Boolean,
    val detectionDelayMinutes: Int? = null
)

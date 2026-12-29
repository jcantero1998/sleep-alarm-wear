package com.sleepalarm.wear.domain

data class SensorDiagnosticEvent(
    val receivedAtEpochMillis: Long,
    val eventType: String,
    val stateChangeEpochMillis: Long? = null,
    val detail: String? = null
)

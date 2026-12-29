package com.sleepalarm.wear.data

import com.sleepalarm.wear.domain.SensorDiagnosticEvent

object SensorDiagnosticCodec {
    const val MAX_EVENTS = 12
    private const val MAX_DETAIL_LENGTH = 80

    fun decode(raw: String?): List<SensorDiagnosticEvent> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.split('|', limit = 4)
                if (parts.size < 2) return@mapNotNull null
                val receivedAt = parts[0].toLongOrNull() ?: return@mapNotNull null
                val eventType = parts[1].trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val stateChange = parts.getOrNull(2)?.takeIf { it.isNotBlank() }?.toLongOrNull()
                val detail = parts.getOrNull(3)?.takeIf { it.isNotBlank() }
                SensorDiagnosticEvent(
                    receivedAtEpochMillis = receivedAt,
                    eventType = eventType,
                    stateChangeEpochMillis = stateChange,
                    detail = detail
                )
            }
            .toList()
    }

    fun encode(events: List<SensorDiagnosticEvent>): String =
        events.take(MAX_EVENTS).joinToString(separator = "\n") { event ->
            val safeType = sanitize(event.eventType, maxLength = 32)
            val safeDetail = event.detail?.let { sanitize(it, maxLength = MAX_DETAIL_LENGTH) }.orEmpty()
            listOf(
                event.receivedAtEpochMillis.toString(),
                safeType,
                event.stateChangeEpochMillis?.toString().orEmpty(),
                safeDetail
            ).joinToString(separator = "|")
        }

    fun append(
        existing: List<SensorDiagnosticEvent>,
        event: SensorDiagnosticEvent
    ): List<SensorDiagnosticEvent> = (listOf(event) + existing).take(MAX_EVENTS)

    private fun sanitize(value: String, maxLength: Int): String =
        value
            .replace('|', '/')
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(maxLength)
}

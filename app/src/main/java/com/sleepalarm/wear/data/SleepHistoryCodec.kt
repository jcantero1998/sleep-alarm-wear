package com.sleepalarm.wear.data

import com.sleepalarm.wear.domain.SleepHistoryEntry

object SleepHistoryCodec {
    const val MAX_HISTORY_ENTRIES = 7

    fun append(
        existing: List<SleepHistoryEntry>,
        newEntry: SleepHistoryEntry
    ): List<SleepHistoryEntry> = (listOf(newEntry) + existing).take(MAX_HISTORY_ENTRIES)

    fun encode(entries: List<SleepHistoryEntry>): String =
        entries.take(MAX_HISTORY_ENTRIES).joinToString(separator = "\n") { entry ->
            listOf(
                entry.sleepStartEpochMillis?.toString().orEmpty(),
                entry.wakeUpEpochMillis.toString(),
                entry.sleptMinutes?.toString().orEmpty(),
                entry.wasFallback.toString(),
                entry.detectionDelayMinutes?.toString().orEmpty()
            ).joinToString(separator = "|")
        }

    fun decode(raw: String?): List<SleepHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size < 4) return@mapNotNull null
                val wakeUp = parts[1].toLongOrNull() ?: return@mapNotNull null
                val detectionDelay = if (parts.size >= 5) parts[4].toIntOrNull() else null
                SleepHistoryEntry(
                    sleepStartEpochMillis = parts[0].toLongOrNull(),
                    wakeUpEpochMillis = wakeUp,
                    sleptMinutes = parts[2].toIntOrNull(),
                    wasFallback = parts[3].toBooleanStrictOrNull() ?: false,
                    detectionDelayMinutes = detectionDelay
                )
            }
            .take(MAX_HISTORY_ENTRIES)
            .toList()
    }
}

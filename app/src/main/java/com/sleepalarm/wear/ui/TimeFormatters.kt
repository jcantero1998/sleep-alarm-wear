package com.sleepalarm.wear.ui

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeFormatters {
    private val clockFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun formatDurationMinutes(totalMinutes: Int): String {
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return String.format(Locale.getDefault(), "%02d:%02d", hours, minutes)
    }

    fun formatDurationReadable(duration: Duration): String {
        val totalMinutes = duration.toMinutes().coerceAtLeast(0)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return String.format(Locale.getDefault(), "%dh %02dm", hours, minutes)
    }

    fun formatLocalTime(time: LocalTime): String = time.format(clockFormatter)

    fun formatInstant(instant: Instant, zoneId: ZoneId = ZoneId.systemDefault()): String =
        instant.atZone(zoneId).toLocalTime().format(clockFormatter)
}

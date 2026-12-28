package com.sleepalarm.wear.data

import com.sleepalarm.wear.domain.SleepHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepHistoryCodecTest {

    @Test
    fun encodeAndDecodeRoundTripPreservesFields() {
        val entries = listOf(
            SleepHistoryEntry(
                sleepStartEpochMillis = 1_700_000_000_000L,
                wakeUpEpochMillis = 1_700_028_800_000L,
                sleptMinutes = 480,
                wasFallback = false,
                detectionDelayMinutes = 22
            ),
            SleepHistoryEntry(
                sleepStartEpochMillis = null,
                wakeUpEpochMillis = 1_700_115_200_000L,
                sleptMinutes = null,
                wasFallback = true,
                detectionDelayMinutes = null
            )
        )

        val encoded = SleepHistoryCodec.encode(entries)
        val decoded = SleepHistoryCodec.decode(encoded)

        assertEquals(entries, decoded)
    }

    @Test
    fun decodeSupportsLegacyFourFieldEntriesAndIgnoresMalformedLines() {
        assertTrue(SleepHistoryCodec.decode(null).isEmpty())
        assertTrue(SleepHistoryCodec.decode("   \n  ").isEmpty())

        val raw = """
            corrupt-line
            a|not-a-number|300|false
            1000|2000|16|false
            1000|3000|33|false|18
            only|three
        """.trimIndent()

        val decoded = SleepHistoryCodec.decode(raw)
        assertEquals(2, decoded.size)
        assertEquals(SleepHistoryEntry(1000L, 2000L, 16, false, null), decoded[0])
        assertEquals(SleepHistoryEntry(1000L, 3000L, 33, false, 18), decoded[1])
    }

    @Test
    fun appendKeepsNewestFirstAndCapsAt7Entries() {
        var list = emptyList<SleepHistoryEntry>()
        for (i in 1..10) {
            list = SleepHistoryCodec.append(
                list,
                SleepHistoryEntry(
                    sleepStartEpochMillis = i * 1000L,
                    wakeUpEpochMillis = i * 2000L,
                    sleptMinutes = i * 10,
                    wasFallback = false,
                    detectionDelayMinutes = i
                )
            )
        }

        assertEquals(SleepHistoryCodec.MAX_HISTORY_ENTRIES, list.size)
        assertEquals(20_000L, list.first().wakeUpEpochMillis)
        assertEquals(8_000L, list.last().wakeUpEpochMillis)
    }
}

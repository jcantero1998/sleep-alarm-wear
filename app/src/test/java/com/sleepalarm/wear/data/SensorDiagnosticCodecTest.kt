package com.sleepalarm.wear.data

import com.sleepalarm.wear.domain.SensorDiagnosticEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorDiagnosticCodecTest {

    @Test
    fun encodeAndDecode_roundTripsAllFields() {
        val events = listOf(
            SensorDiagnosticEvent(
                receivedAtEpochMillis = 2_000L,
                eventType = "ASLEEP",
                stateChangeEpochMillis = 1_500L,
                detail = null
            ),
            SensorDiagnosticEvent(
                receivedAtEpochMillis = 1_000L,
                eventType = "FLUSH_ERR",
                stateChangeEpochMillis = null,
                detail = "rate limited"
            )
        )

        val decoded = SensorDiagnosticCodec.decode(SensorDiagnosticCodec.encode(events))

        assertEquals(events, decoded)
    }

    @Test
    fun encode_sanitizesDelimitersAndNewlines() {
        val event = SensorDiagnosticEvent(
            receivedAtEpochMillis = 5_000L,
            eventType = "REGISTER_ERR",
            detail = "fail|line1\nline2\rline3"
        )

        val decoded = SensorDiagnosticCodec.decode(SensorDiagnosticCodec.encode(listOf(event)))

        assertEquals(1, decoded.size)
        assertEquals("fail/line1 line2 line3", decoded.first().detail)
    }

    @Test
    fun append_capsListAtMaxEventsKeepingNewestFirst() {
        var list = emptyList<SensorDiagnosticEvent>()
        for (i in 1..15) {
            list = SensorDiagnosticCodec.append(
                list,
                SensorDiagnosticEvent(receivedAtEpochMillis = i.toLong(), eventType = "EV_$i")
            )
        }

        assertEquals(SensorDiagnosticCodec.MAX_EVENTS, list.size)
        assertEquals("EV_15", list.first().eventType)
        assertEquals("EV_4", list.last().eventType)
        assertTrue(SensorDiagnosticCodec.decode("corrupt_line").isEmpty())
    }
}

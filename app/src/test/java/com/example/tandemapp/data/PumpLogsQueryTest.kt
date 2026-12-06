package com.example.tandemapp.data

import java.net.URLDecoder
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PumpLogsQueryTest {
    @Test fun usesFunctionalEventSelectionAndPreservesDates() {
        val query = PumpLogsQuery.encode("synthetic+owner", LocalDate.of(2026, 11, 25), LocalDate.of(2026, 12, 1))
        val fields = query.split("&").associate { pair ->
            val (key, value) = pair.split("=", limit = 2)
            URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
        }
        assertEquals(setOf("pumperId", "startDate", "endDate", "eventCodes"), fields.keys)
        assertFalse(fields.containsKey("eventIds"))
        assertEquals("synthetic+owner", fields["pumperId"])
        assertEquals("2026-11-25T00:00:00Z", fields["startDate"])
        assertEquals("2026-12-01T23:59:59Z", fields["endDate"])
        assertEquals("229,5,28,4,26,99,279,3,9,16,59,21,55,20,280,64,65,66,61,33,371,171,369,460,172,370,461,372,480,399,256,213,406,477,394,212,404,214,405,486,447,313,60,14,6,90,230,140,12,11,53,13,63,203,191,81,69", fields["eventCodes"])
        assertEquals(PumpRejectionReason.EVENT_IDS, PumpRejectionReason.classify("Invalid eventCodes".byteInputStream()))
    }
}

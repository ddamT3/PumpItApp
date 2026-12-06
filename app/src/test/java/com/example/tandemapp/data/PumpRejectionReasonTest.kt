package com.example.tandemapp.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PumpRejectionReasonTest {
    @Test fun boundedClosedVocabulary() {
        fun classify(s: String) = PumpRejectionReason.classify(s.byteInputStream())
        assertEquals(PumpRejectionReason.DATE_RANGE, classify("Invalid startDate"))
        assertEquals(PumpRejectionReason.ASSIGNMENT, classify("Invalid assignmentId"))
        assertEquals(PumpRejectionReason.EVENT_IDS, classify("Invalid eventIds"))
        assertEquals(PumpRejectionReason.AUTHORIZATION, classify("Forbidden"))
        assertEquals(PumpRejectionReason.AMBIGUOUS, classify("startDate assignmentId"))
        assertEquals(PumpRejectionReason.UNKNOWN, classify("synthetic-secret"))
        assertEquals(PumpRejectionReason.UNKNOWN, classify("startDate" + "x".repeat(4096)))
        assertEquals(ApplicationTracking.Event.FAILURE_HTTP,
            ApplicationTracking.failureCategory(PumpHttpException(400)))
    }
}

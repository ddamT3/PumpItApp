package com.example.tandemapp.data

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class PumpAssignmentBatchTest {
    @Test fun preservesOrderAndRequestsExactDuplicateOnlyOnce() {
        assertEquals(listOf("a", "b"), PumpAssignmentBatch.parse(
            """{"devices":[{"assignmentId":"a"},{"assignmentId":"b"},{"assignmentId":"a"}]}""", 2))
    }

    @Test fun rejectsIncompleteOrMalformedLists() {
        for (body in listOf(
            """{}""", """{"devices":null}""", """{"devices":[]}""",
            """{"devices":[{"assignmentId":"a"},{}]}""",
            """{"devices":[{"assignmentId":"a"},{"assignmentId":null}]}""",
            """{"devices":[{"assignmentId":123}]}""",
            """{"devices":[{"assignmentId":""}]}""",
            """{"devices":[{"assignmentId":" a"}]}""",
            """{"devices":[{"assignmentId":"a/b"}]}""",
            """{"devices":[null]}"""
        )) {
            try {
                PumpAssignmentBatch.parse(body, 128)
                fail("Expected malformed assignment rejection")
            } catch (_: IOException) {}
        }
    }

    @Test fun rejectsTooManyUniqueAssignments() {
        try {
            PumpAssignmentBatch.parse(
                """{"devices":[{"assignmentId":"a"},{"assignmentId":"b"}]}""", 1)
            fail("Expected assignment limit rejection")
        } catch (_: IOException) {}
    }
}

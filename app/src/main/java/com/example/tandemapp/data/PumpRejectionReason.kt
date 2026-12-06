package com.example.tandemapp.data

import java.io.InputStream
import java.util.Locale

/** Heuristic classification only. No raw body, identifiers or exception text escape. */
internal enum class PumpRejectionReason(val code: Long) {
    UNKNOWN(0), DATE_RANGE(1), ASSIGNMENT(2), EVENT_IDS(3), AUTHORIZATION(4), AMBIGUOUS(5);

    companion object {
        fun classify(stream: InputStream): PumpRejectionReason {
            val bytes = ByteArray(4096)
            var size = 0
            while (size < bytes.size) {
                val n = stream.read(bytes, size, bytes.size - size)
                if (n <= 0) break
                size += n
            }
            if (size == bytes.size) return UNKNOWN
            val body = String(bytes, 0, size, Charsets.UTF_8).lowercase(Locale.ROOT)
            val matches = listOf(
                DATE_RANGE to listOf("startdate", "enddate", "date range", "date interval"),
                ASSIGNMENT to listOf("assignmentid", "assignment id", "device assignment"),
                EVENT_IDS to listOf("eventids", "event ids", "eventcodes", "event codes"),
                AUTHORIZATION to listOf("unauthorized", "forbidden", "not authorized")
            ).filter { (_, words) -> words.any { body.contains(it) } }
            return when (matches.size) {
                0 -> UNKNOWN
                1 -> matches.single().first
                else -> AMBIGUOUS
            }
        }
    }
}

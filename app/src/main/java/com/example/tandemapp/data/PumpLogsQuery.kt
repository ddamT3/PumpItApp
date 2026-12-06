package com.example.tandemapp.data

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate

/** Tandem pump-logs query contract. Request the event codes needed by supported app functions. */
internal object PumpLogsQuery {
    private const val EVENT_CODES = "229,5,28,4,26,99,279,3,9,16,59,21,55,20,280,64,65,66,61,33,371,171,369,460,172,370,461,372,480,399,256,213,406,477,394,212,404,214,405,486,447,313,60,14,6,90,230,140,12,11,53,13,63,203,191,81,69"
    fun encode(pumperId: String, start: LocalDate, end: LocalDate): String =
        linkedMapOf(
            "pumperId" to pumperId,
            "startDate" to "${start}T00:00:00Z",
            "endDate" to "${end}T23:59:59Z",
            "eventCodes" to EVENT_CODES
        ).entries.joinToString("&") { (key, value) ->
            "${URLEncoder.encode(key, StandardCharsets.UTF_8.name())}=${URLEncoder.encode(value, StandardCharsets.UTF_8.name())}"
        }
}

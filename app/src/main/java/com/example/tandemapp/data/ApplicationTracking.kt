package com.example.tandemapp.data

import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicLong

/** Fixed vocabulary only: never accept credentials, payloads, exception messages or URLs. */
internal object ApplicationTracking {
    enum class Event {
        APP_START, STARTUP_AUTH_START, STARTUP_AUTH_SUCCESS, STARTUP_AUTH_FAILURE,
        STARTUP_CACHED_READY, STARTUP_CACHE_UNAVAILABLE, STARTUP_UPDATED_READY, EXIT_REQUEST, EXIT_WAIT, EXIT_COMPLETE, SCREEN_LOGIN, SCREEN_HOME, SCREEN_OTHER,
        LOGIN_CLICK, LOGIN_COROUTINE_START, LOGIN_SUCCESS, LOGIN_AUTH_FAILURE,
        LOGIN_DATA_FAILURE, LOGIN_CANCELLED, LOGIN_EXCEPTION,
        HISTORY_REQUEST_READY, AUTH_START, AUTH_SUCCESS, AUTH_FAILURE,
        ARCHIVE_START, ARCHIVE_SUCCESS, ARCHIVE_FAILURE, ARCHIVE_CANCELLED,
        CACHE_OPEN_START, CACHE_OPEN_END, CACHE_RECOVERY_REQUIRED, CACHE_BUDGET_START,
        DOWNLOAD_START, DOWNLOAD_END, PUBLISH_START, PUBLISH_END, CONSUME_START, CONSUME_END,
        HISTORICAL_DECODE_START, HISTORICAL_DECODE_END, PRUNE_START, PRUNE_END, PRUNE_DEFERRED,
        CACHE_BUDGET_READY, CACHE_SPACE_AVAILABLE, DOWNLOAD_BYTES, ASSIGNMENTS_COUNT,
        HTTP_ASSIGNMENTS_START, HTTP_ASSIGNMENTS_STATUS, HTTP_ASSIGNMENTS_END,
        HTTP_PUMP_START, HTTP_PUMP_STATUS, HTTP_PUMP_END, HTTP_PUMP_ASSIGNMENT_ORDINAL, HTTP_PUMP_REJECTION_REASON,
        FAILURE_HTTP, FAILURE_TIMEOUT, FAILURE_NETWORK, FAILURE_IO, FAILURE_INVALID_DATA, FAILURE_SECURITY, FAILURE_OTHER,
        STAGING_CLEANUP_START, STAGING_CLEANUP_END, STAGING_CLEANUP_FAILURE
    }
    data class Entry(val elapsedMs: Long, val operation: Long?, val event: Event, val metric: Long? = null)
    private val sequence = AtomicLong()
    private val recent = ArrayDeque<Entry>()
    fun nextOperation(): Long = sequence.incrementAndGet()
    fun snapshot(): List<Entry> = synchronized(recent) { recent.toList() }
    fun failureCategory(error: Exception): Event = when (error) {
        is PumpHttpException -> Event.FAILURE_HTTP
        is java.net.SocketTimeoutException -> Event.FAILURE_TIMEOUT
        is java.net.UnknownHostException, is java.net.ConnectException -> Event.FAILURE_NETWORK
        is SecurityException -> Event.FAILURE_SECURITY
        is IllegalArgumentException, is IllegalStateException -> Event.FAILURE_INVALID_DATA
        is java.io.IOException -> Event.FAILURE_IO
        else -> Event.FAILURE_OTHER
    }
    fun record(event: Event, operation: Long? = null, metric: Long? = null, durationMs: Long? = null) {
        StartupMemoryProfiler.diagnosticOr(Unit) {
            val now = SystemClock.elapsedRealtime()
            synchronized(recent) {
                if (recent.size >= 64) recent.removeFirst()
                recent.addLast(Entry(now, operation, event, metric))
            }
            val runtime = Runtime.getRuntime()
            val committed = runtime.totalMemory()
            StartupMemoryProfiler.diagnosticsStore()?.append(
                MemoryDiagnosticsStore.Kind.EVENT, now,
                (committed - runtime.freeMemory()).coerceAtLeast(0L),
                committed, runtime.maxMemory(), 0L, null,
                phaseId = operation, phaseName = event.name,
                durationMs = durationMs, startBytes = metric
            )
            Log.i("TandemTracking", "event=${event.name} operation=${operation ?: 0} elapsedMs=$now metric=${metric ?: 0} durationMs=${durationMs ?: 0}")
            Unit
        }
    }
}

package com.example.tandemapp.data

import com.example.tandemapp.config.AppConfig
import java.time.LocalDate

/** Inclusive calendar-day window; even lengths favor the future by one day. */
internal data class HistoryWindow(val start: LocalDate, val end: LocalDate) {
	companion object {
		fun forDate(selectedDate: LocalDate?, today: LocalDate = LocalDate.now(),
			days: Long = AppConfig.HISTORY_DAYS): HistoryWindow {
			require(days > 0) { "History length must be positive" }
			val center = selectedDate ?: today
			require(!center.isAfter(today)) { "Future history date" }
			val end = minOf(center.plusDays(days / 2), today)
			return HistoryWindow(end.minusDays(days - 1), end)
		}

		fun isCurrent(selectedDate: LocalDate, today: LocalDate = LocalDate.now(),
			days: Long = AppConfig.HISTORY_DAYS): Boolean =
			forDate(selectedDate, today, days) == forDate(today, today, days)
	}
}

/** One request's calendar context, independent of subsequent clock changes.
 * Auxiliary requests never publish, even when their window matches current.
 */
internal data class HistoryRequest private constructor(
    val selectedDate: LocalDate, val today: LocalDate,
    val window: HistoryWindow, val current: Boolean
) {
    companion object {
        fun create(selectedDate: LocalDate, auxiliary: Boolean = false,
            today: LocalDate = LocalDate.now()): HistoryRequest {
            val window = HistoryWindow.forDate(selectedDate, today)
            return HistoryRequest(selectedDate, today, window,
                !auxiliary && window == HistoryWindow.forDate(today, today))
        }
    }
}

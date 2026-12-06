package com.example.tandemapp.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.*
import org.junit.Test

class HistoryWindowTest {
	private val today = LocalDate.of(2026, 11, 30)
	private fun day(n: Int) = today.withDayOfMonth(n)

	@Test fun includesSelectedDayAndExactLength() {
		for (length in listOf(1L, 2L, 7L, 14L, 30L, 60L)) {
			for (offset in 0L..90L) {
				val selected = today.minusDays(offset)
				val window = HistoryWindow.forDate(selected, today, length)
				assertEquals(length, ChronoUnit.DAYS.between(window.start, window.end) + 1)
				assertFalse(selected.isBefore(window.start))
				assertFalse(selected.isAfter(window.end))
				assertFalse(window.end.isAfter(today))
			}
		}
	}

	@Test fun centeredAndClippedWindows() {
		assertEquals(HistoryWindow(day(9), day(15)), HistoryWindow.forDate(day(12), today, 7))
		assertEquals(HistoryWindow(day(23), day(29)), HistoryWindow.forDate(day(26), today, 7))
		assertEquals(HistoryWindow(day(24), day(30)), HistoryWindow.forDate(day(28), today, 7))
		assertEquals(HistoryWindow(day(6), day(19)), HistoryWindow.forDate(day(12), today, 14))
		assertEquals(HistoryWindow(day(24), day(30)), HistoryWindow.forDate(null, today, 7))
	}

	@Test fun currentClassificationUsesSameWindow() {
		for (length in listOf(1L, 7L, 14L, 30L)) {
			assertTrue(HistoryWindow.isCurrent(today.minusDays(length / 2), today, length))
			assertFalse(HistoryWindow.isCurrent(today.minusDays(length / 2 + 1), today, length))
		}
	}

	@Test fun crossesYearBoundary() {
		val january = LocalDate.of(2027, 1, 10)
		assertEquals(HistoryWindow(LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 5)),
			HistoryWindow.forDate(LocalDate.of(2027, 1, 2), january, 7))
	}

	@Test(expected = IllegalArgumentException::class)
	fun rejectsFutureDate() {
		HistoryWindow.forDate(today.plusDays(1), today, 7)
	}

	@Test(expected = IllegalArgumentException::class)
	fun rejectsInvalidLength() {
		HistoryWindow.forDate(today, today, 0)
	}

	@Test fun requestKeepsWindowAndClassificationAcrossMidnight() {
		val selected = day(27)
		val before = HistoryRequest.create(selected, today = today)
		val after = HistoryRequest.create(selected, today = today.plusDays(1))
		assertTrue(before.current)
		assertFalse(after.current)
		assertEquals(today, before.today)
		assertEquals(HistoryWindow(day(24), day(30)), before.window)
		assertEquals(before.window, after.window)
		assertEquals(today.plusDays(1), after.today)
	}

	@Test fun currentRequestDoesNotAdvanceWindowAfterCreation() {
		val before = HistoryRequest.create(today, today = today)
		val tomorrow = today.plusDays(1)
		val after = HistoryRequest.create(tomorrow, today = tomorrow)
		assertTrue(before.current)
		assertTrue(after.current)
		assertEquals(before.window.end.plusDays(1), after.window.end)
		assertEquals(before.window.start.plusDays(1), after.window.start)
		assertEquals(today, before.window.end)
	}

	@Test fun auxiliaryRequestNeverPublishesEvenForCurrentWindow() {
		val dashboard = HistoryRequest.create(today, today = today)
		val auxiliary = HistoryRequest.create(today, auxiliary = true, today = today)
		assertTrue(dashboard.current)
		assertFalse(auxiliary.current)
		assertEquals(dashboard.window, auxiliary.window)
		assertEquals(dashboard.today, auxiliary.today)
	}

	@Test fun historicalRequestKeepsCenteredWindow() {
		val request = HistoryRequest.create(day(12), today = today)
		assertFalse(request.current)
		assertEquals(HistoryWindow(day(9), day(15)), request.window)
	}
}

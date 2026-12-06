package com.example.tandemapp.ui

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorSetWarningTest {
	@Test fun insulinThresholdIncludesTwenty() {
		assertTrue(SensorSetWarning.isLowInsulin(0))
		assertTrue(SensorSetWarning.isLowInsulin(19))
		assertTrue(SensorSetWarning.isLowInsulin(20))
		assertFalse(SensorSetWarning.isLowInsulin(21))
		assertFalse(SensorSetWarning.isLowInsulin(null))
	}

	@Test fun badgeCombinesOnlyExistingWarnings() {
		val today = LocalDate.of(2026, 12, 4)
		assertFalse(SensorSetWarning.hasWarning(null, null, null, today))
		assertFalse(SensorSetWarning.hasWarning(21, "2026-12-05T00:00:00", null, today))
		assertTrue(SensorSetWarning.hasWarning(20, null, null, today))
		assertTrue(SensorSetWarning.hasWarning(21, "2026-12-04T23:59:00", null, today))
		assertTrue(SensorSetWarning.hasWarning(21, null, "2026-12-03T23:59:00", today))
		assertFalse(SensorSetWarning.hasWarning(21, "invalid", "2026-12-05T00:00:00", today))
	}

	@Test fun dueTodayAndOverdueAreHighlighted() {
		val today = LocalDate.of(2026, 12, 2)
		assertTrue(SensorSetWarning.isDue("2026-12-01T23:59:00", today))
		assertTrue(SensorSetWarning.isDue("2026-12-02T23:59:00", today))
		assertFalse(SensorSetWarning.isDue("2026-12-03T00:00:00", today))
		assertTrue(SensorSetWarning.isDue("2026-12-03T00:00:00", today.plusDays(1)))
		assertFalse(SensorSetWarning.isDue(null, today))
		assertFalse(SensorSetWarning.isDue("invalid", today))
	}

	@Test fun pumpLocalDatesAreNotShiftedByOffsets() {
		val today = LocalDate.of(2026, 12, 2)
		assertTrue(SensorSetWarning.isDue("2026-12-02T23:59:00-03:00", today))
		assertFalse(SensorSetWarning.isDue("2026-12-03T00:00:00+02:00", today))
	}
}

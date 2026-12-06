package com.example.tandemapp.data

import com.example.tandemapp.config.AppConfig
import com.example.tandemapp.model.*
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.*
import org.junit.Test

class ChartCacheMergeTest {
	private val today = LocalDate.of(2026, 11, 29)
	private val recent = today.toString() + "T12:00:00Z"
	private val old = today.minusDays(AppConfig.HISTORY_DAYS.toLong()).toString() + "T12:00:00Z"

	private fun archive(id: Int, clock: Boolean = false, reference: String = "payload_0.json",
		assignment: String = "test") = ChartCacheMerge.Archive(File("synthetic-$id"),
		PumpPayloadDescriptor.create(assignment, reference, if (clock) JsonNull else null,
			2L, 100L, id.toString(16).padStart(64, '0')))

	private fun point(index: Int, time: String = recent, event: Int = 1) =
		CgmPoint(time, 100, source = CgmSourceMetadata(index, event))

	private fun state(archives: List<ChartCacheMerge.Archive>, points: List<CgmPoint>,
		timestamp: String = recent) = ChartCacheMerge.State(timestamp,
		DayDataset(points, emptyList(), emptyList(), emptyList(), emptyList(), emptyList()), archives)

	@Test(timeout = 30000L)
	fun latestBatchPreservesMultiplicityAndOriginalReferences() {
		val a = archive(1)
		val b = archive(1, reference = "payload_7.json")
		val incoming = state(listOf(a, b), listOf(point(0), point(0), point(1)))
		val result = ChartCacheMerge.latestDump(incoming, today)
		assertEquals(incoming, result)
	}

	@Test(timeout = 30000L)
	fun differentAssignmentsInSameBatchRemainSeparate() {
		val a = archive(1)
		val b = archive(1, assignment = "other")
		val incoming = state(listOf(a, b), listOf(point(0), point(1)))
		assertEquals(incoming, ChartCacheMerge.latestDump(incoming, today))
	}

	@Test(timeout = 30000L)
	fun retentionKeepsAllOriginalArchivesAndIndices() {
		val a = archive(1)
		val b = archive(2, clock = true)
		val c = archive(3)
		val input = state(listOf(a, b, c), listOf(point(0, old), point(2)))
		val result = ChartCacheMerge.latestDump(input, today)
		assertEquals(listOf(a, b, c), result.archives)
		assertEquals(listOf(point(2)), result.dataset.cgm)
		assertEquals(JsonNull, result.archives[1].descriptor.clockChanges)
		assertNull(result.archives[0].descriptor.clockChanges)
	}

	@Test(timeout = 30000L)
	fun retainsBoundaryAndUnknownTime() {
		val boundary = today.minusDays(AppConfig.HISTORY_DAYS.toLong() - 1).toString()
		val input = state(listOf(archive(1)), listOf(point(0, old), point(0, boundary), point(0, "unknown")))
		val result = ChartCacheMerge.latestDump(input, today)
		assertEquals(listOf(point(0, boundary), point(0, "unknown")), result.dataset.cgm)
	}

	@Test(timeout = 30000L)
	fun keepsFreshNonCgmSeriesEvenWithNoCgm() {
		val incoming = state(listOf(archive(1)), emptyList()).let {
			it.copy(dataset = it.dataset.copy(carbs = listOf(CarbEvent(recent, 2.0))))
		}
		assertEquals(incoming, ChartCacheMerge.latestDump(incoming, today))
	}

	@Test(timeout = 30000L)
	fun rejectsInvalidReferencesBeforeRetention() {
		for (p in listOf(point(1, old), point(0, old, 2), CgmPoint(old, 100))) {
			try {
				ChartCacheMerge.latestDump(state(listOf(archive(1)), listOf(p)), today)
				fail("Expected invalid provenance rejection")
			} catch (expected: IOException) {
				assertTrue(expected.message!!.contains("CGM"))
			}
		}
	}

	@Test(timeout = 30000L)
	fun rejectsMissingBatch() {
		try {
			ChartCacheMerge.latestDump(state(emptyList(), emptyList()), today)
			fail("Expected missing batch rejection")
		} catch (_: IOException) {}
	}
}

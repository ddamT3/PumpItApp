package com.example.tandemapp.data

import java.io.File
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import com.example.tandemapp.model.PumpEventsSource
import org.junit.Assert.*
import org.junit.Test

class ChartCacheTimelineParityTest {
	@Test(timeout = 30000L)
	fun assignmentFallbackAndRollbackMatchLegacy() {
		val legacy = cgmDataset(
			reading(1, "01:55:00", "00:55:00", 100, assignment = null),
			reading(2, "02:00:00", "01:00:00", 110, assignment = null),
			reading(3, "02:05:00", "01:05:00", 120, assignment = null),
			reading(4, "02:00:00", "01:10:00", 180, assignment = null),
			reading(5, "02:05:00", "01:15:00", 200, assignment = null)
		)
		val expected = CgmTimelineResolver.resolve(legacy)
		val source = legacy.pumpEventsSources.single()
		val descriptor = PumpPayloadDescriptor.create(source.requestedAssignmentId,
			"payload_0.json", source.clockChanges, 6L, 100L, "0".repeat(64))
		val state = ChartCacheMerge.State("", legacy.copy(pumpEventsSources = emptyList()),
			listOf(ChartCacheMerge.Archive(File("synthetic"), descriptor)))
		val actual = CgmTimelineResolver.resolve(state)
		assertEquals(listOf(100, 180, 200), actual.points.map { it.point.value })
		assertEquals(expected.points, actual.points)
		assertEquals(expected.timeEvents, actual.timeEvents)
		val cursor = Instant.parse("2026-10-25T02:02:30Z")
		assertEquals(190.0, actual.valueAt(cursor)!!, 0.001)
		assertEquals(expected.valueAt(cursor), actual.valueAt(cursor))
		assertTrue(state.dataset.pumpEventsSources.isEmpty())
	}

	@Test(timeout = 30000L)
	fun calibratedClockMetadataMatchesLegacy() {
		val legacy = cgmDataset(
			reading(1, "02:00:00", "01:00:00", 100),
			reading(3, "01:05:00", "01:05:00", 180)
		).let {
			it.copy(pumpEventsSources = listOf(PumpEventsSource("A", Json.parseToJsonElement(
				"""{"events":[],"clockChanges":[{"eventCode":13,"sequenceNumber":2,"sequenceGroup":1,"deviceAssignmentId":"A","pumpDateTime":"2026-10-25T01:02:00Z","estimatedDateTime":"2026-10-25T01:02:00Z","eventProperties":{"timePrior":7320000,"timeAfter":3720000}}]}"""
			) as JsonObject)))
		}
		val source = legacy.pumpEventsSources.single()
		val descriptor = PumpPayloadDescriptor.create("A", "payload_0.json",
			source.clockChanges, 4L, 100L, "1".repeat(64))
		val state = ChartCacheMerge.State("", legacy.copy(pumpEventsSources = emptyList()),
			listOf(ChartCacheMerge.Archive(File("synthetic"), descriptor)))
		val expected = CgmTimelineResolver.resolve(legacy)
		val actual = CgmTimelineResolver.resolve(state)
		assertEquals(expected.points, actual.points)
		assertEquals(expected.timeEvents, actual.timeEvents)
		assertEquals(13, actual.timeEvents.single().sourceEventId)
		assertEquals("2026-10-25T01:02:00Z", actual.timeEvents.single().time)
	}
}

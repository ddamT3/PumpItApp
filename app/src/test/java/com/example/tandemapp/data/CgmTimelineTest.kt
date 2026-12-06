package com.example.tandemapp.data

import com.example.tandemapp.model.CgmPoint
import com.example.tandemapp.model.CgmSourceMetadata
import com.example.tandemapp.model.DayDataset
import com.example.tandemapp.model.PumpEventsSource
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

internal fun reading(
	sequence: Int?, wall: String, estimated: String? = null, value: Int = 150,
	recovered: Boolean = false, group: Int? = 1, assignment: String? = "A"
): CgmPoint = CgmPoint("2026-10-25T${wall}Z", value, recovered, CgmSourceMetadata(
	payloadIndex = 0, eventIndex = sequence ?: 0, sequenceNumber = sequence, sequenceGroup = group,
	pumpDateTime = "2026-10-25T${wall}Z", estimatedDateTime = estimated?.let { "2026-10-25T${it}Z" },
	deviceAssignmentId = assignment,
	egvTimeStamp = JsonPrimitive(Instant.parse("2026-10-25T${wall}Z").epochSecond -
		Instant.parse("2008-01-01T00:00:00Z").epochSecond)
))

internal fun cgmDataset(vararg points: CgmPoint): DayDataset = DayDataset(
	cgm = points.toList(), bolus = emptyList(), carbs = emptyList(), iob = emptyList(),
	basal = emptyList(), deviceStates = emptyList(),
	pumpEventsSources = listOf(PumpEventsSource("A", Json.parseToJsonElement(
		"""{"events":${Json.encodeToString(points.toList())},"clockChanges":{"opaque":true}}"""
	) as kotlinx.serialization.json.JsonObject))
)

class CgmTimelineTest {
	private fun instant(time: String) = Instant.parse("2026-10-25T${time}Z")

	// Fully synthetic clock rollback: old offset +02:00:00.250, new offset +01:00.
	// CGM acquisition precedes pump receipt by three seconds.
	private fun syntheticClockPayload(withNeighbours: Boolean = false): String {
		val date = "2024-01-15"
		fun sample(sequence: Int, receipt: String, estimated: String, value: Int) = buildJsonObject {
			val pump = Instant.parse("${date}T${receipt}Z")
			put("deviceAssignmentId", "synthetic-pump")
			put("eventCode", 399)
			put("sequenceGroup", 0)
			put("sequenceNumber", sequence)
			put("pumpDateTime", "${date}T$receipt")
			put("estimatedDateTime", "${date}T${estimated}Z")
			put("eventProperties", buildJsonObject {
				put("cgmDataType", JsonArray(listOf(JsonPrimitive(0))))
				put("currentGlucoseDisplayValue", value)
				put("egvTimeStamp", pump.epochSecond - Instant.parse("2008-01-01T00:00:00Z").epochSecond - 3)
			})
		}
		val records = mutableListOf(
			sample(20, "07:05:03", "05:05:03", 145),
			sample(60, "07:04:58", "06:04:58", 185)
		)
		if (withNeighbours) records += listOf(
			sample(10, "06:55:03", "04:55:03", 140),
			sample(30, "07:20:03", "05:20:03.125", 150),
			sample(40, "07:25:03", "05:25:03.125", 155),
			sample(55, "07:00:03", "06:00:03", 180)
		)
		val change = Json.parseToJsonElement("""{"deviceAssignmentId":"synthetic-pump","eventCode":13,"sequenceGroup":0,"sequenceNumber":50,"pumpDateTime":"2024-01-15T07:00:00","eventProperties":{"timePrior":28800250,"timeAfter":25200000,"rawRtcTime":1000000000},"estimatedDateTime":"2024-01-15T06:00:00Z"}""")
		records += change.jsonObject
		return buildJsonObject {
			put("events", JsonArray(records.sortedBy { it.jsonObject.getValue("sequenceNumber").jsonPrimitive.int }))
			put("clockChanges", JsonArray(listOf(change)))
		}.toString()
	}

	@Test
	fun `synthetic acquisition timestamps normalize both samples three seconds before receipt`() {
		val dataset = PumpEventsAdapter.decode(syntheticClockPayload())
		assertEquals(2, dataset.cgm.size)
		val old = dataset.cgm.single { it.source!!.sequenceNumber == 20 }
		val newer = dataset.cgm.single { it.source!!.sequenceNumber == 60 }
		assertEquals("2024-01-15T07:05:00Z", old.time)
		assertEquals("2024-01-15T07:04:55Z", newer.time)
		assertEquals(145, old.value)
		assertEquals(185, newer.value)
		for (point in dataset.cgm) {
			val pump = java.time.LocalDateTime.parse(point.source!!.pumpDateTime).toInstant(java.time.ZoneOffset.UTC)
			assertEquals(3L, Duration.between(Instant.parse(point.time), pump).seconds)
			assertEquals(0, point.source!!.sequenceGroup)
			assertFalse(point.is_recovered)
		}
	}

	@Test
	fun `synthetic rollback keeps newer reading and exact TIME while preserving original samples`() {
		val dataset = PumpEventsAdapter.decode(syntheticClockPayload())
		val original = Json.encodeToString(dataset)
		val timeline = CgmTimelineResolver.resolve(dataset)
		assertEquals(listOf(185), timeline.points.map { it.point.value })
		assertEquals(185.0, timeline.valueAt(Instant.parse("2024-01-15T07:04:55Z"))!!, 0.0)
		assertNull(timeline.valueAt(Instant.parse("2024-01-15T07:04:57Z")))
		val event = timeline.timeEvents.single()
		assertEquals("2024-01-15T07:00:00Z", event.time)
		assertEquals(13, event.sourceEventId)
		assertTrue(event.eventSubtype!!.contains("08:00:00.250"))
		assertTrue(event.eventSubtype!!.contains("07:00:00"))
		assertTrue(event.eventSubtype!!.contains("-01:00:00.25"))
		assertEquals(original, Json.encodeToString(dataset))
		assertEquals(2, dataset.cgm.size)
	}

	@Test
	fun `synthetic neighbours do not bridge rollback or turn receipt latency into extra TIME events`() {
		val dataset = PumpEventsAdapter.decode(syntheticClockPayload(withNeighbours = true))
		val original = Json.encodeToString(dataset)
		val timeline = CgmTimelineResolver.resolve(dataset)
		assertEquals(listOf(140, 180, 185), timeline.points.map { it.point.value })
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertNull(timeline.valueAt(Instant.parse("2024-01-15T06:57:00Z")))
		assertTrue(CgmTimeline.canConnect(timeline.points[1], timeline.points[2]))
		assertEquals(1, timeline.timeEvents.size)
		assertEquals(original, Json.encodeToString(dataset))
		assertEquals(6, dataset.cgm.size)
	}

	@Test
	fun `rollback replaces the full overlap without deleting any originals`() {
		val original = cgmDataset(
			reading(1, "01:55:00", "00:55:00", 100), reading(2, "02:00:00", "01:00:00", 110),
			reading(3, "02:05:00", "01:05:00", 120), reading(4, "02:10:00", "01:10:00", 130),
			reading(5, "02:15:00", "01:15:00", 140), reading(6, "02:00:00", "01:20:00", 180),
			reading(7, "02:05:00", "01:25:00", 200)
		)
		val before = Json.encodeToString(original)
		val timeline = CgmTimelineResolver.resolve(original)
		assertEquals(listOf(100, 180, 200), timeline.points.map { it.point.value })
		assertNull(timeline.valueAt(instant("02:10:00")))
		assertEquals(190.0, timeline.valueAt(instant("02:02:30"))!!, 0.001)
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertEquals(before, Json.encodeToString(original))
		assertEquals(7, original.cgm.size)
	}

	@Test
	fun `short forward jump is blank for both rendering and cursor`() {
		val timeline = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "01:55:00", "00:55:00", 100), reading(2, "02:00:00", "01:00:00", 120),
			reading(3, "02:10:00", "01:05:00", 180), reading(4, "02:15:00", "01:10:00", 200)
		))
		assertEquals(4, timeline.points.size)
		assertTrue(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertFalse(CgmTimeline.canConnect(timeline.points[1], timeline.points[2]))
		assertTrue(CgmTimeline.canConnect(timeline.points[2], timeline.points[3]))
		assertNull(timeline.valueAt(instant("02:05:00")))
		assertEquals(120.0, timeline.valueAt(instant("02:00:00"))!!, 0.0)
		assertEquals(180.0, timeline.valueAt(instant("02:10:00"))!!, 0.0)
		assertEquals(110.0, timeline.valueAt(instant("01:57:30"))!!, 0.001)
	}

	@Test
	fun `backward sequence detection also works without estimated time`() {
		val timeline = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00", value = 100), reading(2, "02:05:00", value = 110),
			reading(3, "02:00:00", value = 180), reading(4, "02:05:00", value = 190)
		))
		assertEquals(listOf(180, 190), timeline.points.map { it.point.value })
	}

	@Test
	fun `recovered reception sequence cannot manufacture a rollback or override new readings`() {
		val recovered = reading(999, "01:00:00", "01:10:00", 90, recovered = true).let {
			it.copy(source = requireNotNull(it.source).copy(
				pumpDateTime = "2026-10-25T02:10:00Z", egvTimeStamp = JsonPrimitive(123)
			))
		}
		val timeline = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00", "01:00:00", 150), reading(2, "02:05:00", "01:05:00", 160), recovered
		))
		assertEquals(listOf(90, 150, 160), timeline.points.map { it.point.value })
		assertTrue(CgmTimeline.canConnect(timeline.points[1], timeline.points[2]))
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertEquals(155.0, timeline.valueAt(instant("02:02:30"))!!, 0.001)
		val overlap = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00", value = 100), reading(2, "02:05:00", value = 110),
			reading(3, "02:00:00", value = 180), reading(4, "02:05:00", value = 190),
			reading(999, "02:00:00", value = 80, recovered = true)
		))
		assertEquals(listOf(180, 190), overlap.points.map { it.point.value })
	}

	@Test
	fun `missing or conflicting sequences do not establish precedence or interpolation`() {
		val missing = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00"), reading(null, "02:05:00"), reading(2, "02:10:00")
		))
		assertEquals(3, missing.points.size)
		assertNull(missing.valueAt(instant("02:02:30")))
		assertNull(missing.valueAt(instant("02:07:30")))
		val conflicting = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00"), reading(1, "02:05:00"), reading(2, "01:55:00")
		))
		assertEquals(3, conflicting.points.size)
		assertTrue(conflicting.points.zipWithNext().none { (a, b) -> CgmTimeline.canConnect(a, b) })
		val sameTime = cgmDataset(reading(null, "02:00:00", value = 100), reading(null, "02:00:00", value = 200))
		assertTrue(CgmTimelineResolver.resolve(sameTime).points.isEmpty())
		assertEquals(2, sameTime.cgm.size)
	}

	@Test
	fun `groups and pumps are not ordered against each other`() {
		val timeline = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00", group = 1), reading(2, "02:05:00", group = 1),
			reading(1, "01:55:00", group = 2), reading(1, "02:10:00", assignment = "B")
		))
		assertEquals(4, timeline.points.size)
		assertNull(timeline.valueAt(instant("01:57:30")))
		assertNull(timeline.valueAt(instant("02:07:30")))
	}

	@Test
	fun `non monotonic estimated time invalidates the candidate acquisition order`() {
		val original = cgmDataset(
			reading(1, "02:05:00", "01:05:00"), reading(2, "02:00:00", "01:00:00")
		)
		val timeline = CgmTimelineResolver.resolve(original)
		assertEquals(2, timeline.points.size)
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
	}

	@Test
	fun `missing elapsed reference cannot bridge a possible short forward jump`() {
		val timeline = CgmTimelineResolver.resolve(cgmDataset(
			reading(1, "02:00:00"), reading(2, "02:10:00")
		))
		assertEquals(2, timeline.points.size)
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertNull(timeline.valueAt(instant("02:05:00")))
	}

	@Test
	fun `unorderable conflicting samples cannot be interpolated over after omission`() {
		val original = cgmDataset(
			reading(1, "02:00:00", "01:00:00", 100), reading(2, "02:10:00", "01:10:00", 120),
			reading(null, "02:05:00", value = 90), reading(null, "02:05:00", value = 200)
		)
		val timeline = CgmTimelineResolver.resolve(original)
		assertEquals(listOf(100, 120), timeline.points.map { it.point.value })
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertNull(timeline.valueAt(instant("02:05:00")))
		assertEquals(4, original.cgm.size)
	}

	@Test
	fun `multiple backward and forward changes keep only the latest acquisition in each overlap`() {
		val original = cgmDataset(
			reading(1, "01:55:00", "00:55:00", 100), reading(2, "02:00:00", "01:00:00", 110),
			reading(3, "02:05:00", "01:05:00", 120), reading(4, "01:55:00", "01:10:00", 180),
			reading(5, "02:00:00", "01:15:00", 190), reading(6, "02:10:00", "01:20:00", 200),
			reading(7, "02:00:00", "01:25:00", 210), reading(8, "02:05:00", "01:30:00", 220)
		)
		val timeline = CgmTimelineResolver.resolve(original)
		assertEquals(listOf(180, 210, 220), timeline.points.map { it.point.value })
		assertEquals(215.0, timeline.valueAt(instant("02:02:30"))!!, 0.001)
		assertEquals(8, original.cgm.size)
	}

	@Test
	fun `receipt time fallback without acquisition timestamp cannot validate a rollback`() {
		val original = cgmDataset(*listOf(
			reading(1, "02:05:00", value = 100), reading(2, "02:00:00", value = 180)
		).map { it.copy(source = requireNotNull(it.source).copy(egvTimeStamp = null)) }.toTypedArray())
		val timeline = CgmTimelineResolver.resolve(original)
		assertEquals(listOf(180, 100), timeline.points.map { it.point.value })
		assertFalse(CgmTimeline.canConnect(timeline.points[0], timeline.points[1]))
		assertEquals(2, original.cgm.size)
	}

	@Test
	fun `long gaps and legacy samples never get a synthetic connection`() {
		val longGap = CgmTimelineResolver.resolve(cgmDataset(reading(1, "02:00:00"), reading(2, "02:20:00")))
		assertNull(longGap.valueAt(instant("02:10:00")))
		val legacy = CgmTimelineResolver.resolve(cgmDataset(
			CgmPoint("2026-10-25T02:00:00Z", 100), CgmPoint("2026-10-25T02:05:00Z", 120)
		))
		assertEquals(2, legacy.points.size)
		assertNull(legacy.valueAt(instant("02:02:30")))
	}
}

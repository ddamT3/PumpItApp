package com.example.tandemapp.data

import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PumpArchivedDatasetTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })
	private val raw = """{"events":[{"eventCode":219},{"eventCode":399,"eventProperties":{"egvTimeStamp":123,"currentGlucoseDisplayValue":100}},{"eventCode":81,"pumpDateTime":"2008-01-01T00:00:00Z","eventProperties":{"iob":1.5}}],"clockChanges":null}"""
	private fun capture() = PumpPayloadCapture.capture(raw.byteInputStream(), temp.newFolder(), "payload_0.json", "synthetic")

	@Test(timeout = 30000L)
	fun matchesLegacyAndPreservesOriginalIndex() {
		val actual = PumpArchivedDataset.decode(capture())
		assertEquals(PumpEventsAdapter.decode(raw, "synthetic").copy(pumpEventsSources = emptyList()), actual)
		assertEquals(1, actual.cgm.single().source!!.eventIndex)
	}

	@Test(timeout = 30000L)
	fun rejectsSelectedCountLimit() {
		try {
			PumpArchivedDataset.decode(capture(), maxEvents = 1)
			fail("Expected rejection")
		} catch (_: IOException) {}
	}

	@Test(timeout = 30000L)
	fun rejectsSelectedByteLimit() {
		try {
			PumpArchivedDataset.decode(capture(), maxSelectedBytes = 1)
			fail("Expected rejection")
		} catch (_: IOException) {}
	}

	@Test(timeout = 30000L)
	fun matchesAllSeriesWithOutOfOrderEvents() {
		val input = """{"events":[
		{"eventCode":20,"pumpDateTime":"2026-01-01T10:05:00Z","eventProperties":{"bolusId":1,"insulinDelivered":2}},
		{"eventCode":12,"pumpDateTime":"2026-01-01T10:10:00Z"},
		{"eventCode":64,"pumpDateTime":"2026-01-01T10:00:00Z","eventProperties":{"bolusId":1,"carbAmount":20,"bolusType":1}},
		{"eventCode":11,"pumpDateTime":"2026-01-01T10:08:00Z","eventProperties":{"suspendReason":0}},
		{"eventCode":399,"eventProperties":{"egvTimeStamp":123,"currentGlucoseDisplayValue":100}},
		{"eventCode":81,"pumpDateTime":"2026-01-01T10:00:00Z","eventProperties":{"iob":1.5}},
		{"eventCode":279,"pumpDateTime":"2026-01-01T10:00:00Z","eventProperties":{"commandedRate":500}},
		{"eventCode":90,"pumpDateTime":"2026-01-01T10:01:00Z","eventProperties":{"commandedBasalRate":0.6}},
		{"eventCode":13,"pumpDateTime":"2026-01-01T10:02:00Z","eventProperties":{"unknown":true}},
		{"eventCode":219},{"eventCode":307}
		],"clockChanges":null}"""
		val archive = PumpPayloadCapture.capture(input.byteInputStream(), temp.newFolder(), "payload_0.json", "synthetic")
		val actual = PumpArchivedDataset.decode(archive)
		assertEquals(PumpEventsAdapter.decode(input, "synthetic").copy(pumpEventsSources = emptyList()), actual)
		assertEquals(100, actual.cgm.single().value)
		assertEquals(4, actual.cgm.single().source!!.eventIndex)
		assertEquals(2.0, actual.bolus.single().insulin_delivered_u, 0.000001)
		assertEquals("carb", actual.bolus.single().bolus_type)
		assertEquals(20.0, actual.bolus.single().carbs_g, 0.000001)
		assertEquals(20.0, actual.carbs.single().carbs_g, 0.000001)
		assertEquals(1.5, actual.iob.single().iob, 0.000001)
		assertEquals(listOf(0.5, 0.6), actual.basal.map { it.CommandedBasalRate })
		assertEquals(listOf(11, 12), actual.deviceStates.map { it.sourceEventId })
		assertEquals(listOf("Stop", "Restart"), actual.deviceStates.map { it.eventLabel })
		assertEquals(setOf(13, 90), actual.supplementalEvents.map { it.eventCode }.toSet())
		assertEquals(2, actual.supplementalEvents.size)
		assertEquals(kotlinx.serialization.json.JsonPrimitive(true),
			actual.supplementalEvents.single { it.eventCode == 13 }.eventProperties["unknown"])
	}

	@Test(timeout = 120000L)
	fun representativeArchiveWithExcludedEvents() {
		val root = temp.newFolder()
		val source = File(root, "synthetic.json")
		source.bufferedWriter().use { out ->
			out.write("{\"events\":[")
			for (i in 0 until 187484) {
				if (i != 0) out.write(",")
				if (i % 20 == 0) {
					out.write("""{"eventCode":399,"eventProperties":{"egvTimeStamp":${i+1},"currentGlucoseDisplayValue":100}}""")
				} else {
					out.write("""{"eventCode":219,"eventProperties":{"synthetic":"${"x".repeat(220)}"}}""")
				}
			}
			out.write("],\"clockChanges\":null}")
		}
		val start = System.nanoTime()
		val archive = source.inputStream().use {
			PumpPayloadCapture.capture(it, root, "payload_0.json", "synthetic")
		}
		val actual = PumpArchivedDataset.decode(archive)
		assertEquals(187484L, archive.descriptor.eventCount)
		assertEquals(9375, actual.cgm.size)
		assertEquals(187480, actual.cgm.last().source!!.eventIndex)
		assertTrue(actual.pumpEventsSources.isEmpty())
		println("ARCHIVED_PROFILE events=187484 bytes=${source.length()} cgm=${actual.cgm.size} elapsedMs=${(System.nanoTime()-start)/1000000}")
	}

	@Test(timeout = 120000L)
	fun denseSelectedEventsRespectAggregateBudget() {
		val root = temp.newFolder()
		val source = File(root, "dense.json")
		source.bufferedWriter().use { out ->
			out.write("{\"events\":[")
			for (i in 0 until 50000) {
				if (i != 0) out.write(",")
				out.write("""{"eventCode":13,"pumpDateTime":"2026-01-01T10:00:00Z","eventProperties":{"synthetic":"${"x".repeat(220)}"}}""")
			}
			out.write("]}")
		}
		val archive = source.inputStream().use {
			PumpPayloadCapture.capture(it, root, "payload_0.json", "synthetic")
		}
		try {
			PumpArchivedDataset.decode(archive, maxSelectedBytes = 2L * 1024 * 1024)
			fail("Expected cumulative byte budget rejection")
		} catch (_: IOException) {}
		assertEquals(50000L, archive.descriptor.eventCount)
		assertEquals(archive.descriptor, PumpPayloadAccess.describe(root, "payload_0.json", "synthetic", maxBytes = 256L * 1024 * 1024))
	}

	@Test(timeout = 30000L)
	fun mergePreservesMultiplicityAndOffsetsAcrossEmptyAssignment() {
		val archives = listOf(capture(),
			PumpPayloadCapture.capture("""{"events":[{"eventCode":219}]}""".byteInputStream(), temp.newFolder(), "payload_0.json", "empty"),
			capture())
		val datasets = archives.map { PumpArchivedDataset.decode(it) }
		val first = datasets.first()
		val merged = PumpEventsRepository().mergeArchived(listOf(first.copy(cgm = first.cgm + first.cgm), datasets[1], datasets[2]), archives)
		assertEquals(3, merged.cgm.size)
		assertEquals(listOf(0, 0, 2), merged.cgm.map { it.source!!.payloadIndex })
		assertEquals(listOf(1, 1, 1), merged.cgm.map { it.source!!.eventIndex })
		assertTrue(merged.pumpEventsSources.isEmpty())
	}

	@Test(timeout = 30000L)
	fun mergeRejectsInvalidReferences() {
		val archive = capture()
		val dataset = PumpArchivedDataset.decode(archive)
		val point = dataset.cgm.single()
		val repository = PumpEventsRepository()
		val invalid = listOf(
			dataset.copy(cgm = listOf(point.copy(source = point.source!!.copy(eventIndex = 99)))),
			dataset.copy(cgm = listOf(point.copy(source = point.source!!.copy(payloadIndex = 1)))),
			dataset.copy(cgm = listOf(point.copy(source = null))))
		for (candidate in invalid) {
			try {
				repository.mergeArchived(listOf(candidate), listOf(archive))
				fail("Expected invalid reference rejection")
			} catch (_: IllegalArgumentException) {}
		}
		try {
			repository.mergeArchived(listOf(dataset), emptyList())
			fail("Expected archive count rejection")
		} catch (_: IllegalArgumentException) {}
	}

	@Test(timeout = 30000L)
	fun batchSelectionRemapsReferencesAcrossAssignments() {
		val archives = listOf(capture(),
			PumpPayloadCapture.capture("""{"events":[{"eventCode":219}]}""".byteInputStream(),
				temp.newFolder(), "payload_0.json", "empty"),
			capture())
		val merged = PumpArchivedDataset.decodeBatch(archives)
		assertEquals(2, merged.cgm.size)
		assertEquals(listOf(0, 2), merged.cgm.map { it.source!!.payloadIndex })
		assertEquals(listOf(1, 1), merged.cgm.map { it.source!!.eventIndex })
		assertTrue(merged.pumpEventsSources.isEmpty())
	}

	@Test(timeout = 30000L)
	fun batchRejectsCumulativeSelectionCount() {
		val archives = listOf(capture(), capture())
		try {
			PumpArchivedDataset.decodeBatch(archives, maxEvents = 3)
			fail("Expected aggregate event count rejection")
		} catch (_: IOException) {}
		assertTrue(archives.all { File(it.directory, it.descriptor.archiveReference).isFile })
	}

	@Test(timeout = 30000L)
	fun batchRejectsCumulativeSelectionBytes() {
		val archives = listOf(capture(), capture())
		// Both assignments fit separately, but not within the combined budget.
		val budget = 250L
		assertEquals(1, PumpArchivedDataset.decode(archives[0], maxSelectedBytes = budget).cgm.size)
		assertEquals(1, PumpArchivedDataset.decode(archives[1], maxSelectedBytes = budget).cgm.size)
		try {
			PumpArchivedDataset.decodeBatch(archives, maxSelectedBytes = budget)
			fail("Expected aggregate byte rejection")
		} catch (_: IOException) {}
		assertTrue(archives.all { File(it.directory, it.descriptor.archiveReference).isFile })
	}

	@Test(timeout = 30000L)
	fun exactSelectionCountAllowsLaterEmptyAssignment() {
		val empty = PumpPayloadCapture.capture("""{"events":[{"eventCode":219}]}""".byteInputStream(),
			temp.newFolder(), "payload_0.json", "empty")
		val result = PumpArchivedDataset.decodeBatch(listOf(capture(), empty), maxEvents = 2)
		assertEquals(1, result.cgm.size)
		assertEquals(0, result.cgm.single().source!!.payloadIndex)
	}

	@Test(timeout = 30000L)
	fun rejectsAggregateCgmAndDerivedPointLimits() {
		val archives = listOf(capture(), capture())
		for (decode in listOf<() -> Unit>(
			{ PumpArchivedDataset.decodeBatch(archives, maxCgmPoints = 1) },
			{ PumpArchivedDataset.decodeBatch(archives, maxDerivedPoints = 1) }
		)) {
			try {
				decode()
				fail("Expected derived point limit rejection")
			} catch (_: IOException) {}
		}
		assertEquals(2, PumpArchivedDataset.decodeBatch(archives, maxCgmPoints = 2).cgm.size)
		assertTrue(archives.all { File(it.directory, it.descriptor.archiveReference).isFile })
	}
}

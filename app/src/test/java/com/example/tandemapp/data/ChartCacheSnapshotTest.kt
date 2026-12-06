package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheSnapshotTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })

	private val raw = """{"events":[{"eventCode":13},{"eventCode":399,"sequenceNumber":7,"sequenceGroup":2,"pumpDateTime":"synthetic","estimatedDateTime":"estimated","deviceAssignmentId":"test","eventProperties":{"currentGlucoseDisplayValue":100,"egvTimeStamp":123}}],"clockChanges":null}"""
	private val point = """{"time":"2008-01-01T00:02:03Z","value":100,"source":{"payloadIndex":0,"eventIndex":1,"sequenceNumber":7,"sequenceGroup":2,"pumpDateTime":"synthetic","estimatedDateTime":"estimated","egvTimeStamp":123,"deviceAssignmentId":"test"}}"""
	private fun envelope(points: String = "[$point]", extra: String = "") =
		"""{"latestTimestamp":"2008-01-01T00:02:03Z","dataset":{"cgm":$points,"bolus":[],"carbs":[],"iob":[],"basal":[],"deviceStates":[],"supplementalEvents":[]$extra}}"""

	private fun publish(input: String): ChartCacheRecovery.Result.Published {
		val store = temp.newFolder().canonicalFile
		val id = ChartCacheManifest.newGenerationId()
		val stage = File(store, "generations/.stage-$id").apply { assertTrue(mkdirs()) }
		File(stage, "dataset.json").writeText(input)
		File(stage, "payload_0.json").writeText(raw)
		val descriptor = PumpPayloadAccess.describe(stage, "payload_0.json", "test", 1024L * 1024)
		val manifest = ChartCacheManifestFiles.build(stage, id, listOf(descriptor))
		assertEquals(ChartCachePublication.Result.COMMITTED,
			ChartCachePublication.publish(store, stage, manifest, syncDirectory = {}))
		return ChartCacheRecovery.inspect(store) as ChartCacheRecovery.Result.Published
	}

	@Test(timeout = 30000L)
	fun readsSeparatedDatasetAndPreservesMultiplicity() {
		val published = publish(envelope("[$point,$point]"))
		val snapshot = ChartCacheSnapshot.read(published)
		assertEquals(published.directory, snapshot.directory)
		assertEquals(published.manifest, snapshot.manifest)
		assertEquals("2008-01-01T00:02:03Z", snapshot.latestTimestamp)
		assertTrue(snapshot.dataset.pumpEventsSources.isEmpty())
		assertEquals(2, snapshot.dataset.cgm.size)
		assertEquals(snapshot.dataset.cgm[0], snapshot.dataset.cgm[1])
		assertEquals(0, snapshot.dataset.cgm[0].source!!.payloadIndex)
		assertEquals(1L, snapshot.dataset.cgm[0].source!!.eventIndex.toLong())
		assertEquals(2L, snapshot.manifest.payloads.single().eventCount)
		assertEquals(raw, File(snapshot.directory, "payload_0.json").readText())
	}

	private fun rejected(input: String, message: String,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()) {
		val published = publish(input)
		val file = File(published.directory, "dataset.json")
		try {
			ChartCacheSnapshot.read(published, limits)
			fail("Expected snapshot rejection")
		} catch (failure: IOException) {
			assertEquals(message, failure.message)
		}
		assertEquals(input, file.readText())
		assertEquals(raw, File(published.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun rejectsEmbeddedPayloads() {
		rejected(envelope(extra = ""","pumpEventsSources":[{"requestedAssignmentId":"test","rawPayload":$raw}]"""),
			"Unexpected embedded payloads")
	}

	@Test(timeout = 30000L)
	fun rejectsMissingProvenance() {
		rejected(envelope("""[{"time":"synthetic","value":100}]"""), "Missing CGM provenance")
	}

	@Test(timeout = 30000L)
	fun rejectsInvalidPayloadIndex() {
		rejected(envelope("[${point.replace("\"payloadIndex\":0", "\"payloadIndex\":1")}]"),
			"Invalid CGM payload index")
	}

	@Test(timeout = 30000L)
	fun rejectsInvalidEventIndex() {
		rejected(envelope("[${point.replace("\"eventIndex\":1", "\"eventIndex\":2")}]"),
			"Invalid CGM event index")
	}

	@Test(timeout = 30000L)
	fun rejectsCgmBudgetExceeded() {
		rejected(envelope("[$point,$point]"), "CGM point limit exceeded",
			LegacyCacheExtractor.Limits(maxCgmPoints = 1))
	}

	@Test(timeout = 30000L)
	fun rejectsDatasetChangedAfterRecovery() {
		val published = publish(envelope())
		val file = File(published.directory, "dataset.json")
		file.appendText(" ")
		try {
			ChartCacheSnapshot.read(published)
			fail("Expected integrity rejection")
		} catch (failure: IOException) {
			assertEquals("Dataset integrity mismatch", failure.message)
		}
		assertEquals(envelope() + " ", file.readText())
	}

	@Test(timeout = 30000L)
	fun readsOriginalEventFromCorrectArchive() {
		val snapshot = ChartCacheSnapshot.read(publish(envelope()))
		val expected = kotlinx.serialization.json.Json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonObject
		val events = expected.getValue("events") as kotlinx.serialization.json.JsonArray
		assertEquals(events[0], snapshot.readOriginalEvent(0, 0L))
		assertEquals(events[1], snapshot.readOriginalEvent(0, 1L))
		assertTrue(snapshot.dataset.pumpEventsSources.isEmpty())
	}

	private fun rejectsOriginalRead(snapshot: ChartCacheSnapshot, payload: Int, event: Long, message: String) {
		try {
			snapshot.readOriginalEvent(payload, event)
			fail("Expected original event rejection")
		} catch (failure: IOException) {
			assertEquals(message, failure.message)
		}
	}

	@Test(timeout = 30000L)
	fun rejectsOriginalPayloadIndices() {
		val snapshot = ChartCacheSnapshot.read(publish(envelope()))
		for (index in listOf(-1, 1, Int.MAX_VALUE))
			rejectsOriginalRead(snapshot, index, 0L, "Invalid payload index")
	}

	@Test(timeout = 30000L)
	fun rejectsOriginalEventIndices() {
		val snapshot = ChartCacheSnapshot.read(publish(envelope()))
		for (index in listOf(-1L, 2L, Long.MAX_VALUE))
			rejectsOriginalRead(snapshot, 0, index, "Invalid event index")
	}

	@Test(timeout = 30000L)
	fun rejectsChangedOriginalArchive() {
		val snapshot = ChartCacheSnapshot.read(publish(envelope()))
		val file = File(snapshot.directory, "payload_0.json")
		val changed = raw.replace("eventCode\":13", "eventCode\":14")
		assertNotEquals(raw, changed)
		file.writeText(changed)
		rejectsOriginalRead(snapshot, 0, 1L, "Archive integrity mismatch")
		assertEquals(changed, file.readText())
	}

	@Test(timeout = 30000L)
	fun rejectsMissingOriginalArchive() {
		val snapshot = ChartCacheSnapshot.read(publish(envelope()))
		assertTrue(File(snapshot.directory, "payload_0.json").delete())
		rejectsOriginalRead(snapshot, 0, 1L, "Archive unavailable")
		assertTrue(File(snapshot.directory, "dataset.json").isFile)
	}

	@Test(timeout = 30000L)
	fun rejectsDatasetNodeBudgetBeforeDecode() {
		rejected(envelope(), "Dataset node limit exceeded",
			LegacyCacheExtractor.Limits(maxDatasetNodes = 1))
	}

	@Test(timeout = 30000L)
	fun replaceSaveReopenPreservesOnlyLatestOriginalCgm() {
		val cached = ChartCacheSnapshot.read(publish(envelope("[$point,$point]")))
		val incoming = ChartCacheSnapshot.read(publish(envelope().replace("100", "110")))
		// Use a distinct archive with a matching original glucose value.
		val directory = temp.newFolder().canonicalFile
		val changedRaw = raw.replace("100", "110")
		File(directory, "payload_7.json").writeText(changedRaw)
		val descriptor = PumpPayloadAccess.describe(directory, "payload_7.json", "test", 1024L * 1024)
		val fresh = ChartCacheMerge.State(incoming.latestTimestamp, incoming.dataset,
			listOf(ChartCacheMerge.Archive(directory, descriptor)))
		val replacement = ChartCacheMerge.latestDump(fresh,
			java.time.LocalDate.parse("2008-01-01"))
		val root = temp.newFolder().canonicalFile
		assertTrue(File(root, "generations").mkdir())
		assertEquals(ChartCachePublication.Result.COMMITTED,
			ChartCacheSave.save(root, replacement, null) { r, s, m, l ->
				ChartCachePublication.publish(r, s, m, l, syncDirectory = {})
			})
		val reopened = ChartCacheSnapshot.read(ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published)
		assertEquals(replacement.dataset, reopened.dataset)
		assertEquals(1, reopened.dataset.cgm.size)
		assertEquals(1, reopened.manifest.payloads.size)
		assertEquals(listOf(0), reopened.dataset.cgm.map { it.source!!.payloadIndex })
		assertTrue(reopened.dataset.cgm.all { it.source!!.eventIndex.toLong() == 1L })
		assertNotEquals(cached.readOriginalEvent(0, 1L), reopened.readOriginalEvent(0, 1L))
		val expected = kotlinx.serialization.json.Json.parseToJsonElement(changedRaw) as kotlinx.serialization.json.JsonObject
		assertEquals((expected.getValue("events") as kotlinx.serialization.json.JsonArray)[1],
			reopened.readOriginalEvent(0, 1L))
		assertEquals(raw, File(cached.directory, "payload_0.json").readText())
	}
}

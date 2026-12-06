package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheUpdateTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })
	private val today = LocalDate.of(2008, 1, 1)
	private val raw = """{"events":[{"eventCode":219},{"eventCode":399,"eventProperties":{"egvTimeStamp":123,"currentGlucoseDisplayValue":100}}],"clockChanges":null}"""
	private fun archive() = PumpPayloadCapture.capture(raw.byteInputStream(), temp.newFolder(), "payload_0.json", "synthetic")
	private fun store() = temp.newFolder().canonicalFile.apply { assertTrue(File(this, "generations").mkdir()) }
	private fun update(root: File, archives: List<ChartCacheMerge.Archive>, sync: (File) -> Unit = {}) =
		ChartCacheUpdate.update(root, archives, today) { r, s, e, l ->
			ChartCacheSave.save(r, s, e, l) { rr, stage, manifest, budget ->
				ChartCachePublication.publish(rr, stage, manifest, budget, sync)
			}
		}

	@Test(timeout = 30000L)
	fun publishesAndReopensOriginalCgmAcrossRepeatedPolls() {
		val root = store()
		val source = archive()
		val first = update(root, listOf(source))
		assertEquals(1, first.dataset.cgm.size)
		assertEquals(1, first.dataset.cgm.single().source!!.eventIndex)
		assertEquals(399, first.readOriginalEvent(0, 1)["eventCode"].toString().toInt())
		val second = update(root, listOf(source))
		assertEquals(first.dataset, second.dataset)
		assertTrue(first.directory.isDirectory)
		assertEquals(raw, File(source.directory, source.descriptor.archiveReference).readText())
	}

	@Test(timeout = 30000L)
	fun failedPublicationPreservesPreviousSnapshot() {
		val root = store()
		val source = archive()
		val previous = update(root, listOf(source))
		try {
			update(root, listOf(source)) { throw IOException("Synthetic sync failure") }
			fail("Expected update failure")
		} catch (_: IOException) {}
		val published = ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published
		assertEquals(previous.manifest, published.manifest)
		assertEquals(previous.dataset, ChartCacheSnapshot.read(published).dataset)
	}

	@Test(timeout = 30000L)
	fun invalidArchiveDoesNotReplaceCurrent() {
		val root = store()
		val source = archive()
		val previous = update(root, listOf(source))
		File(source.directory, source.descriptor.archiveReference).writeText(raw.replace("100", "101"))
		try {
			update(root, listOf(source))
			fail("Expected archive integrity failure")
		} catch (_: IOException) {}
		assertEquals(previous.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
	}
	@Test(timeout = 30000L)
	fun reusesValidatedPreviousSnapshot() {
		val root = store()
		val source = archive()
		val previous = update(root, listOf(source))
		val next = ChartCacheUpdate.updateFromPrevious(root, listOf(source), today, previous) { r, s, e, l ->
			assertEquals(previous.manifest.generationId, e)
			ChartCacheSave.save(r, s, e, l) { rr, stage, manifest, budget ->
				ChartCachePublication.publish(rr, stage, manifest, budget) {}
			}
		}
		assertEquals(previous.dataset, next.dataset)
		assertTrue(previous.directory.isDirectory)
		assertEquals(399, next.readOriginalEvent(0, 1)["eventCode"].toString().toInt())
	}

	@Test(timeout = 30000L)
	fun rejectsStaleReusedSnapshot() {
		val root = store()
		val source = archive()
		val old = update(root, listOf(source))
		val current = update(root, listOf(source))
		try {
			ChartCacheUpdate.updateFromPrevious(root, listOf(source), today, old)
			fail("Expected stale generation rejection")
		} catch (_: IOException) {}
		assertEquals(current.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
	}

	@Test(timeout = 30000L)
	fun rejectsSnapshotFromAnotherStore() {
		val root = store()
		val source = archive()
		val previous = update(root, listOf(source))
		val other = store()
		try {
			ChartCacheUpdate.updateFromPrevious(other, listOf(source), today, previous)
			fail("Expected foreign snapshot rejection")
		} catch (_: IOException) {}
		assertTrue(ChartCacheRecovery.inspect(other) is ChartCacheRecovery.Result.Missing)
	}


	@Test(timeout = 30000L)
	fun overlappingPollReplacesEntirePreviousDump() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val changed = raw.replace("100", "101")
		val fresh = PumpPayloadCapture.capture(changed.byteInputStream(), temp.newFolder(),
			"payload_0.json", "synthetic")
		val empty = PumpPayloadCapture.capture("""{"events":[]}""".byteInputStream(), temp.newFolder(),
			"payload_0.json", "second")
		val next = update(root, listOf(fresh, empty))
		assertEquals(2, next.manifest.payloads.size)
		assertEquals(1, next.dataset.cgm.size)
		assertEquals(101, next.dataset.cgm.single().value)
		assertEquals(0, next.dataset.cgm.single().source!!.payloadIndex)
		assertEquals(1, next.dataset.cgm.single().source!!.eventIndex)
		assertEquals(changed, File(next.directory, "payload_0.json").readText())
		assertEquals("""{"events":[]}""", File(next.directory, "payload_1.json").readText())
		assertEquals(100, previous.dataset.cgm.single().value)
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun completeNewDumpDoesNotRetainOldAssignmentsOrCgm() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val fresh = PumpPayloadCapture.capture("""{"events":[]}""".byteInputStream(), temp.newFolder(),
			"payload_0.json", "replacement")
		val next = update(root, listOf(fresh))
		assertTrue(next.dataset.cgm.isEmpty())
		assertEquals(listOf("replacement"), next.manifest.payloads.map { it.requestedAssignmentId })
		assertEquals(1, previous.dataset.cgm.size)
		assertTrue(previous.directory.isDirectory)
	}

	@Test(timeout = 30000L)
	fun accountBoundPublicationReopensAndRetiresPrevious() {
		val root = store()
		val binding = CacheAccountBinding.fromPumperId("synthetic-owner")
		val first = ChartCacheUpdate.updateFromPrevious(root, listOf(archive()), today, null,
			accountBinding = binding, syncDirectory = {})
		assertEquals(binding, first.manifest.accountBinding)
		assertTrue(CacheAccountBinding.matches(first.manifest, "synthetic-owner"))
		assertTrue(ChartCacheRecovery.inspectKnown(root, first) is ChartCacheRecovery.Result.Published)
		val reopened = ChartCacheSnapshot.read(ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published)
		assertEquals(first.manifest, reopened.manifest)
		val second = ChartCacheUpdate.updateFromPrevious(root, listOf(archive()), today, reopened,
			accountBinding = binding, syncDirectory = {})
		assertEquals(1, ChartCachePrune.retainCurrentOnly(root, second, syncDirectory = {}))
		assertFalse(first.directory.exists())
		assertEquals(second.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
	}

	@Test(timeout = 30000L)
	fun singleDumpCleanupResumesAndPreservesUnknownDirectories() {
		val root = store()
		val first = update(root, listOf(archive()))
		val second = update(root, listOf(archive()))
		val third = update(root, listOf(archive()))
		val unknown = File(root, "generations/" + ChartCacheManifest.newGenerationId()).apply { mkdir() }
		File(unknown, "unknown.txt").writeText("synthetic unknown")
		try {
			ChartCachePrune.retainCurrentOnly(root, third, syncDirectory = { directory ->
				if (directory == second.directory) throw IOException("Synthetic interruption")
			})
			fail("Expected interrupted cleanup")
		} catch (_: IOException) {}
		assertFalse(first.directory.exists())
		assertTrue(File(second.directory, "manifest.json").isFile)
		assertEquals(1, ChartCachePrune.retainCurrentOnly(root, third, syncDirectory = {}))
		assertFalse(second.directory.exists())
		assertEquals("synthetic unknown", File(unknown, "unknown.txt").readText())
		assertEquals(third.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
		assertEquals(0, ChartCachePrune.retainCurrentOnly(root, third, syncDirectory = {}))
		val fourth = update(root, listOf(archive()))
		assertEquals(1, ChartCachePrune.retainCurrentOnly(root, fourth, syncDirectory = {}))
		assertFalse(third.directory.exists())
		assertTrue(fourth.directory.isDirectory)
	}

	@Test(timeout = 180000L)
	fun hundredIdenticalPollsStayBounded() = repeatedPolls(false)

	@Test(timeout = 180000L)
	fun hundredDifferentOverlappingPollsStayBounded() = repeatedPolls(true)

	@Test(timeout = 180000L)
	fun hundredIdenticalPollsRetainOneDump() = repeatedPolls(false, singleDump = true)

	@Test(timeout = 180000L)
	fun hundredDifferentPollsRetainOneDump() = repeatedPolls(true, singleDump = true)

	private fun repeatedPolls(changing: Boolean, singleDump: Boolean = false) {
		val root = store()
		val limits = LegacyCacheExtractor.Limits()
		var previous: ChartCacheSnapshot? = null
		var retainedBytes: Long? = null
		repeat(100) { index ->
			val old = previous
			val value = if (changing) 100 + index else 100
			val payload = raw.replace("100", value.toString())
			val stage = java.nio.file.Files.createTempDirectory(root.toPath(), ".download-").toFile()
			try {
				val archives = PumpPayloadCapture.captureBatch(stage, listOf(
					"synthetic" to { payload.byteInputStream() },
					"empty" to { """{"events":[]}""".byteInputStream() }
				), limits)
				val current = ChartCacheUpdate.updateFromPrevious(root, archives, today, old, limits,
					disposableDownload = stage, syncDirectory = {})
				assertEquals(2, current.manifest.payloads.size)
				assertEquals(1, current.dataset.cgm.size)
				assertEquals(value, current.dataset.cgm.single().value)
				assertEquals(1, current.dataset.cgm.single().source!!.eventIndex)
				assertEquals(0, current.dataset.cgm.single().source!!.payloadIndex)
				assertEquals(payload, File(current.directory, "payload_0.json").readText())
				assertEquals("""{"events":[]}""", File(current.directory, "payload_1.json").readText())
				if (singleDump) {
					assertEquals(if (old == null) 0 else 1, ChartCachePrune.retainCurrentOnly(root, current, syncDirectory = {}))
					if (old != null) assertFalse(old.directory.exists())
					assertEquals(1, File(root, "generations").listFiles()!!.size)
				} else {
					if (old != null) {
						assertEquals(if (index >= 2) 1 else 0, ChartCachePrune.afterUpdate(root, current, old))
						assertTrue(old.directory.isDirectory)
					}
					assertEquals(minOf(index + 1, 2), File(root, "generations").listFiles()!!.size)
				}
				val bytes = File(root, "generations").walkTopDown().filter { it.isFile }.sumOf { it.length() }
				val baseline = if (singleDump) 0 else 1
				if (index == baseline) retainedBytes = bytes
				if (index > baseline) assertEquals(retainedBytes!!, bytes)
				previous = current
			} finally {
				assertTrue(stage.deleteRecursively())
			}
		}
		assertEquals(previous!!.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
	}

	@Test(timeout = 30000L)
	fun resumesInterruptedRetirementWithoutRemovingUnknownGeneration() {
		val root = store()
		val first = update(root, listOf(archive()))
		val second = update(root, listOf(archive()))
		val third = update(root, listOf(archive()))
		val unknown = File(root, "generations/" + ChartCacheManifest.newGenerationId()).apply { mkdir() }
		// Copy a plausible generation layout; its identity was never published.
		first.directory.listFiles()!!.forEach { it.copyTo(File(unknown, it.name)) }
		try {
			ChartCachePrune.resume(root, third, syncDirectory = { directory ->
				if (directory == first.directory) throw IOException("Synthetic interruption")
			})
			fail("Expected interrupted cleanup")
		} catch (_: IOException) {}
		assertTrue(File(first.directory, "manifest.json").isFile)
		assertFalse(File(first.directory, "payload_0.json").exists())
		assertEquals(1, ChartCachePrune.resume(root, third, syncDirectory = {}))
		assertFalse(first.directory.exists())
		assertTrue(second.directory.isDirectory)
		assertTrue(third.directory.isDirectory)
		assertTrue(unknown.isDirectory)
		assertEquals(0, ChartCachePrune.resume(root, third, syncDirectory = {}))
	}

	@Test(timeout = 30000L)
	fun acceptsCompleteDumpWithEarlierTimestampWithoutMergingOldEvents() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val changed = raw.replace("egvTimeStamp\":123", "egvTimeStamp\":120")
			.replace("currentGlucoseDisplayValue\":100", "currentGlucoseDisplayValue\":101")
		val fresh = PumpPayloadCapture.capture(changed.byteInputStream(), temp.newFolder(),
			"payload_0.json", "synthetic")
		val current = update(root, listOf(fresh))
		assertEquals(1, current.dataset.cgm.size)
		assertEquals(101, current.dataset.cgm.single().value)
		assertTrue(current.latestTimestamp < previous.latestTimestamp)
		assertEquals(changed, File(current.directory, "payload_0.json").readText())
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun failureOnSecondAssignmentPreservesPublishedDump() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val pointer = File(root, "current.json").readBytes()
		val stage = temp.newFolder().canonicalFile
		try {
			val batch = PumpPayloadCapture.captureBatch(stage, listOf(
				"first" to { raw.byteInputStream() },
				"second" to { throw IOException("Synthetic transport failure") }
			))
			update(root, batch)
			fail("Expected acquisition failure")
		} catch (_: IOException) {}
		assertTrue(stage.listFiles()!!.isEmpty())
		assertArrayEquals(pointer, File(root, "current.json").readBytes())
		assertEquals(previous.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
		assertEquals(1, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun rejectsMalformedSecondPayloadWithoutPublishingFirstAssignment() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val pointer = File(root, "current.json").readBytes()
		val stage = temp.newFolder().canonicalFile
		var failed = false
		try {
			val batch = PumpPayloadCapture.captureBatch(stage, listOf(
				"first" to { raw.byteInputStream() },
				"second" to { """{"events":[""".byteInputStream() }
			))
			update(root, batch)
		} catch (_: IOException) { failed = true }
		  catch (_: IllegalArgumentException) { failed = true }
		assertTrue(failed)
		assertTrue(stage.listFiles()!!.isEmpty())
		assertArrayEquals(pointer, File(root, "current.json").readBytes())
		assertEquals(previous.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun advancingWindowFiltersDerivedCgmButPreservesNewOriginalBatch() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val nextDay = today.plusDays(7)
		val current = ChartCacheUpdate.updateFromPrevious(root, listOf(archive()), nextDay,
			previous, syncDirectory = {})
		assertEquals(1, previous.dataset.cgm.size)
		assertTrue(current.dataset.cgm.isEmpty())
		assertEquals(1, current.manifest.payloads.size)
		assertEquals(2L, current.manifest.payloads.single().eventCount)
		assertEquals(raw, File(current.directory, "payload_0.json").readText())
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun historicalCaptureAndDecodeDoesNotChangeCurrentGeneration() {
		val root = store()
		val current = update(root, listOf(archive()))
		val pointer = File(root, "current.json").readBytes()
		val stage = java.nio.file.Files.createTempDirectory(root.toPath(), ".download-").toFile()
		val historical = raw.replace("100", "110")
		try {
			val batch = PumpPayloadCapture.captureBatch(stage, listOf(
				"historical" to { historical.byteInputStream() }
			))
			val dataset = PumpArchivedDataset.decodeBatch(batch)
			assertEquals(110, dataset.cgm.single().value)
			assertEquals(historical, File(stage, "payload_0.json").readText())
		} finally {
			assertTrue(stage.deleteRecursively())
		}
		assertArrayEquals(pointer, File(root, "current.json").readBytes())
		assertEquals(current.manifest, (ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published).manifest)
		assertEquals(raw, File(current.directory, "payload_0.json").readText())
		assertEquals(1, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun exportAfterReplacementContainsOnlyCurrentOriginalBatch() {
		val root = store()
		val previous = update(root, listOf(archive()))
		val changed = raw.replace("100", "101")
		val fresh = PumpPayloadCapture.capture(changed.byteInputStream(), temp.newFolder(),
			"payload_0.json", "replacement")
		val current = update(root, listOf(fresh))
		val output = java.io.ByteArrayOutputStream()
		ChartCacheExport.write(root, output)
		val entries = linkedMapOf<String, ByteArray>()
		java.util.zip.ZipInputStream(output.toByteArray().inputStream()).use { zip ->
			while (true) {
				val entry = zip.nextEntry ?: break
				entries[entry.name] = zip.readBytes()
				zip.closeEntry()
			}
		}
		val prefix = "generations/${current.manifest.generationId}/"
		assertEquals(setOf("current.json", prefix + ChartCacheManifest.MANIFEST_FILE,
			prefix + ChartCacheManifest.DATASET_FILE, prefix + "payload_0.json"), entries.keys)
		assertArrayEquals(File(root, "current.json").readBytes(), entries["current.json"]!!)
		assertArrayEquals(changed.toByteArray(), entries[prefix + "payload_0.json"]!!)
		assertTrue(entries.keys.none { it.startsWith("generations/${previous.manifest.generationId}/") })
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}
}

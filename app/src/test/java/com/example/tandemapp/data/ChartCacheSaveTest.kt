package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheSaveTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })

	private val raw = """{"events":[{"eventCode":13}],"clockChanges":null}"""
	private fun store() = temp.newFolder().canonicalFile.apply {
		assertTrue(File(this, "generations").mkdir())
	}
	private fun state(): ChartCacheMerge.State {
		val source = temp.newFolder().canonicalFile
		File(source, "payload_7.json").writeText(raw)
		val descriptor = PumpPayloadAccess.describe(source, "payload_7.json", "test", 1024)
		return ChartCacheMerge.State("synthetic", cgmDataset().copy(pumpEventsSources = emptyList()),
			listOf(ChartCacheMerge.Archive(source, descriptor)))
	}
	private fun save(root: File, state: ChartCacheMerge.State,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		expectedGenerationId: String? = (ChartCacheRecovery.inspect(root) as? ChartCacheRecovery.Result.Published)?.manifest?.generationId,
		sync: (File) -> Unit = {}) =
		ChartCacheSave.save(root, state, expectedGenerationId, limits) { r, s, m, l ->
			ChartCachePublication.publish(r, s, m, l, sync)
		}
	private fun published(root: File) =
		ChartCacheRecovery.inspect(root) as ChartCacheRecovery.Result.Published

	private fun reject(operation: () -> Unit) {
		try {
			operation()
			fail("Expected save rejection")
		} catch (expected: IOException) {
			assertNotNull(expected.message)
		}
	}

	@Test(timeout = 30000L)
	fun publishesAndReopensWithoutChangingSource() {
		val root = store()
		val state = state()
		assertEquals(ChartCachePublication.Result.COMMITTED, save(root, state))
		val snapshot = ChartCacheSnapshot.read(published(root))
		assertEquals(state.dataset, snapshot.dataset)
		assertEquals(state.latestTimestamp, snapshot.latestTimestamp)
		assertEquals(state.archives.single().descriptor.copy(archiveReference = "payload_0.json"),
			snapshot.manifest.payloads.single())
		assertEquals(raw, File(snapshot.directory, "payload_0.json").readText())
		assertEquals(raw, File(state.archives.single().directory, "payload_7.json").readText())
	}

	@Test(timeout = 30000L)
	fun datasetTimestampSurvivesReopenAndFailedPublication() {
		val root = store()
		val state = state().copy(latestTimestamp = "2026-01-01T10:00:00Z")
		save(root, state)
		assertEquals(state.latestTimestamp, ChartCacheSnapshot.read(published(root)).latestTimestamp)
		reject { save(root, state.copy(latestTimestamp = "2026-01-01T11:00:00Z")) { throw IOException("Synthetic sync failure") } }
		assertEquals(state.latestTimestamp, ChartCacheSnapshot.read(published(root)).latestTimestamp)
	}

	@Test(timeout = 30000L)
	fun replacesPointerButPreservesPreviousGeneration() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = published(root)
		save(root, state.copy(latestTimestamp = "new"))
		assertNotEquals(previous.directory, published(root).directory)
		assertEquals("new", ChartCacheSnapshot.read(published(root)).latestTimestamp)
		assertEquals("synthetic", ChartCacheSnapshot.read(previous).latestTimestamp)
	}

	@Test(timeout = 30000L)
	fun rejectsChangedArchiveAndPreservesPointer() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = published(root)
		File(state.archives.single().directory, "payload_7.json").writeText(raw.replace("13", "14"))
		reject { save(root, state) }
		assertEquals(previous, published(root))
		assertEquals(1, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun rejectsDatasetBudgetAndPreservesPointer() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = published(root)
		reject { save(root, state, LegacyCacheExtractor.Limits(maxDatasetBytes = 1)) }
		assertEquals(previous, published(root))
		assertEquals(1, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun publicationFailurePreservesPreviousPointer() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = published(root)
		reject { save(root, state) { throw IOException("Synthetic sync failure") } }
		assertEquals(previous, published(root))
	}

	@Test(timeout = 30000L)
	fun finalSyncFailureLeavesNewGenerationRecoverable() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = published(root)
		var calls = 0
		assertEquals(ChartCachePublication.Result.COMMIT_DURABILITY_UNCERTAIN,
			save(root, state.copy(latestTimestamp = "new")) {
				if (++calls == 4) throw IOException("Synthetic final sync failure")
			})
		assertEquals("new", ChartCacheSnapshot.read(published(root)).latestTimestamp)
		assertTrue(previous.directory.isDirectory)
	}

	@Test(timeout = 30000L)
	fun rejectsStaleGenerationAndPreservesCurrent() {
		val root = store()
		val state = state()
		save(root, state)
		val old = published(root).manifest.generationId
		save(root, state.copy(latestTimestamp = "new"), expectedGenerationId = old)
		val current = published(root)
		reject { save(root, state, expectedGenerationId = old) }
		reject { save(root, state, expectedGenerationId = null) }
		assertEquals(current, published(root))
		assertEquals(2, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun rejectsInvalidPointerWithoutCreatingStage() {
		val root = store()
		val pointer = File(root, ChartCacheManifest.CURRENT_FILE)
		pointer.writeText("invalid")
		reject { save(root, state(), expectedGenerationId = null) }
		assertEquals("invalid", pointer.readText())
		assertEquals(0, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun rejectsMissingExpectedGeneration() {
		val root = store()
		reject { save(root, state(), expectedGenerationId = ChartCacheManifest.newGenerationId()) }
		assertEquals(0, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun rejectsDatasetNodeBudgetAndPreservesPointer() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = published(root)
		reject { save(root, state, LegacyCacheExtractor.Limits(maxDatasetNodes = 1)) }
		assertEquals(previous, published(root))
		assertEquals(1, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun exportsOnlyCurrentGenerationWithExactBytes() {
		val root = store()
		val state = state()
		save(root, state)
		save(root, state.copy(latestTimestamp = "new"))
		val current = published(root)
		val bytes = java.io.ByteArrayOutputStream()
		ChartCacheExport.write(root, bytes)
		val entries = linkedMapOf<String, ByteArray>()
		java.util.zip.ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
			while (true) {
				val entry = zip.nextEntry ?: break
				assertNull(entries.put(entry.name, zip.readBytes()))
				zip.closeEntry()
			}
		}
		val prefix = "generations/${current.manifest.generationId}/"
		assertEquals(setOf("current.json", prefix + "manifest.json", prefix + "dataset.json",
			prefix + "payload_0.json"), entries.keys)
		for ((name, data) in entries) assertArrayEquals(File(root, name).readBytes(), data)
		assertEquals(current, published(root))
		assertEquals(2, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun rejectsCorruptCacheBeforeExport() {
		val root = store()
		save(root, state())
		File(published(root).directory, "payload_0.json").appendText("corrupt")
		val bytes = java.io.ByteArrayOutputStream()
		reject { ChartCacheExport.write(root, bytes) }
		assertEquals(0, bytes.size())
	}

	@Test(timeout = 30000L)
	fun prunePreservesCurrentAndExactPrevious() {
		val root = store()
		val state = state()
		save(root, state)
		val oldest = published(root)
		save(root, state.copy(latestTimestamp = "second"))
		val previous = ChartCacheSnapshot.read(published(root))
		save(root, state.copy(latestTimestamp = "third"))
		val current = ChartCacheSnapshot.read(published(root))
		val unknown = File(root, "generations/.stage-unknown").apply { mkdir() }
		assertEquals(1, ChartCachePrune.afterUpdate(root, current, previous))
		assertFalse(oldest.directory.exists())
		assertTrue(unknown.isDirectory)
		assertTrue(previous.directory.isDirectory)
		assertEquals(current.manifest, published(root).manifest)
		assertEquals(raw, File(current.directory, "payload_0.json").readText())
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun pruneRejectsCorruptPreviousWithoutRemovingOldest() {
		val root = store()
		val state = state()
		save(root, state)
		val oldest = published(root)
		save(root, state.copy(latestTimestamp = "second"))
		val previous = ChartCacheSnapshot.read(published(root))
		save(root, state.copy(latestTimestamp = "third"))
		val current = ChartCacheSnapshot.read(published(root))
		File(previous.directory, "payload_0.json").appendText("corrupt")
		reject { ChartCachePrune.afterUpdate(root, current, previous) }
		assertTrue(oldest.directory.isDirectory)
		assertEquals(current.manifest, published(root).manifest)
	}

	@Test(timeout = 30000L)
	fun pruneRejectsStaleCurrentWithoutRemovingGenerations() {
		val root = store()
		val state = state()
		save(root, state)
		val previous = ChartCacheSnapshot.read(published(root))
		save(root, state.copy(latestTimestamp = "second"))
		val stale = ChartCacheSnapshot.read(published(root))
		save(root, state.copy(latestTimestamp = "third"))
		reject { ChartCachePrune.afterUpdate(root, stale, previous) }
		assertEquals(3, File(root, "generations").listFiles()!!.size)
	}

	@Test(timeout = 30000L)
	fun pruneRejectsConcurrentWriterWithoutDeletingAnyGeneration() {
		val root = store()
		val state = state()
		save(root, state)
		save(root, state.copy(latestTimestamp = "second"))
		val previous = ChartCacheSnapshot.read(published(root))
		save(root, state.copy(latestTimestamp = "third"))
		val current = ChartCacheSnapshot.read(published(root))
		val entered = java.util.concurrent.CountDownLatch(1)
		val release = java.util.concurrent.CountDownLatch(1)
		val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
		try {
			val writer = executor.submit {
				ChartCacheTransaction.withWriter(root) {
					entered.countDown()
					check(release.await(10, java.util.concurrent.TimeUnit.SECONDS))
				}
			}
			assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
			reject { ChartCachePrune.afterUpdate(root, current, previous) }
			assertEquals(3, File(root, "generations").listFiles()!!.size)
			release.countDown()
			writer.get(10, java.util.concurrent.TimeUnit.SECONDS)
			assertEquals(1, ChartCachePrune.afterUpdate(root, current, previous))
		} finally {
			release.countDown()
			executor.shutdownNow()
		}
	}

	@Test(timeout = 30000L)
	fun snapshotByteCheckRejectsSameLengthPayloadMutation() {
		val root = store()
		save(root, state())
		val snapshot = ChartCacheSnapshot.read(published(root))
		ChartCacheManifestFiles.verifySnapshotBytes(snapshot)
		val payload = File(snapshot.directory, "payload_0.json")
		val length = payload.length()
		payload.writeText(raw.replace("13", "14"))
		assertEquals(length, payload.length())
		reject { ChartCacheManifestFiles.verifySnapshotBytes(snapshot) }
	}

	@Test(timeout = 30000L)
	fun snapshotByteCheckRejectsSameLengthDatasetMutation() {
		val root = store()
		save(root, state())
		val snapshot = ChartCacheSnapshot.read(published(root))
		val dataset = File(snapshot.directory, "dataset.json")
		val bytes = dataset.readBytes()
		bytes[0] = '['.code.toByte()
		dataset.writeBytes(bytes)
		reject { ChartCacheManifestFiles.verifySnapshotBytes(snapshot) }
	}

	private fun disposableState(root: File): Pair<File, ChartCacheMerge.State> {
		val stage = java.nio.file.Files.createTempDirectory(root.toPath(), ".download-").toFile()
		val original = state()
		val archive = original.archives.single()
		File(archive.directory, archive.descriptor.archiveReference)
			.copyTo(File(stage, archive.descriptor.archiveReference))
		return stage to original.copy(archives = listOf(archive.copy(directory = stage)))
	}

	@Test(timeout = 30000L)
	fun productionSaveTransfersDisposableArchiveAndPreservesPrevious() {
		val root = store()
		save(root, state())
		val previous = ChartCacheSnapshot.read(published(root))
		val (stage, fresh) = disposableState(root)
		val limits = LegacyCacheExtractor.Limits()
		val committed = ChartCacheSave.saveKnown(root, fresh, previous, limits, stage) {}
		assertFalse(File(stage, "payload_7.json").exists())
		val current = ChartCacheRecovery.inspectCommitted(root, committed, limits)
		assertTrue(current is ChartCacheRecovery.Result.Published)
		assertEquals(committed, published(root).manifest)
		assertEquals(raw, File(published(root).directory, "payload_0.json").readText())
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
		assertFalse(java.nio.file.Files.isSameFile(
			File(previous.directory, "payload_0.json").toPath(),
			File(published(root).directory, "payload_0.json").toPath()))
	}

	@Test(timeout = 30000L)
	fun productionSaveRejectsCorruptDisposableArchiveAndPreservesPointer() {
		val root = store()
		save(root, state())
		val previous = ChartCacheSnapshot.read(published(root))
		val (stage, fresh) = disposableState(root)
		File(stage, "payload_7.json").writeText(raw.replace("13", "14"))
		reject { ChartCacheSave.saveKnown(root, fresh, previous, LegacyCacheExtractor.Limits(), stage) {} }
		assertEquals(previous.manifest, published(root).manifest)
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun productionSaveRejectsPublishedDirectoryAsDisposable() {
		val root = store()
		save(root, state())
		val previous = ChartCacheSnapshot.read(published(root))
		reject { ChartCacheSave.saveKnown(root, ChartCacheMerge.fromSnapshot(previous),
			previous, LegacyCacheExtractor.Limits(), previous.directory) {} }
		assertEquals(previous.manifest, published(root).manifest)
		assertEquals(raw, File(previous.directory, "payload_0.json").readText())
	}

	@Test(timeout = 30000L)
	fun productionSaveRejectsForgedClockMetadata() {
		val root = store()
		save(root, state())
		val previous = ChartCacheSnapshot.read(published(root))
		val (stage, fresh) = disposableState(root)
		val archive = fresh.archives.single()
		val d = archive.descriptor
		val forged = PumpPayloadDescriptor.create(d.requestedAssignmentId, d.archiveReference,
			kotlinx.serialization.json.JsonPrimitive(42), d.eventCount, d.archiveBytes, d.sha256)
		reject { ChartCacheSave.saveKnown(root, fresh.copy(archives = listOf(archive.copy(descriptor = forged))),
			previous, LegacyCacheExtractor.Limits(), stage) {} }
		assertEquals(previous.manifest, published(root).manifest)
	}

	@Test(timeout = 30000L)
	fun pendingRetirementBlocksRepeatedSaveBeforeCreatingStage() {
		val root = store()
		val state = state()
		save(root, state)
		save(root, state.copy(latestTimestamp = "second"))
		val previous = ChartCacheSnapshot.read(published(root))
		save(root, state.copy(latestTimestamp = "third"))
		val current = ChartCacheSnapshot.read(published(root))
		val generations = File(root, "generations")
		val names = generations.list()!!.toSet()
		val pointer = File(root, "current.json").readBytes()
		repeat(3) {
			reject { save(root, state) }
			assertEquals(names, generations.list()!!.toSet())
			assertArrayEquals(pointer, File(root, "current.json").readBytes())
		}
		assertEquals(1, ChartCachePrune.afterUpdate(root, current, previous))
		assertEquals(ChartCachePublication.Result.COMMITTED, save(root, state))
	}

	@Test(timeout = 30000L)
	fun aggregateBudgetRejectsSaveWithoutCreatingStageOrChangingPointer() {
		val root = store()
		val state = state()
		save(root, state)
		val limits = LegacyCacheExtractor.Limits(maxOutputBytes = 1024L * 1024,
			maxDatasetBytes = 1024L * 1024, reserveDiskBytes = 0L)
		val generations = File(root, "generations")
		val names = generations.list()!!.toSet()
		val pointer = File(root, "current.json").readBytes()
		val orphan = File(root, "interrupted")
		val bytes = ChartCacheDiskBudget.remaining(root, limits) - 1L
		java.io.RandomAccessFile(orphan, "rw").use { it.setLength(bytes) }
		reject { save(root, state, limits) }
		assertEquals(names, generations.list()!!.toSet())
		assertArrayEquals(pointer, File(root, "current.json").readBytes())
		assertEquals(bytes, orphan.length())
	}

}

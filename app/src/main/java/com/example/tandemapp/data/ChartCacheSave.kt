package com.example.tandemapp.data

import com.example.tandemapp.model.DayDataset
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream

/** Publishes a merge plan. Caller pins all source archives; expected generation is checked under the writer lock. */
internal object ChartCacheSave {
	@Serializable
	private data class Envelope(val latestTimestamp: String, val dataset: DayDataset)

	fun saveKnown(store: File, state: ChartCacheMerge.State,
		previous: ChartCacheSnapshot?, limits: LegacyCacheExtractor.Limits,
		disposableDownload: File? = null,
		accountBinding: String? = null, syncDirectory: ((File) -> Unit)? = null): ChartCacheManifest {
		var committed: ChartCacheManifest? = null
		val result = saveInternal(store, state, previous?.manifest?.generationId, limits, previous, combineValidation = true, disposableDownload = disposableDownload, accountBinding = accountBinding) { root, stage, manifest, budget ->
			val publication = if (syncDirectory == null)
				ChartCachePublication.publishWithCgm(root, stage, manifest, budget, state.dataset.cgm)
			else ChartCachePublication.publishWithCgm(root, stage, manifest, budget, state.dataset.cgm, syncDirectory)
			if (publication == ChartCachePublication.Result.COMMITTED) committed = manifest
			publication
		}
		if (result != ChartCachePublication.Result.COMMITTED)
			throw IOException("Publication durability uncertain")
		return committed ?: throw IOException("Committed manifest unavailable")
	}

	fun save(store: File, state: ChartCacheMerge.State,
		expectedGenerationId: String?,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		knownPrevious: ChartCacheSnapshot? = null,
		publish: (File, File, ChartCacheManifest, LegacyCacheExtractor.Limits) -> ChartCachePublication.Result =
			{ root, stage, manifest, budget -> ChartCachePublication.publish(root, stage, manifest, budget) }
	): ChartCachePublication.Result =
		saveInternal(store, state, expectedGenerationId, limits, knownPrevious, false, null, null, publish)

	@OptIn(ExperimentalSerializationApi::class)
	private fun saveInternal(store: File, state: ChartCacheMerge.State,
		expectedGenerationId: String?, limits: LegacyCacheExtractor.Limits,
		knownPrevious: ChartCacheSnapshot?, combineValidation: Boolean,
		disposableDownload: File?,
		accountBinding: String?,
		publish: (File, File, ChartCacheManifest, LegacyCacheExtractor.Limits) -> ChartCachePublication.Result
	): ChartCachePublication.Result = ChartCacheTransaction.withWriter(store) { root ->
		when (val current = StartupMemoryProfiler.measure("save_previous_check") { if (knownPrevious != null) {
				if (knownPrevious.manifest.generationId != expectedGenerationId)
					throw IOException("Snapshot identity mismatch")
				ChartCacheRecovery.inspectKnown(root, knownPrevious, limits)
			} else ChartCacheRecovery.inspect(root)
		}) {
			ChartCacheRecovery.Result.Invalid -> throw IOException("Invalid current generation")
			ChartCacheRecovery.Result.Missing -> if (expectedGenerationId != null || knownPrevious != null)
				throw IOException("Stale generation")
			is ChartCacheRecovery.Result.Published -> if (current.manifest.generationId != expectedGenerationId)
				throw IOException("Stale generation")
		}
		if (state.dataset.pumpEventsSources.isNotEmpty() ||
			state.dataset.cgm.size > limits.maxCgmPoints || state.archives.size > limits.maxSources)
			throw IOException("Invalid save state")
		val disposable = disposableDownload?.let {
			val directory = it.canonicalFile
			if (directory != it.absoluteFile || directory.parentFile != root ||
				!directory.name.startsWith(".download-") || !directory.isDirectory)
				throw IOException("Invalid disposable download directory")
			directory
		}
		val generations = File(root, "generations")
		if (!generations.isDirectory || generations.canonicalFile != generations)
			throw IOException("Generation directory unavailable")
		// Reject outstanding retirement before creating any new stage.
		ChartCachePublication.checkRetirement(root)
		// Reserve the actual archive copy fallback and bounded derived metadata.
		val archiveBytes = state.archives.sumOf { it.descriptor.archiveBytes }
		if (archiveBytes < 0L || archiveBytes > limits.maxOutputBytes)
			throw IOException("Archive budget exceeded")
		ChartCacheDiskBudget.requireSpace(root, limits,
			archiveBytes + minOf(limits.maxDatasetBytes, limits.maxOutputBytes - archiveBytes) +
				ChartCacheManifestPersistence.MAX_MANIFEST_BYTES +
				ChartCacheManifestPersistence.MAX_CURRENT_BYTES)
		val id = ChartCacheManifest.newGenerationId()
		val stage = File(generations, ".stage-$id")
		if (!stage.mkdir()) throw IOException("Cannot create staging directory")
		var publishing = false
		try {
			var remaining = limits.maxOutputBytes
			val descriptors = StartupMemoryProfiler.measure("save_payload_copy") {
			state.archives.mapIndexed { index, archive ->
				val descriptor = archive.descriptor
				val size = descriptor.archiveBytes
				if (size !in 1..limits.maxPayloadBytes || size > remaining)
					throw IOException("Archive budget exceeded")
				val source = ChartCacheManifestFiles.resolve(archive.directory, descriptor.archiveReference)
				val reference = "payload_${index}.json"
				val target = File(stage, reference)
				// Only the explicitly owned, single-use download stage may be consumed.
				// All previously published archives remain physically independent.
				val canMove = disposable != null && archive.directory.canonicalFile == disposable &&
					state.archives.count { it.directory.canonicalFile == disposable &&
						it.descriptor.archiveReference == descriptor.archiveReference } == 1
				val moved = if (canMove) {
					try {
						java.nio.file.Files.move(source.toPath(), target.toPath(),
							java.nio.file.StandardCopyOption.ATOMIC_MOVE)
						true
					} catch (_: java.nio.file.AtomicMoveNotSupportedException) {
						false
					}
				} else false
				if (moved) {
					val fingerprint = ChartCacheManifestFiles.fingerprint(target, size)
					if (fingerprint.archiveBytes != size || fingerprint.sha256 != descriptor.sha256)
						throw IOException("Moved archive integrity mismatch")
				} else {
					if (stage.usableSpace - limits.reserveDiskBytes < size)
						throw IOException("Archive disk budget exceeded")
					val copied = source.inputStream().buffered().use {
						PumpPayloadArchive.archive(it, target, size)
					}
					if (copied.bytes != size || copied.sha256 != descriptor.sha256)
						throw IOException("Archive integrity mismatch")
				}
				remaining -= size
				descriptor.copy(archiveReference = reference)
			}
			}
			if (!combineValidation) StartupMemoryProfiler.measure("save_cgm_validate") {
				LegacyCgmValidator.validate(stage, descriptors, state.dataset.cgm, limits.maxCgmPoints)
			}
			var datasetRemaining = minOf(remaining, limits.maxDatasetBytes)
			StartupMemoryProfiler.measure("save_dataset_write") {
			File(stage, ChartCacheManifest.DATASET_FILE).outputStream().use { file ->
				val bounded = object : OutputStream() {
					override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
					override fun write(bytes: ByteArray, offset: Int, length: Int) {
						if (length.toLong() > datasetRemaining ||
							stage.usableSpace - limits.reserveDiskBytes < length.toLong())
							throw IOException("Dataset budget exceeded")
						file.write(bytes, offset, length)
						datasetRemaining -= length.toLong()
					}
				}
				val buffered = bounded.buffered()
				Json.encodeToStream(Envelope(state.latestTimestamp, state.dataset), buffered)
				buffered.flush()
				file.fd.sync()
			}
			}
			StartupMemoryProfiler.measure("save_dataset_validate") {
				LegacyCacheExtractor.validateDataset(File(stage, ChartCacheManifest.DATASET_FILE), limits)
			}
			val manifest = StartupMemoryProfiler.measure("save_manifest_build") { ChartCacheManifestFiles.build(stage, id, descriptors, limits).copy(accountBinding = accountBinding) }
			publishing = true
			StartupMemoryProfiler.measure("save_publish") { publish(root, stage, manifest, limits) }
		} finally {
			// Once publication starts, leave ambiguous staging/generations for recovery.
			if (!publishing && !stage.deleteRecursively())
				throw IOException("Cannot clean incomplete staging")
		}
	}
}

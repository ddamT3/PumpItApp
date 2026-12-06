package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Builds metadata from exclusively owned, validated staging. Does not publish or write files. */
internal object ChartCacheManifestFiles {
	fun build(directory: File, generationId: String, descriptors: List<PumpPayloadDescriptor>,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()): ChartCacheManifest {
		require(ChartCacheManifest.isGenerationId(generationId))
		require(descriptors.size <= limits.maxSources)
		val dataset = fingerprint(resolve(directory, ChartCacheManifest.DATASET_FILE), limits.maxDatasetBytes)
		var remaining = limits.maxOutputBytes - dataset.archiveBytes
		if (remaining < 0) throw IOException("Aggregate archive limit exceeded")
		for ((index, descriptor) in descriptors.withIndex()) {
			if (descriptor.archiveReference != "payload_${index}.json")
				throw IOException("Invalid archive reference")
			val file = resolve(directory, descriptor.archiveReference)
			if (descriptor.archiveBytes !in 1..limits.maxPayloadBytes ||
				file.length() != descriptor.archiveBytes)
				throw IOException("Invalid archive size")
			if (descriptor.archiveBytes > remaining)
				throw IOException("Aggregate archive limit exceeded")
			remaining -= descriptor.archiveBytes
		}
		return ChartCacheManifest(ChartCacheManifest.SCHEMA_VERSION, generationId, dataset, descriptors.toList())
	}

	/** Verify an immutable generation against trusted, already bounded manifest metadata. */
	fun validate(directory: File, manifest: ChartCacheManifest, expectedGenerationId: String,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		cgmPoints: List<com.example.tandemapp.model.CgmPoint>? = null) {
		if (manifest.generationId != expectedGenerationId)
			throw IOException("Generation identity mismatch")
		// Reapply structural checks even if a caller supplied a mutable list.
		val expected = manifest.copy(payloads = manifest.payloads.toList())
		val actual = build(directory, expectedGenerationId, expected.payloads, limits)
		if (actual.dataset != expected.dataset)
			throw IOException("Dataset integrity mismatch")
		var metadataRemaining = limits.maxRetainedMetadataBytes
		for (descriptor in expected.payloads) {
			val assignment = descriptor.requestedAssignmentId
			if ((assignment?.length ?: 0) > 4096)
				throw IOException("Assignment too long")
			val assignmentBytes = assignment?.let { PumpPayloadStreamParser.utf8ByteCount(it) } ?: 0L
			if (assignmentBytes > metadataRemaining)
				throw IOException("Aggregate metadata limit exceeded")
			metadataRemaining -= assignmentBytes
			descriptor.clockChanges?.let {
				metadataRemaining -= PumpPayloadStreamParser.serializedUtf8ByteCount(it, metadataRemaining)
			}
			if (cgmPoints == null) {
				val scanned = PumpPayloadAccess.describe(directory, descriptor.archiveReference,
					assignment, descriptor.archiveBytes)
				if (scanned != descriptor)
					throw IOException("Payload descriptor integrity mismatch")
			}
		}
		if (cgmPoints != null) {
			StartupMemoryProfiler.measure("save_cgm_validate") {
				LegacyCgmValidator.validate(directory, expected.payloads, cgmPoints, limits.maxCgmPoints)
			}
		}
	}

	/** Recheck bytes against an already fully validated snapshot, not an untrusted manifest.
	 * Caller holds the repository lock and uses the same validation limits.
	 */
	fun verifySnapshotBytes(snapshot: ChartCacheSnapshot,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()) {
		val directory = snapshot.directory
		val manifest = snapshot.manifest
		if (directory.canonicalFile != directory || directory.name != manifest.generationId)
			throw IOException("Invalid snapshot directory")
		verifyManifestBytes(directory, manifest, limits)
	}

	/** Expected manifest must come from a full validation in this transaction. */
	internal fun verifyManifestBytes(directory: File, manifest: ChartCacheManifest,
		limits: LegacyCacheExtractor.Limits) {
		if (directory.canonicalFile != directory || directory.name != manifest.generationId)
			throw IOException("Invalid generation directory")
		val actual = build(directory, manifest.generationId, manifest.payloads, limits)
			.copy(accountBinding = manifest.accountBinding)
		if (actual != manifest) throw IOException("Snapshot dataset integrity mismatch")
		for (descriptor in manifest.payloads) {
			val file = resolve(directory, descriptor.archiveReference)
			val hash = fingerprint(file, limits.maxPayloadBytes)
			if (hash.archiveBytes != descriptor.archiveBytes || hash.sha256 != descriptor.sha256)
				throw IOException("Snapshot payload integrity mismatch")
		}
	}

	internal fun resolve(directory: File, name: String): File {
		require(name.matches(Regex("[a-zA-Z0-9_-]{1,100}\\.json")))
		val file = File(directory.canonicalFile, name)
		if (file.canonicalFile != file || !file.isFile)
			throw IOException("Generation file unavailable")
		return file
	}

	internal fun fingerprint(file: File, maxBytes: Long): ChartCacheManifest.DatasetArchive {
		require(maxBytes > 0)
		val size = file.length()
		if (!file.isFile || size !in 1..maxBytes) throw IOException("Invalid fingerprint file size")
		val digest = MessageDigest.getInstance("SHA-256")
		val buffer = ByteArray(64 * 1024)
		var remaining = size
		file.inputStream().use { input ->
			while (remaining > 0) {
				val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
				if (count <= 0) throw IOException("Incomplete fingerprint read")
				digest.update(buffer, 0, count)
				remaining -= count.toLong()
			}
			if (input.read() != -1 || file.length() != size)
				throw IOException("Fingerprint file size changed")
		}
		val hash = digest.digest().joinToString("") {
			(it.toInt() and 255).toString(16).padStart(2, '0')
		}
		return ChartCacheManifest.DatasetArchive(size, hash)
	}
}

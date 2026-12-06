package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption

/** Capture into a private, exclusively owned staging directory. Caller owns the stream. */
internal object PumpPayloadCapture {
	/**
	 * Captures a bounded multi-assignment batch into an otherwise empty, caller-owned
	 * private staging directory. No pointer or legacy cache is published.
	 * The input factory is invoked only after checking the remaining byte budget.
	 */
	fun captureBatch(directory: File, assignments: List<Pair<String?, () -> InputStream>>,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()): List<ChartCacheMerge.Archive> =
		captureBatchUsing(directory, assignments.map { it.first }, limits) { index, assignment, reference, bounded ->
			assignments[index].second().use { input ->
				capture(input, directory, reference, assignment, bounded)
			}
		}

	/**
	 * The callback owns its HTTP connection and must return an archive captured
	 * inside the requested private staging directory. Never publishes a pointer.
	 */
	fun captureBatchUsing(directory: File, assignments: List<String?>,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		captureOne: (Int, String?, String, LegacyCacheExtractor.Limits) -> ChartCacheMerge.Archive
	): List<ChartCacheMerge.Archive> {
		val root = directory.canonicalFile
		if (!root.isDirectory || root.list()?.isNotEmpty() != false)
			throw IOException("Batch staging directory must be empty")
		if (assignments.size > limits.maxSources)
			throw IOException("Assignment source count limit exceeded")
		var remaining = limits.maxOutputBytes
		var remainingMetadata = limits.maxRetainedMetadataBytes
		val created = ArrayList<ChartCacheMerge.Archive>()
		try {
			assignments.forEachIndexed { index, assignment ->
				if (remaining <= 0L) throw IOException("Aggregate archive byte limit exceeded")
				val reference = "payload_${index}.json"
				val archive = try {
					captureOne(index, assignment, reference, limits.copy(maxOutputBytes = remaining))
				} catch (failure: Exception) {
					try { Files.deleteIfExists(File(root, reference).toPath()) }
					catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
					throw failure
				}
				if (archive.directory.canonicalFile != root ||
					archive.descriptor.archiveReference != reference ||
					archive.descriptor.requestedAssignmentId != assignment ||
					archive.descriptor.archiveBytes !in 1..remaining) {
					// The requested name was absent before the callback: clean only that name.
					Files.deleteIfExists(File(root, reference).toPath())
					throw IOException("Invalid staged archive")
				}
				created.add(archive)
				val assignmentBytes = assignment?.toByteArray(Charsets.UTF_8)?.size?.toLong() ?: 0L
				if (assignmentBytes > remainingMetadata) throw IOException("Aggregate metadata limit exceeded")
				remainingMetadata -= assignmentBytes
				archive.descriptor.clockChanges?.let {
					remainingMetadata -= PumpPayloadStreamParser.serializedUtf8ByteCount(it, remainingMetadata)
				}
				remaining -= archive.descriptor.archiveBytes
			}
			return created
		} catch (failure: Exception) {
			created.asReversed().forEach { archive ->
				try {
					Files.deleteIfExists(File(root, archive.descriptor.archiveReference).toPath())
				} catch (cleanup: Exception) {
					failure.addSuppressed(cleanup)
				}
			}
			throw failure
		}
	}

	fun capture(input: InputStream, directory: File, reference: String, assignment: String?,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()): ChartCacheMerge.Archive {
		require(reference.matches(Regex("[a-zA-Z0-9_-]{1,100}\\.json")))
		val root = directory.canonicalFile
		if (!root.isDirectory) throw IOException("Archive directory unavailable")
		val target = File(root, reference)
		if (!Files.notExists(target.toPath(), LinkOption.NOFOLLOW_LINKS))
			throw IOException("Archive already exists")
		val budget = minOf(limits.maxPayloadBytes, limits.maxOutputBytes,
			root.usableSpace - limits.reserveDiskBytes)
		if (budget <= 0L) throw IOException("Insufficient archive disk space")
		var complete = false
		try {
			val captured = PumpPayloadArchive.archive(input, target, budget)
			val descriptor = PumpPayloadAccess.describe(root, reference, assignment, budget)
			if (descriptor.archiveBytes != captured.bytes || descriptor.sha256 != captured.sha256)
				throw IOException("Captured archive integrity mismatch")
			complete = true
			return ChartCacheMerge.Archive(root, descriptor)
		} finally {
			if (!complete) Files.deleteIfExists(target.toPath())
		}
	}
}

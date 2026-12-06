package com.example.tandemapp.data

import com.example.tandemapp.model.DayDataset
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream

/**
 * Processed data and original archive descriptors belong to the same generation.
 * Caller must keep the recovered generation immutable and prevent its deletion.
 * Not a legacy DayDataset replacement: payload indices refer to manifest payloads.
 */
internal class ChartCacheSnapshot private constructor(
	val directory: File,
	val manifest: ChartCacheManifest,
	val latestTimestamp: String,
	val dataset: DayDataset
) {
	/** Resolve indices only within this snapshot's immutable generation. Blocking disk I/O. */
	fun readOriginalEvent(payloadIndex: Int, eventIndex: Long): kotlinx.serialization.json.JsonObject {
		val descriptor = manifest.payloads.getOrNull(payloadIndex)
			?: throw IOException("Invalid payload index")
		if (eventIndex !in 0L until descriptor.eventCount)
			throw IOException("Invalid event index")
		return PumpPayloadAccess.readEvent(directory, descriptor, eventIndex)
	}

	@Serializable
	private data class Envelope(val latestTimestamp: String, val dataset: DayDataset)

	companion object {
		@OptIn(ExperimentalSerializationApi::class)
		fun read(published: ChartCacheRecovery.Result.Published,
			limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()): ChartCacheSnapshot {
			val directory = published.directory
			val manifest = published.manifest
			val file = ChartCacheManifestFiles.resolve(directory, ChartCacheManifest.DATASET_FILE)
			if (ChartCacheManifestFiles.fingerprint(file, limits.maxDatasetBytes) != manifest.dataset)
				throw IOException("Dataset integrity mismatch")
			LegacyCacheExtractor.validateDataset(file, limits)
			val envelope = file.inputStream().buffered().use {
				Json { ignoreUnknownKeys = true }.decodeFromStream<Envelope>(it)
			}
			if (envelope.dataset.pumpEventsSources.isNotEmpty())
				throw IOException("Unexpected embedded payloads")
			if (envelope.dataset.cgm.size > limits.maxCgmPoints)
				throw IOException("CGM point limit exceeded")
			for (point in envelope.dataset.cgm) {
				val source = point.source ?: throw IOException("Missing CGM provenance")
				val descriptor = manifest.payloads.getOrNull(source.payloadIndex)
					?: throw IOException("Invalid CGM payload index")
				if (source.eventIndex.toLong() !in 0L until descriptor.eventCount)
					throw IOException("Invalid CGM event index")
			}
			return ChartCacheSnapshot(directory, manifest, envelope.latestTimestamp, envelope.dataset)
		}
	}
}

package com.example.tandemapp.data

import com.example.tandemapp.model.DayDataset
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

/** Bounded selection of events for the existing ordered extraction algorithms. */
internal object PumpArchivedDataset {
	private data class Decoded(val dataset: DayDataset, val events: Int, val bytes: Long)

	/** Enforces one selection budget across every assignment, not one per response. */
	fun decodeBatch(archives: List<ChartCacheMerge.Archive>, maxEvents: Int = 100000,
		maxSelectedBytes: Long = 16L * 1024 * 1024,
		maxCgmPoints: Int = 100000, maxDerivedPoints: Int = 200000): DayDataset {
		require(maxEvents > 0 && maxSelectedBytes > 0 && maxCgmPoints > 0 && maxDerivedPoints > 0)
		if (archives.size > LegacyCacheExtractor.Limits().maxSources)
			throw IOException("Assignment source count limit exceeded")
		var remainingEvents = maxEvents
		var remainingBytes = maxSelectedBytes
		var remainingCgm = maxCgmPoints
		var remainingDerived = maxDerivedPoints.toLong()
		val datasets = ArrayList<DayDataset>(archives.size)
		archives.forEach { archive ->
			val decoded = decodeMeasured(archive, remainingEvents, remainingBytes)
			remainingEvents -= decoded.events
			remainingBytes -= decoded.bytes
			val data = decoded.dataset
			val derived = data.cgm.size.toLong() + data.bolus.size + data.carbs.size +
				data.iob.size + data.basal.size + data.deviceStates.size + data.supplementalEvents.size
			if (data.cgm.size > remainingCgm || derived > remainingDerived)
				throw IOException("Aggregate derived dataset limit exceeded")
			remainingCgm -= data.cgm.size
			remainingDerived -= derived
			datasets.add(data)
		}
		return PumpEventsRepository().mergeArchived(datasets, archives)
	}

	fun decode(archive: ChartCacheMerge.Archive, maxEvents: Int = 100000,
		maxSelectedBytes: Long = 16L * 1024 * 1024): DayDataset {
		require(maxEvents > 0 && maxSelectedBytes > 0)
		return decodeMeasured(archive, maxEvents, maxSelectedBytes).dataset
	}

	private fun decodeMeasured(archive: ChartCacheMerge.Archive, maxEvents: Int,
		maxSelectedBytes: Long): Decoded {
		require(maxEvents >= 0 && maxSelectedBytes >= 0)
		val descriptor = archive.descriptor
		val root = archive.directory.canonicalFile
		require(descriptor.archiveReference.matches(Regex("[a-zA-Z0-9_-]{1,100}\\.json")))
		val file = File(root, descriptor.archiveReference)
		if (file.canonicalFile != file || !file.isFile || file.length() != descriptor.archiveBytes)
			throw IOException("Archive unavailable")
		val selected = ArrayList<IndexedValue<PumpEventDto>>()
		val json = Json { ignoreUnknownKeys = true }
		val digest = MessageDigest.getInstance("SHA-256")
		var remaining = maxSelectedBytes
		val result = file.inputStream().use { input ->
			PumpPayloadStreamParser.parse(DigestInputStream(input, digest), onEvent = { index, raw ->
				val event = json.decodeFromJsonElement<PumpEventDto>(raw)
				if (PumpEventsAdapter.neededForArchivedDataset(event.eventCode)) {
					if (index > Int.MAX_VALUE || selected.size >= maxEvents)
						throw IOException("Selected event count limit exceeded")
					remaining -= PumpPayloadStreamParser.serializedUtf8ByteCount(raw, remaining)
					selected.add(IndexedValue(index.toInt(), event))
				}
			})
		}
		val hash = digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
		if (hash != descriptor.sha256 || result.eventCount != descriptor.eventCount ||
			file.length() != descriptor.archiveBytes)
			throw IOException("Archive integrity mismatch")
		return Decoded(PumpEventsAdapter.decodeArchivedEvents(selected), selected.size,
			maxSelectedBytes - remaining)
	}
}

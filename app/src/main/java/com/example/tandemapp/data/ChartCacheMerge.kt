package com.example.tandemapp.data

import com.example.tandemapp.model.DayDataset
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Single-dump state and provenance validation. Archives remain immutable until a new generation is published. */
internal object ChartCacheMerge {
	data class Archive(val directory: File, val descriptor: PumpPayloadDescriptor)
	data class State(val latestTimestamp: String, val dataset: DayDataset, val archives: List<Archive>)

	fun fromSnapshot(snapshot: ChartCacheSnapshot): State =
		State(snapshot.latestTimestamp, snapshot.dataset,
			snapshot.manifest.payloads.map { Archive(snapshot.directory, it) })

	private fun validate(state: State) {
		if (state.dataset.pumpEventsSources.isNotEmpty())
			throw IOException("Unexpected embedded payloads")
		for (point in state.dataset.cgm) {
			val source = point.source ?: throw IOException("Missing CGM provenance")
			val archive = state.archives.getOrNull(source.payloadIndex)
				?: throw IOException("Invalid CGM payload index")
			if (source.eventIndex.toLong() !in 0L until archive.descriptor.eventCount)
				throw IOException("Invalid CGM event index")
		}
	}

	/** Latest complete batch only. Keep every original payload, even without CGM.
	 * Retention applies to derived series, never to the original batch or its indices.
	 */
	fun latestDump(incoming: State, today: LocalDate): State {
		validate(incoming)
		if (incoming.archives.isEmpty()) throw IOException("No archived assignments")
		return incoming.copy(dataset = ChartCacheRetention.retainWindow(incoming.dataset, today))
	}

}

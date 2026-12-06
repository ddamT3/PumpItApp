package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Non-destructive archived update. Caller owns the private download staging directory.
 * Published generations are immutable and must not be deleted while readers hold them.
 */
internal object ChartCacheUpdate {
	fun update(store: File, archives: List<ChartCacheMerge.Archive>, today: LocalDate,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		save: ((File, ChartCacheMerge.State, String?, LegacyCacheExtractor.Limits) -> ChartCachePublication.Result)? = null
	): ChartCacheSnapshot {
		val previous = when (val recovered = ChartCacheRecovery.inspect(store, limits)) {
			ChartCacheRecovery.Result.Missing -> null
			ChartCacheRecovery.Result.Invalid -> throw IOException("Invalid current generation")
			is ChartCacheRecovery.Result.Published -> ChartCacheSnapshot.read(recovered, limits)
		}
		return updateFromPrevious(store, archives, today, previous, limits, save = save)
	}

	/** The caller already validated and opened the previous snapshot. Save checks its
	 * generation identity again under the writer lock; null means no prior generation. */
	fun updateFromPrevious(store: File, archives: List<ChartCacheMerge.Archive>, today: LocalDate,
		previous: ChartCacheSnapshot?,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		disposableDownload: File? = null,
		syncDirectory: ((File) -> Unit)? = null,
		accountBinding: String? = null,
		save: ((File, ChartCacheMerge.State, String?, LegacyCacheExtractor.Limits) -> ChartCachePublication.Result)? = null
	): ChartCacheSnapshot {
		if (previous != null && previous.directory.parentFile != File(store.canonicalFile, "generations"))
			throw IOException("Snapshot belongs to another store")
		val committed = replaceAndSave(store, archives, today, previous, limits, disposableDownload, syncDirectory, accountBinding, save)
		val published = StartupMemoryProfiler.measure("archive_recovery") {
			if (committed == null) ChartCacheRecovery.inspect(store, limits)
			else ChartCacheRecovery.inspectCommitted(store, committed, limits)
		} as? ChartCacheRecovery.Result.Published
			?: throw IOException("Published generation unavailable")
		return StartupMemoryProfiler.measure("archive_snapshot_read") { ChartCacheSnapshot.read(published, limits) }
	}

	private fun replaceAndSave(store: File, archives: List<ChartCacheMerge.Archive>, today: LocalDate,
		previous: ChartCacheSnapshot?, limits: LegacyCacheExtractor.Limits,
		disposableDownload: File?,
		syncDirectory: ((File) -> Unit)?,
		accountBinding: String?,
		save: ((File, ChartCacheMerge.State, String?, LegacyCacheExtractor.Limits) -> ChartCachePublication.Result)?
	): ChartCacheManifest? {
		if (archives.isEmpty()) throw IOException("No archived assignments")
		val data = StartupMemoryProfiler.measure("archive_decode_batch") {
			PumpArchivedDataset.decodeBatch(archives, maxCgmPoints = limits.maxCgmPoints)
		}
		val timestamp = sequenceOf(
			data.cgm.asSequence().map { it.time },
			data.bolus.asSequence().map { it.time },
			data.carbs.asSequence().map { it.time },
			data.iob.asSequence().map { it.time },
			data.basal.asSequence().map { it.time },
			data.deviceStates.asSequence().map { it.time },
			data.supplementalEvents.asSequence().mapNotNull { it.time }
		).flatten().maxOrNull().orEmpty()
		val incoming = ChartCacheMerge.State(timestamp, data, archives)
		val replacement = StartupMemoryProfiler.measure("archive_merge") {
			// Previous is used only for the expected revision and recovery, never for data.
			ChartCacheMerge.latestDump(incoming, today)
		}
		return StartupMemoryProfiler.measure("archive_save") {
			if (save == null) ChartCacheSave.saveKnown(store, replacement, previous, limits, disposableDownload, accountBinding = accountBinding, syncDirectory = syncDirectory)
			else {
				if (save(store, replacement, previous?.manifest?.generationId, limits) != ChartCachePublication.Result.COMMITTED)
					throw IOException("Publication durability uncertain")
				null // Custom/test publication has no trusted manifest receipt: full recovery.
			}
		}
	}
}

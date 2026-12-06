package com.example.tandemapp.data

import android.content.Context
import com.example.tandemapp.data.ApplicationTracking.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.LocalDate

/** Private chart store. No legacy writer may run while this repository is active. */
internal class ArchivedChartRepository(context: Context) {
	private val appContext = context.applicationContext
	private val parent = appContext.filesDir
	private val limits = LegacyCacheExtractor.Limits()
	private val mutex = repositoryMutex

	private companion object { val repositoryMutex = Mutex() }

	// Only the latest processed snapshot, scoped to this repository; no raw payloads in heap.
	// All reads and writes of this field are under repositoryMutex.
	private var knownSnapshot: ChartCacheSnapshot? = null

	private fun open(store: File): ChartCacheStartup.Result {
		val known = knownSnapshot
		knownSnapshot = null
		if (known != null) {
			val verified = ChartCacheRecovery.inspectKnown(store, known, limits)
			if (verified is ChartCacheRecovery.Result.Published) {
				// Reload the processed dataset from verified bytes rather than reuse mutable lists.
				val snapshot = ChartCacheSnapshot.read(verified, limits)
				knownSnapshot = snapshot
				return ChartCacheStartup.Result.Ready(snapshot)
			}
			// Unexpected change requires full recovery; never trust a stale cached snapshot.
		}
		val opened = ChartCacheStartup.open(store, limits)
		knownSnapshot = (opened as? ChartCacheStartup.Result.Ready)?.snapshot
		return opened
	}

	suspend fun <T> read(consume: suspend (ChartCacheStartup.Result) -> T): T = withContext(Dispatchers.IO) {
		mutex.withLock {
			val operation = ApplicationTracking.nextOperation()
			ApplicationTracking.record(Event.CACHE_OPEN_START, operation)
			val result = try {
				StartupMemoryProfiler.measure("archive_startup_read") { open(ChartCacheStore.prepare(parent)) }
			} catch (cancelled: kotlinx.coroutines.CancellationException) {
				throw cancelled
			} catch (error: Exception) {
				ApplicationTracking.record(ApplicationTracking.failureCategory(error), operation)
				throw error
			}
			if (result == ChartCacheStartup.Result.RecoveryRequired) ApplicationTracking.record(Event.CACHE_RECOVERY_REQUIRED, operation)
			if (result is ChartCacheStartup.Result.Ready) {
				ApplicationTracking.record(Event.PRUNE_START, operation)
				try {
					ChartCachePrune.retainCurrentOnly(ChartCacheStore.prepare(parent), result.snapshot, limits)
					ApplicationTracking.record(Event.PRUNE_END, operation)
				} catch (error: Exception) {
					if (error is kotlinx.coroutines.CancellationException) throw error
					ApplicationTracking.record(Event.PRUNE_DEFERRED, operation)
				}
			}
			ApplicationTracking.record(Event.CACHE_OPEN_END, operation)
			consume(result)
		}
	}

	/** Explicit export of current cache, never migrates or downloads. */
	suspend fun exportCurrent(pumperId: String): String = withContext(Dispatchers.IO) {
		mutex.withLock {
			val store = File(parent, "chart-cache-v1")
			PublicDownloads.write(appContext, "chart_cache.zip", "application/zip") { output ->
				ChartCacheExport.write(store, output, limits, pumperId)
			}
		}
	}

	/** Current update is committed before scoped consumption; retention runs only after consumption. */
	suspend fun <T> update(auth: TandemAuthContext, request: HistoryRequest,
		operation: Long = ApplicationTracking.nextOperation(),
		consume: suspend (ChartCacheMerge.State) -> T): T =
		withContext(Dispatchers.IO) {
			mutex.withLock {
				require(request.current)
				val store = ChartCacheStore.prepare(parent)
				ApplicationTracking.record(Event.CACHE_OPEN_START, operation)
				val previous = when (val opened = StartupMemoryProfiler.measure("archive_previous_open") { open(store) }) {
					is ChartCacheStartup.Result.Ready -> opened.snapshot
					ChartCacheStartup.Result.Unavailable -> null
					ChartCacheStartup.Result.RecoveryRequired -> {
						ApplicationTracking.record(Event.CACHE_RECOVERY_REQUIRED, operation)
						throw IOException("Chart cache recovery required")
					}
				}
				ApplicationTracking.record(Event.CACHE_OPEN_END, operation)
				if (previous != null) {
					ApplicationTracking.record(Event.PRUNE_START, operation)
					StartupMemoryProfiler.measure("archive_prune") { ChartCachePrune.retainCurrentOnly(store, previous, limits) }
					ApplicationTracking.record(Event.PRUNE_END, operation)
				}
				ApplicationTracking.record(Event.CACHE_BUDGET_START, operation)
				val captureLimits = ChartCacheDiskBudget.captureLimits(store, limits, publish = true)
				ApplicationTracking.record(Event.CACHE_BUDGET_READY, operation, captureLimits.maxOutputBytes)
				ApplicationTracking.record(Event.CACHE_SPACE_AVAILABLE, operation, store.usableSpace)
				val stage = Files.createTempDirectory(store.toPath(), ".download-").toFile()
				try {
					ApplicationTracking.record(Event.DOWNLOAD_START, operation)
				val archives = StartupMemoryProfiler.measure("archive_batch_capture") {
					PumpEventsRepository().downloadArchivedAssignments(auth, request.selectedDate, stage, captureLimits, request.window, operation)
				}
					ApplicationTracking.record(Event.DOWNLOAD_END, operation)
					ApplicationTracking.record(Event.DOWNLOAD_BYTES, operation, archives.sumOf { it.descriptor.archiveBytes })
					val payloadBytes = archives.sumOf { it.descriptor.archiveBytes }
					ChartCacheDiskBudget.requireSpace(store, limits,
						payloadBytes + limits.maxDatasetBytes +
							ChartCacheManifestPersistence.MAX_MANIFEST_BYTES +
							ChartCacheManifestPersistence.MAX_CURRENT_BYTES)
					knownSnapshot = null // Publication may fail after pointer replacement.
					ApplicationTracking.record(Event.PUBLISH_START, operation)
					val current = ChartCacheUpdate.updateFromPrevious(store, archives, request.today, previous, limits,
						disposableDownload = stage, accountBinding = CacheAccountBinding.fromPumperId(auth.pumperId))
					ApplicationTracking.record(Event.PUBLISH_END, operation)
					knownSnapshot = current
					ApplicationTracking.record(Event.CONSUME_START, operation)
					val result = consume(ChartCacheMerge.fromSnapshot(current))
					ApplicationTracking.record(Event.CONSUME_END, operation)
					if (previous != null) {
						try {
							ApplicationTracking.record(Event.PRUNE_START, operation)
							StartupMemoryProfiler.measure("archive_prune") {
								ChartCachePrune.retainCurrentOnly(store, current, limits)
							}
							ApplicationTracking.record(Event.PRUNE_END, operation)
						} catch (_: IOException) {
							ApplicationTracking.record(Event.PRUNE_DEFERRED, operation)
							android.util.Log.w("TandemStartupPerf", "archive prune deferred")
						} catch (_: IllegalArgumentException) {
							ApplicationTracking.record(Event.PRUNE_DEFERRED, operation)
							android.util.Log.w("TandemStartupPerf", "archive prune deferred")
						} catch (_: SecurityException) {
							ApplicationTracking.record(Event.PRUNE_DEFERRED, operation)
							android.util.Log.w("TandemStartupPerf", "archive prune deferred")
						}
					}
					result
				} finally {
					// Only the exclusively owned download stage; published generations and legacy are untouched.
					ApplicationTracking.record(Event.STAGING_CLEANUP_START, operation)
					if (!stage.deleteRecursively()) {
						ApplicationTracking.record(Event.STAGING_CLEANUP_FAILURE, operation)
						throw IOException("Download staging cleanup failed")
					}
					ApplicationTracking.record(Event.STAGING_CLEANUP_END, operation)
				}
			}
		}

	/** Historical/auxiliary requests never change the current pointer.
	 * The callback must consume the state before its private archives are removed.
	 */
	suspend fun <T> historical(auth: TandemAuthContext, request: HistoryRequest,
		operation: Long = ApplicationTracking.nextOperation(),
		consume: suspend (ChartCacheMerge.State) -> T): T = withContext(Dispatchers.IO) {
		mutex.withLock {
			val store = ChartCacheStore.prepare(parent)
			require(!request.current)
			ApplicationTracking.record(Event.CACHE_BUDGET_START, operation)
				val captureLimits = ChartCacheDiskBudget.captureLimits(store, limits, publish = false)
			ApplicationTracking.record(Event.CACHE_BUDGET_READY, operation, captureLimits.maxOutputBytes)
				ApplicationTracking.record(Event.CACHE_SPACE_AVAILABLE, operation, store.usableSpace)
				val stage = Files.createTempDirectory(store.toPath(), ".download-").toFile()
			try {
				ApplicationTracking.record(Event.DOWNLOAD_START, operation)
					val archives = StartupMemoryProfiler.measure("archive_batch_capture") {
					PumpEventsRepository().downloadArchivedAssignments(auth, request.selectedDate, stage, captureLimits, request.window, operation)
				}
				ApplicationTracking.record(Event.DOWNLOAD_END, operation)
					ApplicationTracking.record(Event.DOWNLOAD_BYTES, operation, archives.sumOf { it.descriptor.archiveBytes })
				ApplicationTracking.record(Event.HISTORICAL_DECODE_START, operation)
				val dataset = StartupMemoryProfiler.measure("archive_historical_decode") {
					PumpArchivedDataset.decodeBatch(archives, maxCgmPoints = limits.maxCgmPoints)
				}
				ApplicationTracking.record(Event.HISTORICAL_DECODE_END, operation)
				ApplicationTracking.record(Event.CONSUME_START, operation)
				consume(ChartCacheMerge.State("", dataset, archives)).also {
					ApplicationTracking.record(Event.CONSUME_END, operation)
				}
			} finally {
				ApplicationTracking.record(Event.STAGING_CLEANUP_START, operation)
					if (!stage.deleteRecursively()) {
						ApplicationTracking.record(Event.STAGING_CLEANUP_FAILURE, operation)
						throw IOException("Download staging cleanup failed")
					}
					ApplicationTracking.record(Event.STAGING_CLEANUP_END, operation)
			}
		}
	}
}

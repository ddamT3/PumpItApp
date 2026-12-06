package com.example.tandemapp.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.tandemapp.model.DayDataset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

sealed interface LiveHistoryResult {
	data class Success(val dataset: DayDataset, val publishedCurrent: Boolean = false, val latestTimestamp: String? = null) : LiveHistoryResult
	data class AuthenticationFailure(val message: String?) : LiveHistoryResult
	data class DataFailure(val message: String?) : LiveHistoryResult
}

class EmbeddedTandemRepository(
	private val context: Context,
	private val onAuthentication: suspend (String, String, TandemAuthContextResult) -> Unit = { _, _, _ -> }
) {

	private val tag = "EmbeddedTandemRepo"
	private val authProvider: TandemAuthProvider = KotlinTandemAuthProvider()

	suspend fun loadLiveHistory(username: String, password: String, selectedDate: LocalDate? = null): LiveHistoryResult = withContext(Dispatchers.IO) {
		val loadStarted = SystemClock.elapsedRealtime()
		Log.i("TandemStartupPerf", "live history auth start elapsedRealtimeMs=$loadStarted")
		val auth = when (val result = getAuthenticatedContext(username, password)) {
			is TandemAuthContextResult.Success -> result.context
			is TandemAuthContextResult.Failure -> {
				Log.i("TandemStartupPerf", "live history auth failed elapsedMs=${SystemClock.elapsedRealtime() - loadStarted}")
				return@withContext LiveHistoryResult.AuthenticationFailure(result.message)
			}
		}
		Log.i("TandemStartupPerf", "live history auth end elapsedRealtimeMs=${SystemClock.elapsedRealtime()} elapsedMs=${SystemClock.elapsedRealtime() - loadStarted}")
		return@withContext try {
			Log.d(tag, "Kotlin pump-event pipeline selectedDate=$selectedDate")
			LiveHistoryResult.Success(PumpEventsRepository().load(auth, selectedDate))
		} catch (e: Exception) {
			Log.e(tag, "Errore caricamento pump-event Kotlin", e)
			LiveHistoryResult.DataFailure(e.message)
		} finally {
			Log.i("TandemStartupPerf", "live history end elapsedRealtimeMs=${SystemClock.elapsedRealtime()} elapsedMs=${SystemClock.elapsedRealtime() - loadStarted}")
		}
	}


	/** Archived path: authentication failures and data failures remain distinct.
	 * Consumption of historical data occurs before its temporary archives are released.
	 */
	internal suspend fun loadArchivedHistory(
		username: String, password: String, request: HistoryRequest,
		repository: ArchivedChartRepository,
		operation: Long = ApplicationTracking.nextOperation(),
		consume: suspend (ChartCacheMerge.State) -> Unit
	): LiveHistoryResult = withContext(Dispatchers.IO) {
		ApplicationTracking.record(ApplicationTracking.Event.HISTORY_REQUEST_READY, operation)
		val current = request.current
		val phase = StartupMemoryProfiler.beginPhase(if (current) "archive_request_current" else "archive_request_historical")
		var outcome = "cancelled"
		try {
			ApplicationTracking.record(ApplicationTracking.Event.AUTH_START, operation)
			val auth = when (val result = StartupMemoryProfiler.measure("archive_authentication") {
				getAuthenticatedContext(username, password)
			}) {
				is TandemAuthContextResult.Success -> result.context
				is TandemAuthContextResult.Failure -> {
					ApplicationTracking.record(ApplicationTracking.Event.AUTH_FAILURE, operation)
					outcome = "auth_failure"
					return@withContext LiveHistoryResult.AuthenticationFailure(result.message)
				}
			}
			ApplicationTracking.record(ApplicationTracking.Event.AUTH_SUCCESS, operation)
			ApplicationTracking.record(ApplicationTracking.Event.ARCHIVE_START, operation)
			val result = if (current) {
				repository.update(auth, request, operation) { state ->
					StartupMemoryProfiler.measure("archive_consume") { consume(state) }
					LiveHistoryResult.Success(state.dataset, publishedCurrent = true, latestTimestamp = state.latestTimestamp)
				}
			} else {
				repository.historical(auth, request, operation) { state ->
					StartupMemoryProfiler.measure("archive_consume") { consume(state) }
					LiveHistoryResult.Success(state.dataset)
				}
			}
			ApplicationTracking.record(ApplicationTracking.Event.ARCHIVE_SUCCESS, operation)
			outcome = "success"
			result
		} catch (e: kotlinx.coroutines.CancellationException) {
			ApplicationTracking.record(ApplicationTracking.Event.ARCHIVE_CANCELLED, operation)
			throw e
		} catch (error: Exception) {
			ApplicationTracking.record(ApplicationTracking.failureCategory(error), operation)
			ApplicationTracking.record(ApplicationTracking.Event.ARCHIVE_FAILURE, operation)
			outcome = "data_failure"
			LiveHistoryResult.DataFailure("Archived history unavailable")
		} finally {
			StartupMemoryProfiler.measure("archive_request_$outcome") { Unit }
			StartupMemoryProfiler.endPhase(phase)
		}
	}

	private fun exportDirectory(): File =
		java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "artifact-export-").toFile()

	suspend fun getAuthenticatedContext(username: String, password: String): TandemAuthContextResult =
		authProvider.authenticate(username, password).also { onAuthentication(username, password, it) }


	suspend fun exportPumpEventsJson(username: String, password: String, selectedDate: LocalDate? = null): String = withContext(Dispatchers.IO) {
		val auth = when (val result = getAuthenticatedContext(username, password)) {
			is TandemAuthContextResult.Success -> result.context
			is TandemAuthContextResult.Failure -> return@withContext "Events JSON failed: ${result.message}"
		}
		return@withContext try {
			val stage = exportDirectory()
			try {
				val result = PumpEventsRepository().exportRaw(auth, selectedDate, stage)
				if (result.files.isEmpty()) "No events returned for the selected period; no file was created."
				else result.files.joinToString("\n") { PublicDownloads.copy(context, it, "application/json") }
			} finally {
				stage.deleteRecursively()
			}
		} catch (e: Exception) {
			Log.e(tag, "Kotlin pump-event JSON export failed", e)
			"Events JSON failed: ${e.message}"
		}
	}

	suspend fun exportPumpSettingsJson(username: String, password: String): String = withContext(Dispatchers.IO) {
		val auth = when (val result = getAuthenticatedContext(username, password)) {
			is TandemAuthContextResult.Success -> result.context
			is TandemAuthContextResult.Failure -> return@withContext "Settings JSON failed: ${result.message}"
		}
		return@withContext try {
			val repository = PumpSettingsRepository(context.applicationContext, ::getAuthenticatedContext)
			val stage = exportDirectory()
			try {
				PublicDownloads.copy(context, repository.exportRaw(auth, stage), "application/json")
			} finally {
				stage.deleteRecursively()
			}
		} catch (e: Exception) {
			Log.e(tag, "Kotlin pump-settings JSON export failed", e)
			"Settings JSON failed: ${e.message}"
		}
	}

}

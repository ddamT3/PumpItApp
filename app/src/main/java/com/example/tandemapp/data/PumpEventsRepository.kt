package com.example.tandemapp.data

import com.example.tandemapp.model.DayDataset
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PumpEventsExportResult(
	val files: List<File>
)

internal class PumpHttpException(val status: Int) : IOException("Pump logs HTTP $status")

class PumpEventsRepository {
	private val json = Json { ignoreUnknownKeys = true }
	private data class Assignment(
		val id: String,
		val serialNumber: String,
		val lastUpload: String?
	)

	fun load(auth: TandemAuthContext, selectedDate: LocalDate?): DayDataset {
		val assignmentsStarted = SystemClock.elapsedRealtime()
		val assignments = measured("assignments") { getAssignments(auth) }
		Log.i("TandemStartupPerf", "assignments ready elapsedMs=${SystemClock.elapsedRealtime() - assignmentsStarted} count=${assignments.size}")
		if (assignments.isEmpty()) throw IllegalStateException("Nessun assignmentId disponibile")
		val datasets = assignments.mapIndexed { index, assignment ->
			val batchStarted = SystemClock.elapsedRealtime()
			Log.i("TandemStartupPerf", "assignment batch start elapsedRealtimeMs=$batchStarted index=${index + 1} total=${assignments.size} requests=1 pagination=none")
			logMemory("before_download_${index + 1}")
			val decodeStarted = SystemClock.elapsedRealtime()
			val dataset = measured("pump_logs_download_decode") {
				downloadEventsStream(auth, assignment.id, selectedDate)
			}
			logMemory("after_decode_${index + 1}")
                   Log.i(
                           "P0C2A_SOURCES",
                           "index=${index + 1} sources=${dataset.pumpEventsSources.size} " +
                                   "cgm=${dataset.cgm.size} " +
                                   "supplemental=${dataset.supplementalEvents.size}"
                   )
			Log.i("TandemStartupPerf", "assignment decode end index=${index + 1} elapsedMs=${SystemClock.elapsedRealtime() - decodeStarted} batchElapsedMs=${SystemClock.elapsedRealtime() - batchStarted}")
			dataset
		}
		val mergeStarted = SystemClock.elapsedRealtime()
		val merged = measured("assignment_merge") { merge(datasets) }
		Log.i("TandemStartupPerf", "assignment merge end elapsedMs=${SystemClock.elapsedRealtime() - mergeStarted}")
		return merged
	}

	private inline fun <T> measured(name: String, block: () -> T): T {
		val phase = StartupMemoryProfiler.beginPhase(name)
		try {
			return block()
		} finally {
			StartupMemoryProfiler.endPhase(phase)
		}
	}

	fun exportRaw(auth: TandemAuthContext, selectedDate: LocalDate?, exportDir: File): PumpEventsExportResult {
		val assignments = listOfNotNull(getLatestReportsAssignment(auth))
		if (assignments.isEmpty()) throw IllegalStateException("No current pump assignment available")
		if (!exportDir.exists() && !exportDir.mkdirs()) {
			throw IllegalStateException("Unable to create export directory")
		}
		val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
			.withZone(ZoneOffset.UTC).format(java.time.Instant.now())
		val datePart = selectedDate?.toString() ?: "latest"
		val files = assignments.mapNotNull { assignment ->
			val target = File(
				exportDir,
				"full_pump_logs_${datePart}_${ExportFilename.maskIdentifier(assignment.serialNumber)}_" +
					"${ExportFilename.maskIdentifier(assignment.id)}_${timestamp}.json"
			)
			val limits = LegacyCacheExtractor.Limits()
			val budget = minOf(limits.maxPayloadBytes, exportDir.usableSpace - limits.reserveDiskBytes)
			if (budget <= 0L) throw IOException("Insufficient export disk space")
			val published = withEventsStream(auth, assignment.id, selectedDate) { stream ->
				PumpPayloadArchive.exportNonEmpty(stream, target, budget)
			}
			if (published) target else null
		}
		return PumpEventsExportResult(files)
	}

	private fun getAssignments(auth: TandemAuthContext): List<Assignment> {
		val body = getJson(
			"https://source.eu.tandemdiabetes.com/api/pumpers/pumpers/${auth.pumperId}",
			auth.accessToken,
			60_000,
			"assignments"
		)
		val root = json.parseToJsonElement(body).jsonObject
		return root["devices"]?.jsonArray.orEmpty().mapNotNull { item ->
			val device = item.jsonObject
			val id = device["assignmentId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
			Assignment(
				id = id,
				serialNumber = device["serialNumber"]?.jsonPrimitive?.contentOrNull ?: "unknown",
				lastUpload = device["lastUpload"]?.jsonPrimitive?.contentOrNull
			)
		}.distinctBy { it.id }
	}

	private fun getArchivedAssignmentIds(auth: TandemAuthContext, maxSources: Int, trackingOperation: Long?): List<String> {
		val body = getJson(
			"https://source.eu.tandemdiabetes.com/api/pumpers/pumpers/${auth.pumperId}",
			auth.accessToken, 60_000, "assignments", trackingOperation
		)
		return PumpAssignmentBatch.parse(body, maxSources)
	}

	private fun getLatestReportsAssignment(auth: TandemAuthContext): Assignment? {
		val body = getJson(
			"https://source.eu.tandemdiabetes.com/api/reports/bff/pumper/${auth.pumperId}",
			auth.accessToken,
			60_000,
			"reports_assignment"
		)
		val pumps = json.parseToJsonElement(body).jsonObject["pumps"]?.jsonArray.orEmpty()
			.mapNotNull { item ->
				val pump = item.jsonObject
				val id = pump["assignmentId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
				Assignment(
					id = id,
					serialNumber = pump["serialNumber"]?.jsonPrimitive?.contentOrNull ?: "unknown",
					lastUpload = pump["lastUpload"]?.jsonPrimitive?.contentOrNull
						?: pump["lastUploadDate"]?.jsonPrimitive?.contentOrNull
						?: pump["settings"]?.let { settings ->
							runCatching {
								settings.jsonObject["uploadedTimeStamp"]?.jsonPrimitive?.contentOrNull
							}.getOrNull()
						}
				)
			}
		return pumps.maxByOrNull { parseInstant(it.lastUpload) ?: Long.MIN_VALUE }
	}

	private fun parseInstant(raw: String?): Long? {
		if (raw.isNullOrBlank()) return null
		return runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
			?: runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
			?: runCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
	}

	private fun downloadEvents(auth: TandemAuthContext, assignmentId: String, selectedDate: LocalDate?, operational: Boolean = false): String {
		val (start, end) = HistoryWindow.forDate(selectedDate)
           Log.i(
                   "P0C2A_DOWNLOAD",
                   "operational=$operational selectedDate=$selectedDate start=$start end=$end"
           )
		val query = PumpLogsQuery.encode(auth.pumperId, start, end)
		return getJson(
			"https://source.eu.tandemdiabetes.com/api/reports/bff/pump-logs/$assignmentId?$query",
			auth.accessToken,
			120_000,
			"pump_logs"
		)
	}

	private fun downloadEventsStream(auth: TandemAuthContext, assignmentId: String, selectedDate: LocalDate?): DayDataset =
		withEventsStream(auth, assignmentId, selectedDate) { stream ->
			PumpEventsAdapter.decodeStream(stream, requestedAssignmentId = assignmentId)
		}

	internal fun downloadArchived(auth: TandemAuthContext, assignmentId: String, selectedDate: LocalDate?,
		directory: File, reference: String, limits: LegacyCacheExtractor.Limits,
		window: HistoryWindow = HistoryWindow.forDate(selectedDate), trackingOperation: Long? = null): ChartCacheMerge.Archive =
		withEventsStream(auth, assignmentId, selectedDate, window, trackingOperation) { stream ->
			PumpPayloadCapture.capture(stream, directory, reference, assignmentId, limits)
		}

	/**
	 * Non-publishing acquisition for all assignments. The caller must provide
	 * a fresh private staging directory and retain it until a validated save.
	 * No legacy cache or active generation is modified.
	 */
	internal fun downloadArchivedAssignments(auth: TandemAuthContext, selectedDate: LocalDate?,
		directory: File, limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
		window: HistoryWindow = HistoryWindow.forDate(selectedDate), trackingOperation: Long? = null
	): List<ChartCacheMerge.Archive> {
		val assignments = getArchivedAssignmentIds(auth, limits.maxSources, trackingOperation)
		if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.ASSIGNMENTS_COUNT, trackingOperation, assignments.size.toLong())
		val archives = PumpPayloadCapture.captureBatchUsing(directory, assignments, limits) {
			index, assignmentId, reference, bounded ->
			if (trackingOperation != null) ApplicationTracking.record(
				ApplicationTracking.Event.HTTP_PUMP_ASSIGNMENT_ORDINAL, trackingOperation, index.toLong() + 1)
			downloadArchived(auth, requireNotNull(assignmentId), selectedDate,
					directory, reference, bounded, window, trackingOperation)
		}
		return archives
	}

	private fun <T> withEventsStream(auth: TandemAuthContext, assignmentId: String, selectedDate: LocalDate?,
		window: HistoryWindow = HistoryWindow.forDate(selectedDate),
		trackingOperation: Long? = null,
		consume: (java.io.InputStream) -> T): T {
		val (start, end) = window
		Log.i("P0C2A_DOWNLOAD", "operational=true selectedDate=$selectedDate start=$start end=$end")
		val query = PumpLogsQuery.encode(auth.pumperId, start, end)
		val url = "https://source.eu.tandemdiabetes.com/api/reports/bff/pump-logs/$assignmentId?$query"
		val started = SystemClock.elapsedRealtime()
		if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.HTTP_PUMP_START, trackingOperation)
		val connection = URL(url).openConnection() as HttpURLConnection
		try {
			connection.requestMethod = "GET"
			connection.connectTimeout = 30_000
			connection.readTimeout = 120_000
			connection.setRequestProperty("Accept", "application/json")
			connection.setRequestProperty("Authorization", "Bearer ${auth.accessToken}")
			connection.setRequestProperty("User-Agent", "PumpItApp/Android")
			val status = connection.responseCode
			if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.HTTP_PUMP_STATUS, trackingOperation, status.toLong())
			Log.i("TandemStartupPerf", "http headers operation=pump_logs status=$status elapsedMs=${SystemClock.elapsedRealtime() - started}")
			if (status != HttpURLConnection.HTTP_OK) {
				if (trackingOperation != null && status == HttpURLConnection.HTTP_BAD_REQUEST) {
					val reason = try {
						connection.errorStream?.use { PumpRejectionReason.classify(it) } ?: PumpRejectionReason.UNKNOWN
					} catch (_: IOException) { PumpRejectionReason.UNKNOWN }
					ApplicationTracking.record(ApplicationTracking.Event.HTTP_PUMP_REJECTION_REASON,
						trackingOperation, reason.code)
				}
				throw PumpHttpException(status)
			}
			return connection.inputStream.use(consume)
		} finally {
			if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.HTTP_PUMP_END, trackingOperation, durationMs = SystemClock.elapsedRealtime() - started)
			Log.i("TandemStartupPerf", "http end operation=pump_logs elapsedMs=${SystemClock.elapsedRealtime() - started}")
			connection.disconnect()
		}
	}

	private fun getJson(url: String, accessToken: String, timeout: Int, operation: String, trackingOperation: Long? = null): String {
		val started = SystemClock.elapsedRealtime()
		if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.HTTP_ASSIGNMENTS_START, trackingOperation)
		Log.i("TandemStartupPerf", "http start operation=$operation elapsedRealtimeMs=$started")
		val connection = URL(url).openConnection() as HttpURLConnection
		return try {
			connection.requestMethod = "GET"
			connection.connectTimeout = 30_000
			connection.readTimeout = timeout
			connection.setRequestProperty("Accept", "application/json")
			connection.setRequestProperty("Authorization", "Bearer $accessToken")
			connection.setRequestProperty("User-Agent", "PumpItApp/Android")
			val status = connection.responseCode
			if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.HTTP_ASSIGNMENTS_STATUS, trackingOperation, status.toLong())
			val headersAt = SystemClock.elapsedRealtime()
			Log.i("TandemStartupPerf", "http headers operation=$operation status=$status elapsedMs=${headersAt - started}")
			val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
				?.bufferedReader()?.use { it.readText() }.orEmpty()
			Log.i("TandemStartupPerf", "http body end operation=$operation elapsedMs=${SystemClock.elapsedRealtime() - headersAt}")
			if (status != HttpURLConnection.HTTP_OK) {
				throw IllegalStateException("Errore pump-event HTTP $status: ${body.take(300)}")
			}
			body
		} finally {
			if (trackingOperation != null) ApplicationTracking.record(ApplicationTracking.Event.HTTP_ASSIGNMENTS_END, trackingOperation, durationMs = SystemClock.elapsedRealtime() - started)
			Log.i("TandemStartupPerf", "http end operation=$operation elapsedMs=${SystemClock.elapsedRealtime() - started}")
			connection.disconnect()
		}
	}

	internal fun mergeArchived(datasets: List<DayDataset>, archives: List<ChartCacheMerge.Archive>): DayDataset {
		require(datasets.size == archives.size)
		require(datasets.all { dataset ->
			dataset.pumpEventsSources.isEmpty() && dataset.cgm.all { point ->
				point.source?.payloadIndex == 0
			}
		})
		datasets.forEachIndexed { index, dataset ->
			require(dataset.cgm.all { point ->
				val eventIndex = requireNotNull(point.source).eventIndex.toLong()
				eventIndex >= 0 && eventIndex < archives[index].descriptor.eventCount
			})
		}
		return mergeWithOffsets(datasets) { 1 }
	}

	internal fun merge(datasets: List<DayDataset>): DayDataset =
		mergeWithOffsets(datasets) { it.pumpEventsSources.size }

	private fun mergeWithOffsets(datasets: List<DayDataset>, sourceCount: (DayDataset) -> Int): DayDataset {
		var sourceOffset = 0
		val cgm = datasets.flatMap { dataset ->
			val points = dataset.cgm.map { point ->
				point.source?.let { source ->
					point.copy(source = source.copy(payloadIndex = source.payloadIndex + sourceOffset))
				} ?: point
			}
			sourceOffset += sourceCount(dataset)
			points
		}
		return DayDataset(
			cgm = cgm.sortedBy { it.time },
			bolus = datasets.flatMap { it.bolus }.distinct().sortedBy { it.time },
			carbs = datasets.flatMap { it.carbs }.distinct().sortedBy { it.time },
			iob = datasets.flatMap { it.iob }.distinct().sortedBy { it.time },
			basal = datasets.flatMap { it.basal }.distinct().sortedBy { it.time },
			deviceStates = datasets.flatMap { it.deviceStates }.distinct().sortedBy { it.time },
			supplementalEvents = datasets.flatMap { it.supplementalEvents }.distinct()
				.sortedWith(compareBy({ it.time.orEmpty() }, { it.sequenceGroup }, { it.sequenceNumber })),
			pumpEventsSources = datasets.flatMap { it.pumpEventsSources }
		)
	}

private fun logMemory(stage: String) {
val runtime = Runtime.getRuntime()
val used = runtime.totalMemory() - runtime.freeMemory()
val committed = runtime.totalMemory()
val maximum = runtime.maxMemory()
Log.i(
"P0B_MEMORY",
"stage=$stage usedMiB=${used / 1048576L} " +
"committedMiB=${committed / 1048576L} " +
"maxMiB=${maximum / 1048576L}"
)
}
	private fun encode(value: String): String =
		URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

}

package com.example.tandemapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.tandemapp.data.StartupMemoryProfiler
import com.example.tandemapp.data.ApplicationTracking
import com.example.tandemapp.data.CrashDiagnostics
import com.example.tandemapp.data.PublicDownloads
import kotlinx.coroutines.CancellationException
import com.example.tandemapp.data.MemoryDiagnosticsStore.ResetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun MemoryDiagnosticsScreen(
    onBack: () -> Unit, modifier: Modifier = Modifier,
    cacheExportEnabled: Boolean = false, cacheExportBusy: Boolean = false,
    cacheExportMessage: String = "", onExportCache: () -> Unit = {},
    onSystemExit: () -> Unit = onBack
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(StartupMemoryProfiler.getSnapshot()) }
    var events by remember { mutableStateOf(ApplicationTracking.snapshot()) }
    var message by remember { mutableStateOf("") }
    var exportBusy by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var resetState by remember {
        mutableStateOf(
            StartupMemoryProfiler.diagnosticsStore()?.getResetState()
                ?: ResetState.IDLE
        )
    }
    val resetPending = resetState == ResetState.PENDING
    LaunchedEffect(Unit) {
        StartupMemoryProfiler.initialize(context)
        while (true) {
            snapshot = StartupMemoryProfiler.getSnapshot()
            events = ApplicationTracking.snapshot()
            resetState = StartupMemoryProfiler.diagnosticsStore()
                ?.getResetState() ?: ResetState.IDLE
            delay(1000)
        }
    }
    BackHandler {
        if (!exportBusy && !cacheExportBusy && !resetPending) onSystemExit()
        else message = "Operation in progress. Retry Exit when completed."
    }
    val sample = snapshot.current
    val limit = sample?.maxBytes ?: Runtime.getRuntime().maxMemory()
    val graphColor = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack, enabled = !exportBusy && !cacheExportBusy && !resetPending) { Text("Exit") }
        Text("Application Diagnostics", style = MaterialTheme.typography.headlineSmall)
        OutlinedButton(enabled = cacheExportEnabled && !cacheExportBusy && !exportBusy && !resetPending,
            onClick = onExportCache, modifier = Modifier.fillMaxWidth()) { Text("Export current cache") }
        if (!cacheExportEnabled) Text("Sign in to export the current cache.", style = MaterialTheme.typography.bodySmall)
        if (cacheExportMessage.isNotEmpty()) Text(cacheExportMessage, style = MaterialTheme.typography.bodySmall)
        Text("Application tracking: always active")
        Text("Dropped diagnostic records: ${StartupMemoryProfiler.diagnosticsStore()?.droppedRecords() ?: 0}")
        Text("Recent events (current process)", style = MaterialTheme.typography.titleMedium)
        for (event in events.takeLast(16).asReversed()) {
            Text("${event.elapsedMs} ms | ${event.event.name} | op ${event.operation ?: 0}${event.metric?.let { " | $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Enable memory profiler", Modifier.weight(1f))
            Switch(checked = snapshot.enabled, onCheckedChange = {
                StartupMemoryProfiler.setEnabled(it)
                snapshot = StartupMemoryProfiler.getSnapshot()
            })
        }
        val deviceSample = snapshot.history.lastOrNull { it.deviceMemory != null }
        val device = deviceSample?.deviceMemory
        Text("Device memory", style = MaterialTheme.typography.titleMedium)
        Text("System RAM total: ${device?.totalBytes?.let(::mib) ?: "--"}")
        Text("System RAM available: ${device?.availableBytes?.let(::mib) ?: "--"}")
        Text("System RAM used (estimate): ${device?.let { percent((it.totalBytes - it.availableBytes).coerceAtLeast(0L), it.totalBytes) } ?: "--"}")
        Text("Low memory threshold: ${device?.thresholdBytes?.let(::mib) ?: "--"}")
        Text("Android low memory: ${device?.lowMemory?.toString() ?: "--"}")
        if (deviceSample != null && sample != null) {
            Text("System sample age at last heap sample: ${sample.elapsedMs - deviceSample.elapsedMs} ms")
        }
        if (!snapshot.enabled) Text("Profiler OFF: displayed samples are historical")
        Text("Application memory", style = MaterialTheme.typography.titleMedium)
        Text("Java heap: ${sample?.usedBytes?.let(::mib) ?: "--"} / ${mib(limit)}")
        Text("Heap utilization: ${sample?.let { percent(it.usedBytes, limit) } ?: "--"}")
        Text("Heap headroom: ${sample?.let { mib((limit - it.usedBytes).coerceAtLeast(0L)) } ?: "--"}")
        Text("Sampled peak: ${mib(snapshot.peakBytes)} (${percent(snapshot.peakBytes, limit)})")
        Text("Java committed: ${sample?.committedBytes?.let(::mib) ?: "--"}")
        Text("Native allocated: ${sample?.nativeBytes?.let(::mib) ?: "--"}")
        val pss = snapshot.history.lastOrNull { it.pssKiB != null }?.pssKiB
        Text("Last PSS: ${pss?.let { mib(it.toLong() * 1024) } ?: "--"}")
        Text("Recent heap samples (limit ${mib(limit)})")
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            drawLine(androidx.compose.ui.graphics.Color.Red, Offset.Zero, Offset(size.width, 0f), 2.dp.toPx())
            val points = snapshot.history
            if (points.size > 1 && limit > 0) {
                val first = points.first().elapsedMs
                val span = (points.last().elapsedMs - first).coerceAtLeast(1)
                fun point(i: Int): Offset {
                    val s = points[i]
                    return Offset(size.width * (s.elapsedMs - first).toFloat() / span,
                        size.height * (1f - (s.usedBytes.toFloat() / limit).coerceIn(0f, 1f)))
                }
                for (i in 1 until points.size) drawLine(graphColor, point(i - 1), point(i), 2.dp.toPx())
            }
        }
        Text("System RAM available (same time window)")
        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val points = snapshot.history
            val total = device?.totalBytes ?: 0L
            if (points.size > 1 && total > 0L) {
                val first = points.first().elapsedMs
                val span = (points.last().elapsedMs - first).coerceAtLeast(1L)
                var previous: Offset? = null
                for (entry in points) {
                    val memory = entry.deviceMemory ?: continue
                    val point = Offset(size.width * (entry.elapsedMs - first).toFloat() / span,
                        size.height * (1f - (memory.availableBytes.toFloat() / total).coerceIn(0f, 1f)))
                    previous?.let { drawLine(graphColor, it, point, 2.dp.toPx()) }
                    drawCircle(graphColor, 2.dp.toPx(), point)
                    previous = point
                }
            }
        }
        Text("Completed phases", style = MaterialTheme.typography.titleMedium)
        for (phase in snapshot.phases.asReversed()) {
            Text("${phase.name}: ${phase.durationMs} ms")
            Text("Start ${mib(phase.startBytes)} | End ${mib(phase.endBytes)} | Peak ${mib(phase.peakBytes)} | Delta ${mib(phase.deltaBytes)}",
                style = MaterialTheme.typography.bodySmall)
        }
        Button(
            enabled = !resetPending && !exportBusy,
            onClick = {
                exportBusy = true
                scope.launch {
                    try {
                        message = withContext(Dispatchers.IO) {
                            val store = StartupMemoryProfiler.diagnosticsStore() ?: error("Unavailable")
                            PublicDownloads.write(context, "memory_diagnostics.csv", "text/csv") { store.exportTo(it) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        message = "CSV export failed"
                    } finally {
                        exportBusy = false
                    }
                }
            }
        ) { Text("Export CSV") }

        OutlinedButton(
            enabled = !exportBusy,
            onClick = {
                exportBusy = true
                scope.launch {
                    try {
                        message = withContext(Dispatchers.IO) {
                            val report = CrashDiagnostics.readExportableReport(context)
                            if (report == null) "No crash report available"
                            else PublicDownloads.write(context, "crash_diagnostics.txt", "text/plain") { it.write(report) }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        message = "Crash report export failed"
                    } finally {
                        exportBusy = false
                    }
                }
            }
        ) { Text("Export crash report") }

        OutlinedButton(
            onClick = { confirmReset = true },
            enabled = !resetPending
        ) { Text("Reset statistics") }

        when (resetState) {
            ResetState.IDLE -> Unit
            ResetState.PENDING -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Text("Reset in progress")
                }
            }
            ResetState.SUCCESS -> Text("Diagnostic reset completed")
            ResetState.FAILED -> Text(
                "Diagnostic reset failed. Please retry.",
                color = MaterialTheme.colorScheme.error
            )
        }
        if (message.isNotEmpty()) Text(message)
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Reset memory diagnostics?") },
        text = { Text("Only diagnostic statistics and CSV history will be cleared.") },
        confirmButton = { TextButton(onClick = {
            message = ""
            try {
                val store = StartupMemoryProfiler.diagnosticsStore()
                    ?: error("Diagnostics unavailable")

                StartupMemoryProfiler.resetStatistics()
                resetState = store.getResetState()
                snapshot = StartupMemoryProfiler.getSnapshot()
            } catch (_: Exception) {
                message = "Unable to request diagnostic reset"
            }
            confirmReset = false
        }) { Text("Reset") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
    )
}

private fun mib(bytes: Long): String = String.format(Locale.US, "%.1f MiB", bytes / 1048576.0)

private fun percent(used: Long, total: Long): String =
    if (total > 0L) String.format(Locale.US, "%.1f%%", 100.0 * used / total) else "--"

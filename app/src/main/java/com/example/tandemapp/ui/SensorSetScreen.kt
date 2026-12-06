package com.example.tandemapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.tandemapp.data.PublicDownloads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.tandemapp.model.SensorSetData
import com.example.tandemapp.model.SensorSetUiState
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Displays the latest cached sensor and infusion-set snapshot. */
@Composable
fun SensorSetScreen(
	state: SensorSetUiState,
	calendarRemindersEnabled: Boolean,
	calendarMessage: String?,
	onCalendarRemindersChanged: (Boolean) -> Unit,
	modifier: Modifier = Modifier,
	today: LocalDate = LocalDate.now()
) {
	when (state) {
		SensorSetUiState.Idle,
		SensorSetUiState.Loading -> Column(
			modifier = modifier.fillMaxSize(),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.Center
		) {
			CircularProgressIndicator()
			Text("Loading sensor and infusion set data...", modifier = Modifier.padding(top = 12.dp))
		}

		is SensorSetUiState.Error -> Column(
			modifier = modifier.fillMaxSize().padding(16.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.Center
		) {
			Text(state.message, color = MaterialTheme.colorScheme.error)
		}

		is SensorSetUiState.Ready -> SensorSetContent(
			data = state.data,
			today = today,
			calendarRemindersEnabled = calendarRemindersEnabled,
			calendarMessage = calendarMessage,
			onCalendarRemindersChanged = onCalendarRemindersChanged,
			modifier = modifier
		)
	}
}

@Composable
private fun SensorSetContent(
	data: SensorSetData,
	today: LocalDate,
	calendarRemindersEnabled: Boolean,
	calendarMessage: String?,
	onCalendarRemindersChanged: (Boolean) -> Unit,
	modifier: Modifier
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var exportBusy by remember { mutableStateOf(false) }
	var exportMessage by remember { mutableStateOf("") }
	LazyColumn(
		modifier = modifier.fillMaxSize().padding(12.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp)
	) {
		item {
			SensorSetCard("Data source") {
				SensorSetLine(
					"Data timestamp",
					if (data.sourceTimestampIsPumpLocal || data.sourceTimestamp == data.dataTimestamp) {
						formatPumpLocalTime(data.sourceTimestamp ?: data.dataTimestamp)
					} else {
						formatSensorSetTime(data.sourceTimestamp ?: data.dataTimestamp)
					}
				)
			}
		}
		item {
			SensorSetCard("Sensor") {
				SensorSetLine("Type", data.sensorType ?: "Not available")
				SensorSetLine("Observed since", formatPumpLocalTime(data.sensorObservedSince))
				SensorSetLine("Estimated session end", formatPumpLocalTime(data.estimatedSensorEnd),
					warning = SensorSetWarning.isDue(data.estimatedSensorEnd, today))
				Text(
					"Estimated from the first CGM reading observed by Tandem Source.",
					style = MaterialTheme.typography.bodySmall
				)
			}
		}
		item {
			SensorSetCard("Infusion set") {
				SensorSetLine("Last change", formatPumpLocalTime(data.lastSetChange))
				SensorSetLine("Set change reminder", formatPumpLocalTime(data.nextSetChangeDue),
					warning = SensorSetWarning.isDue(data.nextSetChangeDue, today))
				SensorSetLine(
					"Insulin remaining",
					data.remainingInsulinUnits?.let { "$it U" } ?: "Not available",
					warning = SensorSetWarning.isLowInsulin(data.remainingInsulinUnits)
				)
				if (data.remainingInsulinTimestamp != null) {
					SensorSetLine(
						"Insulin timestamp",
						formatPumpLocalTime(data.remainingInsulinTimestamp)
					)
				}
			}
		}
		item {
			SensorSetCard("Calendar reminders") {
				androidx.compose.foundation.layout.Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
					verticalAlignment = Alignment.CenterVertically
				) {
					Text("Sync with Android calendar", modifier = Modifier.weight(1f))
					Switch(
						checked = calendarRemindersEnabled,
						onCheckedChange = onCalendarRemindersChanged
					)
				}
				Text(
					calendarMessage ?: "Adds alerts 2 hours before and at the due time.",
					style = MaterialTheme.typography.bodySmall
				)
			}
		}
		item {
			OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !exportBusy, onClick = {
				exportBusy = true
				exportMessage = ""
				scope.launch {
					try {
						exportMessage = withContext(Dispatchers.IO) {
							PublicDownloads.write(context, "sensor_set.json", "application/json") { output ->
								output.write(Json { prettyPrint = true }.encodeToString(data).toByteArray(Charsets.UTF_8))
							}
						}
					} catch (e: CancellationException) {
						throw e
					} catch (_: Exception) {
						exportMessage = "Sensor set export failed"
					} finally {
						exportBusy = false
					}
				}
			}) { Text("Export Sensor Set JSON") }
			if (exportMessage.isNotEmpty()) Text(exportMessage)
		}
	}
}

@Composable
private fun SensorSetCard(title: String, content: @Composable () -> Unit) {
	Card(modifier = Modifier.fillMaxWidth()) {
		Column(
			modifier = Modifier.fillMaxWidth().padding(12.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp)
		) {
			Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
			content()
		}
	}
}

@Composable
private fun SensorSetLine(label: String, value: String, warning: Boolean = false) {
	androidx.compose.foundation.layout.Row(
		modifier = Modifier.fillMaxWidth(),
		horizontalArrangement = Arrangement.SpaceBetween
	) {
		if (warning) {
			Text(label, modifier = Modifier.weight(1f), color = Color.Red, fontWeight = FontWeight.Bold)
			Text(value, color = Color.Red, fontWeight = FontWeight.Bold)
		} else {
			Text(label, modifier = Modifier.weight(1f))
			Text(value, fontWeight = FontWeight.Medium)
		}
	}
}

private fun formatSensorSetTime(value: String?): String {
	if (value.isNullOrBlank()) return "Not available"
	val zone = ZoneId.systemDefault()
	val parsed = runCatching { Instant.parse(value).atZone(zone) }.getOrNull()
		?: runCatching { OffsetDateTime.parse(value).atZoneSameInstant(zone) }.getOrNull()
		?: runCatching { LocalDateTime.parse(value).atZone(zone) }.getOrNull()
		?: return value
	return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH))
}

private fun formatPumpLocalTime(value: String?): String {
	if (value.isNullOrBlank()) return "Not available"
	val parsed = SensorSetWarning.parsePumpLocalTime(value) ?: return value
	return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH))
}

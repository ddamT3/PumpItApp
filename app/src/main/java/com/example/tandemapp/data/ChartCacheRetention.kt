package com.example.tandemapp.data

import com.example.tandemapp.config.AppConfig
import com.example.tandemapp.model.DayDataset
import java.time.LocalDate

/** Shared processed-series retention; never changes original payloads or their indices. */
internal object ChartCacheRetention {
	fun retainWindow(dataset: DayDataset, today: LocalDate): DayDataset =
		retainDays(dataset, today, AppConfig.HISTORY_DAYS)

	fun retainDays(dataset: DayDataset, today: LocalDate, days: Long): DayDataset {
		require(days > 0)
		val firstDay = today.minusDays(days - 1)

		fun keep(time: String?): Boolean {
			if (time == null || time.length < 10) return true
			val day = runCatching { LocalDate.parse(time.substring(0, 10)) }
				.getOrNull() ?: return true
			return !day.isBefore(firstDay)
		}

		return dataset.copy(
			cgm = dataset.cgm.filter { keep(it.time) },
			bolus = dataset.bolus.filter { keep(it.time) },
			carbs = dataset.carbs.filter { keep(it.time) },
			iob = dataset.iob.filter { keep(it.time) },
			basal = dataset.basal.filter { keep(it.time) },
			deviceStates = dataset.deviceStates.filter { keep(it.time) },
			supplementalEvents = dataset.supplementalEvents.filter {
				keep(it.time ?: it.estimatedDateTime)
			}
		)
	}
}

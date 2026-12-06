package com.example.tandemapp.ui

import java.time.LocalDate
import java.time.LocalDateTime

internal object SensorSetWarning {
	fun isLowInsulin(units: Int?): Boolean = units != null && units <= 20

	fun isDue(value: String?, today: LocalDate): Boolean =
		parsePumpLocalTime(value)?.toLocalDate()?.let { !it.isAfter(today) } ?: false

	fun hasWarning(units: Int?, sensorEnd: String?, setDue: String?, today: LocalDate): Boolean =
		isLowInsulin(units) || isDue(sensorEnd, today) || isDue(setDue, today)

	fun parsePumpLocalTime(value: String?): LocalDateTime? {
		if (value.isNullOrBlank()) return null
		val localValue = value.removeSuffix("Z").substringBeforeLast('+').let {
			if (it.length > 10 && it.lastIndexOf('-') > 10) it.substring(0, it.lastIndexOf('-')) else it
		}
		return runCatching { LocalDateTime.parse(localValue) }.getOrNull()
	}
}

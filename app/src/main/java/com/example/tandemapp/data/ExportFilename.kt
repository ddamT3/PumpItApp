package com.example.tandemapp.data

/** Mask device identifiers in file names only; never change exported payloads. */
internal object ExportFilename {
	fun maskIdentifier(value: String): String {
		if (value.isBlank() || value.equals("unknown", ignoreCase = true)) return "unknown"
		// Short identifiers must not be exposed in full.
		val visible = minOf(4, value.length - 1)
		val suffix = value.takeLast(visible).map { ch ->
			if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9') ch else 'x'
		}.joinToString("")
		return "x".repeat(minOf(3, value.length - visible)) + suffix
	}
}

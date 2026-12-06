package com.example.tandemapp.data

import java.io.File
import java.io.IOException

/** Read only the published generation; obsolete cache files are never migrated. */
internal object ChartCacheStartup {
	sealed class Result {
		data class Ready(val snapshot: ChartCacheSnapshot) : Result()
		object Unavailable : Result()
		object RecoveryRequired : Result()
	}

	fun open(store: File,
		limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()
	): Result = when (val recovered = ChartCacheRecovery.inspect(store, limits)) {
		is ChartCacheRecovery.Result.Published -> read(recovered, limits)
		ChartCacheRecovery.Result.Missing -> Result.Unavailable
		ChartCacheRecovery.Result.Invalid -> Result.RecoveryRequired
	}

	private fun read(current: ChartCacheRecovery.Result.Published,
		limits: LegacyCacheExtractor.Limits): Result = try {
		Result.Ready(ChartCacheSnapshot.read(current, limits))
	} catch (_: IOException) {
		Result.RecoveryRequired
	} catch (_: IllegalArgumentException) {
		Result.RecoveryRequired
	}
}

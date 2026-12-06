package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheDatasetStructureTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })

	private fun validate(raw: String, limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()) {
		val file = temp.newFile()
		file.writeText(raw)
		LegacyCacheExtractor.validateDataset(file, limits)
	}

	private fun reject(raw: String, limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits()) {
		try {
			validate(raw, limits)
			fail("Expected dataset rejection")
		} catch (expected: IOException) {
			assertNotNull(expected.message)
		}
	}

	@Test(timeout = 30000L)
	fun nodeBoundary() {
		val raw = """{"latestTimestamp":"synthetic","dataset":{"cgm":[{}]}}"""
		validate(raw, LegacyCacheExtractor.Limits(maxDatasetNodes = 5))
		reject(raw, LegacyCacheExtractor.Limits(maxDatasetNodes = 4))
	}

	@Test(timeout = 30000L)
	fun rejectsEmbeddedSourcesAndExcessCgm() {
		reject("""{"latestTimestamp":"synthetic","dataset":{"pumpEventsSources":[{}]}}""")
		reject("""{"latestTimestamp":"synthetic","dataset":{"cgm":[{},{}]}}""",
			LegacyCacheExtractor.Limits(maxCgmPoints = 1))
	}

	@Test(timeout = 30000L)
	fun rejectsDuplicateAndExcessDepth() {
		reject("""{"latestTimestamp":"synthetic","dataset":{"cgm":[],"cgm":[]}}""")
		val nested = "[".repeat(65) + "0" + "]".repeat(65)
		reject("""{"latestTimestamp":"synthetic","dataset":{"unknown":$nested}}""")
	}
}

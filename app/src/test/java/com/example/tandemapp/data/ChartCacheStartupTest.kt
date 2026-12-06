package com.example.tandemapp.data

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheStartupTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })

	@Test(timeout = 30000L)
	fun missingCacheIsUnavailable() {
		val root = temp.newFolder()
		assertEquals(ChartCacheStartup.Result.Unavailable, ChartCacheStartup.open(root))
		assertTrue(root.listFiles()!!.isEmpty())
	}

	@Test(timeout = 30000L)
	fun legacyFilesAreIgnoredAndPreservedRegardlessOfMarker() {
		val root = temp.newFolder()
		val legacy = File(root, "legacy.json").apply { writeText("{}") }
		val marker = File(root, "legacy.json.version")
		for (version in listOf("old", "expected")) {
			marker.writeText(version)
			assertEquals(ChartCacheStartup.Result.Unavailable, ChartCacheStartup.open(root))
			assertEquals("{}", legacy.readText())
			assertEquals(version, marker.readText())
			assertFalse(File(root, ChartCacheManifest.CURRENT_FILE).exists())
		}
	}

	@Test(timeout = 30000L)
	fun currentGenerationReopensWithoutTouchingLegacy() {
		val root = temp.newFolder().canonicalFile
		val legacy = File(root, "legacy.json").apply { writeText("obsolete") }
		val marker = File(root, "legacy.json.version").apply { writeText("old") }
		assertTrue(File(root, "generations").mkdir())
		val source = temp.newFolder().canonicalFile
		File(source, "payload_7.json").writeText("""{"events":[{"eventCode":13}],"clockChanges":null}""")
		val descriptor = PumpPayloadAccess.describe(source, "payload_7.json", "test", 1024)
		val state = ChartCacheMerge.State("synthetic", cgmDataset().copy(pumpEventsSources = emptyList()),
			listOf(ChartCacheMerge.Archive(source, descriptor)))
		assertEquals(ChartCachePublication.Result.COMMITTED,
			ChartCacheSave.save(root, state, null, LegacyCacheExtractor.Limits()) { r, s, m, l ->
				ChartCachePublication.publish(r, s, m, l, syncDirectory = {})
			})
		val first = ChartCacheStartup.open(root) as ChartCacheStartup.Result.Ready
		val second = ChartCacheStartup.open(root) as ChartCacheStartup.Result.Ready
		assertEquals(first.snapshot.manifest, second.snapshot.manifest)
		assertEquals(first.snapshot.dataset, second.snapshot.dataset)
		assertEquals(state.dataset, first.snapshot.dataset)
		assertEquals("obsolete", legacy.readText())
		assertEquals("old", marker.readText())
	}

	@Test(timeout = 30000L)
	fun invalidCurrentNeverFallsBackToLegacy() {
		val root = temp.newFolder()
		val legacy = File(root, "legacy.json").apply { writeText("{}") }
		val pointer = File(root, ChartCacheManifest.CURRENT_FILE).apply { writeText("invalid") }
		assertEquals(ChartCacheStartup.Result.RecoveryRequired, ChartCacheStartup.open(root))
		assertEquals("invalid", pointer.readText())
		assertEquals("{}", legacy.readText())
	}
}

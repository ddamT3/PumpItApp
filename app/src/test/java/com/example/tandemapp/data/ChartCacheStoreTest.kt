package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheStoreTest {
	@get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })

	@Test(timeout = 30000L)
	fun preparesAndResyncsExistingDirectories() {
		val parent = temp.newFolder().canonicalFile
		val calls = mutableListOf<File>()
		val root = ChartCacheStore.prepare(parent) { calls.add(it) }
		val generations = File(root, "generations")
		assertTrue(generations.isDirectory)
		assertEquals(listOf(generations, root, parent), calls)
		val sentinel = File(root, "sentinel").apply { writeText("keep") }
		calls.clear()
		assertEquals(root, ChartCacheStore.prepare(parent) { calls.add(it) })
		assertEquals(listOf(generations, root, parent), calls)
		assertEquals("keep", sentinel.readText())
	}

	@Test(timeout = 30000L)
	fun rejectsFileInPlaceOfStore() {
		val parent = temp.newFolder()
		val existing = File(parent, "chart-cache-v1").apply { writeText("keep") }
		try {
			ChartCacheStore.prepare(parent) { error("Unexpected sync") }
			fail("Expected rejection")
		} catch (_: IOException) {
			assertEquals("keep", existing.readText())
		}
	}

	@Test(timeout = 30000L)
	fun syncFailureDoesNotDeleteAndRetryResyncs() {
		val parent = temp.newFolder().canonicalFile
		try {
			ChartCacheStore.prepare(parent) { throw IOException("Synthetic sync failure") }
			fail("Expected failure")
		} catch (_: IOException) {
			assertTrue(File(parent, "chart-cache-v1/generations").isDirectory)
		}
		val calls = mutableListOf<File>()
		val root = ChartCacheStore.prepare(parent) { calls.add(it) }
		assertEquals(listOf(File(root, "generations"), root, parent), calls)
	}
}

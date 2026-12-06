package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChartCacheDiskBudgetTest {
    @get:Rule val temp = TemporaryFolder(File("build").apply { require(isDirectory || mkdirs()) })
    private val limits = LegacyCacheExtractor.Limits(maxOutputBytes = 1024L, reserveDiskBytes = 0L)

    @Test(timeout = 30000L)
    fun countsEveryPrivateFileIncludingOrphansAndStaging() {
        val root = temp.newFolder().canonicalFile
        val generations = File(root, "generations").apply { mkdir() }
        val orphan = File(generations, "unknown").apply { mkdir() }
        val stage = File(root, ".download-interrupted").apply { mkdir() }
        File(orphan, "payload.json").writeBytes(ByteArray(71))
        File(stage, "partial").writeBytes(ByteArray(29))
        File(root, "current.json").writeBytes(ByteArray(20))
        assertEquals(ChartCacheDiskBudget.capacity(limits) - 120L,
            ChartCacheDiskBudget.remaining(root, limits))
    }

    @Test(timeout = 30000L)
    fun rejectsAdditionalWriteAtCapacityWithoutDeletingResidue() {
        val root = temp.newFolder().canonicalFile
        val capacity = ChartCacheDiskBudget.capacity(limits)
        val orphan = File(root, "orphan")
        java.io.RandomAccessFile(orphan, "rw").use { it.setLength(capacity - 10L) }
        try {
            ChartCacheDiskBudget.requireSpace(root, limits, 11L)
            fail("Expected budget rejection")
        } catch (_: IOException) {}
        assertEquals(capacity - 10L, orphan.length())
        ChartCacheDiskBudget.requireSpace(root, limits, 10L)
        java.io.RandomAccessFile(orphan, "rw").use { it.setLength(capacity + 1L) }
        try {
            ChartCacheDiskBudget.remaining(root, limits)
            fail("Expected over-budget rejection")
        } catch (_: IOException) {}
        assertEquals(capacity + 1L, orphan.length())
    }

    @Test(timeout = 30000L)
    fun rejectsUnexpectedDeepInventoryWithoutDeletion() {
        val root = temp.newFolder().canonicalFile
        val deep = File(root, "a/b/c/d/e").apply { mkdirs() }
        try {
            ChartCacheDiskBudget.remaining(root, limits)
            fail("Expected depth rejection")
        } catch (_: IOException) {}
        assertTrue(deep.isDirectory)
    }

    @Test(timeout = 30000L)
    fun adaptsCaptureToAvailableBudgetWithoutRequiringMaximumDumpSpace() {
        val root = temp.newFolder().canonicalFile
        val budget = limits.copy(maxOutputBytes = 1024L * 1024, maxDatasetBytes = 1024L)
        val overhead = budget.maxDatasetBytes + ChartCacheManifestPersistence.MAX_MANIFEST_BYTES +
            ChartCacheManifestPersistence.MAX_CURRENT_BYTES
        val available = overhead + 800L
        val orphan = File(root, "orphan")
        java.io.RandomAccessFile(orphan, "rw").use {
            it.setLength(ChartCacheDiskBudget.capacity(budget) - available)
        }
        assertEquals(400L, ChartCacheDiskBudget.captureLimits(root, budget, publish = true).maxOutputBytes)
        assertEquals(budget.maxOutputBytes, ChartCacheDiskBudget.captureLimits(root, budget, publish = false).maxOutputBytes)
        assertTrue(orphan.isFile)
    }

    @Test(timeout = 30000L)
    fun rejectsCaptureWhenOnlyPublicationOverheadFits() {
        val root = temp.newFolder().canonicalFile
        val budget = limits.copy(maxDatasetBytes = 1024L)
        val actualOverhead = budget.maxDatasetBytes + ChartCacheManifestPersistence.MAX_MANIFEST_BYTES +
            ChartCacheManifestPersistence.MAX_CURRENT_BYTES
        val orphan = File(root, "orphan")
        java.io.RandomAccessFile(orphan, "rw").use {
            it.setLength(ChartCacheDiskBudget.capacity(budget) - actualOverhead)
        }
        try {
            ChartCacheDiskBudget.captureLimits(root, budget, publish = true)
            fail("Expected insufficient publication space")
        } catch (_: IOException) {}
        assertTrue(orphan.isFile)
    }
}

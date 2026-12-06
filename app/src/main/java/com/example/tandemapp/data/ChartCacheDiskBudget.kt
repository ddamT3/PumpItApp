package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

/** Logical byte budget for the private store, including unknown and interrupted files.
 * No deletion, link traversal or unbounded inventory. Caller excludes concurrent writers.
 */
internal object ChartCacheDiskBudget {
    private const val MAX_ENTRIES = 8192
    private const val MAX_DEPTH = 4

    // Two retained generations, one incoming download and one publication stage
    // (including the copy fallback), with metadata allowances.
    fun capacity(limits: LegacyCacheExtractor.Limits): Long =
        Math.addExact(Math.multiplyExact(4L, limits.maxOutputBytes),
            4L * ChartCacheManifestPersistence.MAX_MANIFEST_BYTES + 4L * ChartCacheManifestPersistence.MAX_CURRENT_BYTES)

    fun remaining(store: File, limits: LegacyCacheExtractor.Limits): Long {
        val root = store.canonicalFile
        if (!root.isDirectory || root != store.absoluteFile)
            throw IOException("Invalid cache budget root")
        var remaining = capacity(limits)
        var entries = 0
        fun visit(path: Path, depth: Int) {
            if (++entries > MAX_ENTRIES || depth > MAX_DEPTH)
                throw IOException("Cache inventory limit exceeded")
            val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            when {
                attributes.isDirectory -> Files.newDirectoryStream(path).use { children ->
                    for (child in children) visit(child, depth + 1)
                }
                attributes.isRegularFile -> {
                    val bytes = attributes.size()
                    if (bytes < 0 || bytes > remaining)
                        throw IOException("Private cache disk budget exceeded")
                    remaining -= bytes
                }
                else -> throw IOException("Unexpected cache filesystem entry")
            }
        }
        visit(root.toPath(), 0)
        return remaining
    }

    /** Bound acquisition by actual available space, reserving room for a copy
     * fallback, derived dataset and metadata in the current update path.
     */
    fun captureLimits(store: File, limits: LegacyCacheExtractor.Limits,
        publish: Boolean): LegacyCacheExtractor.Limits {
        val available = minOf(remaining(store, limits),
            store.usableSpace - limits.reserveDiskBytes)
        val overhead = if (publish) limits.maxDatasetBytes +
            ChartCacheManifestPersistence.MAX_MANIFEST_BYTES +
            ChartCacheManifestPersistence.MAX_CURRENT_BYTES else 0L
        if (available <= overhead) throw IOException("Insufficient cache disk space")
        val bytes = minOf(limits.maxOutputBytes, (available - overhead) / (if (publish) 2L else 1L))
        if (bytes <= 0L) throw IOException("Insufficient cache disk space")
        return limits.copy(maxOutputBytes = bytes)
    }

    /** Reserve maximum write volume before opening a stream; count any residue next time. */
    fun requireSpace(store: File, limits: LegacyCacheExtractor.Limits, bytes: Long) {
        require(bytes >= 0)
        if (bytes > remaining(store, limits))
            throw IOException("Private cache disk budget exceeded")
        if (bytes > store.usableSpace - limits.reserveDiskBytes)
            throw IOException("Insufficient cache disk space")
    }
}

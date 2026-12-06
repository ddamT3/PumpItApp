package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Only invoked after a durable update, with the exact previous and current snapshots
 * and exclusive repository ownership of all archive consumers. Unknown files are untouched. */
internal object ChartCachePrune {
    fun afterUpdate(store: File, current: ChartCacheSnapshot, previous: ChartCacheSnapshot,
        limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
        syncDirectory: (File) -> Unit = {}): Int =
        ChartCacheTransaction.withWriter(store) { root ->
            val generations = File(root, "generations")
            val currentId = current.manifest.generationId
            val previousId = previous.manifest.generationId
            if (currentId == previousId || generations.canonicalFile != generations ||
                current.directory != File(generations, currentId) ||
                previous.directory != File(generations, previousId))
                throw IOException("Invalid retention snapshots")
            val published = ChartCacheRecovery.inspectKnown(root, current, limits) as? ChartCacheRecovery.Result.Published
                ?: throw IOException("Current generation unavailable")
            if (published.manifest != current.manifest)
                throw IOException("Current generation changed")
            val previousManifestBytes = ChartCacheRecovery.readMetadata(
                File(previous.directory, ChartCacheManifest.MANIFEST_FILE), ChartCacheManifestPersistence.MAX_MANIFEST_BYTES)
            val previousManifest = kotlinx.serialization.json.Json.decodeFromString<ChartCacheManifest>(
                ChartCacheRecovery.checkedJson(previousManifestBytes))
            if (previousManifest != previous.manifest) throw IOException("Previous manifest changed")
            ChartCacheManifestFiles.verifySnapshotBytes(previous, limits)
            val pointer = kotlinx.serialization.json.Json.decodeFromString<ChartCacheCurrent>(
                ChartCacheRecovery.checkedJson(ChartCacheRecovery.readMetadata(
                    File(root, ChartCacheManifest.CURRENT_FILE), ChartCacheManifestPersistence.MAX_CURRENT_BYTES)))
            if (pointer.generationId != currentId || pointer.previous?.generationId != previousId)
                throw IOException("Retention lineage mismatch")
            val previousHash = ChartCacheManifestFiles.fingerprint(
                File(previous.directory, ChartCacheManifest.MANIFEST_FILE),
                ChartCacheManifestPersistence.MAX_MANIFEST_BYTES).sha256
            if (pointer.previous.manifestSha256 != previousHash)
                throw IOException("Previous lineage integrity mismatch")
            removeRetired(generations, pointer.retired, syncDirectory)
        }

    /** Retry only a retirement recorded by the current pointer, before acquiring new data.
     * Caller holds the repository reader exclusion; no orphan promotion.
     */
    fun resume(store: File, current: ChartCacheSnapshot,
        limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
        syncDirectory: (File) -> Unit = ::forceDirectory): Int =
        ChartCacheTransaction.withWriter(store) { root ->
            val pointer = kotlinx.serialization.json.Json.decodeFromString<ChartCacheCurrent>(
                ChartCacheRecovery.checkedJson(ChartCacheRecovery.readMetadata(
                    File(root, ChartCacheManifest.CURRENT_FILE), ChartCacheManifestPersistence.MAX_CURRENT_BYTES)))
            val retired = pointer.retired ?: return@withWriter 0
            val generations = File(root, "generations")
            if (pointer.generationId != current.manifest.generationId ||
                generations.canonicalFile != generations ||
                ChartCacheRecovery.inspectKnown(root, current, limits) !is ChartCacheRecovery.Result.Published)
                throw IOException("Current retirement snapshot changed")
            // A successfully removed retirement needs no further archive scans.
            // Persist the directory removal before allowing the reference to roll forward.
            if (Files.notExists(File(generations, retired.generationId).toPath(), LinkOption.NOFOLLOW_LINKS)) {
                syncDirectory(generations)
                return@withWriter 0
            }
            val previous = pointer.previous ?: throw IOException("Previous lineage unavailable")
            val directory = File(generations, previous.generationId)
            val file = File(directory, ChartCacheManifest.MANIFEST_FILE)
            if (directory.canonicalFile != directory ||
                ChartCacheManifestFiles.fingerprint(file, ChartCacheManifestPersistence.MAX_MANIFEST_BYTES).sha256 != previous.manifestSha256)
                throw IOException("Previous lineage integrity mismatch")
            val manifest = kotlinx.serialization.json.Json.decodeFromString<ChartCacheManifest>(
                ChartCacheRecovery.checkedJson(ChartCacheRecovery.readMetadata(file,
                    ChartCacheManifestPersistence.MAX_MANIFEST_BYTES)))
            ChartCacheManifestFiles.validate(directory, manifest, previous.generationId, limits)
            // Confirm the observed pointer is durable before irreversible removal.
            syncDirectory(root)
            removeRetired(generations, retired, syncDirectory)
        }

    /** Single-dump policy: retain only the verified current generation, with
     * durable lineage as a resumable deletion journal. Caller excludes readers.
     * Remove the older retired reference before previous, including on reopen.
     * Unreferenced directories and legacy files are never candidates.
     */
    fun retainCurrentOnly(store: File, current: ChartCacheSnapshot,
        limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(),
        syncDirectory: (File) -> Unit = ::forceDirectory): Int =
        ChartCacheTransaction.withWriter(store) { root ->
            val pointer = kotlinx.serialization.json.Json.decodeFromString<ChartCacheCurrent>(
                ChartCacheRecovery.checkedJson(ChartCacheRecovery.readMetadata(
                    File(root, ChartCacheManifest.CURRENT_FILE), ChartCacheManifestPersistence.MAX_CURRENT_BYTES)))
            val generations = File(root, "generations")
            if (pointer.generationId != current.manifest.generationId ||
                generations.canonicalFile != generations ||
                ChartCacheRecovery.inspectKnown(root, current, limits) !is ChartCacheRecovery.Result.Published)
                throw IOException("Current retirement snapshot changed")
            // Confirm the observed publication is durable before deleting anything.
            syncDirectory(root)
            // Ordering is important: a crash can leave previous partially removed
            // only after the older retirement is durably absent.
            val retired = removeRetired(generations, pointer.retired, syncDirectory)
            syncDirectory(generations)
            val previous = removeRetired(generations, pointer.previous, syncDirectory)
            syncDirectory(generations)
            retired + previous
        }

    internal fun forceDirectory(directory: File) {
        java.nio.channels.FileChannel.open(directory.toPath(), java.nio.file.StandardOpenOption.READ)
            .use { it.force(true) }
    }

    /** Caller holds the writer lock and has validated current and previous.
     * Unknown or ambiguous directories are never candidates.
     */
    private fun removeRetired(generations: File, retired: ChartCacheGenerationRef?,
        syncDirectory: ((File) -> Unit)? = null): Int {
        if (retired == null) return 0
        val candidate = File(generations, retired.generationId)
        if (Files.notExists(candidate.toPath(), LinkOption.NOFOLLOW_LINKS)) return 0
        if (candidate.canonicalFile != candidate ||
            !Files.isDirectory(candidate.toPath(), LinkOption.NOFOLLOW_LINKS))
            throw IOException("Invalid retired generation")
        // A crash between removing the last file and the directory can leave
        // an empty directory at the exact recorded retired identity.
        val existing = candidate.listFiles() ?: throw IOException("Retired generation listing unavailable")
        if (existing.isEmpty()) {
            Files.delete(candidate.toPath())
            syncDirectory?.invoke(generations)
            return 1
        }
        val manifestFile = File(candidate, ChartCacheManifest.MANIFEST_FILE)
        val fingerprint = ChartCacheManifestFiles.fingerprint(manifestFile,
            ChartCacheManifestPersistence.MAX_MANIFEST_BYTES)
        if (fingerprint.sha256 != retired.manifestSha256)
            throw IOException("Retired manifest integrity mismatch")
        val manifest = kotlinx.serialization.json.Json.decodeFromString<ChartCacheManifest>(
            ChartCacheRecovery.checkedJson(ChartCacheRecovery.readMetadata(manifestFile,
                ChartCacheManifestPersistence.MAX_MANIFEST_BYTES)))
        if (manifest.generationId != retired.generationId)
            throw IOException("Retired generation identity mismatch")
        val expected = manifest.payloads.map { it.archiveReference }.toSet() +
            setOf(ChartCacheManifest.MANIFEST_FILE, ChartCacheManifest.DATASET_FILE)
        val entries = candidate.listFiles() ?: throw IOException("Retired generation listing unavailable")
        if (entries.any { it.name !in expected || it.canonicalFile != it ||
                !Files.isRegularFile(it.toPath(), LinkOption.NOFOLLOW_LINKS) })
            throw IOException("Unexpected retired generation content")
        // Keep the manifest until all other files are removed so interrupted
        // deletion can still be attributed to the same retired reference.
        for (entry in entries.filter { it.name != ChartCacheManifest.MANIFEST_FILE })
            Files.delete(entry.toPath())
        syncDirectory?.invoke(candidate)
        Files.delete(manifestFile.toPath())
        syncDirectory?.invoke(candidate)
        Files.delete(candidate.toPath())
        syncDirectory?.invoke(generations)
        return 1
    }
}

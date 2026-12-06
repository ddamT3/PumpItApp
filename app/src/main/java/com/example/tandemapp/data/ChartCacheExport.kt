package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Exports only a validated, committed immutable generation. Caller excludes writers/deletion. */
internal object ChartCacheExport {
    fun write(store: File, output: OutputStream, limits: LegacyCacheExtractor.Limits = LegacyCacheExtractor.Limits(), pumperId: String? = null) {
        val root = store.canonicalFile
        val published = ChartCacheRecovery.inspect(root, limits) as? ChartCacheRecovery.Result.Published
            ?: throw IOException("No valid published cache")
        if (pumperId != null && !CacheAccountBinding.matches(published.manifest, pumperId)) throw IOException("Cache account mismatch")
        val prefix = "generations/${published.manifest.generationId}/"
        val files = listOf(ChartCacheManifest.MANIFEST_FILE, ChartCacheManifest.DATASET_FILE) +
            published.manifest.payloads.map { it.archiveReference }
        ZipOutputStream(output).use { zip ->
            fun append(name: String, source: File) {
                zip.putNextEntry(ZipEntry(name))
                source.inputStream().use { it.copyTo(zip, 65536) }
                zip.closeEntry()
            }
            append(ChartCacheManifest.CURRENT_FILE, ChartCacheManifestFiles.resolve(root, ChartCacheManifest.CURRENT_FILE))
            for (name in files) append(prefix + name, ChartCacheManifestFiles.resolve(published.directory, name))
        }
    }
}

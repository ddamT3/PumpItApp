package com.example.tandemapp.data

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption

/** Prepare a dedicated store under an existing, application-owned directory. */
internal object ChartCacheStore {
	fun prepare(parent: File, syncDirectory: (File) -> Unit = ::forceDirectory): File {
		val base = parent.canonicalFile
		if (!base.isDirectory) throw IOException("Cache parent unavailable")
		val root = File(base, "chart-cache-v1")
		ensureDirectory(root)
		val generations = File(root, "generations")
		ensureDirectory(generations)
		// Repeat sync even on retry: an existing directory may not yet be durable.
		syncDirectory(generations)
		syncDirectory(root)
		syncDirectory(base)
		return root
	}

	private fun ensureDirectory(directory: File) {
		val path = directory.toPath()
		if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
			try {
				Files.createDirectory(path)
			} catch (_: java.nio.file.FileAlreadyExistsException) {
				// A concurrent initializer may have created it; validate below.
			}
		}
		if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) ||
			directory.canonicalFile != directory)
			throw IOException("Invalid cache directory")
	}

	private fun forceDirectory(directory: File) {
		FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
	}
}

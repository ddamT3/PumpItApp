package com.example.tandemapp.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream
import java.io.File
import java.util.UUID

/** Explicit export; publish only after the stream closes successfully. */
internal object PublicDownloads {
    fun write(context: Context, filename: String, mime: String, consume: (OutputStream) -> Unit): String {
        require(filename.isNotBlank() && filename == File(filename).name)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q)
            throw IOException("Public Downloads requires Android 10 or later")
        val stem = filename.substringBeforeLast('.', filename)
        val suffix = filename.substringAfterLast('.', "")
        val unique = stem + "_" + UUID.randomUUID().toString() + if (suffix.isEmpty()) "" else ".$suffix"
        val relative = Environment.DIRECTORY_DOWNLOADS + "/PumpItApp/"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, unique)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Cannot create download")
        try {
            (resolver.openOutputStream(uri, "w") ?: throw IOException("Cannot open download")).use(consume)
            val actual = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: unique
            if (resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) != 1)
                throw IOException("Cannot publish download")
            return "Saved: $relative$actual"
        } catch (e: Throwable) {
            try { resolver.delete(uri, null, null) } catch (cleanup: Exception) { e.addSuppressed(cleanup) }
            throw e
        }
    }

    fun copy(context: Context, source: File, mime: String): String =
        write(context, source.name, mime) { output -> source.inputStream().use { it.copyTo(output, 65536) } }
}

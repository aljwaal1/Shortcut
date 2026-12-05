package com.explapp.shortcut.tools

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

object ToolOutputNamePolicy {
    fun sanitize(raw: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/\u0000-\u001F\u007F]"""), "_")
            .replace("..", "_")
            .replace(Regex("_+"), "_")
            .trim()
            .trim('.')
            .take(MAX_NAME_LENGTH)
        return cleaned.takeIf { value -> value.any(Char::isLetterOrDigit) } ?: "Shortcut_output"
    }

    private const val MAX_NAME_LENGTH = 120
}

class ToolOutputStore(private val context: Context) {
    fun create(name: String, mime: String, images: Boolean): Uri =
        allocate(name, mime, images, pending = false)

    /** New outputs remain invisible in the system file list until writing and closing succeed. */
    fun write(name: String, mime: String, images: Boolean, writer: (OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        return publishToolOutput(
            allocate(name, mime, images, pending = true),
            write = { uri ->
                val stream = resolver.openOutputStream(uri, "w")
                    ?: throw IOException("The file provider did not open the output")
                stream.use { output ->
                    // ZIP writers close their wrapped stream. Keep the provider
                    // stream owned here, so a successful close happens once.
                    writer(object : FilterOutputStream(output) {
                        override fun write(bytes: ByteArray, offset: Int, length: Int) =
                            output.write(bytes, offset, length)

                        override fun close() = flush()
                    })
                }
            },
            publish = { uri ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    if (resolver.update(uri, ready, null, null) != 1) {
                        throw IOException("The file provider did not save the output")
                    }
                }
            },
            discard = { uri -> resolver.delete(uri, null, null) },
        )
    }

    private fun allocate(name: String, mime: String, images: Boolean, pending: Boolean): Uri {
        val safeName = ToolOutputNamePolicy.sanitize(name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                if (pending) put(MediaStore.MediaColumns.IS_PENDING, 1)
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (images) "Pictures/Shortcut" else "Download/Shortcut")
            }
            val collection = if (images) {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            return requireNotNull(context.contentResolver.insert(collection, values))
        }

        val type = if (images) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
        val storage = context.getExternalFilesDir(type) ?: throw IOException("App storage is unavailable")
        val directory = File(storage, "Shortcut")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not create the output folder")
        val file = if (!pending) File(directory, safeName) else {
            // Reserve a new file without overwriting an older result with the same name.
            val dot = safeName.lastIndexOf('.')
            val stem = if (dot > 0) safeName.substring(0, dot) else safeName
            val extension = if (dot > 0) safeName.substring(dot) else ""
            var index = 0
            generateSequence { index++ }.map { attempt ->
                File(directory, if (attempt == 0) safeName else "$stem ($attempt)$extension")
            }.first { it.createNewFile() }
        }
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (failure: Exception) {
            if (pending) file.delete()
            throw failure
        }
    }
}

package com.explapp.shortcut.tools

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class ZipInputUnavailable(val fileNumber: Int, cause: Exception) :
    IOException("Could not read selected input $fileNumber", cause)

internal class ZipInputTooLarge : IOException("Selected files exceed the ZIP input size limit")

/** Writes one archive to the pending output. The caller publishes only on success. */
internal object ZipCreationJob {
    fun <T> write(
        output: OutputStream,
        inputs: List<T>,
        readName: (T) -> String?,
        open: (T) -> InputStream?,
        sanitize: (String) -> String,
        maxBytes: Long = 512L * 1024 * 1024,
        onCompleted: (Int) -> Unit = {},
    ) {
        require(inputs.isNotEmpty())
        val usedNames = mutableSetOf<String>()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var bytes = 0L
        ZipOutputStream(output.buffered()).use { zip ->
            inputs.forEachIndexed { index, item ->
                val fileNumber = index + 1
                val name = runCatching { readName(item) }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "file_$fileNumber"
                val safeName = uniqueName(sanitize(name), usedNames)
                readInput(fileNumber) { open(item) ?: throw IOException("Input stream is unavailable") }.use { input ->
                    zip.putNextEntry(ZipEntry(safeName))
                    while (true) {
                        val count = readInput(fileNumber) { input.read(buffer) }
                        if (count < 0) break
                        if (count > maxBytes - bytes) throw ZipInputTooLarge()
                        bytes += count
                        zip.write(buffer, 0, count)
                    }
                    zip.closeEntry()
                }
                onCompleted(fileNumber)
            }
        }
    }

    private inline fun <T> readInput(fileNumber: Int, operation: () -> T): T = try {
        operation()
    } catch (failure: SecurityException) {
        throw ZipInputUnavailable(fileNumber, failure)
    } catch (failure: IOException) {
        throw ZipInputUnavailable(fileNumber, failure)
    }

    private fun uniqueName(raw: String, used: MutableSet<String>): String {
        if (used.add(raw.lowercase(Locale.ROOT))) return raw
        val dot = raw.lastIndexOf('.')
        val stem = if (dot > 0) raw.substring(0, dot) else raw
        val extension = if (dot > 0) raw.substring(dot) else ""
        var index = 2
        while (true) {
            val name = "${stem}_${index}$extension"
            if (used.add(name.lowercase(Locale.ROOT))) return name
            index++
        }
    }
}

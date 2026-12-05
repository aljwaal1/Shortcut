package com.explapp.shortcut.tools

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

internal object ZipExtractionJob {
    private const val ENTRY_LIMIT = 2_000
    private const val BYTE_LIMIT = 1_073_741_824L

    fun extract(
        source: InputStream,
        destination: File,
        maxEntries: Int = ENTRY_LIMIT,
        maxBytes: Long = BYTE_LIMIT,
    ): List<File> = source.use { input ->
        // Never delete or overwrite a preexisting directory during rollback.
        if (!destination.mkdir()) throw IOException("Could not create an extraction directory")
        try {
            val root = destination.canonicalFile
            val files = mutableListOf<File>()
            val compressed = PushbackInputStream(input.buffered(), 4)
            val signature = ByteArray(4)
            try {
                DataInputStream(compressed).readFully(signature)
            } catch (_: EOFException) {
                throw ZipException("This is not a ZIP archive")
            }
            if (!validSignature(signature)) throw ZipException("This is not a ZIP archive")
            compressed.unread(signature)
            var bytes = 0L
            var count = 0
            ZipInputStream(compressed).use { zip ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > maxEntries) throw ZipException("ZIP contains too many entries")
                    val output = File(root, entry.name).canonicalFile
                    if (!output.path.startsWith(root.path + File.separator)) {
                        throw ZipException("ZIP contains an unusable entry path")
                    }
                    if (entry.isDirectory) {
                        if (!output.isDirectory && !output.mkdirs()) throw IOException("Could not create a folder")
                    } else {
                        val parent = output.parentFile ?: throw IOException("Invalid output file")
                        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Could not create a folder")
                        if (!output.createNewFile()) throw ZipException("ZIP contains duplicate file names")
                        output.outputStream().buffered().use { out ->
                            while (true) {
                                val read = zip.read(buffer)
                                if (read < 0) break
                                bytes += read
                                if (bytes > maxBytes) throw ZipException("ZIP expands beyond the size limit")
                                out.write(buffer, 0, read)
                            }
                        }
                        files += output
                    }
                    zip.closeEntry()
                }
            }
            if (files.isEmpty()) destination.deleteRecursively()
            files
        } catch (failure: Throwable) {
            destination.deleteRecursively()
            throw failure
        }
    }

    private fun validSignature(bytes: ByteArray): Boolean =
        bytes.size == 4 && bytes[0] == 80.toByte() && bytes[1] == 75.toByte() &&
            ((bytes[2] == 3.toByte() && bytes[3] == 4.toByte()) ||
                (bytes[2] == 5.toByte() && bytes[3] == 6.toByte()))
}

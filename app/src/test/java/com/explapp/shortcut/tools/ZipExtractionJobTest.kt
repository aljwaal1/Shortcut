package com.explapp.shortcut.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipExtractionJobTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun extractedFilesKeepOriginalNamesAndRelativeFolders() {
        val root = folder.root.resolve("extracted")
        val files = ZipExtractionJob.extract(
            archive("صور/" to "", "صور/فاتورة.txt" to "invoice", "notes.txt" to "notes"),
            root,
        )
        assertEquals(listOf("صور/فاتورة.txt", "notes.txt"), files.map { it.relativeTo(root).invariantSeparatorsPath })
        assertEquals(listOf("invoice", "notes"), files.map { it.readText() })
    }

    @Test
    fun failedArchiveExtractionCleansUpItsOwnPartiallyWrittenFiles() {
        val root = folder.root.resolve("extracted")
        assertThrows(IOException::class.java) {
            ZipExtractionJob.extract(
                archive("report.txt" to "existing bytes", "summary.txt" to "more bytes"),
                root,
                maxBytes = 17,
            )
        }
        assertFalse("a failed batch must not leave partial files", root.exists())
    }

    @Test
    fun emptyArchiveReturnsAnEmptyListInsteadOfAnUnusableDirectory() {
        val root = folder.root.resolve("extracted")
        assertEquals(emptyList<Any>(), ZipExtractionJob.extract(archive(), root))
        assertFalse(root.exists())
    }

    private fun archive(vararg entries: Pair<String, String>) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            entries.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray().inputStream()
}

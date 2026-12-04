package com.explapp.shortcut.ui

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceTemporaryFilesTest {
    @Test fun onlyKnownExpiredWorkingFilesAreRemoved() {
        val root = Files.createTempDirectory("shortcut-cache-test").toFile()
        val now = 15L * 24 * 60 * 60 * 1000
        try {
            val old = root.resolve("shortcut_reader_123.pdf").apply { writeText("old"); setLastModified(1) }
            val fresh = root.resolve("capture_24.png").apply { writeText("fresh"); setLastModified(now) }
            val backup = root.resolve("backup.json").apply { writeText("backup"); setLastModified(1) }
            val managed = root.resolve("shortcut_pdf_123.pdf").apply { mkdir(); setLastModified(1) }
            assertEquals(1, WorkspaceTemporaryFiles.clean(root, now))
            assertFalse(old.exists())
            assertTrue(fresh.exists())
            assertTrue(backup.exists())
            assertTrue(managed.isDirectory)
        } finally {
            root.deleteRecursively()
        }
    }
}

package com.explapp.shortcut.tools

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ZipCreationJobTest {
    @Test
    fun roundTripsArabicNamesAndBytesAndProgressUsesCompletedEntries() {
        val output = ByteArrayOutputStream()
        val progress = mutableListOf<Int>()
        val inputs = listOf("رصيد.TXT" to "رصيد 123", "رصيد.txt" to "", "رصيد_2.txt" to "tail")
        ZipCreationJob.write(output, inputs, { it.first }, { it.second.byteInputStream() },
            sanitize = { it }, onCompleted = { progress.add(it) })
        val entries = ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name to zip.readBytes().decodeToString() }.toList()
        }
        assertEquals(listOf("رصيد.TXT" to "رصيد 123", "رصيد_2.txt" to "", "رصيد_2_2.txt" to "tail"), entries)
        assertEquals(listOf(1, 2, 3), progress)
    }

    @Test
    fun reportsTheFailingFileAndRollsBackPartialOutput() {
        val discarded = mutableListOf<String>()
        val published = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        val error = assertThrows(ZipInputUnavailable::class.java) {
            publishToolOutput("pending",
                write = {
                    ZipCreationJob.write(ByteArrayOutputStream(), listOf("first", "second"),
                        { it }, { if (it == "first") byteArrayOf(1).inputStream() else throw IOException() },
                        sanitize = { it }, onCompleted = { progress.add(it) })
                }, publish = { published.add(it) }, discard = { discarded.add(it) })
        }
        assertEquals(2, error.fileNumber)
        assertEquals(listOf(1), progress)
        assertEquals(listOf("pending"), discarded)
        assertEquals(emptyList<String>(), published)
    }

    @Test
    fun rejectsActualBytesOverTheLimitBeforeReportingAFileComplete() {
        val progress = mutableListOf<Int>()
        assertThrows(ZipInputTooLarge::class.java) {
            ZipCreationJob.write(ByteArrayOutputStream(), listOf("a"),
                { it }, { ByteArray(9).inputStream() }, { it }, maxBytes = 8,
                onCompleted = { progress.add(it) })
        }
        assertEquals(emptyList<Int>(), progress)
    }

    @Test
    fun fallsBackWhenMetadataIsUnavailableAndAcceptsExactByteLimit() {
        val output = ByteArrayOutputStream()
        ZipCreationJob.write(output, listOf("a"), { throw SecurityException() },
            { byteArrayOf(7).inputStream() }, { it }, maxBytes = 1)
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            assertEquals("file_1", zip.nextEntry.name)
            assertEquals(7, zip.read())
        }
    }
}

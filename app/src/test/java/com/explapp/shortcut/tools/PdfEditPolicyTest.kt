package com.explapp.shortcut.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import java.io.ByteArrayOutputStream
import org.junit.Test

class PdfEditPolicyTest {
    @Test fun requiresAtLeastTwoInputsForMergeAndExactlyOneForCompression() {
        assertFalse(PdfEditMode.MERGE.accepts(1))
        assertTrue(PdfEditMode.MERGE.accepts(2))
        assertFalse(PdfEditMode.MERGE.accepts(21))
        assertTrue(PdfEditMode.COMPRESS.accepts(1))
        assertFalse(PdfEditMode.COMPRESS.accepts(2))
    }

    @Test fun refusesUnboundedContentProviderStreamsBeforeWritingExtraBytes() {
        val output = ByteArrayOutputStream()
        assertThrows(PdfEditInputLimitException::class.java) {
            PdfEditEngine.copyChecked(ByteArray(100).inputStream(), output, {}, maxBytes = 99)
        }
        assertEquals(0, output.size())
    }

    @Test fun neverCallsAnEqualLargerOrEmptyCopyCompressed() {
        assertFalse(PdfEditMode.COMPRESS.keepResult(100, 100))
        assertFalse(PdfEditMode.COMPRESS.keepResult(100, 101))
        assertFalse(PdfEditMode.COMPRESS.keepResult(100, 0))
        assertTrue(PdfEditMode.COMPRESS.keepResult(100, 99))
        assertTrue(PdfEditMode.MERGE.keepResult(100, 101))
    }
}

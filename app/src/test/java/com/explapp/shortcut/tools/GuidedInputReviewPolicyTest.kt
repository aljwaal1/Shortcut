package com.explapp.shortcut.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class GuidedInputReviewPolicyTest {
    @Test fun readableProviderNamesKeepArabicAndFileExtension() {
        assertEquals("كشف رواتب.pdf", GuidedInputReviewPolicy.displayName("  كشف  رواتب.pdf  ", "File 1"))
    }

    @Test fun directionalOverridesAndControlCharactersDoNotMasqueradeAsFileNames() {
        assertEquals("reportpdf.exe", GuidedInputReviewPolicy.displayName("report\u202Epdf.exe", "File 1"))
        assertEquals("كشف الرواتب.pdf", GuidedInputReviewPolicy.displayName("كشف\nالرواتب.pdf", "ملف ١"))
    }

    @Test fun missingNameUsesProvidedLabelWithoutRequestingTheUri() {
        assertEquals("ملف ٢", GuidedInputReviewPolicy.displayName(null, "ملف ٢"))
        assertEquals("File 2", GuidedInputReviewPolicy.displayName(" \u202E ", "File 2"))
    }

    @Test fun longNamesHaveBoundedPresentation() {
        val name = "x".repeat(400) + ".pdf"
        val result = GuidedInputReviewPolicy.displayName(name, "File 1")
        assertEquals(160, result.length)
        assertEquals(true, result.endsWith(".pdf"))
    }
}

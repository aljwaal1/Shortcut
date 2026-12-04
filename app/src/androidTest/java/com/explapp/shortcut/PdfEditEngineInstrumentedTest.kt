package com.explapp.shortcut

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.explapp.shortcut.tools.PdfEditEngine
import com.explapp.shortcut.tools.PdfEditMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfEditEngineInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun mergeKeepsInputOrderPageSizesAndSearchableText() = fixture { dir ->
        val first = source(dir, "first", "First input", width = 300f)
        val second = source(dir, "second", "Second input", width = 400f)
        val original = first.readBytes()
        val out = File(dir, "combined.pdf")
        val result = PdfEditEngine.edit(PdfEditMode.MERGE, listOf(second, first), out)
        assertTrue(result.created)
        assertArrayEquals(original, first.readBytes())
        PDDocument.load(out).use { merged ->
            assertEquals(2, merged.numberOfPages)
            assertEquals(400f, merged.getPage(0).mediaBox.width, 0.1f)
            assertEquals(300f, merged.getPage(1).mediaBox.width, 0.1f)
            val text = PDFTextStripper().getText(merged)
            assertTrue(text.indexOf("Second input") in 0 until text.indexOf("First input"))
        }
    }

    @Test fun compressionKeepsSearchableTextAndOnlyExposesSmallerOutput() = fixture { dir ->
        val original = source(dir, "raw", "Searchable invoice", pad = 120_000)
        val originalBytes = original.readBytes()
        val out = File(dir, "compressed.pdf")
        val result = PdfEditEngine.edit(PdfEditMode.COMPRESS, listOf(original), out)
        assertTrue(result.created)
        assertTrue(out.length() < original.length())
        PDDocument.load(out).use { assertTrue(PDFTextStripper().getText(it).contains("Searchable invoice")) }
        assertArrayEquals(originalBytes, original.readBytes())
    }

    @Test fun secondLosslessPassDoesNotOfferALargerOrEqualCopy() = fixture { dir ->
        val original = source(dir, "compressible", "Searchable invoice", pad = 120_000)
        val compressed = File(dir, "compressed.pdf")
        check(PdfEditEngine.edit(PdfEditMode.COMPRESS, listOf(original), compressed).created)
        val repeated = File(dir, "repeated.pdf")
        assertFalse(PdfEditEngine.edit(PdfEditMode.COMPRESS, listOf(compressed), repeated).created)
        assertFalse(repeated.exists())
    }

    @Test fun corruptFileDoesNotLeavePartialOutput() = fixture { dir ->
        val source = File(dir, "wrong.pdf").apply { writeText("not a supported document") }
        val out = File(dir, "result.pdf")
        assertTrue(runCatching { PdfEditEngine.edit(PdfEditMode.COMPRESS, listOf(source), out) }.isFailure)
        assertFalse(out.exists())
    }

    private fun fixture(block: (File) -> Unit) {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "pdf-editor-test-" + System.nanoTime()).apply { mkdir() }
        try { block(dir) } finally { dir.deleteRecursively() }
    }

    @Suppress("DEPRECATION")
    private fun source(dir: File, name: String, text: String, width: Float = 320f, pad: Int = 0): File =
        File(dir, "$name.pdf").also { file ->
            PDDocument().use { document ->
                val page = PDPage(PDRectangle(width, 420f))
                document.addPage(page)
                PDPageContentStream(document, page, PDPageContentStream.AppendMode.OVERWRITE, false).use {
                    it.beginText()
                    it.setFont(PDType1Font.HELVETICA, 18f)
                    it.newLineAtOffset(25f, 355f)
                    it.showText(text)
                    it.endText()
                    if (pad > 0) it.appendRawCommands("%" + "a".repeat(pad) + "\n")
                }
                document.save(file)
            }
        }
}

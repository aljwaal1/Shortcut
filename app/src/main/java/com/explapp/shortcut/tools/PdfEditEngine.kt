package com.explapp.shortcut.tools

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.DeflaterOutputStream

internal enum class PdfEditMode {
    MERGE, COMPRESS;

    fun accepts(files: Int): Boolean = when (this) {
        MERGE -> files in 2..20
        COMPRESS -> files == 1
    }

    fun keepResult(beforeBytes: Long, afterBytes: Long): Boolean =
        afterBytes > 0 && (this == MERGE || afterBytes < beforeBytes)
}

internal class UnsupportedPdfEditException : IllegalArgumentException()

internal data class PdfEditResult(val created: Boolean, val beforeBytes: Long, val afterBytes: Long)

internal object PdfEditEngine {
    const val maxInputBytes = 200L * 1024 * 1024
    private const val maxScratchBytes = 768L * 1024 * 1024
    private val protectedStreamTypes = setOf("XRef", "ObjStm", "Metadata")

    /**
     * Merge logical page trees; compression deflates only unfiltered streams, byte for byte.
     * Text, vector content, image samples and document metadata are not rasterized or resampled.
     */
    fun edit(
        mode: PdfEditMode,
        inputs: List<File>,
        output: File,
        ensureActive: () -> Unit = {},
        progress: (Int, Int) -> Unit = { _, _ -> },
    ): PdfEditResult {
        require(mode.accepts(inputs.size))
        require(!output.exists() && inputs.none { it.canonicalFile == output.canonicalFile })
        val before = inputs.sumOf(File::length)
        require(before in 1..maxInputBytes)
        val workDir = requireNotNull(output.parentFile)
        val memory = { MemoryUsageSetting.setupTempFileOnly(maxScratchBytes).setTempDir(workDir) }
        try {
            when (mode) {
                PdfEditMode.MERGE -> PDDocument(memory()).use { destination ->
                    val merger = PDFMergerUtility()
                    inputs.forEachIndexed { index, file ->
                        ensureActive()
                        PDDocument.load(file, memory()).use { source ->
                            checkEditable(source)
                            merger.appendDocument(destination, source)
                        }
                        progress(index + 1, inputs.size)
                    }
                    ensureActive()
                    destination.save(output)
                }
                PdfEditMode.COMPRESS -> PDDocument.load(inputs.single(), memory()).use { document ->
                    checkEditable(document)
                    val unfiltered = document.document.objects.mapNotNull { it.`object` as? COSStream }
                        .filter { stream ->
                            stream.filters == null && stream.getDictionaryObject(COSName.DECODE_PARMS) == null &&
                                stream.getDictionaryObject(COSName.getPDFName("F")) == null &&
                                stream.getNameAsString(COSName.TYPE) !in protectedStreamTypes && stream.length >= 128L
                        }
                    val buffer = File.createTempFile("deflate-", ".tmp", workDir)
                    try {
                        unfiltered.forEachIndexed { index, stream ->
                            ensureActive()
                            stream.createRawInputStream().use { input ->
                                DeflaterOutputStream(buffer.outputStream().buffered()).use { result ->
                                    copyChecked(input, result, ensureActive)
                                }
                            }
                            if (buffer.length() + 40 < stream.length) {
                                stream.createRawOutputStream().use { out ->
                                    buffer.inputStream().use { input -> copyChecked(input, out, ensureActive) }
                                }
                                stream.setItem(COSName.FILTER, COSName.FLATE_DECODE)
                            }
                            progress(index + 1, unfiltered.size)
                        }
                    } finally {
                        buffer.delete()
                    }
                    ensureActive()
                    document.save(output)
                }
            }
            ensureActive()
            val after = output.length()
            val keep = mode.keepResult(before, after)
            if (!keep) output.delete()
            return PdfEditResult(keep, before, if (keep) after else before)
        } catch (failure: Exception) {
            output.delete()
            throw failure
        }
    }

    private fun checkEditable(document: PDDocument) {
        if (document.isEncrypted || document.signatureDictionaries.isNotEmpty()) throw UnsupportedPdfEditException()
        require(document.numberOfPages > 0)
    }

    fun copyChecked(input: InputStream, output: OutputStream, ensureActive: () -> Unit, maxBytes: Long = Long.MAX_VALUE): Long {
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            ensureActive()
            val count = input.read(buffer)
            if (count < 0) return copied
            copied += count
            if (copied > maxBytes) throw PdfEditInputLimitException()
            output.write(buffer, 0, count)
        }
    }
}

internal class PdfEditInputLimitException : IllegalArgumentException()

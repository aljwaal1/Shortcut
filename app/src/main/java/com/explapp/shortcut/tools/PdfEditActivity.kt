package com.explapp.shortcut.tools

import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.explapp.shortcut.ui.ShortcutTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PdfEditActivity : AppCompatActivity() {
    private data class Input(val uri: Uri, val name: String)
    private data class Output(val file: File, val result: PdfEditResult)
    private enum class Notice { NO_REDUCTION, INPUT_LIMIT, UNSUPPORTED, BAD_INPUT, SAVE_FAILED, SAVED, CANCELLED }

    private lateinit var mode: PdfEditMode
    private var inputs by mutableStateOf<List<Input>>(emptyList())
    private var output by mutableStateOf<Output?>(null)
    private var notice by mutableStateOf<Notice?>(null)
    private var busy by mutableStateOf(false)
    private var progress by mutableStateOf<Float?>(null)
    private var job: Job? = null
    private val cacheRoot get() = File(cacheDir, "pdf-editor")

    private val pickPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { receive(listOf(it)) }
    }
    private val pickMultiple = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) receive(uris)
    }
    private val destination = registerForActivityResult(ActivityResultContracts.CreateDocument(MIME)) { uri ->
        val file = output?.file
        if (file != null && uri != null) saveCopy(file, uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = if (intent.getStringExtra(EXTRA_MODE) == ToolId.PDF_COMPRESS.name) PdfEditMode.COMPRESS else PdfEditMode.MERGE
        val uris = savedInstanceState?.getStringArrayList("inputs").orEmpty()
        val names = savedInstanceState?.getStringArrayList("names").orEmpty()
        inputs = uris.zip(names) { uri, name -> Input(Uri.parse(uri), name) }
        savedInstanceState?.getString("file")?.let(::File)?.takeIf(File::isFile)?.let { file ->
            if (file.canonicalFile.toPath().startsWith(cacheRoot.canonicalFile.toPath())) {
                output = Output(file, PdfEditResult(true, savedInstanceState.getLong("size"), file.length()))
            }
        }
        setContent { ShortcutTheme { EditScreen() } }
        lifecycleScope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            cacheRoot.listFiles()?.filter { it.name.startsWith("job-") && it.lastModified() < cutoff }
                ?.forEach(File::deleteRecursively)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("inputs", ArrayList(inputs.map { it.uri.toString() }))
        outState.putStringArrayList("names", ArrayList(inputs.map { it.name }))
        output?.let {
            outState.putString("file", it.file.path)
            outState.putLong("size", it.result.beforeBytes)
        }
        super.onSaveInstanceState(outState)
    }

    private fun receive(uris: List<Uri>) {
        if (busy) return
        val selected = uris.distinct()
        if (selected.size > 20) {
            notice = Notice.INPUT_LIMIT
            return
        }
        busy = true
        progress = null
        notice = null
        job = lifecycleScope.launch {
            try {
                val picked = withContext(Dispatchers.IO) {
                    selected.map { uri ->
                        val name = runCatching {
                            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                                if (it.moveToFirst()) it.getString(0) else null
                            }
                        }.getOrNull()
                        Input(uri, name?.takeIf(String::isNotBlank)?.take(160) ?: "PDF")
                    }
                }
                inputs = picked
                output = null
            } catch (cancelled: CancellationException) {
                notice = Notice.CANCELLED
                throw cancelled
            } finally { busy = false }
        }
    }

    private fun process() {
        if (busy || !mode.accepts(inputs.size)) return
        val selection = inputs.toList()
        notice = null
        output = null
        busy = true
        progress = null
        job = lifecycleScope.launch {
            var directory: File? = null
            var keep = false
            try {
                val generated = withContext(Dispatchers.IO) {
                    PDFBoxResourceLoader.init(applicationContext)
                    check(cacheRoot.exists() || cacheRoot.mkdirs())
                    val work = File(cacheRoot, "job-" + java.util.UUID.randomUUID()).apply { check(mkdir()) }
                    directory = work
                    var remaining = PdfEditEngine.maxInputBytes
                    val local = selection.mapIndexed { index, item ->
                        ensureActive()
                        File(work, "input-$index.tmp").also { copy ->
                            requireNotNull(contentResolver.openInputStream(item.uri)).use { input ->
                                copy.outputStream().use { out ->
                                    remaining -= PdfEditEngine.copyChecked(input, out, { ensureActive() }, remaining)
                                }
                            }
                        }
                    }
                    val name = if (mode == PdfEditMode.MERGE) "Shortcut-merged.pdf" else "Shortcut-compressed.pdf"
                    val resultFile = File(work, name)
                    val result = PdfEditEngine.edit(mode, local, resultFile, { ensureActive() }) { done, total ->
                        runOnUiThread { if (busy) progress = (done.toFloat() / total) * 0.9f }
                    }
                    local.forEach(File::delete)
                    Output(resultFile, result)
                }
                keep = generated.result.created
                if (keep) output = generated else notice = Notice.NO_REDUCTION
            } catch (cancelled: CancellationException) {
                notice = Notice.CANCELLED
                throw cancelled
            } catch (_: PdfEditInputLimitException) {
                notice = Notice.INPUT_LIMIT
            } catch (_: UnsupportedPdfEditException) {
                notice = Notice.UNSUPPORTED
            } catch (_: InvalidPasswordException) {
                notice = Notice.UNSUPPORTED
            } catch (_: Exception) {
                notice = Notice.BAD_INPUT
            } finally {
                if (!keep) directory?.deleteRecursively()
                busy = false
                progress = null
            }
        }
    }

    private fun saveCopy(file: File, uri: Uri) {
        if (busy) return
        busy = true
        notice = null
        progress = null
        job = lifecycleScope.launch {
            var saved = false
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openOutputStream(uri, "w")).use { out ->
                        file.inputStream().use { input -> PdfEditEngine.copyChecked(input, out, { ensureActive() }) }
                    }
                }
                saved = true
                notice = Notice.SAVED
            } catch (cancelled: CancellationException) {
                notice = Notice.CANCELLED
                throw cancelled
            } catch (_: Exception) {
                notice = Notice.SAVE_FAILED
            } finally {
                // ACTION_CREATE_DOCUMENT creates a new entry rather than overwriting a source.
                if (!saved) withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }
                }
                busy = false
            }
        }
    }

    private fun move(index: Int, up: Boolean) {
        if (busy) return
        val next = index + if (up) -1 else 1
        if (next !in inputs.indices) return
        inputs = inputs.toMutableList().apply { add(next, removeAt(index)) }
        output = null
        notice = null
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun EditScreen() {
        val ar = LocalConfiguration.current.locales[0].language == "ar"
        fun tr(en: String, arabic: String) = if (ar) arabic else en
        val merge = mode == PdfEditMode.MERGE
        val title = if (merge) tr("Merge PDF files", "دمج ملفات PDF") else tr("Compress PDF", "ضغط PDF")
        Scaffold { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TextButton(onClick = { job?.cancel(); finish() }) { Text(tr("Back", "رجوع")) }
                    Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                    Text(
                        if (merge) tr("Choose PDF files and arrange the page order. Your originals stay unchanged.",
                            "اختر ملفات PDF ورتّبها حسب ترتيب الصفحات المطلوب. تبقى الملفات الأصلية دون تغيير.")
                        else tr("Optimize PDF data without lowering quality or converting searchable text to images.",
                            "حسّن حجم ملف PDF دون خفض الجودة أو تحويل النص القابل للبحث إلى صور."),
                    )
                    OutlinedButton(
                        onClick = { if (merge) pickMultiple.launch(arrayOf(MIME)) else pickPdf.launch(arrayOf(MIME)) },
                        enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (merge) tr("Choose PDF files", "اختيار ملفات PDF") else tr("Choose a PDF", "اختيار ملف PDF")) }
                    if (inputs.isEmpty()) Text(
                        if (merge) tr("Choose 2 to 20 files, up to 200 MB total.", "اختر ملفين إلى ٢٠ ملفًا بحجم إجمالي لا يتجاوز ٢٠٠ ميغابايت.")
                        else tr("Choose one file up to 200 MB.", "اختر ملفًا واحدًا بحجم لا يتجاوز ٢٠٠ ميغابايت."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    inputs.forEachIndexed { index, item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${index + 1}. ${item.name}", style = MaterialTheme.typography.titleMedium)
                                if (merge) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = { move(index, true) }, enabled = !busy && index > 0,
                                        modifier = Modifier.semantics { contentDescription = tr("Move ${item.name} up", "نقل ${item.name} إلى الأعلى") },
                                    ) { Text(tr("Move up", "إلى الأعلى")) }
                                    TextButton(
                                        onClick = { move(index, false) }, enabled = !busy && index < inputs.lastIndex,
                                        modifier = Modifier.semantics { contentDescription = tr("Move ${item.name} down", "نقل ${item.name} إلى الأسفل") },
                                    ) { Text(tr("Move down", "إلى الأسفل")) }
                                }
                            }
                        }
                    }
                    Button(onClick = ::process, enabled = !busy && mode.accepts(inputs.size), modifier = Modifier.fillMaxWidth()) {
                        Text(if (merge) tr("Merge files", "دمج الملفات") else tr("Compress file", "ضغط الملف"))
                    }
                    if (busy) {
                        val fraction = progress
                        if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        Text(tr("Working…", "جارٍ تنفيذ العملية…"), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        TextButton(onClick = { job?.cancel() }) { Text(tr("Cancel", "إلغاء")) }
                    }
                    notice?.let { information ->
                        val message = when (information) {
                            Notice.NO_REDUCTION -> tr("The file is already optimized. No larger or equal-sized copy was created.", "لم ينتج عن الضغط دون فقدان حجم أصغر. لم يُنشأ ملف بديل.")
                            Notice.INPUT_LIMIT -> tr("Choose no more than 20 files with a combined size of at most 200 MB.", "اختر ٢٠ ملفًا على الأكثر بحجم إجمالي لا يتجاوز ٢٠٠ ميغابايت.")
                            Notice.UNSUPPORTED -> tr("Password-protected or digitally signed PDFs are not supported.", "لا تدعم الأداة ملفات PDF المحمية بكلمة مرور أو الموقّعة رقميًا.")
                            Notice.BAD_INPUT -> tr("Could not process this PDF. Check that it opens and that your device has enough free space.", "تعذّرت معالجة الملف. تأكد من إمكانية فتحه ومن وجود مساحة تخزين كافية.")
                            Notice.SAVE_FAILED -> tr("Could not save this copy. Try a different folder.", "تعذّر حفظ النسخة. جرّب مجلدًا آخر.")
                            Notice.SAVED -> tr("A copy was saved to your chosen location.", "حُفظت نسخة في المكان الذي اخترته.")
                            Notice.CANCELLED -> tr("Operation cancelled.", "تم إلغاء العملية.")
                        }
                        Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    output?.let { ready ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(tr("Result ready", "النتيجة جاهزة"), style = MaterialTheme.typography.titleLarge)
                                Text(ready.file.name)
                                val origin = android.text.format.Formatter.formatFileSize(this@PdfEditActivity, ready.result.beforeBytes)
                                val size = android.text.format.Formatter.formatFileSize(this@PdfEditActivity, ready.result.afterBytes)
                                Text(if (merge) size else tr("Original: $origin · Result: $size", "الأصل: $origin · النتيجة: $size"))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Button(enabled = !busy, onClick = { destination.launch(ready.file.name) }) { Text(tr("Save copy", "حفظ نسخة")) }
                                    TextButton(enabled = !busy, onClick = { ToolResultActions.open(this@PdfEditActivity, Uri.fromFile(ready.file), MIME) }) { Text(tr("Open", "فتح")) }
                                    TextButton(enabled = !busy, onClick = { ToolResultActions.share(this@PdfEditActivity, listOf(Uri.fromFile(ready.file)), MIME) }) { Text(tr("Share", "مشاركة")) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "pdf_edit_mode"
        private const val MIME = "application/pdf"
    }
}

package com.explapp.shortcut.tools

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.explapp.shortcut.ui.ShortcutTheme
import com.explapp.shortcut.ui.WorkspaceHeading
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class QuickFileActivity : AppCompatActivity() {
    private lateinit var tool: ToolId
    private var selectedFiles by mutableStateOf<List<Uri>>(emptyList())
    private var qrText by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var output by mutableStateOf<Uri?>(null)

    private val filesPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        if (uris.size > MAX_ZIP_FILES) {
            error = local("Choose up to $MAX_ZIP_FILES files.", "اختر ما لا يزيد عن $MAX_ZIP_FILES ملفًا.")
            return@registerForActivityResult
        }
        selectedFiles = uris
        output = null
        error = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tool = runCatching { ToolId.valueOf(intent.getStringExtra(EXTRA_TOOL).orEmpty()) }.getOrElse {
            finish(); return
        }
        if (tool != ToolId.QR_CREATE && tool != ToolId.ZIP_FILES) {
            finish(); return
        }
        selectedFiles = savedInstanceState?.getStringArrayList("selected_files").orEmpty().map(Uri::parse)
        qrText = savedInstanceState?.getString("qr_text").orEmpty()
        output = savedInstanceState?.getString("output")?.let(Uri::parse)
        val isQr = tool == ToolId.QR_CREATE
        setContent {
            ShortcutTheme {
                Surface {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding()
                            .verticalScroll(rememberScrollState()).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TextButton(onClick = ::finish) { Text(local("Back", "رجوع")) }
                        if (isQr) {
                            WorkspaceHeading(
                                local("Create a QR code", "إنشاء رمز QR"),
                                local("Enter text or a link, then create an image you can save or share.",
                                    "أدخل نصًا أو رابطًا لإنشاء صورة تستطيع حفظها أو مشاركتها."),
                            )
                            OutlinedTextField(
                                value = qrText,
                                onValueChange = { qrText = it; output = null; error = null },
                                label = { Text(local("Text or link", "نص أو رابط")) },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            WorkspaceHeading(
                                local("Create a ZIP archive", "إنشاء ملف ZIP"),
                                local("Select the files to combine. The originals will not change.",
                                    "اختر الملفات التي تريد جمعها. ستبقى الملفات الأصلية كما هي."),
                            )
                            OutlinedButton(
                                onClick = { filesPicker.launch(arrayOf("*/*")) },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (selectedFiles.isEmpty()) local("Choose files", "اختر الملفات") else local("Change files", "تغيير الملفات"))
                            }
                            if (selectedFiles.isNotEmpty()) {
                                Text(local("Selected files: ${selectedFiles.size}", "الملفات المختارة: ${selectedFiles.size}"))
                            }
                        }
                        Button(
                            onClick = {
                                if (isQr) {
                                    val text = qrText
                                    runJob(
                                        work = { createQr(text) },
                                        failureMessage = local(
                                            "Could not create the QR image. Try shorter text or check available storage.",
                                            "تعذر إنشاء صورة QR. جرّب نصًا أقصر أو تحقّق من مساحة التخزين.",
                                        ),
                                    )
                                } else {
                                    val files = selectedFiles
                                    runJob(
                                        work = { createZip(files) },
                                        failureMessage = local(
                                            "Could not create the ZIP. Check that the selected files can be opened and there is enough storage.",
                                            "تعذر إنشاء ملف ZIP. تأكد أن الملفات قابلة للفتح وأن مساحة التخزين كافية.",
                                        ),
                                    )
                                }
                            },
                            enabled = !busy && (if (isQr) qrText.isNotBlank() else selectedFiles.isNotEmpty()),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (isQr) local("Create QR code", "إنشاء رمز QR") else local("Create ZIP", "إنشاء ZIP"))
                        }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(local("Creating the file…", "جارٍ إنشاء الملف…"))
                        }
                        error?.let {
                            Text(it, color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        output?.let { uri ->
                            val mime = ToolOutputResultPolicy.forTool(tool).mime
                            val location = if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                                local("Saved in Shortcut storage. Open or share it to use it elsewhere.",
                                    "حُفظ في مساحة Shortcut. افتحه أو شاركه لاستخدامه خارج التطبيق.")
                            } else if (isQr) {
                                local("Saved in Pictures/Shortcut.", "حُفظ في الصور/Shortcut.")
                            } else {
                                local("Saved in Downloads/Shortcut.", "حُفظ في التنزيلات/Shortcut.")
                            }
                            WorkspaceHeading(local("File ready", "الملف جاهز"), location)
                            OutlinedButton(onClick = { ToolResultActions.open(this@QuickFileActivity, uri, mime) }) {
                                Text(local("Open file", "فتح الملف"))
                            }
                            OutlinedButton(onClick = { ToolResultActions.share(this@QuickFileActivity, listOf(uri), mime) }) {
                                Text(local("Share file", "مشاركة الملف"))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("selected_files", ArrayList(selectedFiles.map(Uri::toString)))
        outState.putString("qr_text", qrText.take(MAX_RESTORED_QR_TEXT))
        outState.putString("output", output?.toString())
        super.onSaveInstanceState(outState)
    }

    private fun runJob(work: () -> Uri, failureMessage: String) {
        if (busy) return
        busy = true
        output = null
        error = null
        Thread {
            val result = runCatching(work)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                busy = false
                result.onSuccess { output = it }.onFailure { error = failureMessage }
            }
        }.start()
    }

    private fun createQr(text: String): Uri {
        val matrix = MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, 900, 900)
        val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
        try {
            val pixels = IntArray(matrix.width * matrix.height) { index ->
                if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
            }
            bitmap.setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
            return ToolOutputStore(applicationContext).write("QR_${System.currentTimeMillis()}.png", "image/png", true) { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun createZip(uris: List<Uri>): Uri =
        ToolOutputStore(applicationContext).write("Shortcut_${System.currentTimeMillis()}.zip", "application/zip", false) { raw ->
            val usedNames = mutableSetOf<String>()
            var totalBytes = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            ZipOutputStream(raw.buffered()).use { zip ->
                uris.forEachIndexed { index, uri ->
                    val original = queryName(uri).ifBlank { "file_${index + 1}" }
                    val name = uniqueZipName(ToolOutputNamePolicy.sanitize(original), usedNames)
                    zip.putNextEntry(ZipEntry(name))
                    val input = contentResolver.openInputStream(uri) ?: throw IOException("Input file is unavailable")
                    input.use { source ->
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            totalBytes += read
                            if (totalBytes > MAX_ZIP_INPUT_BYTES) throw IOException("Selected files are too large")
                            zip.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                }
            }
        }

    private fun uniqueZipName(raw: String, used: MutableSet<String>): String {
        if (used.add(raw.lowercase(Locale.ROOT))) return raw
        val dot = raw.lastIndexOf('.')
        val base = if (dot > 0) raw.substring(0, dot) else raw
        val ext = if (dot > 0) raw.substring(dot) else ""
        var index = 2
        while (true) {
            val candidate = "${base}_${index}${ext}"
            if (used.add(candidate.lowercase(Locale.ROOT))) return candidate
            index++
        }
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0).orEmpty()
        }
        return ""
    }

    private fun local(en: String, ar: String): String = if (resources.configuration.locales[0].language == "ar") ar else en

    companion object {
        const val EXTRA_TOOL = "tool"
        private const val MAX_ZIP_FILES = 250
        private const val MAX_ZIP_INPUT_BYTES = 512L * 1024L * 1024L
        private const val MAX_RESTORED_QR_TEXT = 20_000
    }
}

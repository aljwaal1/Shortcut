package com.explapp.shortcut.tools

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.EditText
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.explapp.shortcut.ui.ShortcutTheme
import com.explapp.shortcut.ui.WorkspaceCatalog
import com.explapp.shortcut.ui.WorkspaceHeading
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.squareup.gifencoder.GifEncoder
import com.squareup.gifencoder.ImageOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlin.math.max

class ToolActivity : AppCompatActivity() {
    private lateinit var tool: ToolId
    private var mergeVertical = false
    private var pendingScreenshotOcr = false
    private var waterTrack: AudioTrack? = null
    private var pendingShareLatestScreenshot = false
    private var selectedInputs by mutableStateOf<List<Uri>>(emptyList())
    private var busy by mutableStateOf(false)
    private var inlineError by mutableStateOf<String?>(null)
    private var fileResult by mutableStateOf<Uri?>(null)
    private var resultText by mutableStateOf<String?>(null)
    private var extractedOutputs by mutableStateOf<List<Uri>?>(null)
    private var arabicImageOcr by mutableStateOf(false)
    private var arabicOcrInstalled by mutableStateOf(false)
    private val isGuided: Boolean get() = tool in GUIDED_TOOLS

    private val guidedFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || busy) return@registerForActivityResult
        updateGuidedInputs(if (tool == ToolId.ZIP_FILES) uris.distinct() else uris.take(1))
    }

    private val appendGuidedFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (busy || tool != ToolId.ZIP_FILES || uris.isEmpty()) return@registerForActivityResult
        val combined = (selectedInputs + uris).distinct()
        // Selecting only files already in the list should not discard the previous result.
        if (combined != selectedInputs) updateGuidedInputs(combined)
    }

    private val saveGuidedText = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@registerForActivityResult
        val value = resultText?.takeIf { it.isNotBlank() } ?: return@registerForActivityResult
        busy = true
        inlineError = null
        runBackground(
            work = {
                val stream = contentResolver.openOutputStream(uri, "wt")
                    ?: throw IOException("The file provider did not open the output")
                stream.use { it.write(value.toByteArray(Charsets.UTF_8)) }
            },
            onSuccess = {
                busy = false
                toast(local("Text saved", "تم حفظ النص"))
            },
            onFailure = {
                busy = false
                inlineError = local(
                    "Could not save this copy. Choose another location and try again.",
                    "تعذر حفظ النسخة. اختر مكانًا آخر وحاول مجددًا.",
                ).also { if (tool == ToolId.IMAGE_OCR) toast(it) }
            },
        )
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult finish()
        when (tool) {
            ToolId.IMAGE_OCR -> ocr(uri)
            ToolId.IMAGE_TO_JPEG -> convertToJpeg(uri)
            ToolId.IMAGE_INFO -> showImageInfo(uri)
            ToolId.IMAGE_RESIZE_COMPRESS -> compressResize(uri)
            ToolId.IMAGE_CROP -> editImage(uri)
            else -> finish()
        }
    }

    private val multiImagePicker = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult finish()
        when (tool) {
            ToolId.MERGE_IMAGES -> mergeImages(uris, mergeVertical)
            ToolId.IMAGES_TO_PDF -> imagesToPdf(uris)
            ToolId.GIF_CREATE -> imagesToGif(uris)
            else -> finish()
        }
    }

    private val pdfPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult finish()
        extractPdfText(uri)
    }

    private val filesPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult finish()
        zipFiles(uris)
    }

    private val zipPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri ?: return@registerForActivityResult finish()
        unzip(uri)
    }

    private val screenCapture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@registerForActivityResult finish()
        ScreenCaptureHelper.captureOnce(this, result.resultCode, data) { bitmap ->
            when {
                bitmap == null -> {
                    toast(local("Screenshot cancelled", "تم إلغاء لقطة الشاشة"))
                    finish()
                }
                pendingScreenshotOcr -> ocrBitmap(bitmap)
                else -> {
                    runCatching {
                        saveBitmap(bitmap, "Screenshot_${System.currentTimeMillis()}.png", "image/png", Bitmap.CompressFormat.PNG, 100)
                    }.onSuccess { toast(local("Screenshot saved", "تم حفظ لقطة الشاشة")) }
                        .onFailure(::showError)
                    bitmap.recycle()
                    finish()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tool = runCatching { ToolId.valueOf(intent.getStringExtra(EXTRA_TOOL).orEmpty()) }.getOrElse {
            finish(); return
        }
        if (isGuided) {
            selectedInputs = savedInstanceState?.getStringArrayList("selected_inputs").orEmpty().map(Uri::parse)
            if (tool == ToolId.IMAGE_OCR) {
                arabicImageOcr = savedInstanceState?.getBoolean("arabic_image_ocr")
                    ?: (resources.configuration.locales[0].language == "ar")
                arabicOcrInstalled = ArabicOcrEngine.available(this)
            }
            guidedScreen()
        } else route()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::tool.isInitialized && isGuided) {
            if (tool == ToolId.IMAGE_OCR) outState.putBoolean("arabic_image_ocr", arabicImageOcr)
            outState.putStringArrayList("selected_inputs", ArrayList(selectedInputs.map(Uri::toString)))
        }
        super.onSaveInstanceState(outState)
    }

    private fun guidedScreen() {
        val ar = resources.configuration.locales[0].language == "ar"
        val definition = ToolCatalog.all().single { it.id == tool }
        setContent {
            ShortcutTheme {
                androidx.compose.material3.Surface {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.TextButton(onClick = ::finish) { androidx.compose.material3.Text(local("Back", "رجوع")) }
                        WorkspaceHeading(if (ar) definition.titleAr else definition.titleEn, WorkspaceCatalog.detail(tool, ar))
                        val inputTitle = when {
                            selectedInputs.isNotEmpty() && tool == ToolId.ZIP_FILES -> local("Replace selected files", "استبدال الملفات المحددة")
                            selectedInputs.isNotEmpty() -> local("Choose a different file", "اختر ملفًا آخر")
                            tool == ToolId.ZIP_FILES -> local("Choose files", "اختر الملفات")
                            else -> local("Choose a file", "اختر الملف")
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                if (!busy) guidedFiles.launch(when (tool) {
                                    ToolId.PDF_TEXT -> arrayOf("application/pdf")
                                    ToolId.UNZIP_FILES -> arrayOf("application/zip", "application/x-zip-compressed")
                                    ToolId.ZIP_FILES -> arrayOf("*/*")
                                    else -> arrayOf("image/*")
                                })
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        ) { androidx.compose.material3.Text(inputTitle) }
                        if (tool == ToolId.ZIP_FILES && selectedInputs.isNotEmpty()) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = { if (!busy) appendGuidedFiles.launch(arrayOf("*/*")) },
                                enabled = !busy, modifier = Modifier.fillMaxWidth(),
                            ) { androidx.compose.material3.Text(local("Add more files", "أضف ملفات أخرى")) }
                        }
                        if (selectedInputs.isEmpty()) {
                            androidx.compose.material3.Text(when (tool) {
                                ToolId.PDF_TEXT -> local(
                                    "Choose a PDF with selectable text. For a scanned page, use image text recognition instead.",
                                    "اختر ملف PDF يحتوي على نص قابل للتحديد. للصفحات الممسوحة، استخدم أداة استخراج النص من الصور.",
                                )
                                ToolId.IMAGE_OCR -> local(
                                    "Choose a clear image with readable text.",
                                    "اختر صورة واضحة يظهر فيها النص جيدًا.",
                                )
                                ToolId.UNZIP_FILES -> local(
                                    "Choose a ZIP archive. You can open or share the individual files after extraction.",
                                    "اختر ملف ZIP. بعد فك الضغط يمكنك فتح الملفات المستخرجة أو مشاركتها.",
                                )
                                else -> local("No files selected.", "لم تختر ملفًا بعد.")
                            })
                        } else {
                            GuidedInputReview(
                                items = selectedInputs,
                                arabic = ar,
                                busy = busy,
                                readDisplayName = ::queryGuidedDisplayName,
                                onRemove = { uri ->
                                    // A click dispatched before recomposition may see the old enabled state.
                                    if (!busy && uri in selectedInputs) updateGuidedInputs(selectedInputs - uri)
                                },
                            )
                        }
                        if (tool == ToolId.IMAGE_OCR) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = { arabicImageOcr = !arabicImageOcr; inlineError = null },
                                enabled = !busy,
                            ) {
                                androidx.compose.material3.Text(if (arabicImageOcr)
                                    local("Recognition language: Arabic", "لغة التعرّف: العربية")
                                else local("Recognition language: English (Latin)", "لغة التعرّف: الإنجليزية (الحروف اللاتينية)"))
                            }
                            if (arabicImageOcr && !arabicOcrInstalled) {
                                androidx.compose.material3.Text(local(
                                    "Download the Arabic model once. Recognition stays on your device.",
                                    "نزّل النموذج العربي مرة واحدة. تُعالَج الصور على جهازك دون رفعها.",
                                ))
                                androidx.compose.material3.OutlinedButton(onClick = ::installArabicImageOcr, enabled = !busy) {
                                    androidx.compose.material3.Text(local("Download Arabic model", "تنزيل النموذج العربي"))
                                }
                            }
                        }
                        androidx.compose.material3.Button(
                            onClick = ::executeGuided,
                            enabled = selectedInputs.isNotEmpty() && !busy &&
                                (tool != ToolId.IMAGE_OCR || !arabicImageOcr || arabicOcrInstalled), modifier = Modifier.fillMaxWidth(),
                        ) { androidx.compose.material3.Text(local("Run", "تنفيذ")) }
                        if (busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            androidx.compose.material3.Text(local("Processing…", "جارٍ المعالجة…"))
                        }
                        inlineError?.let {
                            androidx.compose.material3.Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                        }
                        resultText?.let { value ->
                            WorkspaceHeading(local("Result", "النتيجة"), value.ifBlank {
                                if (tool == ToolId.PDF_TEXT) local(
                                    "No selectable text was found. If this PDF is scanned, use the translation reader's page OCR or run image OCR on a clear page image.",
                                    "لم يُعثر على نص قابل للتحديد. إذا كان الملف ممسوحًا، استخرج نص الصفحة من قارئ الترجمة أو استخدم أداة التعرّف على صورة واضحة للصفحة.",
                                ) else local("No text was found.", "لم يُعثر على نص.")
                            })
                            if (value.isNotBlank()) {
                                androidx.compose.material3.OutlinedButton(onClick = {
                                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Shortcut", value))
                                    toast(local("Copied", "تم النسخ"))
                                }) { androidx.compose.material3.Text(local("Copy", "نسخ")) }
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { saveGuidedText.launch("Shortcut.txt") },
                                    enabled = !busy,
                                ) {
                                    androidx.compose.material3.Text(local("Save text", "حفظ النص"))
                                }
                                androidx.compose.material3.OutlinedButton(onClick = {
                                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, value)
                                    }, local("Share", "مشاركة")))
                                }) { androidx.compose.material3.Text(local("Share", "مشاركة")) }
                            }
                        }
                        extractedOutputs?.let { files ->
                            if (files.isEmpty()) {
                                WorkspaceHeading(local("No files to extract", "لا توجد ملفات لاستخراجها"),
                                    local("The archive is empty or contains folders only.", "الأرشيف فارغ أو يحتوي على مجلدات فقط."))
                            } else {
                                WorkspaceHeading(local("Files ready", "الملفات جاهزة"),
                                    local("Extracted files: ${files.size}. Choose a file to open or share.",
                                        "الملفات المستخرجة: ${files.size}. اختر ملفًا لفتحه أو مشاركته."))
                                androidx.compose.material3.OutlinedButton(onClick = { ToolResultActions.openOne(this@ToolActivity, files) }) {
                                    androidx.compose.material3.Text(local("Open a file", "فتح ملف"))
                                }
                                androidx.compose.material3.OutlinedButton(onClick = { ToolResultActions.shareOne(this@ToolActivity, files) }) {
                                    androidx.compose.material3.Text(local("Share a file", "مشاركة ملف"))
                                }
                            }
                        }
                        fileResult?.let { uri ->
                            WorkspaceHeading(local("ZIP ready", "ملف ZIP جاهز"), local("Saved to Downloads/Shortcut", "تم الحفظ في التنزيلات/Shortcut"))
                            androidx.compose.material3.OutlinedButton(onClick = { ToolResultActions.open(this@ToolActivity, uri, "application/zip") }) {
                                androidx.compose.material3.Text(local("Open", "فتح"))
                            }
                            androidx.compose.material3.OutlinedButton(onClick = { ToolResultActions.share(this@ToolActivity, listOf(uri), "application/zip") }) {
                                androidx.compose.material3.Text(local("Share", "مشاركة"))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun updateGuidedInputs(inputs: List<Uri>) {
        selectedInputs = inputs
        inlineError = null
        fileResult = null
        resultText = null
        extractedOutputs = null
    }

    private fun queryGuidedDisplayName(uri: Uri): String? =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
        }

    private fun executeGuided() {
        val first = selectedInputs.firstOrNull() ?: return
        if (busy || (tool == ToolId.IMAGE_OCR && arabicImageOcr && !arabicOcrInstalled)) return
        busy = true
        inlineError = null
        resultText = null
        fileResult = null
        extractedOutputs = null
        when (tool) {
            ToolId.IMAGE_OCR -> if (arabicImageOcr) ocrArabic(first) else ocr(first)
            ToolId.PDF_TEXT -> extractPdfText(first)
            ToolId.ZIP_FILES -> zipFiles(selectedInputs.toList())
            ToolId.UNZIP_FILES -> unzip(first)
            else -> busy = false
        }
    }

    override fun onDestroy() {
        runCatching { waterTrack?.stop() }
        waterTrack?.release()
        waterTrack = null
        super.onDestroy()
    }

    private fun route() {
        when (tool) {
            ToolId.MERGE_IMAGES -> AlertDialog.Builder(this)
                .setTitle(local("Merge direction", "اتجاه الدمج"))
                .setItems(arrayOf(local("Horizontal", "أفقي"), local("Vertical", "عمودي"))) { _, which ->
                    mergeVertical = which == 1
                    multiImagePicker.launch("image/*")
                }
                .setOnCancelListener { finish() }
                .show()

            ToolId.IMAGES_TO_PDF, ToolId.GIF_CREATE -> multiImagePicker.launch("image/*")
            ToolId.IMAGE_OCR, ToolId.IMAGE_TO_JPEG, ToolId.IMAGE_INFO,
            ToolId.IMAGE_RESIZE_COMPRESS, ToolId.IMAGE_CROP -> imagePicker.launch("image/*")
            ToolId.PDF_TEXT -> pdfPicker.launch("application/pdf")
            ToolId.DOCUMENT_SCANNER, ToolId.ACCOUNTING_DOCUMENT_SCANNER -> {
                startActivity(Intent(this, DocumentScannerActivity::class.java))
                finish()
            }
            ToolId.TABLE_PHOTO_EXCEL -> {
                startActivity(Intent(this, TablePhotoExcelActivity::class.java))
                finish()
            }
            ToolId.ACCOUNTING_CALCULATORS -> {
                startActivity(Intent(this, AccountingCalculatorsActivity::class.java))
                finish()
            }
            ToolId.PDF_MERGE, ToolId.PDF_COMPRESS, ToolId.BANK_RECONCILIATION -> {
                startActivity(ToolRouter.intent(this, tool))
                finish()
            }
            ToolId.PDF_SPLIT -> {
                startActivity(Intent(this, PdfSplitActivity::class.java))
                finish()
            }
            ToolId.OFFLINE_TRANSLATE, ToolId.PDF_TRANSLATE_READER -> {
                startActivity(Intent(this, TranslationReaderActivity::class.java))
                finish()
            }
            ToolId.ZIP_FILES -> filesPicker.launch(arrayOf("*/*"))
            ToolId.UNZIP_FILES -> zipPicker.launch("application/zip")
            ToolId.QR_CREATE -> promptQr()
            ToolId.CLIPBOARD -> clipboardTools()
            ToolId.SCREENSHOT_CAPTURE -> requestScreenshot(false)
            ToolId.SCREENSHOT_OCR_SEARCH -> requestScreenshot(true)
            ToolId.CAR_MODE -> carMode()
            ToolId.PARKED_CAR -> parkedCar()
            ToolId.CALENDAR_REMINDERS -> calendarReminder()
            ToolId.WATER_EJECT -> waterEject()
            ToolId.LATEST_PHOTO -> shareLatest(false)
            ToolId.LATEST_SCREENSHOT -> shareLatest(true)
            ToolId.URL_TO_PDF -> promptUrl(false)
            ToolId.MULTI_URL_TO_PDF -> promptUrl(true)
            ToolId.BATTERY_CHARGER -> batteryTool()
            ToolId.NFC_TRIGGER -> systemTool(
                local("NFC", "NFC"),
                local("Open NFC settings. Shortcut can use NFC as a trigger without Accessibility access.", "افتح إعدادات NFC. يمكن استخدام NFC كمحفز للاختصارات دون صلاحية إمكانية الوصول."),
                Settings.ACTION_NFC_SETTINGS,
            )
            ToolId.APP_OPEN_ROUTINE -> systemTool(
                local("When an app opens", "عند فتح تطبيق"),
                local("Android requires Usage Access for reliable app-open detection in the Standard build.", "يتطلب Android صلاحية الوصول إلى الاستخدام لاكتشاف فتح التطبيقات بشكل موثوق في النسخة العادية."),
                Settings.ACTION_USAGE_ACCESS_SETTINGS,
            )
            ToolId.SCREEN_VIDEO_RECORD -> {
                startActivity(Intent(this, FloatingVideoSetupActivity::class.java))
                finish()
            }
            ToolId.MY_AUTOMATIONS -> finish()
            ToolId.MORNING_SLEEP -> systemTool(
                local("Morning / sleep", "روتين الصباح / النوم"),
                local("Use Android alarms together with Shortcut scheduling for morning and sleep routines.", "استخدم منبهات Android مع جدولة الاختصارات لروتين الصباح والنوم."),
                AlarmClock.ACTION_SHOW_ALARMS,
            )
        }
    }

    private fun <T> runBackground(
        work: () -> T,
        onSuccess: (T) -> Unit,
        onFailure: (Throwable) -> Unit = ::showError,
    ) {
        Thread {
            val result = runCatching(work)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess(onSuccess).onFailure(onFailure)
            }
        }.start()
    }

    private fun mergeImages(uris: List<Uri>, vertical: Boolean) {
        runBackground(
            work = {
                val bitmaps = uris.map { loadScaledBitmap(it, 1600) }
                try {
                    val width = if (vertical) bitmaps.maxOf { it.width } else bitmaps.sumOf { it.width }
                    val height = if (vertical) bitmaps.sumOf { it.height } else bitmaps.maxOf { it.height }
                    require(width > 0 && height > 0 && width.toLong() * height <= 40_000_000L) { "Result is too large" }
                    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    try {
                        val canvas = Canvas(result)
                        var x = 0f
                        var y = 0f
                        bitmaps.forEach { bitmap ->
                            canvas.drawBitmap(bitmap, x, y, null)
                            if (vertical) y += bitmap.height else x += bitmap.width
                        }
                        saveBitmap(result, "Merged_${System.currentTimeMillis()}.jpg", "image/jpeg", Bitmap.CompressFormat.JPEG, 92)
                    } finally {
                        result.recycle()
                    }
                } finally {
                    bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                }
            },
            onSuccess = {
                toast(local("Merged image saved", "تم حفظ الصورة المدمجة"))
                finish()
            },
        )
    }

    private fun imagesToPdf(uris: List<Uri>) {
        runBackground(
            work = {
                val pdf = PdfDocument()
                try {
                    uris.forEachIndexed { index, uri ->
                        val bitmap = loadScaledBitmap(uri, 1800)
                        try {
                            val page = pdf.startPage(PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, index + 1).create())
                            page.canvas.drawBitmap(bitmap, 0f, 0f, null)
                            pdf.finishPage(page)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    ToolOutputStore(this).write("Images_${System.currentTimeMillis()}.pdf", "application/pdf", images = false) { out ->
                        pdf.writeTo(out)
                    }
                } finally {
                    pdf.close()
                }
            },
            onSuccess = {
                toast(local("PDF saved", "تم حفظ PDF"))
                finish()
            },
        )
    }

    private fun installArabicImageOcr() {
        if (busy || arabicOcrInstalled) return
        busy = true
        inlineError = null
        runBackground(
            work = { ArabicOcrEngine.download(applicationContext) },
            onSuccess = {
                busy = false
                arabicOcrInstalled = ArabicOcrEngine.available(this)
            },
            onFailure = {
                busy = false
                inlineError = local(
                    "Could not download the Arabic model. Check the connection and try again.",
                    "تعذر تنزيل النموذج العربي. تحقّق من الاتصال ثم أعد المحاولة.",
                )
            },
        )
    }

    private fun ocrArabic(uri: Uri) {
        runBackground(
            work = {
                val bitmap = loadScaledBitmap(uri, 2400)
                val oriented = try {
                    // Android gallery pixels can require an EXIF rotation or flip.
                    val exif = contentResolver.openInputStream(uri)?.use { ExifInterface(it) }
                    val transform = android.graphics.Matrix()
                    if (exif?.isFlipped == true) transform.postScale(-1f, 1f)
                    exif?.rotationDegrees?.takeIf { it != 0 }?.let { transform.postRotate(it.toFloat()) }
                    if (transform.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0,
                        bitmap.width, bitmap.height, transform, true)
                } catch (_: IOException) {
                    bitmap // Some image providers do not supply EXIF metadata.
                } catch (failure: Exception) {
                    bitmap.recycle()
                    throw failure
                }
                try {
                    ArabicOcrEngine.recognize(applicationContext, oriented)
                } finally {
                    if (oriented !== bitmap) oriented.recycle()
                    bitmap.recycle()
                }
            },
            onSuccess = { showOcrResult(it, imageUri = uri) },
        )
    }

    private fun ocr(uri: Uri) {
        runBackground(
            work = { InputImage.fromFilePath(applicationContext, uri) },
            onSuccess = { image -> recognize(image, imageUri = uri) },
        )
    }

    private fun ocrBitmap(bitmap: Bitmap) {
        recognize(InputImage.fromBitmap(bitmap, 0), bitmap = bitmap, allowSearch = true)
    }

    private fun recognize(
        image: InputImage,
        imageUri: Uri? = null,
        bitmap: Bitmap? = null,
        allowSearch: Boolean = false,
    ) {
        val recognizer = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
            .getOrElse { failure -> bitmap?.recycle(); showError(failure); return }
        fun release() {
            bitmap?.recycle()
            recognizer.close()
        }
        runCatching {
            recognizer.process(image)
                .addOnSuccessListener { showOcrResult(it.text, imageUri, allowSearch) }
                .addOnFailureListener(::showError)
                .addOnCompleteListener { release() }
        }.onFailure { failure ->
            release()
            showError(failure)
        }
    }

    private fun extractPdfText(uri: Uri) {
        runBackground(
            work = {
                PDFBoxResourceLoader.init(applicationContext)
                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input)
                    val scratch = com.tom_roush.pdfbox.io.MemoryUsageSetting
                        .setupTempFileOnly(512L * 1024 * 1024).setTempDir(cacheDir)
                    PDDocument.load(input, scratch).use { document -> PDFTextStripper().getText(document) }
                }
            },
            onSuccess = { showTextResult(it) },
        )
    }

    private fun convertToJpeg(uri: Uri) {
        runBackground(
            work = {
                val bitmap = loadScaledBitmap(uri, 2400)
                try {
                    saveBitmap(bitmap, "Converted_${System.currentTimeMillis()}.jpg", "image/jpeg", Bitmap.CompressFormat.JPEG, 92)
                } finally {
                    bitmap.recycle()
                }
            },
            onSuccess = {
                toast(local("JPEG saved without copied metadata", "تم حفظ JPEG دون نسخ بيانات metadata"))
                finish()
            },
        )
    }

    private fun showImageInfo(uri: Uri) {
        runCatching {
            val nameSize = queryNameAndSize(uri)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
            val exifText = contentResolver.openInputStream(uri).use { input ->
                if (input == null) "" else runCatching {
                    val exif = ExifInterface(input)
                    listOfNotNull(
                        exif.getAttribute(ExifInterface.TAG_MAKE)?.let { "Make: $it" },
                        exif.getAttribute(ExifInterface.TAG_MODEL)?.let { "Model: $it" },
                        exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { "Date: $it" },
                        exif.getAttribute(ExifInterface.TAG_ORIENTATION)?.let { "Orientation: $it" },
                    ).joinToString("\n")
                }.getOrDefault("")
            }
            "${nameSize.first}\n${opts.outWidth} × ${opts.outHeight}\n${nameSize.second} bytes" +
                if (exifText.isBlank()) "" else "\n$exifText"
        }.onSuccess(::showTextResult)
            .onFailure(::showError)
    }

    private fun compressResize(uri: Uri) {
        runBackground(
            work = {
                val bitmap = loadScaledBitmap(uri, 1600)
                try {
                    saveBitmap(bitmap, "Compressed_${System.currentTimeMillis()}.jpg", "image/jpeg", Bitmap.CompressFormat.JPEG, 82)
                } finally {
                    bitmap.recycle()
                }
            },
            onSuccess = {
                toast(local("Compressed image saved", "تم حفظ الصورة المضغوطة"))
                finish()
            },
        )
    }

    private fun editImage(uri: Uri) {
        val intent = Intent(Intent.ACTION_EDIT)
            .setDataAndType(uri, "image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        runCatching { startActivity(Intent.createChooser(intent, local("Crop / edit image", "قص / تعديل الصورة"))) }
            .onFailure(::showError)
        finish()
    }

    private fun zipFiles(uris: List<Uri>) {
        runBackground(
            work = {
                ToolOutputStore(applicationContext).write(
                    "Shortcut_${System.currentTimeMillis()}.zip", "application/zip", images = false,
                ) { raw ->
                    ZipCreationJob.write(raw, uris, ::queryGuidedDisplayName,
                        { contentResolver.openInputStream(it) }, ToolOutputNamePolicy::sanitize)
                }
            },
            onSuccess = {
                if (isGuided) {
                    fileResult = it
                    busy = false
                } else {
                    toast(local("ZIP saved", "تم حفظ ZIP"))
                    finish()
                }
            },
        )
    }

    private fun unzip(uri: Uri) {
        runBackground(
            work = {
                val storage = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw IOException("File storage is unavailable")
                val destination = File(storage, "Unzipped_${UUID.randomUUID()}")
                val input = contentResolver.openInputStream(uri)
                    ?: throw IOException("The file provider did not open the archive")
                ZipExtractionJob.extract(input, destination).map(Uri::fromFile)
            },
            onSuccess = { files ->
                extractedOutputs = files
                busy = false
            },
            onFailure = {
                busy = false
                inlineError = local(
                    "Could not extract this archive. Check that it is a valid, unprotected ZIP and there is enough storage.",
                    "تعذر فك الضغط. تأكد أن ملف ZIP سليم وغير محمي وأن هناك مساحة تخزين كافية.",
                )
            },
        )
    }

    private fun promptQr() {
        val input = EditText(this).apply { hint = local("Text or URL", "نص أو رابط") }
        AlertDialog.Builder(this)
            .setTitle(local("Create QR code", "إنشاء QR Code"))
            .setView(input)
            .setPositiveButton(local("Create", "إنشاء")) { _, _ -> createQr(input.text.toString()) }
            .setNegativeButton(local("Cancel", "إلغاء")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun createQr(text: String) {
        runCatching {
            require(text.isNotBlank())
            val matrix: BitMatrix = MultiFormatWriter().encode(text, BarcodeFormat.QR_CODE, 900, 900)
            val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
            for (x in 0 until matrix.width) {
                for (y in 0 until matrix.height) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            saveBitmap(bitmap, "QR_${System.currentTimeMillis()}.png", "image/png", Bitmap.CompressFormat.PNG, 100)
            bitmap.recycle()
        }.onSuccess { toast(local("QR code saved", "تم حفظ QR Code")) }
            .onFailure(::showError)
        finish()
    }

    private fun clipboardTools() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        val current = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val prefs = getSharedPreferences("clipboard_tools", MODE_PRIVATE)
        val saved = prefs.getString("saved", "").orEmpty()
        val message = buildString {
            append(local("Current:\n", "الحالي:\n"))
            append(current.ifBlank { "—" })
            if (saved.isNotBlank()) {
                append("\n\n")
                append(local("Saved:\n", "المحفوظ:\n"))
                append(saved)
            }
        }
        AlertDialog.Builder(this)
            .setTitle(local("Clipboard tools", "أدوات الحافظة"))
            .setMessage(message)
            .setPositiveButton(local("Save current", "حفظ الحالي")) { _, _ ->
                prefs.edit().putString("saved", current).apply()
                finish()
            }
            .setNeutralButton(local("Copy saved", "نسخ المحفوظ")) { _, _ ->
                if (saved.isNotBlank()) clipboard.setPrimaryClip(ClipData.newPlainText("Shortcut", saved))
                finish()
            }
            .setNegativeButton(local("Close", "إغلاق")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun requestScreenshot(ocr: Boolean) {
        pendingScreenshotOcr = ocr
        screenCapture.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    private fun carMode() {
        AlertDialog.Builder(this)
            .setTitle(local("Car mode", "وضع السيارة"))
            .setMessage(local(
                "Use Android's Wi‑Fi and Bluetooth controls, then open Maps.",
                "استخدم أدوات Android لتشغيل Wi‑Fi وBluetooth ثم افتح الخرائط.",
            ))
            .setPositiveButton("Wi‑Fi") { _, _ ->
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                runCatching { startActivity(Intent(action)) }
            }
            .setNeutralButton("Bluetooth") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            }
            .setNegativeButton(local("Open Maps", "فتح الخرائط")) { _, _ -> openMaps(null) }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun parkedCar() {
        val prefs = getSharedPreferences("parked_car", MODE_PRIVATE)
        val lat = prefs.getString("lat", null)?.toDoubleOrNull()
        val lon = prefs.getString("lon", null)?.toDoubleOrNull()
        AlertDialog.Builder(this)
            .setTitle(local("Parked car", "السيارة المركونة"))
            .setPositiveButton(local("Save current location", "حفظ الموقع الحالي")) { _, _ -> saveCurrentLocation() }
            .apply {
                if (lat != null && lon != null) {
                    setNeutralButton(local("Directions", "الاتجاهات")) { _, _ -> openMaps(lat to lon) }
                }
            }
            .setNegativeButton(local("Close", "إغلاق")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun saveCurrentLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), REQUEST_LOCATION)
            return
        }
        val manager = getSystemService(android.location.LocationManager::class.java)
        val location = manager.getProviders(true)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.takeIf { System.currentTimeMillis() - it.time in 0..PARKED_LOCATION_MAX_AGE_MS }
        if (location == null) {
            toast(local("No recent location available. Turn on location and try again.", "لا يوجد موقع حديث. شغّل الموقع وحاول مرة أخرى."))
        } else {
            getSharedPreferences("parked_car", MODE_PRIVATE).edit()
                .putString("lat", location.latitude.toString())
                .putString("lon", location.longitude.toString())
                .apply()
            toast(local("Parked location saved", "تم حفظ موقع السيارة"))
        }
        finish()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQUEST_LOCATION -> if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) saveCurrentLocation() else finish()
            REQUEST_MEDIA -> if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) shareLatest(pendingShareLatestScreenshot) else finish()
        }
    }

    private fun calendarReminder() {
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, local("Shortcut reminder", "تذكير الاختصارات"))
        runCatching { startActivity(intent) }.onFailure(::showError)
        finish()
    }

    private fun waterEject() {
        AlertDialog.Builder(this)
            .setTitle("Water Eject")
            .setMessage(local(
                "Play a low-frequency tone for 10 seconds. Keep volume at a comfortable level.",
                "تشغيل نغمة منخفضة التردد لمدة 10 ثوانٍ. أبقِ مستوى الصوت مريحًا.",
            ))
            .setPositiveButton(local("Start", "تشغيل")) { _, _ -> playWaterTone() }
            .setNegativeButton(local("Cancel", "إلغاء")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun playWaterTone() {
        val sampleRate = 44_100
        val count = sampleRate * 10
        val frequency = 165.0
        val samples = ShortArray(count) { i ->
            (kotlin.math.sin(2.0 * Math.PI * i * frequency / sampleRate) * Short.MAX_VALUE * 0.35).toInt().toShort()
        }
        waterTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
            .also { track ->
                track.write(samples, 0, samples.size)
                track.play()
            }
        toast(local("Water Eject started", "بدأ تشغيل طرد الماء"))
        android.os.Handler(mainLooper).postDelayed({ finish() }, 10_500)
    }

    private fun imagesToGif(uris: List<Uri>) {
        if (uris.size < 2) {
            showError(IllegalArgumentException(local(
                "Choose at least two images to create a GIF.",
                "اختر صورتين على الأقل لإنشاء صورة متحركة.",
            )))
            return
        }
        val speeds = arrayOf(
            local("Fast • 0.15 seconds", "سريع • 0.15 ثانية"),
            local("Normal • 0.35 seconds", "عادي • 0.35 ثانية"),
            local("Slow • 0.7 seconds", "بطيء • 0.7 ثانية"),
        )
        val delays = longArrayOf(150, 350, 700)
        AlertDialog.Builder(this)
            .setTitle(local("GIF animation speed", "سرعة الصورة المتحركة"))
            .setSingleChoiceItems(speeds, 1) { dialog, selected ->
                dialog.dismiss()
                generateGif(uris, delays[selected])
            }
            .setNegativeButton(local("Cancel", "إلغاء")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun generateGif(uris: List<Uri>, frameDelayMs: Long) {
        toast(local("Creating GIF…", "جارٍ إنشاء الصورة المتحركة…"))
        Thread {
            val result = runCatching {
                val frames = mutableListOf<Bitmap>()
                try {
                    uris.take(12).forEach { uri -> frames += loadScaledBitmap(uri, 480) }
                    val width = frames.maxOf { it.width }
                    val height = frames.maxOf { it.height }
                    val out = ByteArrayOutputStream()
                    val encoder = GifEncoder(out, width, height, 0)
                    val options = ImageOptions().apply { setDelay(frameDelayMs, TimeUnit.MILLISECONDS) }
                    frames.forEach { frame ->
                        val normalized = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            val canvas = Canvas(normalized)
                            canvas.drawColor(Color.WHITE)
                            val x = (width - frame.width) / 2f
                            val y = (height - frame.height) / 2f
                            canvas.drawBitmap(frame, x, y, null)
                            encoder.addImage(bitmapPixels(normalized), options)
                        } finally {
                            normalized.recycle()
                        }
                    }
                    encoder.finishEncoding()
                    val bytes = out.toByteArray()
                    require(bytes.isNotEmpty()) { "GIF encoder produced no output" }
                    saveBytes(bytes, "Animated_${System.currentTimeMillis()}.gif", "image/gif")
                } finally {
                    frames.forEach { if (!it.isRecycled) it.recycle() }
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { saved ->
                    AlertDialog.Builder(this)
                        .setTitle(local("GIF saved", "تم حفظ GIF"))
                        .setMessage(local(
                            "Your GIF is saved in Pictures/Shortcut.",
                            "تم حفظ الصورة المتحركة في Pictures/Shortcut.",
                        ))
                        .setPositiveButton(local("Share GIF", "مشاركة GIF")) { _, _ ->
                            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "image/gif"
                                putExtra(Intent.EXTRA_STREAM, saved)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                clipData = ClipData.newUri(contentResolver, "GIF", saved)
                            }, local("Share GIF", "مشاركة GIF")))
                            finish()
                        }
                        .setNegativeButton(local("Done", "تم")) { _, _ -> finish() }
                        .setOnCancelListener { finish() }
                        .show()
                }.onFailure(::showError)
            }
        }.start()
    }

    private fun bitmapPixels(bitmap: Bitmap): Array<IntArray> {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return Array(bitmap.width) { x -> IntArray(bitmap.height) { y -> pixels[y * bitmap.width + x] } }
    }

    private fun shareLatest(screenshotOnly: Boolean) {
        pendingShareLatestScreenshot = screenshotOnly
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(permission), REQUEST_MEDIA)
            return
        }
        runCatching {
            val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
            val selection = if (screenshotOnly) "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?" else null
            val args = if (screenshotOnly) arrayOf("%Screenshot%") else null
            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                require(cursor.moveToFirst()) { "No image found" }
                Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cursor.getLong(0).toString())
            } ?: error("No image found")
        }.onSuccess { uri ->
            val share = Intent(Intent.ACTION_SEND)
                .setType("image/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(share, null))
            finish()
        }.onFailure(::showError)
    }

    private fun promptUrl(multiple: Boolean) {
        val input = EditText(this).apply {
            hint = if (multiple) local("One URL per line", "رابط في كل سطر") else "https://"
        }
        AlertDialog.Builder(this)
            .setTitle(local("URL to PDF", "الرابط إلى PDF"))
            .setView(input)
            .setMessage(local(
                "Shortcut opens the page in your browser. Choose Print → Save as PDF.",
                "يفتح الاختصار الصفحة في المتصفح. اختر طباعة ← حفظ كـ PDF.",
            ))
            .setPositiveButton(local("Open", "فتح")) { _, _ ->
                input.text.toString().lineSequence().map(String::trim).firstOrNull { it.isNotBlank() }?.let { url ->
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
                finish()
            }
            .setNegativeButton(local("Cancel", "إلغاء")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun batteryTool() {
        val level = getSystemService(android.os.BatteryManager::class.java)
            .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        showTextResult(local(
            "Current battery: $level%\nUse the battery automation setup to choose a threshold or charger action.",
            "البطارية الحالية: $level%\nاستخدم إعداد أتمتة البطارية لاختيار النسبة أو إجراء الشاحن.",
        ))
    }

    private fun systemTool(title: String, message: String, action: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(local("Open settings", "فتح الإعدادات")) { _, _ ->
                runCatching { startActivity(Intent(action)) }
                finish()
            }
            .setNegativeButton(local("Close", "إغلاق")) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun openMaps(point: Pair<Double, Double>?) {
        val uri = if (point == null) {
            Uri.parse("geo:0,0?q=")
        } else {
            Uri.parse("geo:${point.first},${point.second}?q=${point.first},${point.second}")
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }.onFailure(::showError)
        finish()
    }

    private fun showTextResult(text: String, allowSearch: Boolean = false) {
        if (isFinishing || isDestroyed) return
        if (isGuided) {
            resultText = text
            busy = false
            return
        }
        val clipboard = getSystemService(ClipboardManager::class.java)
        val builder = AlertDialog.Builder(this)
            .setTitle(local("Result", "النتيجة"))
            .setMessage(text.ifBlank { local("No text found", "لم يتم العثور على نص") })
            .setPositiveButton(local("Copy", "نسخ")) { _, _ ->
                clipboard.setPrimaryClip(ClipData.newPlainText("Shortcut", text))
                finish()
            }
            .setNegativeButton(local("Close", "إغلاق")) { _, _ -> finish() }
        if (allowSearch && text.isNotBlank()) {
            builder.setNeutralButton(local("Search", "بحث")) { _, _ ->
                val url = "https://www.google.com/search?q=${Uri.encode(text.take(500))}"
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                finish()
            }
        }
        builder.setOnCancelListener { finish() }.show()
    }

    /** OCR is editable work, not a transient message box that clips large documents. */
    private fun showOcrResult(text: String, imageUri: Uri? = null, allowSearch: Boolean = false) {
        if (isFinishing || isDestroyed) return
        busy = false
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(30))
        }
        root.addView(TextView(this).apply {
            this.text = local("Extracted text", "النص المستخرج من الصورة")
            textSize = 23f
        })
        root.addView(TextView(this).apply {
            this.text = local("Review and correct the result before copying or sharing.",
                "راجع النص وصحح الأخطاء قبل النسخ أو المشاركة.")
            textSize = 14f
            setPadding(0, dp(8), 0, dp(12))
        })
        if (imageUri != null) {
            val preview = ImageView(this).apply {
                adjustViewBounds = true
                maxHeight = dp(190)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = local("Selected image preview", "معاينة الصورة المختارة")
            }
            root.addView(preview)
            runBackground(
                work = { loadScaledBitmap(imageUri, 640) },
                onSuccess = preview::setImageBitmap,
                onFailure = {}, // The preview is optional; the OCR result is already available.
            )
        }
        val editor = EditText(this).apply {
            setText(text)
            hint = local("No text found. You can type corrections here.", "لم يُعثر على نص. يمكنك الكتابة أو التصحيح هنا.")
            minLines = 8
            maxLines = 18
            textSize = 16f
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
        }
        root.addView(editor)
        root.addView(Button(this).apply {
            this.text = local("Copy text", "نسخ النص")
            setOnClickListener {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Shortcut OCR", editor.text.toString()))
                toast(local("Text copied", "تم نسخ النص"))
            }
        })
        if (isGuided) root.addView(Button(this).apply {
            this.text = local("Save text", "حفظ النص")
            setOnClickListener {
                if (!busy && editor.text.isNotBlank()) {
                    resultText = editor.text.toString()
                    saveGuidedText.launch("Shortcut-OCR.txt")
                }
            }
        })
        root.addView(Button(this).apply {
            this.text = local("Share text", "مشاركة النص")
            setOnClickListener {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, editor.text.toString())
                }, local("Share", "مشاركة")))
            }
        })
        if (allowSearch) root.addView(Button(this).apply {
            this.text = local("Search selected text", "البحث عن النص")
            setOnClickListener {
                val url = "https://www.google.com/search?q=${Uri.encode(editor.text.toString().take(500))}"
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0).orEmpty() to c.getLong(1)
        }
        return "file" to -1L
    }

    private fun loadScaledBitmap(uri: Uri, maxDimension: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxDimension * 2) sample *= 2
        val decoded = contentResolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Unable to decode image")
        val scale = maxDimension.toFloat() / max(decoded.width, decoded.height)
        return if (scale < 1f) {
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            decoded.recycle()
            scaled
        } else decoded
    }

    private fun saveBitmap(
        bitmap: Bitmap,
        name: String,
        mime: String,
        format: Bitmap.CompressFormat,
        quality: Int,
    ): Uri {
        return ToolOutputStore(this).write(name, mime, images = true) { out ->
            check(bitmap.compress(format, quality, out))
        }
    }

    private fun saveBytes(bytes: ByteArray, name: String, mime: String): Uri =
        ToolOutputStore(this).write(name, mime, images = mime.startsWith("image/")) { out ->
            out.write(bytes)
        }

    private fun showError(t: Throwable) {
        if (isFinishing || isDestroyed) return
        if (isGuided) {
            busy = false
            inlineError = local(
                "Could not read or process this file. Check its format and try again.",
                "تعذرت قراءة الملف أو معالجته. تحقّق من نوعه ثم جرّب مرة أخرى.",
            )
            return
        }
        AlertDialog.Builder(this)
            .setTitle(local("Could not complete action", "تعذر تنفيذ العملية"))
            .setMessage(t.message ?: t.javaClass.simpleName)
            .setPositiveButton("OK") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun local(en: String, ar: String): String =
        if (resources.configuration.locales[0].language == "ar") ar else en

    companion object {
        private val GUIDED_TOOLS = setOf(ToolId.IMAGE_OCR, ToolId.PDF_TEXT, ToolId.ZIP_FILES, ToolId.UNZIP_FILES)
        private const val PARKED_LOCATION_MAX_AGE_MS = 15 * 60 * 1000L
        const val EXTRA_TOOL = "tool"
        private const val REQUEST_LOCATION = 3001
        private const val REQUEST_MEDIA = 3002
    }
}

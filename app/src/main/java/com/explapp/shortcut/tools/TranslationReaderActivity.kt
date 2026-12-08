package com.explapp.shortcut.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.ViewGroup
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.io.File

/** Native counterpart of Aidict's offline translation and PDF-reader's reading experience. */
class TranslationReaderActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var sourceInput: EditText
    private lateinit var translatedText: TextView
    private lateinit var status: TextView
    private lateinit var pageLabel: TextView
    private lateinit var languageButton: Button
    private var sourceEnglish = true
    private var pdfUri: Uri? = null
    private var page = 0
    private var pageCount = 0
    private var translator: Translator? = null
    private var tts: TextToSpeech? = null
    private val speechHandler = Handler(Looper.getMainLooper())
    private val readerSpeech = ReaderSpeechSession(AndroidReaderSpeechPort { tts }) { locale ->
        voicePlaybackError(locale)
    }
    private lateinit var speechStatus: TextView
    private var modelsReady = false
    private var generation = 0
    private var cachedPdfUri: Uri? = null
    private var cachedPdfFile: File? = null

    /** Copy once to disk; repeatedly loading a huge PDF from a stream inflates memory use. */
    @Synchronized private fun cachedPdf(uri: Uri): File {
        cachedPdfFile?.takeIf { cachedPdfUri == uri && it.isFile }?.let { return it }
        val file = File.createTempFile("shortcut_reader_", ".pdf", cacheDir)
        try {
            requireNotNull(contentResolver.openInputStream(uri)) { "Cannot read PDF" }.use { input ->
                file.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            require(file.length() > 0) { "PDF file is empty" }
            cachedPdfFile?.delete()
            cachedPdfUri = uri
            cachedPdfFile = file
            return file
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    private val pdfPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            pdfUri = uri
            previewExpanded = false
            val key = uri.toString()
            page = preferences().getInt("page_$key", 0)
            readPdfPage()
        }
    }

    private val resultSaver = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val snapshot = readerState.pendingExport.also { readerState.pendingExport = "" }
        if (uri != null && snapshot.isNotBlank()) {
            showStatus(label("Saving translation…", "جارٍ حفظ الترجمة…"), busy = true)
            Thread {
                val result = runCatching {
                    requireNotNull(contentResolver.openOutputStream(uri, "wt")) { "Cannot open output" }.use {
                        it.write(snapshot.toByteArray(Charsets.UTF_8))
                    }
                }
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    result.onSuccess { showStatus(label("Translation saved.", "تم حفظ الترجمة.")) }
                        .onFailure { showStatus(label("Could not save translation. Try another location.", "تعذّر حفظ الترجمة. جرّب مكانًا آخر.")) }
                }
            }.start()
        }
    }

    private var pdfModeSelected = true
    private var offlineExpanded = false
    private var previewExpanded = false
    private var working = false
    private var pageScanned = false
    private var resultOriginal = ""
    private var resultSourceEnglish: Boolean? = null
    private lateinit var staleResult: TextView
    private lateinit var resultSection: LinearLayout
    private val readerState by lazy { ViewModelProvider(this)[ReaderInputState::class.java] }
    private lateinit var progress: ProgressBar
    private lateinit var pdfCard: LinearLayout
    private lateinit var textCard: LinearLayout
    private lateinit var pdfMode: Button
    private lateinit var textMode: Button
    private lateinit var previous: Button
    private lateinit var nextPage: Button
    private lateinit var pdfPreview: TextView
    private lateinit var previewToggle: Button
    private lateinit var primary: Button
    private lateinit var copyResult: Button
    private lateinit var shareResult: Button
    private lateinit var saveResult: Button
    private var offlineButtons: List<Button> = emptyList()
    private lateinit var listenOriginal: Button
    private lateinit var listenResult: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        tts = TextToSpeech(this, this)

        val initialText = intent.getStringExtra(EXTRA_INITIAL_TEXT).orEmpty()
        pdfModeSelected = savedInstanceState?.getBoolean("pdfMode")
            ?: (initialText.isBlank() && !intent.getBooleanExtra(EXTRA_START_TEXT_MODE, false))
        sourceEnglish = savedInstanceState?.getBoolean("sourceEnglish", true) ?: true
        offlineExpanded = savedInstanceState?.getBoolean("offlineExpanded") ?: false
        previewExpanded = savedInstanceState?.getBoolean("previewExpanded") ?: false
        pdfUri = savedInstanceState?.getString("pdfUri")?.let(Uri::parse)
        page = savedInstanceState?.getInt("page") ?: 0
        if (savedInstanceState == null) readerState.original = initialText

        val holder = FrameLayout(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        holder.addView(root, FrameLayout.LayoutParams(
            dp(minOf(resources.configuration.screenWidthDp.takeIf { it > 0 } ?: 720, 720)),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL,
        ))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setBackgroundColor(palette.background)
            addView(holder)
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            windowInsets
        }
        // Keep the content centered without cutting it off if system side insets narrow the viewport.
        holder.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val targetWidth = minOf(right - left, dp(720))
            if (targetWidth > 0 && root.layoutParams.width != targetWidth) {
                root.layoutParams = root.layoutParams.apply { width = targetWidth }
            }
        }
        setContentView(scroll)

        button(root, "Back", "رجوع", primaryStyle = false) { finish() }.apply {
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { width = ViewGroup.LayoutParams.WRAP_CONTENT }
        }
        root.addView(sectionTitle(label("Translate & Read", "الترجمة والقراءة"), 25f))
        root.addView(body(label(
            "Translate text or a PDF page, then copy, share, or listen.",
            "ترجم نصًا أو صفحة PDF، ثم انسخ الترجمة أو شاركها أو استمع إليها.",
        ), bottomPadding = 12))

        val source = panel(root)
        source.addView(sectionTitle(label("1. Source", "١. المصدر")))
        val modes = actionRow(source)
        textMode = button(modes, "Text", "نص", primaryStyle = false, tag = "reader.mode.text") { switchSource(false) }
        pdfMode = button(modes, "PDF document", "ملف PDF", primaryStyle = false, tag = "reader.mode.pdf") { switchSource(true) }

        textCard = content(source)
        sourceInput = EditText(this).apply {
            tag = "reader.input"
            hint = label("Write or paste text", "اكتب النص أو الصقه")
            minLines = 4
            maxLines = 10
            textSize = 17f
            gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setTextColor(palette.ink)
            setHintTextColor(palette.secondary)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(palette.inset, 12, palette.outline)
        }
        textCard.addView(sourceInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(8) })

        pdfCard = content(source)
        button(pdfCard, "Choose PDF", "اختيار ملف PDF", primaryStyle = false) {
            pdfPicker.launch(arrayOf("application/pdf"))
        }
        pageLabel = body(label("No PDF selected", "لم يتم اختيار ملف PDF")).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        pdfCard.addView(pageLabel)
        val pageActions = actionRow(pdfCard)
        previous = button(pageActions, "Previous page", "الصفحة السابقة", primaryStyle = false) { changePage(-1) }
        nextPage = button(pageActions, "Next page", "الصفحة التالية", primaryStyle = false) { changePage(1) }
        previewToggle = button(pdfCard, "Show extracted text", "عرض النص المستخرج", primaryStyle = false) {
            previewExpanded = !previewExpanded
            updateActions()
        }
        pdfPreview = body("").apply {
            textSize = 16f
            setTextIsSelectable(true)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = rounded(palette.inset, 12, palette.outline)
        }
        pdfCard.addView(pdfPreview)

        val actions = panel(root)
        actions.addView(sectionTitle(label("2. Translate", "٢. الترجمة")))
        languageButton = button(actions, "", "", primaryStyle = false, tag = "reader.direction") {
            stopReading()
            sourceEnglish = !sourceEnglish
            generation++
            modelsReady = false
            translator?.close()
            translator = null
            updateDirection()
            showStatus(label("Translation direction updated.", "تم تغيير اتجاه الترجمة."))
            // An in-flight page extraction is cancelled when its language/reader changes.
            if (pdfModeSelected && pdfUri != null && (pageScanned || sourceInput.text.isBlank())) readPdfPage()
        }
        updateDirection()
        primary = button(actions, "Translate", "ترجمة", tag = "reader.translate") {
            WindowCompat.getInsetsController(window, primary).hide(WindowInsetsCompat.Type.ime())
            translate()
        }
        status = body(label(
            "The first translation may need a model download.",
            "قد تتطلب الترجمة الأولى تنزيل نموذج اللغة.",
        )).apply {
            setPadding(0, dp(8), 0, 0)
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        actions.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "reader.progress"
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(palette.accent)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }
        actions.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6)).apply {
            topMargin = dp(6)
        })

        val result = panel(root)
        resultSection = result
        result.addView(sectionTitle(label("3. Result", "٣. النتيجة")))
        translatedText = TextView(this).apply {
            tag = "reader.result"
            textSize = 17f
            setTextColor(palette.ink)
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(palette.inset, 12, palette.outline)
        }
        result.addView(translatedText)
        staleResult = body(label(
            "This is an earlier translation. Translate again to update it.",
            "هذه ترجمة سابقة. أعد الترجمة لتحديثها.",
        )).apply {
            visibility = View.GONE
            ViewCompat.setAccessibilityLiveRegion(this, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
        result.addView(staleResult)
        val resultActions = actionRow(result)
        copyResult = button(resultActions, "Copy", "نسخ", primaryStyle = false, tag = "reader.copy") {
            val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clip.setPrimaryClip(ClipData.newPlainText("translation", translatedText.text))
            showStatus(label("Translation copied.", "تم نسخ الترجمة."))
        }
        shareResult = button(resultActions, "Share", "مشاركة", primaryStyle = false, tag = "reader.share") {
            runCatching {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, translatedText.text.toString())
                }, label("Share translation", "مشاركة الترجمة")))
            }.onFailure { showStatus(label("No app could share the translation.", "لا يوجد تطبيق متاح لمشاركة الترجمة.")) }
        }

        saveResult = button(result, "Save as text file", "حفظ كملف نصي", primaryStyle = false, tag = "reader.save") {
            readerState.pendingExport = currentResult()
            resultSaver.launch("shortcut-translation.txt")
        }

        val speech = panel(root)
        speech.addView(sectionTitle(label("Read aloud", "القراءة الصوتية")))
        val speechActions = actionRow(speech)
        listenOriginal = button(speechActions, "Read original", "قراءة النص الأصلي", primaryStyle = false) {
            speak(sourceInput.text.toString(), original = true)
        }
        listenResult = button(speechActions, "Read translation", "قراءة الترجمة", primaryStyle = false) {
            speak(translatedText.text.toString(), original = false)
        }
        button(speech, "Stop reading", "إيقاف القراءة", primaryStyle = false) {
            stopReading()
        }
        speechStatus = TextView(this).apply {
            textSize = 14f
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, dp(6), 0, dp(6))
        }
        speech.addView(speechStatus)

        val offline = content(actions)
        val offlineActions = content(offline)
        lateinit var offlineToggle: Button
        fun updateOffline() {
            offlineActions.visibility = if (offlineExpanded) View.VISIBLE else View.GONE
            offlineToggle.text = if (offlineExpanded) {
                label("Hide offline options", "إخفاء خيارات العمل دون إنترنت")
            } else label("Offline options", "خيارات العمل دون إنترنت")
            ViewCompat.setStateDescription(offlineToggle, if (offlineExpanded) label("Expanded", "موسّع") else label("Collapsed", "مطوي"))
        }
        offlineToggle = button(offline, "", "", primaryStyle = false) {
            offlineExpanded = !offlineExpanded
            updateOffline()
        }
        // Keep the disclosure above the controls in layout and traversal order.
        offline.removeView(offlineActions)
        offline.addView(offlineActions)
        offlineButtons = listOf(
            button(offlineActions, "Download translation languages", "تنزيل لغات الترجمة", primaryStyle = false) { prepareModels() },
            button(offlineActions, "Download Arabic OCR", "تنزيل نموذج قراءة الصور العربية", primaryStyle = false) { prepareArabicOcr() },
        )
        updateOffline()

        sourceInput.doAfterTextChanged {
            stopReading()
            updateActions()
        }
        if (!pdfModeSelected) {
            sourceInput.setText(readerState.original)
            restoreManualResult()
        } else setResult("")
        updateMode()
        if (pdfModeSelected && pdfUri != null) readPdfPage()
    }

    private fun switchSource(pdf: Boolean) {
        if (pdfModeSelected == pdf) return
        if (!pdfModeSelected) {
            saveManualDraft()
        } else {
            rememberPageOffset()
        }
        generation++
        stopReading()
        pdfModeSelected = pdf
        showStatus(label("Choose your source, then translate.", "حدّد المصدر ثم اضغط ترجمة."))
        if (pdf) {
            sourceInput.setText("")
            setResult("")
            pageCount = 0
            pageLabel.text = label("No PDF selected", "لم يتم اختيار ملف PDF")
            if (pdfUri != null) readPdfPage()
        } else {
            sourceInput.setText(readerState.original)
            restoreManualResult()
        }
        updateMode()
    }

    private fun updateMode() {
        pdfCard.visibility = if (pdfModeSelected) View.VISIBLE else View.GONE
        textCard.visibility = if (pdfModeSelected) View.GONE else View.VISIBLE
        for ((control, isSelected) in listOf(textMode to !pdfModeSelected, pdfMode to pdfModeSelected)) {
            control.isSelected = isSelected
            ViewCompat.setStateDescription(control, label(
                if (isSelected) "Selected" else "Not selected",
                if (isSelected) "محدّد" else "غير محدّد",
            ))
        }
        primary.text = if (pdfModeSelected) label("Translate this page", "ترجمة الصفحة الحالية") else label("Translate text", "ترجمة النص")
        updateActions()
    }

    private fun updateDirection() {
        languageButton.text = if (sourceEnglish) {
            label("From English to Arabic · Swap", "من الإنجليزية إلى العربية · تبديل")
        } else label("From Arabic to English · Swap", "من العربية إلى الإنجليزية · تبديل")
    }

    private fun currentResult(): String = translatedText.text.toString()

    private fun setResult(
        value: String,
        original: String = sourceInput.text.toString().trim(),
        english: Boolean? = sourceEnglish,
    ) {
        resultOriginal = original
        resultSourceEnglish = english
        translatedText.text = value
        translatedText.hint = label("Your translation will appear here.", "ستظهر الترجمة هنا.")
        updateActions()
    }

    private fun saveManualDraft() {
        readerState.original = sourceInput.text.toString()
        readerState.translation = currentResult()
        readerState.resultOriginal = resultOriginal
        readerState.resultSourceEnglish = resultSourceEnglish
    }

    private fun restoreManualResult() =
        setResult(readerState.translation, readerState.resultOriginal, readerState.resultSourceEnglish)

    private fun restorePageResult() {
        val prefs = preferences()
        val key = "translation_source_english_${pdfUri}_${page}"
        setResult(
            prefs.getString("translation_${pdfUri}_${page}", "").orEmpty(),
            english = if (prefs.contains(key)) prefs.getBoolean(key, true) else null,
        )
    }

    private fun updateActions() {
        if (!::listenResult.isInitialized) return
        val hasOriginal = sourceInput.text.isNotBlank()
        val hasResult = translatedText.text.isNotBlank()
        val freshResult = hasResult && hasOriginal && resultSourceEnglish == sourceEnglish &&
            resultOriginal == sourceInput.text.toString().trim()
        staleResult.visibility = if (hasResult && !freshResult) View.VISIBLE else View.GONE
        primary.isEnabled = !working && hasOriginal
        copyResult.isEnabled = !working && freshResult
        shareResult.isEnabled = !working && freshResult
        saveResult.isEnabled = !working && freshResult
        offlineButtons.forEach { it.isEnabled = !working }
        listenOriginal.isEnabled = !working && hasOriginal
        listenResult.isEnabled = !working && freshResult
        previous.isEnabled = !working && pageCount > 0 && page > 0
        nextPage.isEnabled = !working && pageCount > 0 && page + 1 < pageCount
        previous.visibility = if (pdfUri != null) View.VISIBLE else View.GONE
        nextPage.visibility = previous.visibility
        previewToggle.visibility = if (pdfModeSelected && hasOriginal) View.VISIBLE else View.GONE
        previewToggle.text = if (previewExpanded) label("Hide extracted text", "إخفاء النص المستخرج") else label("Show extracted text", "عرض النص المستخرج")
        pdfPreview.visibility = if (pdfModeSelected && hasOriginal && previewExpanded) View.VISIBLE else View.GONE
        if (pdfPreview.visibility == View.VISIBLE) pdfPreview.text = sourceInput.text.toString()
    }

    private val palette by lazy {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        if (dark) ReaderPalette(0xFF121722, 0xFF1F2737, 0xFF273247, 0xFFEDF2FF, 0xFFB6C2DE, 0xFFB7CCFF, 0xFF152855, 0xFF485875)
        else ReaderPalette(0xFFF3F6FC, 0xFFFFFFFF, 0xFFF0F4FD, 0xFF192542, 0xFF4A5974, 0xFF244990, 0xFFFFFFFF, 0xFFCBD6EF)
    }

    private data class ReaderPalette(
        val backgroundHex: Long, val surfaceHex: Long, val insetHex: Long,
        val inkHex: Long, val secondaryHex: Long, val accentHex: Long, val onAccentHex: Long, val outlineHex: Long,
    ) {
        val background get() = backgroundHex.toInt()
        val surface get() = surfaceHex.toInt()
        val inset get() = insetHex.toInt()
        val ink get() = inkHex.toInt()
        val secondary get() = secondaryHex.toInt()
        val accent get() = accentHex.toInt()
        val onAccent get() = onAccentHex.toInt()
        val outline get() = outlineHex.toInt()
    }

    private fun rounded(color: Int, radius: Int, border: Int? = null) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (border != null) setStroke(dp(1), border)
        }

    private fun content(parent: LinearLayout) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        parent.addView(this, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
    }

    private fun panel(parent: LinearLayout) = content(parent).apply {
        setPadding(dp(13), dp(12), dp(13), dp(12))
        background = rounded(palette.surface, 18, palette.outline)
        layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { topMargin = dp(8) }
    }

    private fun actionRow(parent: LinearLayout) = content(parent).apply {
        orientation = if (resources.configuration.screenWidthDp >= 400 && resources.configuration.fontScale <= 1.15f)
            LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
    }

    private fun sectionTitle(title: String, size: Float = 17f): TextView = TextView(this).apply {
        text = title
        textSize = size
        setTypeface(null, android.graphics.Typeface.BOLD)
        setTextColor(palette.ink)
        setPadding(0, dp(4), 0, dp(2))
        ViewCompat.setAccessibilityHeading(this, true)
    }

    private fun body(label: String, bottomPadding: Int = 0) = TextView(this).apply {
        text = label
        textSize = 14f
        setTextColor(palette.secondary)
        setPadding(0, 0, 0, dp(bottomPadding))
    }

    private fun prepareArabicOcr() {
        if (ArabicOcrEngine.available(this)) {
            showStatus(label("Arabic OCR is ready for offline use.", "نموذج قراءة الصور العربية جاهز دون إنترنت."))
            return
        }
        val downloadRequest = generation
        showStatus(label("Downloading Arabic OCR once…", "جارٍ تنزيل نموذج OCR العربي لأول مرة…"), busy = true)
        Thread {
            val result = runCatching { ArabicOcrEngine.download(applicationContext) }
            runOnUiThread {
                if (downloadRequest != generation || isDestroyed) return@runOnUiThread
                result.onSuccess { showStatus(label("Arabic OCR is installed.", "تم تثبيت نموذج OCR العربي.")) }
                    .onFailure { showStatus(label("Arabic OCR download failed: ", "فشل تنزيل OCR العربي: ") + it.localizedMessage) }
            }
        }.start()
    }

    private fun prepareModels(onReady: (() -> Unit)? = null) {
        val modelRequest = generation
        showStatus(label("Checking offline languages…", "جارٍ فحص لغات الترجمة وتنزيلها عند الحاجة…"), busy = true)
        modelsReady = false
        translator?.close()
        translator = Translation.getClient(TranslatorOptions.Builder()
            .setSourceLanguage(if (sourceEnglish) TranslateLanguage.ENGLISH else TranslateLanguage.ARABIC)
            .setTargetLanguage(if (sourceEnglish) TranslateLanguage.ARABIC else TranslateLanguage.ENGLISH)
            .build())
        val active = translator ?: return
        active.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                if (active === translator && !isDestroyed) {
                    modelsReady = true
                    if (modelRequest == generation) {
                        showStatus(label("Languages ready. Translation now works offline.", "اللغات جاهزة. الترجمة تعمل الآن دون إنترنت."))
                        onReady?.invoke()
                    }
                }
            }.addOnFailureListener {
                if (active === translator && modelRequest == generation && !isDestroyed) {
                    showStatus(label("Model download failed: ", "فشل تنزيل النموذج: ") + it.localizedMessage)
                }
            }
    }

    private fun translate() {
        val input = sourceInput.text.toString().trim()
        if (input.isBlank()) return showStatus(label("Enter some text first.", "أدخل نصًا أولًا."))
        if (!modelsReady) {
            prepareModels { translate() }
            return
        }
        val active = translator ?: return
        val segments = TranslationReading.chunks(input, 450)
        val results = ArrayList<String>(segments.size)
        val thisGeneration = ++generation
        showStatus(label("Translating locally…", "جارٍ الترجمة محليًا…"), busy = true)
        fun next(index: Int) {
            if (thisGeneration != generation || isDestroyed) return
            if (index == segments.size) {
                val translated = results.joinToString("\n")
                setResult(translated, original = input)
                if (pdfModeSelected) preferences().edit()
                    .putString("translation_${pdfUri}_${page}", translated)
                    .putBoolean("translation_source_english_${pdfUri}_${page}", sourceEnglish)
                    .apply()
                showStatus(label("Translation complete", "اكتملت الترجمة"))
                resultSection.post {
                    if (thisGeneration == generation && !isDestroyed && staleResult.visibility != View.VISIBLE) {
                        resultSection.requestRectangleOnScreen(Rect(0, 0, resultSection.width, dp(115)), false)
                    }
                }
                return
            }
            active.translate(segments[index]).addOnSuccessListener { translated ->
                results += translated
                next(index + 1)
            }.addOnFailureListener {
                if (thisGeneration == generation && !isDestroyed) showStatus(label("Translation failed: ", "فشلت الترجمة: ") + it.localizedMessage)
            }
        }
        next(0)
    }

    private fun changePage(delta: Int) {
        if (!pdfModeSelected || pdfUri == null || pageCount <= 0) return
        rememberPageOffset()
        page = TranslationReading.pageIndex(page + delta, pageCount)
        readPdfPage()
    }

    private fun readPdfPage() {
        val uri = pdfUri ?: return
        val requestedPage = page
        val thisGeneration = ++generation
        showStatus(label("Opening PDF page…", "جارٍ فتح صفحة PDF…"), busy = true)
        pageScanned = false
        sourceInput.setText("")
        setResult("")
        Thread {
            val result = runCatching {
                PDDocument.load(cachedPdf(uri)).use { pdf ->
                        val count = pdf.numberOfPages
                        require(count > 0) { "PDF has no pages" }
                        val actual = TranslationReading.pageIndex(requestedPage, count)
                        val text = PDFTextStripper().apply {
                            startPage = actual + 1
                            endPage = actual + 1
                            sortByPosition = true
                        }.getText(pdf)
                        Triple(count, actual, text)
                }
            }
            runOnUiThread {
                if (thisGeneration != generation || isDestroyed) return@runOnUiThread
                result.onSuccess { (count, actual, text) ->
                    pageCount = count
                    page = actual
                    sourceInput.setText(text)
                    val savedOffset = preferences().getInt("offset_${pdfUri}_${page}", 0)
                    sourceInput.setSelection(savedOffset.coerceIn(0, sourceInput.length()))
                    pageLabel.text = label("Page ${actual + 1} / $count", "الصفحة ${actual + 1} من $count")
                    restorePageResult()
                    preferences().edit().putInt("page_$uri", actual).apply()
                    pageScanned = text.isBlank()
                    if (pageScanned) {
                        showStatus(label("Scanned page: reading text with OCR…", "صفحة مصوّرة: جارٍ التعرف على النص…"), busy = true)
                        recognizeScannedPage(uri, actual, thisGeneration)
                    } else {
                        showStatus(label("Page ready", "الصفحة جاهزة"))
                    }
                }.onFailure { showStatus(label("PDF error: ", "خطأ في PDF: ") + it.localizedMessage) }
            }
        }.start()
    }

    private fun recognizeScannedPage(uri: Uri, pageIndex: Int, request: Int) {
        Thread {
            val rendered = runCatching {
                PDDocument.load(cachedPdf(uri)).use { pdf ->
                        PDFRenderer(pdf).renderImageWithDPI(pageIndex, 120f)
                }
            }
            rendered.onFailure { error ->
                runOnUiThread {
                    if (request == generation && !isDestroyed) {
                        showStatus(label("OCR failed: ", "فشل التعرف على النص: ") + error.localizedMessage)
                    }
                }
            }
            rendered.onSuccess { bitmap ->
                if (!sourceEnglish) {
                    val result = runCatching { ArabicOcrEngine.recognize(applicationContext, bitmap) }
                    bitmap.recycle()
                    runOnUiThread {
                        if (request != generation || isDestroyed) return@runOnUiThread
                        result.onSuccess { extracted ->
                            sourceInput.setText(extracted)
                            restorePageResult()
                            showStatus(if (extracted.isBlank()) {
                                label("No Arabic text found in this page.", "لم يُعثر على نص عربي واضح في الصفحة.")
                            } else label("Arabic OCR complete. Translate when ready.", "اكتمل استخراج النص العربي. يمكنك ترجمته الآن."))
                        }.onFailure { error ->
                            showStatus(if (!ArabicOcrEngine.available(this)) {
                                label("Download Arabic OCR from Offline options.", "نزّل نموذج قراءة الصور العربية من خيارات العمل دون إنترنت.")
                            } else label("Arabic OCR failed: ", "فشل OCR العربي: ") + error.localizedMessage)
                        }
                    }
                } else {
                    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    recognizer.process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener { result ->
                            if (request == generation && !isDestroyed) {
                                sourceInput.setText(result.text)
                                restorePageResult()
                                showStatus(if (result.text.isBlank()) {
                                    label("No readable text found.", "لم يُعثر على نص واضح.")
                                } else label("Scanned text extracted. You can translate it now.", "تم استخراج النص المصوّر، ويمكن ترجمته الآن."))
                            }
                        }
                        .addOnFailureListener { error ->
                            if (request == generation && !isDestroyed) {
                                showStatus(label("OCR failed: ", "فشل التعرف على النص: ") + error.localizedMessage)
                            }
                        }
                        .addOnCompleteListener {
                            bitmap.recycle()
                            recognizer.close()
                        }
                }
            }
        }.start()
    }

    private fun speak(text: String, original: Boolean) {
        if (text.isBlank()) return
        val useEnglish = if (original) sourceEnglish else !(resultSourceEnglish ?: return)
        val locale = if (useEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar")
        val limit = TextToSpeech.getMaxSpeechInputLength().coerceIn(1, 3000)
        when (readerSpeech.start(locale, TranslationReading.chunks(text, limit))) {
            ReaderSpeechResult.EMPTY, ReaderSpeechResult.STARTED -> setSpeechStatus("")
            ReaderSpeechResult.NOT_READY -> setSpeechStatus(label(
                "Android text-to-speech is not ready. Check your device's Text-to-speech output settings and try again.",
                "محرك النطق في أندرويد غير جاهز. راجع إعدادات إخراج تحويل النص إلى كلام على الجهاز ثم أعد المحاولة.",
            ))
            ReaderSpeechResult.NO_OFFLINE_VOICE -> offlineVoiceHelp(locale)
            ReaderSpeechResult.FAILED -> voicePlaybackError(locale)
        }
    }

    private fun setSpeechStatus(message: String) {
        if (!::speechStatus.isInitialized || isDestroyed) return
        speechStatus.text = message
        speechStatus.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
    }

    private fun stopReading() {
        readerSpeech.stop()
        setSpeechStatus("")
    }

    private fun offlineVoiceHelp(locale: Locale) {
        val language = if (locale.language == "ar") label("Arabic", "العربية") else label("English", "الإنجليزية")
        setSpeechStatus(label(
            "No installed offline $language voice. In Android, open Text-to-speech output and install a voice for $language.",
            "لا يوجد صوت مثبت للغة $language يعمل دون إنترنت. افتح إعدادات إخراج تحويل النص إلى كلام في أندرويد وثبّت صوتًا للغة $language.",
        ))
    }

    private fun voicePlaybackError(locale: Locale) {
        if (locale.language == "ar") {
            setSpeechStatus(label(
                "Android could not play the offline Arabic voice. Check the installed Arabic voice in Text-to-speech output, then try again.",
                "تعذّر تشغيل الصوت العربي دون إنترنت. تحقق من الصوت العربي المثبّت في إعدادات إخراج تحويل النص إلى كلام، ثم أعد المحاولة.",
            ))
        } else {
            setSpeechStatus(label(
                "Android could not play the offline English voice. Check the installed English voice and try again.",
                "تعذّر تشغيل الصوت الإنجليزي دون إنترنت. تحقق من الصوت الإنجليزي المثبّت، ثم أعد المحاولة.",
            ))
        }
    }

    override fun onInit(statusCode: Int) {
        // Even if initialization reports immediately, wait until the engine
        // assignment and the activity's view creation have completed.
        speechHandler.post {
            val engine = tts ?: return@post
            if (isDestroyed || statusCode != TextToSpeech.SUCCESS) return@post
            val listenResult = engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) = Unit
                override fun onDone(utteranceId: String) {
                    speechHandler.post { if (!isDestroyed) readerSpeech.done(utteranceId) }
                }
                @Deprecated("Android also provides error codes through onError(String, Int).")
                override fun onError(utteranceId: String) {
                    speechHandler.post { if (!isDestroyed) readerSpeech.failed(utteranceId) }
                }
                override fun onError(utteranceId: String, errorCode: Int) {
                    speechHandler.post { if (!isDestroyed) readerSpeech.failed(utteranceId) }
                }
                override fun onStop(utteranceId: String, interrupted: Boolean) {
                    speechHandler.post { if (!isDestroyed) readerSpeech.interrupted(utteranceId) }
                }
            })
            if (listenResult == TextToSpeech.SUCCESS) readerSpeech.ready()
        }
    }

    private fun rememberPageOffset() {
        if (!pdfModeSelected || pageCount <= 0) return
        pdfUri?.let { uri ->
            preferences().edit()
                .putInt("page_$uri", page)
                .putInt("offset_${uri}_${page}", sourceInput.selectionStart.coerceAtLeast(0))
                .apply()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (!pdfModeSelected) {
            saveManualDraft()
        }
        rememberPageOffset()
        outState.putBoolean("pdfMode", pdfModeSelected)
        outState.putBoolean("sourceEnglish", sourceEnglish)
        outState.putBoolean("offlineExpanded", offlineExpanded)
        outState.putBoolean("previewExpanded", previewExpanded)
        outState.putString("pdfUri", pdfUri?.toString())
        outState.putInt("page", page)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        readerSpeech.resume()
    }

    override fun onPause() {
        readerSpeech.pause()
        rememberPageOffset()
        super.onPause()
    }

    override fun onDestroy() {
        generation++
        translator?.close()
        readerSpeech.pause()
        speechHandler.removeCallbacksAndMessages(null)
        tts?.shutdown()
        tts = null
        cachedPdfFile?.delete()
        super.onDestroy()
    }

    private fun preferences() = getSharedPreferences("shortcut_translation_reader", MODE_PRIVATE)
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun label(en: String, ar: String): String =
        if (resources.configuration.locales[0].language == "ar") ar else en

    private fun showStatus(message: String, busy: Boolean = false) {
        working = busy
        status.text = message
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        updateActions()
    }

    private fun button(
        parent: LinearLayout,
        en: String,
        ar: String,
        primaryStyle: Boolean = true,
        tag: String? = null,
        action: () -> Unit,
    ): Button = Button(this).also {
        it.text = label(en, ar)
        it.tag = tag
        it.isAllCaps = false
        it.textSize = 14f
        it.minHeight = dp(48)
        it.minimumHeight = dp(48)
        it.gravity = Gravity.CENTER
        it.setPadding(dp(9), dp(7), dp(9), dp(7))
        it.setTextColor(ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(palette.secondary, if (primaryStyle) palette.onAccent else palette.accent),
        ))
        val states = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), rounded(palette.inset, 12, palette.outline))
            addState(intArrayOf(android.R.attr.state_selected), rounded(palette.inset, 12, palette.accent))
            addState(intArrayOf(), if (primaryStyle) rounded(palette.accent, 12) else rounded(palette.surface, 12, palette.outline))
        }
        it.background = RippleDrawable(ColorStateList.valueOf(0x304E72B8), states, null)
        it.setOnClickListener { _ -> action() }
        val horizontal = parent.orientation == LinearLayout.HORIZONTAL
        parent.addView(it, LinearLayout.LayoutParams(
            if (horizontal) 0 else ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            if (horizontal) 1f else 0f,
        ).apply {
            topMargin = dp(6)
            if (horizontal) { marginStart = dp(2); marginEnd = dp(2) }
        })
    }

    companion object {
        const val EXTRA_INITIAL_TEXT = "initial_text"
        const val EXTRA_START_TEXT_MODE = "start_text_mode"
    }
}


internal class ReaderInputState : ViewModel() {
    var original = ""
    var translation = ""
    var pendingExport = ""
    var resultOriginal = ""
    var resultSourceEnglish: Boolean? = null
}

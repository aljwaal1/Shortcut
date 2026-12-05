package com.explapp.shortcut.ui

import com.explapp.shortcut.search.CommandItem
import com.explapp.shortcut.search.CommandKind
import com.explapp.shortcut.tools.ShortcutTool
import com.explapp.shortcut.tools.ToolId

enum class WorkspaceGroup(val ar: String, val en: String, val detailsAr: String, val detailsEn: String) {
    FILES("الملفات وPDF", "Files & PDF", "المستندات والصفحات والملفات المضغوطة", "Documents, PDF pages and archives"),
    MEDIA("الصور والفيديو", "Photo & video", "تعديل الصور والتقاط الشاشة والتسجيل", "Edit images, capture and record"),
    LANGUAGE("الترجمة والنصوص", "Translation & text", "ترجمة وقراءة واستخراج النصوص", "Translate, read aloud and recognize text"),
    ACCOUNTING("المحاسبة", "Accounting", "حاسبات وفواتير وجداول Excel", "Calculators, invoices and Excel tables"),
    AUTOMATION("الأتمتة الذكية", "Smart automation", "المواعيد والمشغلات والأتمتة", "Schedules, triggers and routines"),
    UTILITIES("الأدوات الإضافية", "More utilities", "الحافظة وQR وأدوات الجهاز", "Clipboard, QR and device utilities");

    fun title(arabic: Boolean) = if (arabic) ar else en
    fun detail(arabic: Boolean) = if (arabic) detailsAr else detailsEn
}

object WorkspaceCatalog {
    private val starterTools = listOf(ToolId.DOCUMENT_SCANNER, ToolId.PDF_MERGE, ToolId.OFFLINE_TRANSLATE)

    internal data class HomeShelf(
        val favorites: List<ShortcutTool>,
        val recents: List<ShortcutTool>,
        val suggested: List<ShortcutTool>,
    )

    internal fun homeShelf(tools: List<ShortcutTool>, favorites: Set<ToolId>, recents: List<ToolId>): HomeShelf {
        val byId = tools.associateBy { it.id }
        val starred = tools.filter { it.id in favorites }
        val recent = recents.distinct().filterNot { it in favorites }.mapNotNull(byId::get)
        return HomeShelf(
            favorites = starred,
            recents = recent,
            suggested = if (starred.isEmpty() && recent.isEmpty()) starterTools.mapNotNull(byId::get) else emptyList(),
        )
    }
    fun templatePresets(ar: Boolean): List<CommandItem> = TemplateToolPresets.entries.map { preset ->
        CommandItem("preset:${preset.id}", if (ar) preset.titleAr else preset.titleEn,
            listOf(preset.titleAr, preset.titleEn, preset.descriptionAr, preset.descriptionEn), CommandKind.TEMPLATE)
    }

    private val starterTemplates = listOf(
        CommandItem("starter:scheduled_app", "فتح تطبيق بموعد", listOf("Open app on schedule", "جدولة فتح تطبيق"), CommandKind.TEMPLATE),
        CommandItem("starter:whatsapp", "جدولة واتساب", listOf("Schedule WhatsApp", "رسالة واتساب"), CommandKind.TEMPLATE),
        CommandItem("starter:telegram", "جدولة تيليجرام", listOf("Schedule Telegram", "رسالة تيليجرام"), CommandKind.TEMPLATE),
    )

    fun starterTemplates(ar: Boolean) = starterTemplates.map { item ->
        if (ar) item else item.copy(label = item.keywords.first(), keywords = item.keywords + item.label)
    }

    fun group(id: ToolId): WorkspaceGroup = when (id) {
        ToolId.IMAGES_TO_PDF, ToolId.PDF_TEXT, ToolId.PDF_SPLIT, ToolId.PDF_MERGE, ToolId.PDF_COMPRESS, ToolId.ZIP_FILES, ToolId.UNZIP_FILES,
        ToolId.URL_TO_PDF, ToolId.MULTI_URL_TO_PDF, ToolId.DOCUMENT_SCANNER -> WorkspaceGroup.FILES
        ToolId.MERGE_IMAGES, ToolId.IMAGE_TO_JPEG, ToolId.IMAGE_INFO, ToolId.GIF_CREATE,
        ToolId.IMAGE_RESIZE_COMPRESS, ToolId.IMAGE_CROP, ToolId.LATEST_PHOTO, ToolId.LATEST_SCREENSHOT,
        ToolId.SCREENSHOT_CAPTURE, ToolId.SCREEN_VIDEO_RECORD -> WorkspaceGroup.MEDIA
        ToolId.IMAGE_OCR, ToolId.PDF_TRANSLATE_READER, ToolId.OFFLINE_TRANSLATE,
        ToolId.SCREENSHOT_OCR_SEARCH -> WorkspaceGroup.LANGUAGE
        ToolId.ACCOUNTING_CALCULATORS, ToolId.ACCOUNTING_DOCUMENT_SCANNER, ToolId.BANK_RECONCILIATION,
        ToolId.TABLE_PHOTO_EXCEL -> WorkspaceGroup.ACCOUNTING
        ToolId.BATTERY_CHARGER, ToolId.NFC_TRIGGER, ToolId.MY_AUTOMATIONS, ToolId.MORNING_SLEEP,
        ToolId.CALENDAR_REMINDERS -> WorkspaceGroup.AUTOMATION
        ToolId.QR_CREATE, ToolId.CLIPBOARD, ToolId.CAR_MODE, ToolId.PARKED_CAR,
        ToolId.APP_OPEN_ROUTINE, ToolId.WATER_EJECT -> WorkspaceGroup.UTILITIES
    }

    fun command(tool: ShortcutTool, ar: Boolean): CommandItem {
        val group = group(tool.id)
        return CommandItem(
            id = "tool:${tool.id.name}",
            label = if (ar) tool.titleAr else tool.titleEn,
            keywords = listOf(tool.titleAr, tool.titleEn, tool.id.name, group.ar, group.en, detail(tool.id, true), detail(tool.id, false)) + aliases(tool.id),
            kind = CommandKind.TOOL,
        )
    }

    fun detail(id: ToolId, arabic: Boolean): String {
        val copy = when (id) {
            ToolId.MERGE_IMAGES -> "اختر صورًا لضمّها في صورة واحدة" to "Select images to combine into one picture"
            ToolId.IMAGES_TO_PDF -> "اختر الصور وحوّلها إلى ملف PDF واحد" to "Select images to turn into a single PDF"
            ToolId.IMAGE_OCR -> "اختر صورة وانسخ النص الذي تتعرف عليه الأداة" to "Select an image and copy the recognized text"
            ToolId.PDF_TEXT -> "اختر مستند PDF لاستخراج نصه" to "Select a PDF to extract its text"
            ToolId.PDF_SPLIT -> "اختر الصفحات أو الفصول واحفظها في ملفات منفصلة" to "Choose pages or chapters and save them in separate files"
            ToolId.OFFLINE_TRANSLATE -> "ترجم نصًا أو صورة بين العربية والإنجليزية" to "Translate text or images between Arabic and English"
            ToolId.PDF_TRANSLATE_READER -> "ترجم صفحات المستند أو استمع إلى النص" to "Translate PDF pages or listen to their text"
            ToolId.ZIP_FILES -> "حدّد ملفات واجمعها في أرشيف ZIP" to "Select files to package into a ZIP archive"
            ToolId.UNZIP_FILES -> "اختر أرشيف ZIP لاستخراج الملفات منه" to "Select a ZIP archive to extract its files"
            ToolId.IMAGE_TO_JPEG -> "اختر صورة واحفظ نسخة بصيغة JPEG" to "Select an image and save a JPEG copy"
            ToolId.IMAGE_INFO -> "افحص أبعاد الصورة وحجم ملفها" to "Check an image’s dimensions and file size"
            ToolId.QR_CREATE -> "أدخل نصًا أو رابطًا لتحويله إلى رمز QR" to "Turn text or a link into a QR code"
            ToolId.CLIPBOARD -> "ألصق نصًا أو انسخه إلى الحافظة" to "Paste text or copy it to the clipboard"
            ToolId.SCREENSHOT_OCR_SEARCH -> "التقط الشاشة لاستخراج النص منها أو البحث عنه" to "Capture your screen to extract or search its text"
            ToolId.CAR_MODE -> "افتح واجهة مبسطة للوصول إلى أدوات القيادة" to "Open a simplified interface for driving tools"
            ToolId.PARKED_CAR -> "احفظ موقع الوقوف وافتحه لاحقًا على الخريطة" to "Save your parking location and open it later on the map"
            ToolId.BATTERY_CHARGER -> "اختر إجراءً عند حدث البطارية أو الشحن" to "Choose an action for a battery or charging event"
            ToolId.NFC_TRIGGER -> "اربط إجراءً بوسم NFC على جهاز يدعم الميزة" to "Connect an action to an NFC tag on a supported device"
            ToolId.APP_OPEN_ROUTINE -> "راجع وقت استخدام التطبيقات بعد السماح بالوصول إليه" to "Review time spent in apps after granting usage access"
            ToolId.MY_AUTOMATIONS -> "افتح أتمتاتك المحفوظة لتعديلها أو تشغيلها" to "Open your saved automations to edit or run them"
            ToolId.MORNING_SLEEP -> "اضبط منبهًا في تطبيق الساعة" to "Set an alarm in the clock app"
            ToolId.CALENDAR_REMINDERS -> "أنشئ حدثًا أو تذكيرًا في التقويم" to "Create an event or reminder in the calendar"
            ToolId.WATER_EJECT -> "شغّل نغمة للمساعدة في إخراج الماء من السماعة" to "Play a tone to help clear water from the speaker"
            ToolId.GIF_CREATE -> "اختر صورًا واضبط سرعة الحركة لإنشاء GIF" to "Select images and adjust the timing to make a GIF"
            ToolId.IMAGE_RESIZE_COMPRESS -> "اضبط أبعاد الصورة أو قلّل حجم ملفها" to "Change image dimensions or reduce file size"
            ToolId.IMAGE_CROP -> "حدّد الجزء الذي تريد الاحتفاظ به من الصورة" to "Select the part of the image you want to keep"
            ToolId.LATEST_PHOTO -> "شارك أحدث صورة يستطيع التطبيق الوصول إليها" to "Share the most recent photo the app can access"
            ToolId.LATEST_SCREENSHOT -> "شارك أحدث لقطة شاشة يستطيع التطبيق الوصول إليها" to "Share the most recent screenshot the app can access"
            ToolId.URL_TO_PDF -> "افتح الرابط واختر حفظ بصيغة PDF في نافذة الطباعة" to "Open a link and choose Save as PDF in the print dialog"
            ToolId.MULTI_URL_TO_PDF -> "افتح عدة روابط واحفظ كل صفحة من نافذة الطباعة" to "Open several links and save each page from the print dialog"
            ToolId.SCREENSHOT_CAPTURE -> "التقط صورة للشاشة واحفظها أو شاركها" to "Capture your screen and save or share the image"
            ToolId.SCREEN_VIDEO_RECORD -> "ابدأ من زر عائم واضبط مؤشر التسجيل" to "Start with a floating button and tune its indicator"
            ToolId.ACCOUNTING_CALCULATORS -> "احسب النسب والتكاليف والإهلاك والمخزون" to "Calculate ratios, costs, depreciation and inventory"
            ToolId.DOCUMENT_SCANNER -> "امسح مستندًا بالكاميرا واحفظ صفحاته" to "Scan a document with the camera and save its pages"
            ToolId.ACCOUNTING_DOCUMENT_SCANNER -> "امسح الفواتير بالكاميرا واحفظ صفحاتها" to "Scan invoices with the camera and save their pages"
            ToolId.TABLE_PHOTO_EXCEL -> "صوّر جدولًا واحفظ البيانات في ملف Excel" to "Photograph a table and save the data in Excel"
            ToolId.PDF_MERGE -> "حدّد عدة ملفات PDF وادمجها في مستند واحد" to "Select several PDFs and combine them into one document"
            ToolId.PDF_COMPRESS -> "حاول تقليل حجم PDF دون تعديل الملف الأصلي" to "Try reducing a PDF’s size without modifying the original"
            ToolId.BANK_RECONCILIATION -> "طابق كشف البنك والدفتر وراجع الفروقات" to "Reconcile a statement against your ledger and review differences"
        }
        return if (arabic) copy.first else copy.second
    }

    private fun aliases(id: ToolId): List<String> = when (id) {
        ToolId.TABLE_PHOTO_EXCEL -> listOf("صورة إلى إكسل", "تحويل الصور والجداول إلى اكسل", "spreadsheet xlsx scan photo image to excel table")
        ToolId.IMAGE_OCR -> listOf("قراءة صورة", "رقمنة مسح نص", "ocr image to text scan")
        ToolId.SCREENSHOT_CAPTURE -> listOf("سكرين شوت تصوير شاشة", "screenshot screenshot shortcut")
        ToolId.SCREEN_VIDEO_RECORD -> listOf("تسجيل فيديو الشاشة", "screen record video capture")
        ToolId.PDF_TEXT -> listOf("استخراج نص المستند", "pdf to text extract")
        ToolId.PDF_TRANSLATE_READER -> listOf("ترجمة المستند قراءة صوتية", "pdf translation speech text to speech tts")
        ToolId.OFFLINE_TRANSLATE -> listOf("مترجم ترجمة النص دون اتصال", "offline translate text")
        ToolId.ACCOUNTING_CALCULATORS -> listOf("النسب المالية الإهلاك المخزون التكاليف", "depreciation inventory cost accounting ratios")
        ToolId.PDF_MERGE -> listOf("دمج ملفات بي دي اف", "combine join merge pdf")
        ToolId.PDF_COMPRESS -> listOf("ضغط ملف بي دي اف", "reduce optimize compress pdf")
        ToolId.BANK_RECONCILIATION -> listOf("تسوية بنكية مطابقة الحسابات كشف البنك", "reconcile bank statement ledger")
        ToolId.PDF_SPLIT -> listOf("استخراج صفحات فصل ملف", "split extract pdf chapters")
        ToolId.DOCUMENT_SCANNER -> listOf("سكانر مسح ضوئي", "scanner scan document")
        else -> emptyList()
    }
}

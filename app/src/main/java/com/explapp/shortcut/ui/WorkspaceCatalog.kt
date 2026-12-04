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

    fun detail(arabic: Boolean) = if (arabic) detailsAr else detailsEn
}

object WorkspaceCatalog {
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
            keywords = listOf(tool.titleAr, tool.titleEn, tool.id.name, group.ar, group.en) + aliases(tool.id),
            kind = CommandKind.TOOL,
        )
    }

    fun detail(id: ToolId, arabic: Boolean): String {
        val copy = when (id) {
            ToolId.TABLE_PHOTO_EXCEL -> "صوّر جدولًا واحفظ البيانات في ملف Excel" to "Photograph a table and save it as an Excel workbook"
            ToolId.OFFLINE_TRANSLATE -> "ترجم نصًا أو صورة بين العربية والإنجليزية" to "Translate text or images between Arabic and English"
            ToolId.PDF_TRANSLATE_READER -> "ترجم صفحات المستند أو استمع إلى النص" to "Translate PDF pages or listen to their text"
            ToolId.PDF_MERGE -> "اجمع عدة ملفات PDF في مستند واحد" to "Combine several PDFs into one document"
            ToolId.PDF_COMPRESS -> "حسّن حجم الملف دون فقدان الجودة" to "Optimize PDF size without lowering quality"
            ToolId.BANK_RECONCILIATION -> "طابق كشف البنك والدفتر وراجع الفروقات" to "Reconcile a statement against your ledger and review differences"
            ToolId.PDF_SPLIT -> "اختر الصفحات أو الفصول التي تحتاجها" to "Choose the pages or chapters you need"
            ToolId.SCREEN_VIDEO_RECORD -> "ابدأ من زر عائم واضبط مؤشر التسجيل" to "Start with a floating button and tune its indicator"
            ToolId.SCREENSHOT_CAPTURE -> "التقط صورة للشاشة واحفظها أو شاركها" to "Capture your screen and save or share the image"
            ToolId.ACCOUNTING_CALCULATORS -> "النسب والتكاليف والإهلاك والمخزون" to "Ratios, costs, depreciation and inventory"
            ToolId.IMAGE_RESIZE_COMPRESS -> "اضبط الأبعاد أو قلّل حجم الملف" to "Change image dimensions or reduce file size"
            ToolId.IMAGE_OCR -> "حوّل الصورة إلى نص قابل للنسخ" to "Turn an image into copyable text"
            else -> null
        }
        return if (copy == null) group(id).detail(arabic) else if (arabic) copy.first else copy.second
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

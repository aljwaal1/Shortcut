package com.explapp.shortcut.tools

import android.content.Context
import android.content.Intent
import com.explapp.shortcut.automation.BatterySetupActivity
import com.explapp.shortcut.automation.CarModeActivity
import com.explapp.shortcut.automation.ParkedCarActivity
import com.explapp.shortcut.ui.MyAutomationsActivity
import com.explapp.shortcut.usage.AppUsageActivity

object ToolRouter {
    fun intent(context: Context, tool: ToolId): Intent = when (tool) {
        ToolId.CAR_MODE -> Intent(context, CarModeActivity::class.java)
        ToolId.PARKED_CAR -> Intent(context, ParkedCarActivity::class.java)
        ToolId.BATTERY_CHARGER -> Intent(context, BatterySetupActivity::class.java)
        ToolId.NFC_TRIGGER -> Intent(context, NfcSetupActivity::class.java)
        ToolId.APP_OPEN_ROUTINE -> Intent(context, AppUsageActivity::class.java)
        ToolId.MY_AUTOMATIONS -> Intent(context, MyAutomationsActivity::class.java)
        ToolId.MERGE_IMAGES,
        ToolId.IMAGES_TO_PDF,
        ToolId.GIF_CREATE,
        ToolId.IMAGE_RESIZE_COMPRESS -> Intent(context, ImageBatchActivity::class.java)
            .putExtra(ImageBatchActivity.EXTRA_TOOL, tool.name)
        ToolId.QR_CREATE,
        ToolId.ZIP_FILES -> Intent(context, QuickFileActivity::class.java)
            .putExtra(QuickFileActivity.EXTRA_TOOL, tool.name)
        ToolId.IMAGE_CROP -> Intent(context, ImageCropActivity::class.java)
        ToolId.IMAGE_TO_JPEG -> Intent(context, JpegConvertActivity::class.java)
        ToolId.MULTI_URL_TO_PDF -> Intent(context, MultiUrlPdfActivity::class.java)
        ToolId.DOCUMENT_SCANNER,
        ToolId.ACCOUNTING_DOCUMENT_SCANNER -> Intent(context, DocumentScannerActivity::class.java)
        ToolId.TABLE_PHOTO_EXCEL -> Intent(context, TablePhotoExcelActivity::class.java)
        ToolId.ACCOUNTING_CALCULATORS -> Intent(context, AccountingCalculatorsActivity::class.java)
        ToolId.BANK_RECONCILIATION -> Intent(context, BankReconciliationActivity::class.java)
        ToolId.PDF_MERGE, ToolId.PDF_COMPRESS -> Intent(context, PdfEditActivity::class.java)
            .putExtra(PdfEditActivity.EXTRA_MODE, tool.name)
        ToolId.PDF_SPLIT -> Intent(context, PdfSplitActivity::class.java)
        ToolId.OFFLINE_TRANSLATE -> Intent(context, TranslationReaderActivity::class.java)
            .putExtra(TranslationReaderActivity.EXTRA_START_TEXT_MODE, true)
        ToolId.PDF_TRANSLATE_READER -> Intent(context, TranslationReaderActivity::class.java)
        ToolId.SCREEN_VIDEO_RECORD -> Intent(context, FloatingVideoSetupActivity::class.java)
        ToolId.SCREENSHOT_CAPTURE -> Intent(context, ScreenCaptureActivity::class.java)
        ToolId.SCREENSHOT_OCR_SEARCH -> Intent(context, ScreenCaptureActivity::class.java)
            .putExtra(ScreenCaptureActivity.EXTRA_OCR, true)
        else -> Intent(context, ToolActivity::class.java).putExtra(ToolActivity.EXTRA_TOOL, tool.name)
    }
}

package com.explapp.shortcut

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.explapp.shortcut.tools.QuickFileActivity
import com.explapp.shortcut.tools.ToolId
import com.explapp.shortcut.tools.ToolOutputStore
import com.explapp.shortcut.tools.ToolRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipInputStream

@RunWith(AndroidJUnit4::class)
class ToolGuidedResultTest {
    @get:Rule val composeRule = createEmptyComposeRule()

    @Test
    fun qrExplainsTheInputBeforeRunningAndKeepsTheDraftDuringRotation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val previous = AppCompatDelegate.getApplicationLocales()
        try {
            instrumentation.runOnMainSync {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
            }
            val intent = Intent(instrumentation.targetContext, QuickFileActivity::class.java)
                .putExtra(QuickFileActivity.EXTRA_TOOL, ToolId.QR_CREATE.name)
            ActivityScenario.launch<QuickFileActivity>(intent).use { scenario ->
                composeRule.onNodeWithText("Create a QR code").assertIsDisplayed()
                composeRule.onNodeWithText("Create QR code").assertIsNotEnabled()
                composeRule.onNodeWithText("Text or link").performTextInput("https://example.com/")
                composeRule.onNodeWithText("Create QR code").assertIsEnabled()
                scenario.recreate()
                composeRule.onNodeWithText("Create QR code").assertIsEnabled()
            }
        } finally {
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(previous) }
        }
    }

    @Test
    fun routedZipUsesThePickerAndArchivesOnlyTheRemainingFile() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val previous = AppCompatDelegate.getApplicationLocales()
        val store = ToolOutputStore(context)
        val name = "رصيد-123-${UUID.randomUUID()}.txt"
        val mistake = "remove-${UUID.randomUUID()}.txt"
        val raw = "الرصيد 123"
        val files = mutableListOf<Uri>()
        var monitor: Instrumentation.ActivityMonitor? = null
        try {
            files.add(store.write(name, "text/plain", false) { it.write(raw.toByteArray()) })
            files.add(store.write(mistake, "text/plain", false) { it.write("skip".toByteArray()) })
            val data = Intent().apply {
                clipData = ClipData.newRawUri("test inputs", files[0]).apply {
                    addItem(ClipData.Item(files[1]))
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            monitor = instrumentation.addMonitor(
                IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("*/*")
                },
                Instrumentation.ActivityResult(Activity.RESULT_OK, data),
                true,
            )
            instrumentation.runOnMainSync {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar"))
            }
            val earliestOutput = System.currentTimeMillis()
            ActivityScenario.launch<QuickFileActivity>(ToolRouter.intent(context, ToolId.ZIP_FILES)).use {
                composeRule.onNodeWithText("اختر الملفات").performScrollTo().performClick()
                composeRule.waitUntil(5_000) {
                    composeRule.onAllNodes(androidx.compose.ui.test.hasText(mistake)).fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithContentDescription("إزالة $mistake").performScrollTo().performClick()
                composeRule.onNodeWithText(mistake).assertDoesNotExist()
                composeRule.onNodeWithText("إنشاء ZIP").performScrollTo().performClick()
                composeRule.waitUntil(10_000) {
                    composeRule.onAllNodes(androidx.compose.ui.test.hasText("الملف جاهز")).fetchSemanticsNodes().isNotEmpty()
                }
            }
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val output = resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf("Shortcut_%.zip"),
                "${MediaStore.MediaColumns._ID} DESC",
            )?.use { cursor ->
                generateSequence { if (cursor.moveToNext()) cursor.getLong(0) to cursor.getString(1) else null }
                    .firstOrNull { (_, filename) ->
                        (filename.substringAfter("Shortcut_").substringBefore(".zip").toLongOrNull() ?: 0L) >= earliestOutput
                    }?.let { android.content.ContentUris.withAppendedId(collection, it.first) }
            } ?: error("No newly saved ZIP")
            files.add(output)
            ZipInputStream(checkNotNull(resolver.openInputStream(output))).use { zip ->
                assertEquals(name, zip.nextEntry.name)
                assertEquals(raw, zip.readBytes().decodeToString())
                assertEquals(null, zip.nextEntry)
            }
        } finally {
            monitor?.let { instrumentation.removeMonitor(it) }
            files.forEach { resolver.delete(it, null, null) }
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(previous) }
        }
    }

    @Test
    fun successfulOutputCanBeReadAndFailedOutputDoesNotRemainInDownloads() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val store = ToolOutputStore(context)
        val goodName = "shortcut-good-${UUID.randomUUID()}.txt"
        val failedName = "shortcut-failed-${UUID.randomUUID()}.txt"
        var good: Uri? = null
        try {
            good = store.write(goodName, "text/plain", images = false) { it.write("saved".toByteArray()) }
            assertEquals("saved", resolver.openInputStream(good)?.bufferedReader()?.use { it.readText() })
            (resolver.query(good, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)?.use {
                check(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            } ?: error("No saved file row"))

            assertThrows(IOException::class.java) {
                store.write(failedName, "text/plain", images = false) {
                    it.write("partial".toByteArray())
                    throw IOException("simulated write failure")
                }
            }
            val matches = resolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(failedName),
                null,
            )?.use { it.count }
            assertEquals(0, matches)
        } finally {
            good?.let { resolver.delete(it, null, null) }
        }
    }
}

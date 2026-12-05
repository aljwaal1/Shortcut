package com.explapp.shortcut

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.explapp.shortcut.tools.QuickFileActivity
import com.explapp.shortcut.tools.ToolId
import com.explapp.shortcut.tools.ToolOutputStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID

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

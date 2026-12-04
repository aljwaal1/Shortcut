package com.explapp.shortcut

import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.explapp.shortcut.tools.ToolId
import com.explapp.shortcut.tools.ToolRouter
import com.explapp.shortcut.tools.TranslationReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TranslationReaderScreenTest {
    @Test
    fun manualInputSurvivesModeSwitchAndActivityRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, TranslationReaderActivity::class.java)
            .putExtra(TranslationReaderActivity.EXTRA_INITIAL_TEXT, "قيد محاسبي")
        ActivityScenario.launch<TranslationReaderActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val root = activity.window.decorView
                val input = root.findViewWithTag<EditText>("reader.input")
                assertTrue(input.isShown)
                input.setText("نص أريد الاحتفاظ به")
                assertTrue(root.findViewWithTag<Button>("reader.translate").isEnabled)
                root.findViewWithTag<Button>("reader.mode.pdf").performClick()
                assertFalse(input.isShown)
                assertFalse(root.findViewWithTag<Button>("reader.translate").isEnabled)
                root.findViewWithTag<Button>("reader.mode.text").performClick()
                assertEquals("نص أريد الاحتفاظ به", input.text.toString())
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val input = activity.window.decorView.findViewWithTag<EditText>("reader.input")
                assertTrue(input.isShown)
                assertEquals("نص أريد الاحتفاظ به", input.text.toString())
            }
        }
    }

    @Test
    fun catalogStartsTextAndPdfToolsInTheirOwnModes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((tool, showText) in listOf(
            ToolId.OFFLINE_TRANSLATE to true,
            ToolId.PDF_TRANSLATE_READER to false,
        )) {
            ActivityScenario.launch<TranslationReaderActivity>(ToolRouter.intent(context, tool)).use { scenario ->
                scenario.onActivity { activity ->
                    val root = activity.window.decorView
                    assertEquals(showText, root.findViewWithTag<EditText>("reader.input").isShown)
                    assertEquals(showText, root.findViewWithTag<Button>("reader.mode.text").isSelected)
                    assertEquals(!showText, root.findViewWithTag<Button>("reader.mode.pdf").isSelected)
                }
            }
        }
    }

    @Test
    fun longArabicActionWrapsWithoutClippingInNarrowSpace() {
        ActivityScenario.launch(TranslationReaderActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val button = activity.window.decorView.findViewWithTag<Button>("reader.direction")
                button.text = "من الإنجليزية إلى العربية · تبديل اتجاه الترجمة"
                button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                val width = (162 * activity.resources.displayMetrics.density).toInt()
                button.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                button.layout(0, 0, button.measuredWidth, button.measuredHeight)
                val textLayout = requireNotNull(button.layout)
                assertTrue(textLayout.lineCount > 1)
                assertTrue((0 until textLayout.lineCount).all { textLayout.getEllipsisCount(it) == 0 })
                assertTrue(button.height >= textLayout.height + button.compoundPaddingTop + button.compoundPaddingBottom)
            }
        }
    }

    @Test
    fun emptyResultCannotBeCopiedSharedOrSaved() {
        ActivityScenario.launch(TranslationReaderActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val root = activity.window.decorView
                assertFalse(root.findViewWithTag<Button>("reader.translate").isEnabled)
                assertFalse(root.findViewWithTag<Button>("reader.copy").isEnabled)
                assertFalse(root.findViewWithTag<Button>("reader.share").isEnabled)
                assertFalse(root.findViewWithTag<Button>("reader.save").isEnabled)
                assertEquals(View.GONE, root.findViewWithTag<View>("reader.progress").visibility)
            }
        }
    }
}

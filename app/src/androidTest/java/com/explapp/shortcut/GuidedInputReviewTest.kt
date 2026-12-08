package com.explapp.shortcut

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.explapp.shortcut.tools.GuidedInputReview
import com.explapp.shortcut.ui.ShortcutTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuidedInputReviewTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun identifiesAndRemovesOnlyTheWrongFileInArabicOnANarrowPhone() {
        val selection = mutableStateOf(listOf(11, 21))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 1.5f),
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                ShortcutTheme {
                    Box(Modifier.size(320.dp, 380.dp)) {
                        GuidedInputReview(
                            items = selection.value,
                            arabic = true,
                            busy = false,
                            readDisplayName = { if (it == 11) "فاتورة.pdf" else "مسودة.pdf" },
                            onRemove = { selection.value = selection.value - it },
                        )
                    }
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("مسودة.pdf", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("إزالة مسودة.pdf").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("فاتورة.pdf", substring = true).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(11), selection.value) }
    }
}

package com.explapp.shortcut

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.explapp.shortcut.tools.ToolCatalog
import com.explapp.shortcut.tools.ToolId
import com.explapp.shortcut.ui.ShortcutTheme
import com.explapp.shortcut.ui.WorkspaceGroup
import com.explapp.shortcut.ui.WorkspaceTools
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceViewportTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun arabicAccountingToolsStayReachableAt320dpWithEnlargedText() {
        var opened: ToolId? = null
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 1.3f),
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                ShortcutTheme {
                    Box(Modifier.size(320.dp, 600.dp)) {
                        WorkspaceTools(
                            PaddingValues(), true, WorkspaceGroup.ACCOUNTING, ToolCatalog.all(), emptySet(),
                            onGroup = {}, onBack = {}, onOpen = { opened = it }, onFavorite = {}, onSearch = {},
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("workspace_tool_BANK_RECONCILIATION").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(ToolId.BANK_RECONCILIATION, opened) }
    }
}

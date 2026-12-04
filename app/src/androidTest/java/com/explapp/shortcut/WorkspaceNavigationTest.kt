package com.explapp.shortcut

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceNavigationTest {
    @get:Rule val composeRule = createEmptyComposeRule()

    @Test fun tabsRemainAvailableAndArabicExcelQueryFindsTheTool() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val preferences = instrumentation.targetContext.getSharedPreferences("shortcut_preferences", 0)
        val hadOnboarding = preferences.contains("onboarding_complete")
        val previousOnboarding = preferences.getBoolean("onboarding_complete", false)
        val locale = AppCompatDelegate.getApplicationLocales()
        try {
            preferences.edit().putBoolean("onboarding_complete", true).commit()
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) }
            ActivityScenario.launch(MainActivity::class.java).use {
                val tabs = listOf("home", "tools", "automation", "settings")
                tabs.forEach { tab -> composeRule.onNodeWithTag("workspace_tab_$tab").assertIsDisplayed() }
                composeRule.onNodeWithTag("workspace_tab_tools").performClick().assertIsSelected()
                composeRule.onNodeWithTag("workspace_tab_automation").performClick().assertIsSelected()
                composeRule.onNodeWithTag("automation_create").assertIsDisplayed()
                composeRule.onNodeWithTag("workspace_tab_settings").performClick().assertIsSelected()
                composeRule.onNodeWithTag("workspace_tab_home").performClick().assertIsSelected()
                composeRule.onNodeWithTag("workspace_search").performTextInput("صورة إلى إكسل")
                composeRule.onNodeWithText("تصوير جدول إلى Excel").assertIsDisplayed()
            }
        } finally {
            preferences.edit().apply {
                if (hadOnboarding) putBoolean("onboarding_complete", previousOnboarding)
                else remove("onboarding_complete")
            }.commit()
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(locale) }
        }
    }
}

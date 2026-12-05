package com.explapp.shortcut

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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

    @Test fun searchFromToolCategoryReturnsToSameCategory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = instrumentation.targetContext.getSharedPreferences("shortcut_preferences", 0)
        val hadOnboarding = prefs.contains("onboarding_complete")
        val previousOnboarding = prefs.getBoolean("onboarding_complete", false)
        val locale = AppCompatDelegate.getApplicationLocales()
        try {
            prefs.edit().putBoolean("onboarding_complete", true).commit()
            instrumentation.runOnMainSync {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                composeRule.onNodeWithTag("workspace_tab_tools").performClick()
                composeRule.onNodeWithText("Files & PDF").performClick()
                composeRule.onNodeWithContentDescription("Search app").performClick()
                composeRule.onNodeWithTag("workspace_search").performTextInput("extract archive")
                composeRule.onNodeWithText("Unzip files").assertIsDisplayed()
                composeRule.onNodeWithTag("workspace_search_back").performClick()
                composeRule.onNodeWithTag("workspace_tab_tools").assertIsSelected()
                composeRule.onNodeWithContentDescription("Back to categories").assertIsDisplayed()
                composeRule.onNodeWithText("Files & PDF").assertIsDisplayed()
            }
        } finally {
            prefs.edit().apply {
                if (hadOnboarding) putBoolean("onboarding_complete", previousOnboarding)
                else remove("onboarding_complete")
            }.commit()
            instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(locale) }
        }
    }


    @Test fun unsavedAppScheduleDraftSurvivesActivityRecreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val preferences = instrumentation.targetContext.getSharedPreferences("shortcut_preferences", 0)
        val hadOnboarding = preferences.contains("onboarding_complete")
        val previousOnboarding = preferences.getBoolean("onboarding_complete", false)
        val locale = AppCompatDelegate.getApplicationLocales()
        try {
            preferences.edit().putBoolean("onboarding_complete", true).commit()
            instrumentation.runOnMainSync {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                composeRule.onNodeWithTag("workspace_tab_automation").performClick()
                composeRule.onNodeWithTag("automation_create").performClick()
                composeRule.onNodeWithText("Open a scheduled app").performClick()
                composeRule.onNodeWithTag("shortcut_draft_name").performTextInput("My unsaved draft")
                scenario.recreate()
                composeRule.onNodeWithTag("shortcut_draft_name").assertTextContains("My unsaved draft")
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

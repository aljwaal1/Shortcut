package com.explapp.shortcut

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.explapp.shortcut.automation.routines.AutomationRoutine
import com.explapp.shortcut.automation.routines.RoutineAction
import com.explapp.shortcut.automation.routines.RoutineActionType
import com.explapp.shortcut.automation.routines.RoutineProgressStore
import com.explapp.shortcut.automation.routines.RoutineStore
import com.explapp.shortcut.automation.routines.RoutineTrigger
import com.explapp.shortcut.automation.routines.RoutineTriggerType
import com.explapp.shortcut.ui.MyAutomationsActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutomationWorkspaceInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun withStoredRoutine(test: (AutomationRoutine) -> Unit) {
        val store = RoutineStore(context)
        val routine = AutomationRoutine(
            name = "Instrumented workspace test",
            isEnabled = false,
            trigger = RoutineTrigger(type = RoutineTriggerType.MANUAL, value = ""),
            actions = listOf(RoutineAction(type = RoutineActionType.WAIT, value = "1")),
        )
        store.upsert(routine)
        try {
            test(routine)
        } finally {
            store.removeById(routine.id)
        }
    }

    @Test
    fun savedRoutineDeepLinkOpensEditorWithoutRunning() = withStoredRoutine { routine ->
        val intent = Intent(context, MyAutomationsActivity::class.java)
            .putExtra(MyAutomationsActivity.EXTRA_ROUTINE_ID, routine.id)
        ActivityScenario.launch<MyAutomationsActivity>(intent).use {
            compose.onNodeWithTag("routine_builder_name").assertTextContains(routine.name)
            assertNull(RoutineProgressStore(context).snapshot(routine.id))
        }
    }

    @Test
    fun templateDeepLinkOpensReview() {
        val intent = Intent(context, MyAutomationsActivity::class.java)
            .putExtra(MyAutomationsActivity.EXTRA_TEMPLATE_INDEX, 0)
        ActivityScenario.launch<MyAutomationsActivity>(intent).use {
            compose.onNodeWithTag("routine_template_name").assertExists()
        }
    }

    @Test
    fun deletionRequiresConfirmation() = withStoredRoutine { routine ->
        val intent = Intent(context, MyAutomationsActivity::class.java)
        ActivityScenario.launch<MyAutomationsActivity>(intent).use {
            val delete = "delete_routine:${routine.id}"
            compose.onNodeWithTag("automation_list").performScrollToNode(hasTestTag(delete))
            compose.onNodeWithTag(delete).performClick()
            compose.onNodeWithTag("confirm_delete_routine").assertExists()
            assertTrue(RoutineStore(context).load().any { it.id == routine.id })
            compose.onNodeWithTag("dismiss_delete_routine").performClick()
            assertTrue(RoutineStore(context).load().any { it.id == routine.id })
            compose.onNodeWithTag(delete).performClick()
            compose.onNodeWithTag("confirm_delete_routine").performClick()
            compose.runOnIdle {
                assertFalse(RoutineStore(context).load().any { it.id == routine.id })
            }
        }
    }
}

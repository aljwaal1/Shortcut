package com.explapp.shortcut.automation.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineExecutionSafetyTest {
    private val wait = RoutineAction(RoutineActionType.WAIT, "100")
    private val flow = AutomationRoutine(
        name = "Test",
        trigger = RoutineTrigger(RoutineTriggerType.MANUAL),
        actions = listOf(wait),
    )

    @Test fun cancellingWhileTheLastStepFinishesDoesNotReportSuccess() {
        var running = true
        val result = RoutineExecutor(
            RoutineActionRunner { action ->
                running = false
                RoutineActionResult.success(action)
            },
            shouldContinue = { running },
        ).execute(flow)
        assertEquals(RoutineRunStatus.FAILED, result.status)
        // The step did finish; report it as such, rather than suggesting a replay.
        assertEquals(RoutineActionStatus.SUCCESS, result.actionResults.single().status)
    }

    @Test fun cancellingDuringAWaitFailureDoesNotRetryIt() {
        var attempts = 0
        val retrying = wait.copy(parameters = mapOf("retryCount" to "3"))
        val result = RoutineExecutor(
            RoutineActionRunner { action ->
                attempts++
                RoutineActionResult.failure(action, "Wait interrupted")
            },
            shouldContinue = { attempts == 0 },
        ).execute(flow.copy(actions = listOf(retrying)))

        assertEquals(1, attempts)
        assertEquals(RoutineRunStatus.FAILED, result.status)
    }

    @Test fun longWaitPollsCancellationWithoutSleepingTheRestOfTheMinute() {
        var slept = 0L
        val completed = RoutineWait.complete(
            60_000L,
            shouldContinue = { slept < 250L },
            sleep = { slept += it },
        )
        assertFalse(completed)
        assertEquals(300L, slept)
    }

    @Test fun routineWorkerDoesNotOverwriteEditedOrDeletedDefinitions() {
        val edited = flow.copy(name = "Changed while running")
        assertEquals(null, RoutineRevisionPolicy.disableAfterRun(listOf(edited), flow, 123L))
        assertEquals(null, RoutineRevisionPolicy.disableAfterRun(emptyList(), flow, 123L))
        val unchanged = RoutineRevisionPolicy.disableAfterRun(listOf(flow), flow, 123L)!!.single()
        assertFalse(unchanged.isEnabled)
        assertEquals(123L, unchanged.updatedAtMs)
    }

    @Test fun onlyAnEmptyScreenshotDelayUsesTheDefault() {
        assertTrue(RoutineAction(RoutineActionType.TAKE_SCREENSHOT, "").isValid())
        assertFalse(RoutineAction(RoutineActionType.TAKE_SCREENSHOT, "not a time").isValid())
        assertFalse(
            RoutineAction(RoutineActionType.OPEN_APP_SCREENSHOT, "com.example", "not a time").isValid(),
        )
    }
}

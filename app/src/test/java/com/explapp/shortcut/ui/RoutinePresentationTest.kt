package com.explapp.shortcut.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutinePresentationTest {
    @Test
    fun currentExecutionTakesPriorityOverAnOldResultOrUncertainCheckpoint() {
        assertEquals("Running", routineRunLabel(true, "FAILED", ar = false))
        assertEquals("قيد التنفيذ", routineRunLabel(true, "UNCERTAIN", ar = true))
    }

    @Test
    fun completedExecutionUsesLocalizedLabelsAndNeverCallsUncertainSuccessful() {
        assertEquals("Last run succeeded", routineRunLabel(false, "SUCCESS", ar = false))
        assertEquals("فشل آخر تشغيل", routineRunLabel(false, "FAILED", ar = true))
        assertEquals("Last run needs review", routineRunLabel(false, "UNCERTAIN", ar = false))
        assertNull(routineRunLabel(false, null, ar = true))
    }
}

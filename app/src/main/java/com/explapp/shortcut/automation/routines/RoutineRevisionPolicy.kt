package com.explapp.shortcut.automation.routines

/** A one-shot worker may retire only the exact definition it executed. */
internal object RoutineRevisionPolicy {
    fun disableAfterRun(
        items: List<AutomationRoutine>,
        expected: AutomationRoutine,
        timestampMs: Long,
    ): List<AutomationRoutine>? {
        val index = items.indexOfFirst { it.id == expected.id }
        if (index < 0 || !expected.isEnabled || items[index] != expected) return null
        return items.toMutableList().apply {
            this[index] = expected.copy(isEnabled = false, updatedAtMs = timestampMs)
        }
    }
}

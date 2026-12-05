package com.explapp.shortcut.automation.routines

/** Stop local waits promptly without abandoning a separately committed action. */
internal object RoutineWait {
    private const val CANCEL_POLL_MS = 100L

    @Throws(InterruptedException::class)
    fun complete(
        delayMs: Long,
        shouldContinue: () -> Boolean,
        sleep: (Long) -> Unit = Thread::sleep,
    ): Boolean {
        var remaining = delayMs
        while (remaining > 0) {
            if (!shouldContinue() || Thread.currentThread().isInterrupted) return false
            val slice = remaining.coerceAtMost(CANCEL_POLL_MS)
            sleep(slice)
            remaining -= slice
        }
        return shouldContinue() && !Thread.currentThread().isInterrupted
    }
}

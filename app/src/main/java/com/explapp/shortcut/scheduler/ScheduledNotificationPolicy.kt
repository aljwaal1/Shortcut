package com.explapp.shortcut.scheduler

internal enum class ScheduledNotificationResult {
    POSTED,
    DISABLED,
    FAILED,
}

/** A prepared task is only reported when Android accepts an actionable notification. */
internal object ScheduledNotificationPolicy {
    fun deliver(
        canNotify: () -> Boolean,
        channelEnabled: () -> Boolean,
        post: () -> Unit,
    ): ScheduledNotificationResult =
        try {
            if (!canNotify() || !channelEnabled()) {
                ScheduledNotificationResult.DISABLED
            } else {
                post()
                ScheduledNotificationResult.POSTED
            }
        } catch (_: RuntimeException) {
            ScheduledNotificationResult.FAILED
        }
}

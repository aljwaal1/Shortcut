package com.explapp.shortcut.scheduler

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduledNotificationPolicyTest {
    @Test
    fun aDisabledAppDoesNotBuildOrPostAnAction() {
        val result = ScheduledNotificationPolicy.deliver(
            canNotify = { false },
            channelEnabled = { error("Disabled app must not create the channel") },
            post = { error("Disabled app must not post") },
        )
        assertEquals(ScheduledNotificationResult.DISABLED, result)
    }

    @Test
    fun aDisabledChannelIsNotReportedAsPrepared() {
        val result = ScheduledNotificationPolicy.deliver(
            canNotify = { true },
            channelEnabled = { false },
            post = { error("Disabled channel must not post") },
        )
        assertEquals(ScheduledNotificationResult.DISABLED, result)
    }

    @Test
    fun aSystemRejectionIsNotReportedAsPrepared() {
        val result = ScheduledNotificationPolicy.deliver(
            canNotify = { true },
            channelEnabled = { true },
            post = { throw SecurityException("Permission revoked") },
        )
        assertEquals(ScheduledNotificationResult.FAILED, result)
    }

    @Test
    fun anAvailableNotificationIsPostedExactlyOnce() {
        var calls = 0
        val result = ScheduledNotificationPolicy.deliver(
            canNotify = { true },
            channelEnabled = { true },
            post = { calls++ },
        )
        assertEquals(ScheduledNotificationResult.POSTED, result)
        assertEquals(1, calls)
    }
}

package com.explapp.shortcut.scheduler

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

internal fun deliverScheduleNotification(
    context: Context,
    channelId: String,
    channelName: String,
    notificationId: Int,
    importance: Int = NotificationManager.IMPORTANCE_HIGH,
    build: () -> Notification,
): ScheduledNotificationResult {
    val manager = context.getSystemService(NotificationManager::class.java)
        ?: return ScheduledNotificationResult.FAILED
    return ScheduledNotificationPolicy.deliver(
        canNotify = {
            manager.areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED)
        },
        channelEnabled = {
            manager.createNotificationChannel(
                NotificationChannel(channelId, channelName, importance),
            )
            val channel = manager.getNotificationChannel(channelId)
            val groupBlocked = if (Build.VERSION.SDK_INT >= 28) {
                channel?.group?.let { manager.getNotificationChannelGroup(it)?.isBlocked } == true
            } else false
            channel != null && channel.importance != NotificationManager.IMPORTANCE_NONE && !groupBlocked
        },
        post = { manager.notify(notificationId, build()) },
    )
}

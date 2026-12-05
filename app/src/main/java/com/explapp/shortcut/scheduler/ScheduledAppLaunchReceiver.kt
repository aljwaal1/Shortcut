package com.explapp.shortcut.scheduler

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.explapp.shortcut.R
import com.explapp.shortcut.data.ShortcutStore
import com.explapp.shortcut.domain.RepeatOption
import com.explapp.shortcut.domain.ScheduledAppShortcut
import com.explapp.shortcut.execution.TaskExecutionReporter
import com.explapp.shortcut.execution.TaskExecutionResult

class ScheduledAppLaunchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val payload = intent.toShortcut() ?: return
        val store = ShortcutStore(context)
        val shortcut = StoredScheduleResolver.shortcut(payload.id, store.load()) ?: return
        val startedAt = System.currentTimeMillis()

        val launchIntent = context.packageManager.getLaunchIntentForPackage(shortcut.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        var failureReason: String? = null
        val launched = if (launchIntent != null) {
            runCatching {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    context.startActivity(launchIntent)
                } else {
                    val pending = PendingIntent.getActivity(
                        context,
                        SchedulerIdentity.requestCode(shortcut.id),
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    if (Build.VERSION.SDK_INT >= 34) {
                        val options = ActivityOptions.makeBasic().apply {
                            val mode = if (Build.VERSION.SDK_INT >= 36) {
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                            } else {
                                @Suppress("DEPRECATION")
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                            }
                            setPendingIntentBackgroundActivityStartMode(mode)
                        }
                        pending.send(context, 0, null, null, null, null, options.toBundle())
                    } else {
                        pending.send()
                    }
                }
                true
            }.onFailure { failureReason = it.message ?: it.javaClass.simpleName }
                .getOrDefault(false)
        } else {
            failureReason = "App not found"
            false
        }

        val result = if (launched) {
            TaskExecutionResult.success(shortcut.name, startedAt)
        } else {
            when (showOpenNowNotification(context, shortcut)) {
                ScheduledNotificationResult.POSTED -> TaskExecutionResult.prepared(shortcut.name, startedAt)
                ScheduledNotificationResult.DISABLED -> TaskExecutionResult.failure(
                    shortcut.name,
                    context.getString(R.string.scheduled_notification_disabled),
                    startedAt,
                )
                ScheduledNotificationResult.FAILED -> TaskExecutionResult.failure(
                    shortcut.name,
                    if (launchIntent == null) context.getString(R.string.scheduled_app_missing)
                    else context.getString(R.string.scheduled_notification_failed),
                    startedAt,
                    details = listOfNotNull(failureReason),
                )
            }
        }
        TaskExecutionReporter(context).report(result)

        if (shortcut.repeat == RepeatOption.ONCE) {
            store.removeById(shortcut.id)
        } else if (!AndroidAlarmScheduler(context).schedule(shortcut)) {
            store.upsert(shortcut.copy(isEnabled = false))
            TaskExecutionReporter(context).report(
                TaskExecutionResult.failure(
                    shortcut.name,
                    "The next scheduled run could not be registered, so the task was paused",
                    System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun showOpenNowNotification(
        context: Context,
        shortcut: ScheduledAppShortcut,
    ): ScheduledNotificationResult {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(shortcut.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return ScheduledNotificationResult.FAILED
        val channelId = "scheduled_app_launch"
        return deliverScheduleNotification(
            context, channelId, context.getString(R.string.scheduled_automations),
            SchedulerIdentity.requestCode(shortcut.id),
        ) {
            val openPendingIntent = PendingIntent.getActivity(
                context,
                SchedulerIdentity.requestCode(shortcut.id),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle(shortcut.name)
                .setContentText(context.getString(R.string.open_now_fallback))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openPendingIntent)
                .build()
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_HOUR = "hour"
        private const val EXTRA_MINUTE = "minute"
        private const val EXTRA_REPEAT = "repeat"
        private const val EXTRA_ENABLED = "enabled"

        fun identityIntent(context: Context, id: String): Intent =
            Intent(context, ScheduledAppLaunchReceiver::class.java).setAction("scheduled-app:$id")

        fun intent(context: Context, shortcut: ScheduledAppShortcut): Intent =
            identityIntent(context, shortcut.id).apply {
                putExtra(EXTRA_ID, shortcut.id)
                putExtra(EXTRA_NAME, shortcut.name)
                putExtra(EXTRA_PACKAGE, shortcut.packageName)
                putExtra(EXTRA_HOUR, shortcut.hour)
                putExtra(EXTRA_MINUTE, shortcut.minute)
                putExtra(EXTRA_REPEAT, shortcut.repeat.name)
                putExtra(EXTRA_ENABLED, shortcut.isEnabled)
            }

        private fun Intent.toShortcut(): ScheduledAppShortcut? {
            val id = getStringExtra(EXTRA_ID) ?: return null
            val name = getStringExtra(EXTRA_NAME) ?: return null
            val packageName = getStringExtra(EXTRA_PACKAGE) ?: return null
            val hour = getIntExtra(EXTRA_HOUR, -1)
            val minute = getIntExtra(EXTRA_MINUTE, -1)
            val repeat = runCatching { RepeatOption.valueOf(getStringExtra(EXTRA_REPEAT).orEmpty()) }.getOrNull() ?: return null
            return ScheduledAppShortcut(
                id = id,
                name = name,
                packageName = packageName,
                hour = hour,
                minute = minute,
                repeat = repeat,
                isEnabled = getBooleanExtra(EXTRA_ENABLED, true),
            ).takeIf { it.isValid() }
        }
    }
}

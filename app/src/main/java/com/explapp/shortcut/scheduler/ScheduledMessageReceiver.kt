package com.explapp.shortcut.scheduler

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.explapp.shortcut.R
import com.explapp.shortcut.data.MessageStore
import com.explapp.shortcut.domain.MessageDeliveryMode
import com.explapp.shortcut.domain.MessagePlatform
import com.explapp.shortcut.domain.RepeatOption
import com.explapp.shortcut.domain.ScheduledMessage
import com.explapp.shortcut.execution.TaskExecutionReporter
import com.explapp.shortcut.execution.TaskExecutionResult
import com.explapp.shortcut.messages.MessageDeepLinkFactory

class ScheduledMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val payload = intent.toScheduledMessage() ?: return
        val store = MessageStore(context)
        val message = StoredScheduleResolver.message(payload.id, store.load()) ?: return
        val startedAt = System.currentTimeMillis()

        val openIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse(
                MessageDeepLinkFactory.build(
                    platform = message.platform,
                    recipient = message.recipient,
                    message = message.message,
                ),
            ),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val delivery = showReadyNotification(context, message, openIntent)
        val result = when (delivery) {
            ScheduledNotificationResult.POSTED -> TaskExecutionResult.prepared(
                message.name,
                startedAt,
                details = if (message.deliveryMode == MessageDeliveryMode.TELEGRAM_BOT_AUTO) {
                    listOf(context.getString(R.string.scheduled_message_prepared_fallback_detail))
                } else emptyList(),
            )
            ScheduledNotificationResult.DISABLED -> TaskExecutionResult.failure(
                message.name,
                context.getString(R.string.scheduled_notification_disabled),
                startedAt,
            )
            ScheduledNotificationResult.FAILED -> TaskExecutionResult.failure(
                message.name,
                context.getString(R.string.scheduled_notification_failed),
                startedAt,
            )
        }
        TaskExecutionReporter(context).report(result)

        if (message.repeat == RepeatOption.ONCE) {
            store.removeById(message.id)
        } else if (!AndroidMessageScheduler(context).schedule(message)) {
            store.upsert(message.copy(isEnabled = false))
            TaskExecutionReporter(context).report(
                TaskExecutionResult.failure(
                    message.name,
                    "The next scheduled message could not be registered, so it was paused",
                    System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun showReadyNotification(
        context: Context,
        message: ScheduledMessage,
        openIntent: Intent,
    ): ScheduledNotificationResult {
        val channelId = "scheduled_messages"
        return deliverScheduleNotification(
            context, channelId, context.getString(R.string.scheduled_messages),
            SchedulerIdentity.requestCode(message.id),
        ) {
            val pendingIntent = PendingIntent.getActivity(
                context,
                SchedulerIdentity.requestCode(message.id),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val appName = context.getString(
                if (message.platform == MessagePlatform.WHATSAPP) R.string.whatsapp else R.string.telegram,
            )
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(message.name)
                .setContentText("${context.getString(R.string.message_ready_fallback)} • $appName")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_PLATFORM = "platform"
        private const val EXTRA_RECIPIENT = "recipient"
        private const val EXTRA_MESSAGE = "message"
        private const val EXTRA_HOUR = "hour"
        private const val EXTRA_MINUTE = "minute"
        private const val EXTRA_REPEAT = "repeat"
        private const val EXTRA_ENABLED = "enabled"
        private const val EXTRA_DELIVERY_MODE = "delivery_mode"

        fun identityIntent(context: Context, id: String): Intent =
            Intent(context, ScheduledMessageReceiver::class.java).setAction("scheduled-message:$id")

        fun intent(context: Context, message: ScheduledMessage): Intent =
            identityIntent(context, message.id).apply {
                putExtra(EXTRA_ID, message.id)
                putExtra(EXTRA_NAME, message.name)
                putExtra(EXTRA_PLATFORM, message.platform.name)
                putExtra(EXTRA_RECIPIENT, message.recipient)
                putExtra(EXTRA_MESSAGE, message.message)
                putExtra(EXTRA_HOUR, message.hour)
                putExtra(EXTRA_MINUTE, message.minute)
                putExtra(EXTRA_REPEAT, message.repeat.name)
                putExtra(EXTRA_ENABLED, message.isEnabled)
                putExtra(EXTRA_DELIVERY_MODE, message.deliveryMode.name)
            }

        private fun Intent.toScheduledMessage(): ScheduledMessage? {
            val id = getStringExtra(EXTRA_ID) ?: return null
            val name = getStringExtra(EXTRA_NAME) ?: return null
            val platform = runCatching { MessagePlatform.valueOf(getStringExtra(EXTRA_PLATFORM).orEmpty()) }.getOrNull() ?: return null
            val recipient = getStringExtra(EXTRA_RECIPIENT) ?: return null
            val body = getStringExtra(EXTRA_MESSAGE) ?: return null
            val hour = getIntExtra(EXTRA_HOUR, -1)
            val minute = getIntExtra(EXTRA_MINUTE, -1)
            val repeat = runCatching { RepeatOption.valueOf(getStringExtra(EXTRA_REPEAT).orEmpty()) }.getOrNull() ?: return null
            val mode = runCatching { MessageDeliveryMode.valueOf(getStringExtra(EXTRA_DELIVERY_MODE).orEmpty()) }.getOrNull()
                ?: MessageDeliveryMode.PREPARED
            return ScheduledMessage(
                id = id,
                name = name,
                platform = platform,
                recipient = recipient,
                message = body,
                hour = hour,
                minute = minute,
                repeat = repeat,
                isEnabled = getBooleanExtra(EXTRA_ENABLED, true),
                deliveryMode = mode,
            ).takeIf { it.isValid() }
        }
    }
}

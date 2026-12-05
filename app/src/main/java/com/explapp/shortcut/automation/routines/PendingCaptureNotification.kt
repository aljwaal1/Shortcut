package com.explapp.shortcut.automation.routines

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.explapp.shortcut.scheduler.ScheduledNotificationResult
import com.explapp.shortcut.scheduler.deliverScheduleNotification

/** One independently actionable, ongoing notice per blocked routine. */
object PendingCaptureNotification {
    private const val CHANNEL = "shortcut_pending_capture"
    private const val EXTRA_ROUTINE = "routine_id"
    const val ACTION_DISMISS = "com.explapp.shortcut.DISMISS_PENDING_CAPTURE"

    private fun id(routineId: String) = 50_000 + (routineId.hashCode() and 0x0fffffff)

    fun show(context: Context, routineId: String, name: String, intent: Intent): Boolean {
        if (routineId.isBlank()) return false
        val request = id(routineId)
        val ar = context.resources.configuration.locales[0].language == "ar"
        val result = deliverScheduleNotification(
            context, CHANNEL, if (ar) "أتمتات معلّقة" else "Pending automations", request,
        ) {
            intent.data = android.net.Uri.parse("shortcut://retry-capture/" + android.net.Uri.encode(routineId))
            val retry = PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val dismiss = PendingIntent.getBroadcast(
                context, request,
                Intent(context, PendingCaptureNotificationReceiver::class.java).setAction(ACTION_DISMISS).putExtra(EXTRA_ROUTINE, routineId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle((if (ar) "أتمتة تنتظر الموافقة: " else "Automation needs approval: ") + name.ifBlank { routineId })
                .setContentText(if (ar) "اضغط إعادة المحاولة ووافق على تصوير الشاشة يدويًا." else "Tap Retry and approve screen capture manually.")
                .setContentIntent(retry)
                .addAction(android.R.drawable.ic_popup_sync, if (ar) "إعادة المحاولة" else "Retry", retry)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, if (ar) "إلغاء المهمة المعلقة" else "Dismiss pending task", dismiss)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .build()
        }
        if (result != ScheduledNotificationResult.POSTED) {
            runCatching { clear(context, routineId) }
        }
        return result == ScheduledNotificationResult.POSTED
    }

    fun clear(context: Context, routineId: String) {
        if (routineId.isNotBlank()) {
            context.getSystemService(NotificationManager::class.java).cancel(id(routineId))
        }
    }

    fun pendingRoutine(intent: Intent) = intent.getStringExtra(EXTRA_ROUTINE).orEmpty()
}

class PendingCaptureNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PendingCaptureNotification.ACTION_DISMISS) return
        val id = PendingCaptureNotification.pendingRoutine(intent)
        PendingCaptureNotification.clear(context, id)
        val routine = RoutineStore(context).load().firstOrNull { it.id == id }
        if (routine != null) {
            com.explapp.shortcut.execution.TaskExecutionReporter(context).report(
                com.explapp.shortcut.execution.TaskExecutionResult.failure(
                    routine.name, "User dismissed pending Android screen-capture permission",
                    System.currentTimeMillis(),
                    details = listOf("EVENT = PENDING_PERMISSION_DISMISSED", "ROUTINE_ID = $id", "RUN_SOURCE = USER"),
                ), notifyUser = false,
            )
        }
    }
}

package com.explapp.shortcut.execution

enum class TaskExecutionStatus { SUCCESS, PREPARED, FAILURE, SKIPPED }

data class TaskExecutionResult(
    val taskName: String,
    val status: TaskExecutionStatus,
    val reason: String?,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val details: List<String> = emptyList(),
) {
    val durationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(0L)

    val summaryEn: String
        get() = when (status) {
            TaskExecutionStatus.SUCCESS -> "Completed: $taskName"
            TaskExecutionStatus.PREPARED -> "In progress: $taskName"
            TaskExecutionStatus.SKIPPED -> "Skipped: $taskName${reason?.let { " — $it" } ?: ""}"
            TaskExecutionStatus.FAILURE -> "Failed: $taskName${reason?.let { " — $it" } ?: ""}"
        }

    val summaryAr: String
        get() = when (status) {
            TaskExecutionStatus.SUCCESS -> "تم تنفيذ المهمة: $taskName"
            TaskExecutionStatus.PREPARED -> "قيد الإكمال: $taskName"
            TaskExecutionStatus.SKIPPED -> "لم تُنفّذ المهمة: $taskName${reason?.let { " — $it" } ?: ""}"
            TaskExecutionStatus.FAILURE -> "فشلت المهمة: $taskName${reason?.let { " — $it" } ?: ""}"
        }

    companion object {
        fun success(
            taskName: String,
            startedAtMs: Long,
            finishedAtMs: Long = System.currentTimeMillis(),
            details: List<String> = emptyList(),
        ) = TaskExecutionResult(taskName, TaskExecutionStatus.SUCCESS, null, startedAtMs, finishedAtMs, details)

        fun prepared(
            taskName: String,
            startedAtMs: Long,
            finishedAtMs: Long = System.currentTimeMillis(),
            details: List<String> = emptyList(),
        ) = TaskExecutionResult(taskName, TaskExecutionStatus.PREPARED, null, startedAtMs, finishedAtMs, details)

        fun skipped(
            taskName: String,
            startedAtMs: Long,
            finishedAtMs: Long = System.currentTimeMillis(),
            details: List<String> = emptyList(),
            reason: String? = null,
        ) = TaskExecutionResult(taskName, TaskExecutionStatus.SKIPPED, reason, startedAtMs, finishedAtMs, details)

        fun failure(
            taskName: String,
            reason: String,
            startedAtMs: Long,
            finishedAtMs: Long = System.currentTimeMillis(),
            details: List<String> = emptyList(),
        ) = TaskExecutionResult(taskName, TaskExecutionStatus.FAILURE, reason, startedAtMs, finishedAtMs, details)
    }
}

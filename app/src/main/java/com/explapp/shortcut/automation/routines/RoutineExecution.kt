package com.explapp.shortcut.automation.routines

enum class RoutineActionStatus { SUCCESS, PREPARED, FAILED }
enum class RoutineRunStatus { SUCCESS, PREPARED, FAILED, SKIPPED }

enum class RoutineRunReason(val en: String, val ar: String) {
    DISABLED("Enable this automation before running it", "فعّل الأتمتة قبل تشغيلها"),
    INVALID("Review the automation settings and required fields", "راجع إعدادات الأتمتة والحقول المطلوبة"),
    CONDITION("A condition was not met; no actions ran", "لم يتحقق أحد الشروط، لذلك لم تُنفّذ أي خطوة"),
    CANCELLED("Run was stopped; a completed action is not undone", "توقف التشغيل؛ الخطوات التي اكتملت لا تُلغى"),
    DUPLICATE("This automation is already running", "هذه الأتمتة قيد التشغيل أصلًا"),
    UNCERTAIN("Review the previous run before starting again", "راجع نتيجة التشغيل السابق قبل بدء محاولة أخرى"),
    STORAGE("Could not save execution progress; review before retrying", "تعذر حفظ تقدّم التنفيذ؛ راجع النتيجة قبل إعادة المحاولة"),
    INTERRUPTED("Execution was interrupted; review before retrying", "انقطع التنفيذ؛ راجع النتيجة قبل إعادة المحاولة"),
}

data class RoutineActionResult(
    val action: RoutineAction,
    val status: RoutineActionStatus,
    val reason: String? = null,
) {
    companion object {
        fun success(action: RoutineAction) = RoutineActionResult(action, RoutineActionStatus.SUCCESS)
        fun prepared(action: RoutineAction, reason: String? = null) = RoutineActionResult(action, RoutineActionStatus.PREPARED, reason)
        fun failure(action: RoutineAction, reason: String) = RoutineActionResult(action, RoutineActionStatus.FAILED, reason)
    }
}

data class RoutineRunResult(
    val routineId: String,
    val routineName: String,
    val status: RoutineRunStatus,
    val actionResults: List<RoutineActionResult>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val reason: RoutineRunReason? = null,
) {
    val durationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(0L)
}

fun interface RoutineActionRunner {
    fun run(action: RoutineAction): RoutineActionResult
}

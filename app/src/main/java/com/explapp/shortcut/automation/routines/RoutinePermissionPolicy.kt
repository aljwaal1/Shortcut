package com.explapp.shortcut.automation.routines

object RoutinePermissionPolicy {
    private val foregroundHandoffs = setOf(
        RoutineActionType.PREPARE_TELEGRAM,
        RoutineActionType.PREPARE_WHATSAPP,
        RoutineActionType.SHARE_TEXT,
        RoutineActionType.SHARE_FILE,
        RoutineActionType.OPEN_APP,
        RoutineActionType.OPEN_MAPS,
        RoutineActionType.OPEN_URL,
        RoutineActionType.WEB_SEARCH,
        RoutineActionType.OPEN_TOOL,
    )

    fun requiresUserHandoff(action: RoutineActionType): Boolean = action in foregroundHandoffs

    fun needsNotifications(triggerType: RoutineTriggerType, actions: List<RoutineAction>): Boolean =
        triggerType in setOf(
            RoutineTriggerType.TIME,
            RoutineTriggerType.CHARGER_CONNECTED,
            RoutineTriggerType.CHARGER_DISCONNECTED,
            RoutineTriggerType.BATTERY_BELOW,
            RoutineTriggerType.BOOT,
        ) || actions.any {
            it.type in setOf(
                RoutineActionType.SHOW_NOTIFICATION,
                RoutineActionType.OPEN_APP_SCREENSHOT,
                RoutineActionType.TAKE_SCREENSHOT,
            ) || (triggerType != RoutineTriggerType.MANUAL && requiresUserHandoff(it.type))
        }

    fun needsExactAlarm(triggerType: RoutineTriggerType): Boolean =
        triggerType == RoutineTriggerType.TIME
}

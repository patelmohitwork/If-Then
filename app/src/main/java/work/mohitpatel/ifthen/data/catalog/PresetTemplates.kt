package work.mohitpatel.ifthen.data.catalog

import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition

object PresetTemplates {

    fun lostDeviceSmsRule(): Rule = Rule(
        name = "Lost Device Recovery (SMS)",
        enabled = true,
        cooldownSec = 10,
        requireTriggerPassword = true,
        conditions = listOf(
            TriggerCondition(
                triggerType = TriggerApiType.SMS_RECEIVED,
                matchMode = MatchMode.WILDCARD,
                params = mapOf(
                    "pattern" to "*LOST*",
                    "secondary" to "*"
                ),
                joinOpWithPrevious = LogicalOp.AND
            )
        ),
        actions = listOf(
            ActionStep(
                actionType = ActionApiType.FETCH_LOCATION,
                params = mapOf("timeout_sec" to "12", "use_cell_fallback" to "true"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.FLASHLIGHT_CONTROL,
                params = mapOf("mode" to "STROBE", "duration_sec" to "15"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.LOCK_SCREEN,
                params = emptyMap(),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.SET_ALL_VOLUMES_MAX,
                params = mapOf("stream" to "ALL", "percent" to "100", "clear_dnd" to "true"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.PLAY_ALARM_SIREN,
                params = mapOf("duration_sec" to "15", "anti_silence" to "true"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.SHOW_LOST_SCREEN,
                params = mapOf(
                    "message" to "This phone is lost! Please contact {sender}.",
                    "contact" to "{sender}"
                ),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.SEND_SMS,
                params = mapOf(
                    "recipient" to "{sender}",
                    "message" to "Lost Device Alert! {maps_link} ({location_source}, Acc: {accuracy}m) Bat: {battery}% {cell_towers}"
                ),
                joinOpWithPrevious = LogicalOp.AND
            )
        )
    )

    fun lastGaspBatteryRule(): Rule = Rule(
        name = "Last-Gasp Low Battery Alert",
        enabled = false,
        cooldownSec = 900,
        conditions = listOf(
            TriggerCondition(
                triggerType = TriggerApiType.BATTERY_LEVEL,
                matchMode = MatchMode.NUMERIC_LE,
                params = mapOf("pattern" to "5"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            TriggerCondition(
                triggerType = TriggerApiType.CHARGING_STATE,
                matchMode = MatchMode.EXACT,
                params = mapOf("pattern" to "DISCHARGING"),
                joinOpWithPrevious = LogicalOp.AND
            )
        ),
        actions = listOf(
            ActionStep(
                actionType = ActionApiType.FETCH_LOCATION,
                params = mapOf("timeout_sec" to "10", "use_cell_fallback" to "true"),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.SEND_SMS,
                params = mapOf(
                    "recipient" to "",
                    "message" to "Battery critical ({battery}%)! Last location: {maps_link} ({location_source})"
                ),
                joinOpWithPrevious = LogicalOp.AND
            ),
            ActionStep(
                actionType = ActionApiType.POST_NOTIFICATION,
                params = mapOf(
                    "title" to "Battery Critical ({battery}%)",
                    "body" to "Last location recorded: {maps_link}"
                ),
                joinOpWithPrevious = LogicalOp.OR
            )
        )
    )

    fun allPresets(): List<Rule> = listOf(
        lostDeviceSmsRule(),
        lastGaspBatteryRule()
    )
}

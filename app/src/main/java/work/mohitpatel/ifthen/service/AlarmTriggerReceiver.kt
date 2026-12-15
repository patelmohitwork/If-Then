package work.mohitpatel.ifthen.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent
import java.time.LocalDate

class AlarmTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as IfThenApp
        if (intent.action == ACTION_STOP_ALERTS) {
            app.actionRunner.stopActiveAlerts()
            return
        }
        val ruleId = intent.getStringExtra(EXTRA_RULE_ID)
        val rule = if (ruleId != null) app.repository.getRule(ruleId) else null
        val triggerTypeName = intent.getStringExtra(EXTRA_TRIGGER_TYPE)
        val today = LocalDate.now()

        val event = if (triggerTypeName == TriggerApiType.DATE_WEEKDAY_MONTH.name) {
            val iso = today.toString()
            val dow = today.dayOfWeek.name
            TriggerEvent(
                type = TriggerApiType.DATE_WEEKDAY_MONTH,
                primaryValue = iso,
                secondaryValue = dow,
                vars = mapOf("iso_date" to iso, "message" to "$dow $iso", "title" to "Calendar Trigger")
            )
        } else {
            val timePattern = rule?.conditions?.firstOrNull { it.triggerType == TriggerApiType.TIME_SCHEDULE }?.primaryPattern().orEmpty()
            TriggerEvent(
                type = TriggerApiType.TIME_SCHEDULE,
                primaryValue = timePattern,
                vars = mapOf("iso_date" to today.toString(), "message" to timePattern, "title" to "Scheduled Trigger")
            )
        }

        val pending = goAsync()
        app.evaluator.dispatchEvent(event) {
            // Re-schedule next day's alarm
            app.coordinator.syncEngineState(app.repository.rules.value)
            runCatching { pending.finish() }
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
        const val EXTRA_TRIGGER_TYPE = "trigger_type"
        const val ACTION_STOP_ALERTS = "work.mohitpatel.ifthen.ACTION_STOP_ALERTS"
    }
}

package work.mohitpatel.ifthen.ui.main

import android.content.Context
import android.view.LayoutInflater
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.databinding.DialogTriggerSimulatorBinding
import work.mohitpatel.ifthen.engine.TriggerEvent

object TriggerSimulatorDialog {

    fun show(context: Context, rule: Rule, onRun: (TriggerEvent) -> Unit) {
        val binding = DialogTriggerSimulatorBinding.inflate(LayoutInflater.from(context))
        val firstCond = rule.conditions.firstOrNull()
        val type = firstCond?.triggerType ?: TriggerApiType.SMS_RECEIVED
        val app = context.applicationContext as work.mohitpatel.ifthen.IfThenApp
        val pwActive = app.securityManager.hasTriggerPassword() &&
            (rule.requireTriggerPassword || (app.securityManager.requirePasswordOnIncomingTraffic &&
                work.mohitpatel.ifthen.engine.TriggerPasswordVerifier.isIncomingTrafficTrigger(type)))
        val pwNote = if (pwActive) "\nTrigger Password is active — include your password in the payload to allow execution." else ""
        binding.tvSimRuleInfo.text = "Simulating ${type.name} for \"${rule.name}\"$pwNote"

        val suggestedPrimary = when (type) {
            TriggerApiType.SMS_RECEIVED -> "HELP LOST PHONE"
            TriggerApiType.BATTERY_LEVEL -> firstCond?.primaryPattern()?.ifBlank { "5" } ?: "5"
            TriggerApiType.CHARGING_STATE -> firstCond?.primaryPattern()?.ifBlank { "DISCHARGING" } ?: "DISCHARGING"
            TriggerApiType.DATE_WEEKDAY_MONTH -> java.time.LocalDate.now().toString()
            else -> firstCond?.primaryPattern()?.replace("*", "TEST")?.ifBlank { "TEST" } ?: "TEST"
        }
        binding.etSimPrimary.setText(suggestedPrimary)
        val suggestedSec = firstCond?.secondaryPattern()?.takeIf { it.isNotBlank() && it != "*" } ?: "+15551234567"
        binding.etSimSecondary.setText(suggestedSec)

        MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Run Now") { _, _ ->
                val primary = binding.etSimPrimary.text?.toString().orEmpty()
                val secondary = binding.etSimSecondary.text?.toString().orEmpty()
                onRun(
                    TriggerEvent(
                        type = type,
                        primaryValue = primary,
                        secondaryValue = secondary,
                        numericValue = primary.toDoubleOrNull(),
                        vars = buildMap {
                            put("sender", secondary)
                            put("message", primary)
                            put("title", "Simulated ${type.name}")
                            put("package", secondary)
                            if (type == TriggerApiType.DATE_WEEKDAY_MONTH) {
                                val iso = runCatching { java.time.LocalDate.parse(primary.trim()).toString() }
                                    .getOrDefault(java.time.LocalDate.now().toString())
                                put("iso_date", iso)
                            }
                        }
                    )
                )
            }
            .show()
    }
}

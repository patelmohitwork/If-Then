package work.mohitpatel.ifthen.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.RuleRepository
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ExecutionLog
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.security.AppSecurityManager
import work.mohitpatel.ifthen.service.ActionExecutionService
import work.mohitpatel.ifthen.ui.lost.StopRulePopupActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import java.util.concurrent.ConcurrentHashMap

class RuleEvaluator(
    private val context: Context,
    private val repository: RuleRepository,
    private val securityManager: AppSecurityManager,
    private val activeIndex: ActiveRuleIndex,
    private val stateChecker: ConditionStateChecker,
    private val actionRunner: ActionRunner
) {
    private val evalScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cooldownMap = ConcurrentHashMap<String, Long>()
    private val runningRuleJobs = ConcurrentHashMap<String, Job>()
    private val manuallyStoppedRuleIds = ConcurrentHashMap.newKeySet<String>()

    fun dispatchEvent(
        event: TriggerEvent,
        allowServiceLaunch: Boolean = true,
        onDirectFinished: (() -> Unit)? = null
    ) {
        if (!securityManager.isEngineEnabled) {
            onDirectFinished?.invoke()
            return
        }
        stateChecker.recordRecentEvent(event)

        val candidateRules = activeIndex.rulesFor(event.type)
        if (candidateRules.isEmpty()) {
            onDirectFinished?.invoke()
            return
        }

        val triggerSecret = securityManager.getTriggerPassword()
        val matchedPairs = ArrayList<Pair<Rule, EvaluationOutcome>>()
        val now = System.currentTimeMillis()
        for (rule in candidateRules) {
            val last = cooldownMap[rule.id] ?: rule.lastTriggeredAt
            if (rule.cooldownSec > 0 && (now - last) < rule.cooldownSec * 1000L) {
                continue
            }
            val outcome = BooleanEvaluator.evaluateConditions(rule.conditions, event, stateChecker)
            if (!outcome.matched) continue

            val sender = event.vars["sender"].orEmpty().ifBlank { event.secondaryValue }
            val trustedBypass = securityManager.allowTrustedBypassPassword &&
                TriggerPasswordVerifier.isTrustedSender(sender, securityManager.trustedContacts)
            val needsPassword = !trustedBypass && triggerSecret.isNotBlank() && (
                rule.requireTriggerPassword ||
                    (securityManager.requirePasswordOnIncomingTraffic && TriggerPasswordVerifier.isIncomingTrafficTrigger(event.type))
                )
            if (needsPassword) {
                val combinedInput = listOf(
                    event.primaryValue,
                    event.vars["message"].orEmpty(),
                    event.vars["title"].orEmpty()
                ).joinToString(" ")
                if (!TriggerPasswordVerifier.verify(triggerSecret, combinedInput)) {
                    repository.appendLog(
                        ExecutionLog(
                            ruleId = rule.id,
                            ruleName = rule.name,
                            triggerSummary = "${event.type.name} from ${event.secondaryValue.ifBlank { "unknown" }}",
                            actionsSummary = "Blocked",
                            success = false,
                            detail = "Rejected: incoming trigger missing required Trigger Password"
                        )
                    )
                    continue
                }
            }

            cooldownMap[rule.id] = now
            repository.markTriggered(rule.id, now)
            matchedPairs.add(rule to sanitizeOutcome(outcome, triggerSecret))
        }

        if (matchedPairs.isEmpty()) {
            onDirectFinished?.invoke()
            return
        }

        val needsForegroundSvc = allowServiceLaunch && matchedPairs.any { (rule, _) ->
            rule.actions.any {
                it.actionType == ActionApiType.FETCH_LOCATION ||
                    it.actionType == ActionApiType.FLASHLIGHT_CONTROL ||
                    it.actionType == ActionApiType.PLAY_ALARM_SIREN ||
                    it.actionType == ActionApiType.PLAY_MUSIC_ALARM ||
                    it.actionType == ActionApiType.SHOW_LOST_SCREEN
            }
        }

        if (needsForegroundSvc) {
            val started = ActionExecutionService.tryStartForExecution(context) {
                executeMatchedRules(matchedPairs, event, triggerSecret)
            }
            if (started) {
                onDirectFinished?.invoke()
                return
            }
        }

        // Direct / goAsync fallback if ForegroundService cannot be started from background
        evalScope.launch {
            try {
                executeMatchedRules(matchedPairs, event, triggerSecret)
            } finally {
                onDirectFinished?.invoke()
            }
        }
    }

    fun executeSingleRuleDirect(rule: Rule, simulatedEvent: TriggerEvent) {
        val triggerSecret = securityManager.getTriggerPassword()
        val outcome = BooleanEvaluator.evaluateConditions(rule.conditions, simulatedEvent, stateChecker)
        val effectiveOutcome = if (outcome.matched) {
            outcome
        } else {
            EvaluationOutcome(matched = true, vars = simulatedEvent.vars)
        }

        val sender = simulatedEvent.vars["sender"].orEmpty().ifBlank { simulatedEvent.secondaryValue }
        val trustedBypass = securityManager.allowTrustedBypassPassword &&
            TriggerPasswordVerifier.isTrustedSender(sender, securityManager.trustedContacts)
        val needsPassword = !trustedBypass && triggerSecret.isNotBlank() && (
            rule.requireTriggerPassword ||
                (securityManager.requirePasswordOnIncomingTraffic && TriggerPasswordVerifier.isIncomingTrafficTrigger(simulatedEvent.type))
            )
        if (needsPassword && !TriggerPasswordVerifier.verify(triggerSecret, simulatedEvent.primaryValue)) {
            repository.appendLog(
                ExecutionLog(
                    ruleId = rule.id,
                    ruleName = rule.name,
                    triggerSummary = "SIM ${simulatedEvent.type.name}",
                    actionsSummary = "Blocked",
                    success = false,
                    detail = "Simulated trigger rejected: missing Trigger Password"
                )
            )
            return
        }

        evalScope.launch {
            executeMatchedRules(listOf(rule to sanitizeOutcome(effectiveOutcome, triggerSecret)), simulatedEvent, triggerSecret)
        }
    }

    fun executeRuleManual(
        rule: Rule,
        sourceLabel: String = "Widget Tap",
        onFinished: (() -> Unit)? = null
    ) {
        val manualEvent = TriggerEvent(
            type = TriggerApiType.CUSTOM_BROADCAST,
            primaryValue = sourceLabel,
            secondaryValue = rule.name,
            vars = mapOf("message" to sourceLabel, "title" to rule.name)
        )
        evalScope.launch {
            try {
                executeMatchedRules(
                    listOf(rule to EvaluationOutcome(matched = true, vars = manualEvent.vars)),
                    manualEvent,
                    securityManager.getTriggerPassword()
                )
                repository.markTriggered(rule.id, System.currentTimeMillis())
            } finally {
                onFinished?.invoke()
            }
        }
    }

    private fun sanitizeOutcome(outcome: EvaluationOutcome, secret: String): EvaluationOutcome {
        if (secret.isBlank()) return outcome
        val cleanVars = LinkedHashMap<String, String>(outcome.vars.size)
        for ((k, v) in outcome.vars) {
            cleanVars[k] = TriggerPasswordVerifier.redact(secret, v)
        }
        val cleanCaptures = outcome.captures.map { TriggerPasswordVerifier.redact(secret, it) }
        return outcome.copy(captures = cleanCaptures, vars = cleanVars)
    }

    suspend fun executeMatchedRules(
        matchedPairs: List<Pair<Rule, EvaluationOutcome>>,
        event: TriggerEvent,
        triggerSecret: String = ""
    ) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ifthen:exec").apply {
            acquire(60_000L)
        }
        try {
            val safeTriggerSummary = TriggerPasswordVerifier.redact(
                triggerSecret,
                "${event.type.name}: ${event.primaryValue.take(60)}"
            )
            for ((rule, outcome) in matchedPairs) {
                manuallyStoppedRuleIds.remove(rule.id)
                postRuleStatusNotification(rule, isRunning = true)

                supervisorScope {
                    val ruleJob = launch {
                        val execCtx = ExecutionContext(
                            triggerVars = LinkedHashMap(outcome.vars),
                            captures = outcome.captures,
                            ruleId = rule.id,
                            ruleName = rule.name
                        )
                        val results = actionRunner.runActions(rule.actions, execCtx)
                        val shouldBackup = securityManager.autoSendBackupToTrusted &&
                            securityManager.trustedContacts.isNotEmpty() &&
                            (execCtx.location != null ||
                                event.type == TriggerApiType.SIM_SWAPPED ||
                                rule.actions.any {
                                    it.actionType == ActionApiType.FETCH_LOCATION ||
                                        it.actionType == ActionApiType.SHOW_LOST_SCREEN
                                })
                        val backupNote = if (shouldBackup) {
                            runCatching {
                                actionRunner.sendTrustedBackupLocationSms(rule.name, execCtx, securityManager.trustedContacts)
                            }.getOrNull()
                        } else null

                        val allOk = results.all { it.success }
                        val baseDetail = results.joinToString(" | ") { "${it.actionType.name}: ${it.detail}" }
                        val detail = TriggerPasswordVerifier.redact(
                            triggerSecret,
                            if (backupNote != null) "$baseDetail | $backupNote" else baseDetail
                        )
                        repository.appendLog(
                            ExecutionLog(
                                ruleId = rule.id,
                                ruleName = rule.name,
                                triggerSummary = safeTriggerSummary,
                                actionsSummary = "${results.size} steps (${results.count { it.success }} ok)",
                                success = allOk,
                                detail = detail
                            )
                        )
                        actionRunner.awaitActiveAlerts()
                    }
                    runningRuleJobs[rule.id] = ruleJob
                    try {
                        ruleJob.join()
                    } finally {
                        runningRuleJobs.remove(rule.id, ruleJob)
                    }
                }

                if (!manuallyStoppedRuleIds.remove(rule.id)) {
                    postRuleStatusNotification(rule, isRunning = false)
                }
            }
        } finally {
            if (wakeLock.isHeld) {
                runCatching { wakeLock.release() }
            }
        }
    }

    fun stopAndPauseRule(ruleId: String, fallbackName: String = "Automation Rule") {
        if (ruleId.isNotBlank()) {
            manuallyStoppedRuleIds.add(ruleId)
            runningRuleJobs.remove(ruleId)?.cancel()
        }
        actionRunner.stopActiveAlerts()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.cancel(ActionRunner.MUSIC_ALARM_NOTIF_ID) }
        if (ruleId.isNotBlank()) {
            runCatching { nm.cancel(runningNotificationId(ruleId)) }
            val resolvedName = repository.getRule(ruleId)?.name ?: fallbackName
            repository.setRuleEnabled(ruleId, false)
            repository.appendLog(
                ExecutionLog(
                    ruleId = ruleId,
                    ruleName = resolvedName,
                    triggerSummary = "STOP_RULE_POPUP",
                    actionsSummary = "Stopped & Paused",
                    success = true,
                    detail = "Stopped running alerts and paused rule \"$resolvedName\" after verification"
                )
            )
        }
    }

    private fun runningNotificationId(ruleId: String): Int =
        1000 + (ruleId.hashCode() and 0x0FFF)

    private fun postRuleStatusNotification(rule: Rule, isRunning: Boolean) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(ActionRunner.ALERT_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    ActionRunner.ALERT_CHANNEL_ID,
                    context.getString(R.string.alert_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.alert_channel_desc)
                }
            )
        }
        val stopIntent = Intent(context, StopRulePopupActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(StopRulePopupActivity.EXTRA_RULE_ID, rule.id)
            putExtra(StopRulePopupActivity.EXTRA_RULE_NAME, rule.name)
        }
        val notifId = runningNotificationId(rule.id)
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, ActionRunner.ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(
                if (isRunning) "Rule \"${rule.name}\" is working"
                else "Rule \"${rule.name}\" ran"
            )
            .setContentText(
                if (isRunning) "To stop and pause this rule, tap here."
                else "Tap here to pause future runs of this rule."
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(isRunning)
            .setAutoCancel(!isRunning)
            .setContentIntent(pi)
            .addAction(R.drawable.ic_lock, "Stop & Pause", pi)
        if (!isRunning) {
            builder.setTimeoutAfter(90_000L)
        }
        runCatching { nm.notify(notifId, builder.build()) }
    }
}

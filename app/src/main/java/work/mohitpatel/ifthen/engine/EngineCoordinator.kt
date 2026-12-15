package work.mohitpatel.ifthen.engine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.security.AppSecurityManager
import work.mohitpatel.ifthen.service.AlarmTriggerReceiver
import work.mohitpatel.ifthen.service.CallStateReceiver
import work.mohitpatel.ifthen.service.ConnectivityReceiver
import work.mohitpatel.ifthen.service.EngineForegroundService
import work.mohitpatel.ifthen.service.IfThenNotificationListenerService
import work.mohitpatel.ifthen.service.NfcTriggerActivity
import work.mohitpatel.ifthen.service.PowerBatteryReceiver
import work.mohitpatel.ifthen.service.SmsTriggerReceiver
import java.util.Calendar

/**
 * Coordinates component state and background services for minimum idle RAM.
 * Stops EngineForegroundService completely whenever only event-driven rules exist.
 */
class EngineCoordinator(
    private val context: Context,
    private val securityManager: AppSecurityManager,
    private val activeIndex: ActiveRuleIndex
) {

    fun syncEngineState(allRules: List<Rule>, fromBoot: Boolean = false) {
        activeIndex.rebuild(allRules)
        val masterOn = securityManager.isEngineEnabled
        val types = if (masterOn) activeIndex.activeTriggerTypes() else emptySet()

        setReceiverEnabled(SmsTriggerReceiver::class.java, types.contains(TriggerApiType.SMS_RECEIVED))
        setReceiverEnabled(CallStateReceiver::class.java, types.contains(TriggerApiType.PHONE_CALL_INCOMING))
        setReceiverEnabled(
            PowerBatteryReceiver::class.java,
            types.any {
                it == TriggerApiType.CHARGING_STATE ||
                    it == TriggerApiType.BATTERY_LEVEL ||
                    it == TriggerApiType.AIRPLANE_MODE ||
                    it == TriggerApiType.USB_DEVICE_ATTACHED ||
                    it == TriggerApiType.SIM_STATE_CHANGED ||
                    it == TriggerApiType.SIM_SWAPPED ||
                    it == TriggerApiType.DND_STATE_CHANGED
            }
        )
        setReceiverEnabled(
            ConnectivityReceiver::class.java,
            types.any { it == TriggerApiType.WIFI_STATE || it == TriggerApiType.BLUETOOTH_DEVICE }
        )
        setReceiverEnabled(NfcTriggerActivity::class.java, types.contains(TriggerApiType.NFC_TAG))

        if (types.contains(TriggerApiType.SIM_SWAPPED) && !fromBoot && securityManager.simFingerprintHash.isBlank()) {
            SimSwapDetector.ensureBaselineOrDetectSwap(context, securityManager)
        }

        syncScheduledAlarms(allRules, masterOn)
        syncNotificationListener(types)

        val needsContinuous = masterOn && (activeIndex.requiresContinuousService() || securityManager.isPersistentMode)
        if (needsContinuous && !fromBoot) {
            EngineForegroundService.startOrUpdate(context, types)
        } else if (!needsContinuous) {
            EngineForegroundService.stop(context)
        }
    }

    fun engineStatusSummary(): String {
        if (!securityManager.isEngineEnabled) return "Engine Paused (0 active services)"
        val types = activeIndex.activeTriggerTypes()
        if (types.isEmpty()) return "Idle — No enabled rules (0 services)"
        val continuous = activeIndex.requiresContinuousService() || securityManager.isPersistentMode
        return if (continuous) {
            "Active — ${types.size} trigger type(s) (Sensor/Continuous FGS)"
        } else {
            "Idle Event-Driven — ${types.size} trigger type(s) (0 services)"
        }
    }

    private fun setReceiverEnabled(cls: Class<*>, enabled: Boolean) {
        val pm = context.packageManager
        val cn = ComponentName(context, cls)
        val desired = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        if (pm.getComponentEnabledSetting(cn) != desired) {
            runCatching {
                pm.setComponentEnabledSetting(cn, desired, PackageManager.DONT_KILL_APP)
            }
        }
    }

    private fun syncNotificationListener(types: Set<TriggerApiType>) {
        val needsNotif = types.contains(TriggerApiType.NOTIFICATION_RECEIVED) ||
            types.contains(TriggerApiType.NOTIFICATION_REMOVED)
        if (needsNotif) {
            runCatching {
                android.service.notification.NotificationListenerService.requestRebind(
                    ComponentName(context, IfThenNotificationListenerService::class.java)
                )
            }
        } else {
            IfThenNotificationListenerService.unbindIfRunning()
        }
    }

    private fun syncScheduledAlarms(rules: List<Rule>, masterOn: Boolean) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (rule in rules) {
            val reqCode = (rule.id.hashCode() and 0x7FFFFFFF)
            val baseIntent = Intent(context, AlarmTriggerReceiver::class.java).apply {
                putExtra(AlarmTriggerReceiver.EXTRA_RULE_ID, rule.id)
            }
            val cancelPi = PendingIntent.getBroadcast(
                context,
                reqCode,
                baseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(cancelPi)

            if (!masterOn || !rule.enabled) continue
            val timeCond = rule.conditions.firstOrNull { it.triggerType == TriggerApiType.TIME_SCHEDULE }
            val dateCond = if (timeCond == null) {
                rule.conditions.firstOrNull { it.triggerType == TriggerApiType.DATE_WEEKDAY_MONTH }
            } else null
            val standaloneDateRule = timeCond == null && dateCond != null &&
                rule.conditions.none { !ApiCatalog.triggerSpec(it.triggerType).supportsLiveStateCheck }

            val (timePattern, dispatchType) = when {
                timeCond != null -> timeCond.primaryPattern() to TriggerApiType.TIME_SCHEDULE
                standaloneDateRule -> dateCond!!.params["extra"]?.trim().orEmpty().ifBlank { "09:00" } to TriggerApiType.DATE_WEEKDAY_MONTH
                else -> continue
            }

            val parts = timePattern.split(':')
            if (parts.size != 2) continue
            val h = parts[0].toIntOrNull() ?: continue
            val m = parts[1].toIntOrNull() ?: continue
            if (h !in 0..23 || m !in 0..59) continue

            val alarmIntent = Intent(context, AlarmTriggerReceiver::class.java).apply {
                putExtra(AlarmTriggerReceiver.EXTRA_RULE_ID, rule.id)
                putExtra(AlarmTriggerReceiver.EXTRA_TRIGGER_TYPE, dispatchType.name)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            }
        }
    }
}

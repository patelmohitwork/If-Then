package work.mohitpatel.ifthen.engine

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import work.mohitpatel.ifthen.data.db.RuleVariableDelegate
import work.mohitpatel.ifthen.data.db.RuleVariableMatcher
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.service.IfThenAccessibilityService
import java.util.Calendar

class ConditionStateChecker(
    private val context: Context,
    private val variableDelegate: RuleVariableDelegate? = null
) : ConditionStateDelegate {

    private val recentEvents = ArrayDeque<TriggerEvent>(24)
    private val recentLock = Any()

    fun recordRecentEvent(event: TriggerEvent) {
        synchronized(recentLock) {
            recentEvents.addLast(event)
            while (recentEvents.size > 24) {
                recentEvents.removeFirst()
            }
        }
    }

    override fun hasRecentMatchingEvent(condition: TriggerCondition, windowMs: Long): TriggerEvent? {
        val cutoff = System.currentTimeMillis() - windowMs
        synchronized(recentLock) {
            for (ev in recentEvents.reversed()) {
                if (ev.timestamp < cutoff) break
                if (BooleanEvaluator.matchConditionAgainstEvent(condition, ev).matched) {
                    return ev
                }
            }
        }
        return null
    }

    override fun checkLiveState(condition: TriggerCondition): Boolean {
        val pattern = condition.primaryPattern()
        return when (condition.triggerType) {
            TriggerApiType.BATTERY_LEVEL -> {
                val pct = readBatteryPercent().toDouble()
                WildcardMatcher.matchNumeric(pattern, pct, condition.matchMode)
            }
            TriggerApiType.CHARGING_STATE -> {
                val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL || plugged != 0
                when (pattern.uppercase()) {
                    "CHARGING" -> isCharging
                    "DISCHARGING" -> !isCharging
                    "AC" -> plugged == BatteryManager.BATTERY_PLUGGED_AC
                    "USB" -> plugged == BatteryManager.BATTERY_PLUGGED_USB
                    "WIRELESS" -> plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS
                    else -> isCharging
                }
            }
            TriggerApiType.SCREEN_STATE -> {
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val km = context.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
                when (pattern.uppercase()) {
                    "SCREEN_ON" -> pm.isInteractive
                    "SCREEN_OFF" -> !pm.isInteractive
                    "LOCKED" -> km.isKeyguardLocked
                    "UNLOCKED" -> pm.isInteractive && !km.isKeyguardLocked
                    else -> false
                }
            }
            TriggerApiType.HEADSET_PLUG -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                val connected = devices.any {
                    it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (pattern.equals("DISCONNECTED", true)) !connected else connected
            }
            TriggerApiType.DND_STATE_CHANGED -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val dndOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                if (pattern.equals("DND_OFF", true)) !dndOn else dndOn
            }
            TriggerApiType.AIRPLANE_MODE -> {
                val isOn = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
                if (pattern.equals("OFF", true)) !isOn else isOn
            }
            TriggerApiType.WIFI_STATE -> checkConnectivityState(pattern)
            TriggerApiType.BLUETOOTH_DEVICE -> checkBluetoothState(pattern, condition.secondaryPattern())
            TriggerApiType.SIM_STATE_CHANGED -> {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                val stateStr = when (tm.simState) {
                    TelephonyManager.SIM_STATE_ABSENT -> "ABSENT"
                    TelephonyManager.SIM_STATE_READY -> "READY"
                    TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN_REQUIRED"
                    else -> "OTHER"
                }
                pattern.equals("ANY", true) || stateStr.equals(pattern, true)
            }
            TriggerApiType.PHONE_CALL_INCOMING -> {
                val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                val stateStr = when (tm.callState) {
                    TelephonyManager.CALL_STATE_RINGING -> "RINGING"
                    TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
                    else -> "IDLE"
                }
                val expected = condition.secondaryPattern().ifBlank { "RINGING" }
                expected.equals("ANY", true) || stateStr.equals(expected, true)
            }
            TriggerApiType.TIME_WINDOW -> checkTimeWindow(pattern, condition.secondaryPattern())
            TriggerApiType.DATE_WEEKDAY_MONTH -> DateRuleMatcher.matches(condition)
            TriggerApiType.APP_OPENED -> {
                val currentPkg = IfThenAccessibilityService.lastForegroundPackage.orEmpty()
                if (currentPkg.isBlank()) false else WildcardMatcher.matchText(pattern, currentPkg, MatchMode.WILDCARD).matched
            }
            TriggerApiType.IF_VARIABLE -> {
                val varName = condition.secondaryPattern().trim()
                val actual = if (varName.isBlank()) null else variableDelegate?.getVariable(varName)
                RuleVariableMatcher.matchesCondition(condition, actual)
            }
            TriggerApiType.LOCATION_GEOFENCE -> checkGeofenceLive(condition)
            else -> false
        }
    }

    fun readBatteryPercent(): Int {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (cap in 0..100) return cap
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) (level * 100) / scale else 100
    }

    private fun checkConnectivityState(pattern: String): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val caps = if (active != null) cm.getNetworkCapabilities(active) else null
        val isConnected = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        return when (pattern.uppercase()) {
            "CONNECTED" -> isConnected
            "DISCONNECTED" -> !isConnected
            "WIFI_CONNECTED" -> isWifi
            "MOBILE_CONNECTED" -> isCellular
            else -> isWifi
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkBluetoothState(namePattern: String, stateStr: String): Boolean {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bm?.adapter ?: return false
        val isOn = adapter.isEnabled
        if (stateStr.equals("DISCONNECTED", true)) return !isOn
        return isOn && (namePattern.isBlank() || namePattern == "*")
    }

    private fun checkTimeWindow(startStr: String, endStr: String): Boolean {
        val startMin = parseHhMmMinutes(startStr) ?: return false
        val endMin = parseHhMmMinutes(endStr) ?: return false
        val cal = Calendar.getInstance()
        val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin <= endMin) {
            nowMin in startMin..endMin
        } else {
            nowMin >= startMin || nowMin <= endMin
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkGeofenceLive(condition: TriggerCondition): Boolean {
        val coords = condition.secondaryPattern().split(',')
        if (coords.size < 2) return false
        val targetLat = coords[0].trim().toDoubleOrNull() ?: return false
        val targetLng = coords[1].trim().toDoubleOrNull() ?: return false
        val radiusM = condition.params["extra"]?.toDoubleOrNull() ?: 250.0
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }.getOrNull() ?: return false
        val dist = CellTowerTriangulator.haversineMeters(loc.latitude, loc.longitude, targetLat, targetLng)
        val inside = dist <= radiusM
        return if (condition.primaryPattern().equals("EXIT", true)) !inside else inside
    }

    private fun parseHhMmMinutes(hhmm: String): Int? {
        val parts = hhmm.trim().split(':')
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }
}

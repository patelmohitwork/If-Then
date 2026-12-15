package work.mohitpatel.ifthen.data.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class LogicalOp {
    AND,
    OR;

    companion object {
        fun fromString(value: String?): LogicalOp =
            if (value.equals("OR", ignoreCase = true)) OR else AND
    }
}

enum class MatchMode(val label: String) {
    WILDCARD("Wildcard (*, ?)"),
    CONTAINS("Contains"),
    EXACT("Exact Match"),
    STARTS_WITH("Starts With"),
    REGEX("Regex"),
    NUMERIC_LT("< Less Than"),
    NUMERIC_LE("<= At Most"),
    NUMERIC_EQ("== Equals"),
    NUMERIC_GE(">= At Least"),
    NUMERIC_GT("> Greater Than"),
    ANY("Any Event");

    companion object {
        fun fromName(name: String?): MatchMode =
            entries.firstOrNull { it.name == name } ?: WILDCARD
    }
}

enum class ApiCategory(val label: String) {
    ALL("All"),
    COMMUNICATION("Communication"),
    NOTIFICATIONS("Notifications"),
    LOCATION("Location"),
    DEVICE("Device & Power"),
    AUDIO("Audio & Alerts"),
    CONNECTIVITY("Connectivity"),
    SENSORS("Sensors"),
    TIME("Time & Schedule"),
    SYSTEM("Apps & System")
}

enum class SpecialAccess {
    NONE,
    NOTIFICATION_LISTENER,
    DEVICE_ADMIN,
    ACCESSIBILITY,
    DND_POLICY,
    WRITE_SETTINGS,
    BATTERY_OPTIMIZATION,
    EXACT_ALARM
}

enum class TriggerApiType {
    SMS_RECEIVED,
    PHONE_CALL_INCOMING,
    NOTIFICATION_RECEIVED,
    NOTIFICATION_REMOVED,
    BATTERY_LEVEL,
    CHARGING_STATE,
    SCREEN_STATE,
    HEADSET_PLUG,
    USB_DEVICE_ATTACHED,
    DND_STATE_CHANGED,
    BOOT_COMPLETED,
    SIM_STATE_CHANGED,
    SIM_SWAPPED,
    WIFI_STATE,
    BLUETOOTH_DEVICE,
    AIRPLANE_MODE,
    SENSOR_SHAKE,
    SENSOR_PROXIMITY,
    SENSOR_LIGHT,
    SENSOR_ORIENTATION_FLIP,
    LOCATION_GEOFENCE,
    TIME_SCHEDULE,
    TIME_WINDOW,
    DATE_WEEKDAY_MONTH,
    APP_OPENED,
    NFC_TAG,
    IF_VARIABLE,
    CUSTOM_BROADCAST;

    companion object {
        fun fromName(name: String?): TriggerApiType =
            entries.firstOrNull { it.name == name } ?: SMS_RECEIVED
    }
}

enum class ActionApiType {
    FETCH_LOCATION,
    FLASHLIGHT_CONTROL,
    LOCK_SCREEN,
    SET_ALL_VOLUMES_MAX,
    PLAY_ALARM_SIREN,
    PLAY_MUSIC_ALARM,
    SHOW_LOST_SCREEN,
    SEND_SMS,
    POST_NOTIFICATION,
    TEXT_TO_SPEECH,
    END_CALL,
    SET_RINGER_MODE,
    SET_DND_MODE,
    VIBRATE_PATTERN,
    SET_BRIGHTNESS,
    SET_SCREEN_TIMEOUT,
    SET_AUTO_ROTATE,
    OPEN_QUICK_SETTINGS_PANEL,
    WAKE_SCREEN,
    MEDIA_CONTROL,
    SET_CLIPBOARD,
    OPEN_APP,
    OPEN_URL,
    HTTP_WEBHOOK,
    SEND_BROADCAST_INTENT,
    TOGGLE_SYSTEM_SECURE,
    SET_VARIABLE,
    DELAY_WAIT,
    FOR_LOOP,
    END_FOR;

    companion object {
        fun fromName(name: String?): ActionApiType =
            entries.firstOrNull { it.name == name } ?: POST_NOTIFICATION
    }
}

data class TriggerCondition(
    val id: String = UUID.randomUUID().toString(),
    val triggerType: TriggerApiType,
    val matchMode: MatchMode = MatchMode.WILDCARD,
    val params: Map<String, String> = emptyMap(),
    val joinOpWithPrevious: LogicalOp = LogicalOp.AND
) {
    fun primaryPattern(): String = params["pattern"].orEmpty()
    fun secondaryPattern(): String = params["secondary"].orEmpty()
}

data class ActionStep(
    val id: String = UUID.randomUUID().toString(),
    val actionType: ActionApiType,
    val params: Map<String, String> = emptyMap(),
    val joinOpWithPrevious: LogicalOp = LogicalOp.AND,
    val repeatCount: Int = 1,
    val repeatDelaySec: Int = 0
)

data class Rule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean = true,
    val cooldownSec: Int = 5,
    val lastTriggeredAt: Long = 0L,
    val requireTriggerPassword: Boolean = false,
    val conditions: List<TriggerCondition>,
    val actions: List<ActionStep>,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class ExecutionLog(
    val id: Long = 0L,
    val ruleId: String,
    val ruleName: String,
    val triggerSummary: String,
    val actionsSummary: String,
    val success: Boolean,
    val detail: String,
    val executedAt: Long = System.currentTimeMillis()
)

object RuleJsonSerializer {
    fun conditionsToJson(conditions: List<TriggerCondition>): String {
        val arr = JSONArray()
        for (c in conditions) {
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("triggerType", c.triggerType.name)
            obj.put("matchMode", c.matchMode.name)
            obj.put("joinOp", c.joinOpWithPrevious.name)
            val pObj = JSONObject()
            for ((k, v) in c.params) {
                pObj.put(k, v)
            }
            obj.put("params", pObj)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun conditionsFromJson(json: String): List<TriggerCondition> {
        if (json.isBlank()) return emptyList()
        val arr = JSONArray(json)
        val result = ArrayList<TriggerCondition>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val paramsObj = obj.optJSONObject("params") ?: JSONObject()
            val params = LinkedHashMap<String, String>()
            val keys = paramsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                params[k] = paramsObj.optString(k, "")
            }
            result.add(
                TriggerCondition(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    triggerType = TriggerApiType.fromName(obj.optString("triggerType")),
                    matchMode = MatchMode.fromName(obj.optString("matchMode")),
                    params = params,
                    joinOpWithPrevious = LogicalOp.fromString(obj.optString("joinOp"))
                )
            )
        }
        return result
    }

    fun actionsToJson(actions: List<ActionStep>): String {
        val arr = JSONArray()
        for (a in actions) {
            val obj = JSONObject()
            obj.put("id", a.id)
            obj.put("actionType", a.actionType.name)
            obj.put("joinOp", a.joinOpWithPrevious.name)
            if (a.repeatCount > 1) obj.put("repeatCount", a.repeatCount)
            if (a.repeatDelaySec > 0) obj.put("repeatDelaySec", a.repeatDelaySec)
            val pObj = JSONObject()
            for ((k, v) in a.params) {
                pObj.put(k, v)
            }
            obj.put("params", pObj)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun actionsFromJson(json: String): List<ActionStep> {
        if (json.isBlank()) return emptyList()
        val arr = JSONArray(json)
        val result = ArrayList<ActionStep>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val paramsObj = obj.optJSONObject("params") ?: JSONObject()
            val params = LinkedHashMap<String, String>()
            val keys = paramsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                params[k] = paramsObj.optString(k, "")
            }
            result.add(
                ActionStep(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    actionType = ActionApiType.fromName(obj.optString("actionType")),
                    params = params,
                    joinOpWithPrevious = LogicalOp.fromString(obj.optString("joinOp")),
                    repeatCount = obj.optInt("repeatCount", 1).coerceIn(1, 100),
                    repeatDelaySec = obj.optInt("repeatDelaySec", 0).coerceIn(0, 300)
                )
            )
        }
        return result
    }

    fun rulesToJson(rules: List<Rule>): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAt", System.currentTimeMillis())
        val arr = JSONArray()
        for (r in rules) {
            val obj = JSONObject()
            obj.put("id", r.id)
            obj.put("name", r.name)
            obj.put("enabled", r.enabled)
            obj.put("cooldownSec", r.cooldownSec)
            obj.put("lastTriggeredAt", r.lastTriggeredAt)
            obj.put("requireTriggerPassword", r.requireTriggerPassword)
            obj.put("conditions", JSONArray(conditionsToJson(r.conditions)))
            obj.put("actions", JSONArray(actionsToJson(r.actions)))
            obj.put("createdAt", r.createdAt)
            obj.put("updatedAt", r.updatedAt)
            arr.put(obj)
        }
        root.put("rules", arr)
        return root.toString(2)
    }

    fun rulesFromJson(json: String): List<Rule> {
        val trimmed = json.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).getJSONArray("rules")
        }
        val list = ArrayList<Rule>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val condJson = obj.optJSONArray("conditions")?.toString() ?: "[]"
            val actJson = obj.optJSONArray("actions")?.toString() ?: "[]"
            list.add(
                Rule(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    name = obj.optString("name", "Imported Rule"),
                    enabled = obj.optBoolean("enabled", true),
                    cooldownSec = obj.optInt("cooldownSec", 5),
                    lastTriggeredAt = obj.optLong("lastTriggeredAt", 0L),
                    requireTriggerPassword = obj.optBoolean("requireTriggerPassword", false),
                    conditions = conditionsFromJson(condJson),
                    actions = actionsFromJson(actJson),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                )
            )
        }
        return list
    }
}

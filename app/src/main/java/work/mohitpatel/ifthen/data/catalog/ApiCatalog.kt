package work.mohitpatel.ifthen.data.catalog

import android.Manifest
import android.os.Build
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ApiCategory
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.SpecialAccess
import work.mohitpatel.ifthen.data.model.TriggerApiType

data class TriggerApiSpec(
    val type: TriggerApiType,
    val category: ApiCategory,
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val supportsLiveStateCheck: Boolean,
    val requiresContinuousService: Boolean,
    val runtimePermissions: List<String> = emptyList(),
    val specialAccess: SpecialAccess = SpecialAccess.NONE,
    val defaultMatchMode: MatchMode = MatchMode.WILDCARD,
    val allowedMatchModes: List<MatchMode> = listOf(
        MatchMode.WILDCARD, MatchMode.CONTAINS, MatchMode.EXACT, MatchMode.STARTS_WITH, MatchMode.REGEX, MatchMode.ANY
    ),
    val primaryLabel: String = "Keyword / Pattern",
    val primaryHint: String = "e.g. *LOST* or FIND ?",
    val secondaryLabel: String? = null,
    val secondaryHint: String? = null,
    val choiceOptions: List<String> = emptyList(),
    val extraFieldLabel: String? = null,
    val extraFieldHint: String? = null
)

enum class ActionFieldKind {
    TEXT,
    MULTILINE,
    NUMBER,
    CHOICE,
    BOOLEAN
}

data class ActionFieldSpec(
    val key: String,
    val label: String,
    val hint: String,
    val kind: ActionFieldKind = ActionFieldKind.TEXT,
    val defaultValue: String = "",
    val options: List<String> = emptyList(),
    val supportsWildcards: Boolean = true
)

data class ActionApiSpec(
    val type: ActionApiType,
    val category: ApiCategory,
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val runtimePermissions: List<String> = emptyList(),
    val specialAccess: SpecialAccess = SpecialAccess.NONE,
    val fields: List<ActionFieldSpec> = emptyList()
)

object ApiCatalog {

    val availableWildcards: List<String> = listOf(
        "{sender}",
        "{sender_name}",
        "{message}",
        "{title}",
        "{package}",
        "{capture_1}",
        "{capture_2}",
        "{lat}",
        "{lng}",
        "{accuracy}",
        "{maps_link}",
        "{location_source}",
        "{cell_towers}",
        "{tower_count}",
        "{battery}",
        "{charging}",
        "{wifi_ssid}",
        "{storage_free}",
        "{uptime}",
        "{device_model}",
        "{time}",
        "{network}",
        "{loop_index}",
        "{loop_count}"
    )

    val triggerSpecs: List<TriggerApiSpec> = listOf(
        TriggerApiSpec(
            type = TriggerApiType.SMS_RECEIVED,
            category = ApiCategory.COMMUNICATION,
            title = "SMS Received",
            subtitle = "Telephony.Sms.Intents.SMS_RECEIVED_ACTION",
            iconRes = R.drawable.ic_sms,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            runtimePermissions = listOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS),
            primaryLabel = "Message Pattern (*, ?)",
            primaryHint = "e.g. *LOST* or FIND ?",
            secondaryLabel = "Sender Filter (* = any phone)",
            secondaryHint = "*"
        ),
        TriggerApiSpec(
            type = TriggerApiType.PHONE_CALL_INCOMING,
            category = ApiCategory.COMMUNICATION,
            title = "Phone Call State",
            subtitle = "TelephonyManager.ACTION_PHONE_STATE_CHANGED",
            iconRes = R.drawable.ic_phone,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            runtimePermissions = listOf(Manifest.permission.READ_PHONE_STATE),
            defaultMatchMode = MatchMode.WILDCARD,
            primaryLabel = "Caller Number Pattern",
            primaryHint = "* or +1555*",
            secondaryLabel = "Call State",
            secondaryHint = "RINGING",
            choiceOptions = listOf("RINGING", "OFFHOOK", "IDLE", "ANY")
        ),
        TriggerApiSpec(
            type = TriggerApiType.NOTIFICATION_RECEIVED,
            category = ApiCategory.NOTIFICATIONS,
            title = "Notification Received",
            subtitle = "NotificationListenerService.onNotificationPosted",
            iconRes = R.drawable.ic_notifications,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            specialAccess = SpecialAccess.NOTIFICATION_LISTENER,
            primaryLabel = "Title / Text Pattern (*, ?)",
            primaryHint = "e.g. *urgent* or *OTP*",
            secondaryLabel = "App Package Filter (* = all)",
            secondaryHint = "e.g. *whatsapp* or *"
        ),
        TriggerApiSpec(
            type = TriggerApiType.NOTIFICATION_REMOVED,
            category = ApiCategory.NOTIFICATIONS,
            title = "Notification Dismissed",
            subtitle = "NotificationListenerService.onNotificationRemoved",
            iconRes = R.drawable.ic_notifications,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            specialAccess = SpecialAccess.NOTIFICATION_LISTENER,
            primaryLabel = "Title / Text Pattern (*, ?)",
            primaryHint = "*",
            secondaryLabel = "App Package Filter (* = all)",
            secondaryHint = "*"
        ),
        TriggerApiSpec(
            type = TriggerApiType.BATTERY_LEVEL,
            category = ApiCategory.DEVICE,
            title = "Battery Percentage",
            subtitle = "BatteryManager / ACTION_BATTERY_CHANGED",
            iconRes = R.drawable.ic_battery,
            supportsLiveStateCheck = true,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.NUMERIC_LE,
            allowedMatchModes = listOf(
                MatchMode.NUMERIC_LT, MatchMode.NUMERIC_LE, MatchMode.NUMERIC_EQ, MatchMode.NUMERIC_GE, MatchMode.NUMERIC_GT
            ),
            primaryLabel = "Battery % Threshold (0-100)",
            primaryHint = "15"
        ),
        TriggerApiSpec(
            type = TriggerApiType.CHARGING_STATE,
            category = ApiCategory.DEVICE,
            title = "Charging / Power State",
            subtitle = "ACTION_POWER_CONNECTED / DISCONNECTED",
            iconRes = R.drawable.ic_battery,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT, MatchMode.ANY),
            primaryLabel = "Power State",
            primaryHint = "CHARGING",
            choiceOptions = listOf("CHARGING", "DISCHARGING", "AC", "USB", "WIRELESS")
        ),
        TriggerApiSpec(
            type = TriggerApiType.SCREEN_STATE,
            category = ApiCategory.DEVICE,
            title = "Screen / Lock State",
            subtitle = "PowerManager / SCREEN_ON, SCREEN_OFF, USER_PRESENT",
            iconRes = R.drawable.ic_lock,
            supportsLiveStateCheck = true,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Screen State",
            primaryHint = "SCREEN_OFF",
            choiceOptions = listOf("SCREEN_ON", "SCREEN_OFF", "UNLOCKED", "LOCKED")
        ),
        TriggerApiSpec(
            type = TriggerApiType.HEADSET_PLUG,
            category = ApiCategory.DEVICE,
            title = "Headset / Audio Jack",
            subtitle = "AudioManager.ACTION_HEADSET_PLUG",
            iconRes = R.drawable.ic_volume,
            supportsLiveStateCheck = true,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Headset State",
            primaryHint = "CONNECTED",
            choiceOptions = listOf("CONNECTED", "DISCONNECTED")
        ),
        TriggerApiSpec(
            type = TriggerApiType.USB_DEVICE_ATTACHED,
            category = ApiCategory.DEVICE,
            title = "USB Accessory / Device",
            subtitle = "UsbManager.ACTION_USB_DEVICE_ATTACHED",
            iconRes = R.drawable.ic_apps,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.ANY,
            allowedMatchModes = listOf(MatchMode.ANY, MatchMode.WILDCARD),
            primaryLabel = "Device Name Filter (*)",
            primaryHint = "*"
        ),
        TriggerApiSpec(
            type = TriggerApiType.DND_STATE_CHANGED,
            category = ApiCategory.AUDIO,
            title = "Do Not Disturb State",
            subtitle = "NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED",
            iconRes = R.drawable.ic_volume,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "DND Filter State",
            primaryHint = "DND_ON",
            choiceOptions = listOf("DND_ON", "DND_OFF")
        ),
        TriggerApiSpec(
            type = TriggerApiType.BOOT_COMPLETED,
            category = ApiCategory.DEVICE,
            title = "Device Booted",
            subtitle = "Intent.ACTION_BOOT_COMPLETED",
            iconRes = R.drawable.ic_bolt,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.ANY,
            allowedMatchModes = listOf(MatchMode.ANY),
            primaryLabel = "Trigger after reboot",
            primaryHint = "*"
        ),
        TriggerApiSpec(
            type = TriggerApiType.SIM_STATE_CHANGED,
            category = ApiCategory.DEVICE,
            title = "SIM Card State",
            subtitle = "TelephonyManager.ACTION_SIM_STATE_CHANGED",
            iconRes = R.drawable.ic_phone,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            runtimePermissions = listOf(Manifest.permission.READ_PHONE_STATE),
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT, MatchMode.ANY),
            primaryLabel = "SIM State",
            primaryHint = "ABSENT",
            choiceOptions = listOf("ABSENT", "READY", "PIN_REQUIRED", "ANY")
        ),
        TriggerApiSpec(
            type = TriggerApiType.SIM_SWAPPED,
            category = ApiCategory.DEVICE,
            title = "SIM Card Swapped (Anti-Theft)",
            subtitle = "SubscriptionManager (Salted SHA-256 SIM Fingerprint)",
            iconRes = R.drawable.ic_shield,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            runtimePermissions = listOf(Manifest.permission.READ_PHONE_STATE),
            defaultMatchMode = MatchMode.ANY,
            allowedMatchModes = listOf(MatchMode.ANY, MatchMode.WILDCARD, MatchMode.CONTAINS),
            primaryLabel = "Carrier / Swap Message Filter (*)",
            primaryHint = "*"
        ),
        TriggerApiSpec(
            type = TriggerApiType.WIFI_STATE,
            category = ApiCategory.CONNECTIVITY,
            title = "Wi-Fi / Network State",
            subtitle = "ConnectivityManager & WifiManager",
            iconRes = R.drawable.ic_wifi,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            runtimePermissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION),
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT, MatchMode.WILDCARD),
            primaryLabel = "State or SSID Pattern",
            primaryHint = "CONNECTED",
            choiceOptions = listOf("CONNECTED", "DISCONNECTED", "WIFI_CONNECTED", "MOBILE_CONNECTED")
        ),
        TriggerApiSpec(
            type = TriggerApiType.BLUETOOTH_DEVICE,
            category = ApiCategory.CONNECTIVITY,
            title = "Bluetooth Connection",
            subtitle = "BluetoothDevice.ACTION_ACL_CONNECTED",
            iconRes = R.drawable.ic_bluetooth,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            runtimePermissions = if (Build.VERSION.SDK_INT >= 31) listOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyList(),
            defaultMatchMode = MatchMode.WILDCARD,
            primaryLabel = "Device Name / MAC Pattern",
            primaryHint = "*Car* or *",
            secondaryLabel = "State",
            secondaryHint = "CONNECTED",
            choiceOptions = listOf("CONNECTED", "DISCONNECTED")
        ),
        TriggerApiSpec(
            type = TriggerApiType.AIRPLANE_MODE,
            category = ApiCategory.CONNECTIVITY,
            title = "Airplane Mode",
            subtitle = "Intent.ACTION_AIRPLANE_MODE_CHANGED",
            iconRes = R.drawable.ic_wifi,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Airplane State",
            primaryHint = "ON",
            choiceOptions = listOf("ON", "OFF")
        ),
        TriggerApiSpec(
            type = TriggerApiType.SENSOR_SHAKE,
            category = ApiCategory.SENSORS,
            title = "Device Shake",
            subtitle = "SensorManager (TYPE_ACCELEROMETER)",
            iconRes = R.drawable.ic_sensors,
            supportsLiveStateCheck = false,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.NUMERIC_GE,
            allowedMatchModes = listOf(MatchMode.NUMERIC_GE),
            primaryLabel = "G-Force Sensitivity (e.g. 2.4)",
            primaryHint = "2.4"
        ),
        TriggerApiSpec(
            type = TriggerApiType.SENSOR_PROXIMITY,
            category = ApiCategory.SENSORS,
            title = "Proximity Sensor",
            subtitle = "SensorManager (TYPE_PROXIMITY)",
            iconRes = R.drawable.ic_sensors,
            supportsLiveStateCheck = false,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Proximity State",
            primaryHint = "NEAR",
            choiceOptions = listOf("NEAR", "FAR")
        ),
        TriggerApiSpec(
            type = TriggerApiType.SENSOR_LIGHT,
            category = ApiCategory.SENSORS,
            title = "Ambient Light (Lux)",
            subtitle = "SensorManager (TYPE_LIGHT)",
            iconRes = R.drawable.ic_sensors,
            supportsLiveStateCheck = false,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.NUMERIC_LT,
            allowedMatchModes = listOf(MatchMode.NUMERIC_LT, MatchMode.NUMERIC_GT),
            primaryLabel = "Lux Threshold",
            primaryHint = "15"
        ),
        TriggerApiSpec(
            type = TriggerApiType.SENSOR_ORIENTATION_FLIP,
            category = ApiCategory.SENSORS,
            title = "Flip Face Down / Up",
            subtitle = "SensorManager (Gravity Z-axis)",
            iconRes = R.drawable.ic_sensors,
            supportsLiveStateCheck = false,
            requiresContinuousService = true,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Orientation",
            primaryHint = "FACE_DOWN",
            choiceOptions = listOf("FACE_DOWN", "FACE_UP")
        ),
        TriggerApiSpec(
            type = TriggerApiType.LOCATION_GEOFENCE,
            category = ApiCategory.LOCATION,
            title = "Geofence Area",
            subtitle = "LocationManager (Lat, Lng, Radius)",
            iconRes = R.drawable.ic_location,
            supportsLiveStateCheck = true,
            requiresContinuousService = true,
            runtimePermissions = listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Mode (ENTER / EXIT)",
            primaryHint = "ENTER",
            choiceOptions = listOf("ENTER", "EXIT"),
            secondaryLabel = "Coordinates lat,lng",
            secondaryHint = "37.422,-122.084",
            extraFieldLabel = "Radius (meters)",
            extraFieldHint = "250"
        ),
        TriggerApiSpec(
            type = TriggerApiType.TIME_SCHEDULE,
            category = ApiCategory.TIME,
            title = "Exact Scheduled Time",
            subtitle = "AlarmManager.setExactAndAllowWhileIdle",
            iconRes = R.drawable.ic_schedule,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            specialAccess = SpecialAccess.EXACT_ALARM,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Time (HH:mm 24h)",
            primaryHint = "22:30"
        ),
        TriggerApiSpec(
            type = TriggerApiType.TIME_WINDOW,
            category = ApiCategory.TIME,
            title = "Time Range (For AND/OR)",
            subtitle = "Calendar / LocalTime Window",
            iconRes = R.drawable.ic_schedule,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT),
            primaryLabel = "Start Time (HH:mm)",
            primaryHint = "22:00",
            secondaryLabel = "End Time (HH:mm)",
            secondaryHint = "07:00"
        ),
        TriggerApiSpec(
            type = TriggerApiType.DATE_WEEKDAY_MONTH,
            category = ApiCategory.TIME,
            title = "Date / Weekday / Month",
            subtitle = "LocalDate (Weekday, Day, Month, Exact Date)",
            iconRes = R.drawable.ic_schedule,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(MatchMode.EXACT, MatchMode.ANY),
            primaryLabel = "Calendar Filter Type",
            primaryHint = "WEEKDAY",
            choiceOptions = listOf("WEEKDAY", "MONTH", "DATE", "DAY_OF_MONTH"),
            secondaryLabel = "Selected Day(s) / Month(s) / Value(s)",
            secondaryHint = "MON,TUE,WED,THU,FRI",
            extraFieldLabel = "Check Time if Standalone Rule (HH:mm, optional)",
            extraFieldHint = "09:00"
        ),
        TriggerApiSpec(
            type = TriggerApiType.APP_OPENED,
            category = ApiCategory.SYSTEM,
            title = "App Opened",
            subtitle = "AccessibilityService (TYPE_WINDOW_STATE_CHANGED)",
            iconRes = R.drawable.ic_apps,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            specialAccess = SpecialAccess.ACCESSIBILITY,
            primaryLabel = "Package Pattern (*, ?)",
            primaryHint = "e.g. *youtube* or com.whatsapp"
        ),
        TriggerApiSpec(
            type = TriggerApiType.NFC_TAG,
            category = ApiCategory.CONNECTIVITY,
            title = "NFC Tag Tapped",
            subtitle = "NfcAdapter (Zero Idle RAM Intent Dispatch)",
            iconRes = R.drawable.ic_sensors,
            supportsLiveStateCheck = false,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.WILDCARD,
            primaryLabel = "Tag NDEF Text or UID (* = any tag)",
            primaryHint = "*",
            secondaryLabel = "Tag UID Hex Filter (optional)",
            secondaryHint = "04*"
        ),
        TriggerApiSpec(
            type = TriggerApiType.IF_VARIABLE,
            category = ApiCategory.SYSTEM,
            title = "Persistent Variable",
            subtitle = "RuleVariableStore (Cross-Rule State Flag)",
            iconRes = R.drawable.ic_bolt,
            supportsLiveStateCheck = true,
            requiresContinuousService = false,
            defaultMatchMode = MatchMode.EXACT,
            allowedMatchModes = listOf(
                MatchMode.EXACT, MatchMode.WILDCARD, MatchMode.CONTAINS,
                MatchMode.NUMERIC_LT, MatchMode.NUMERIC_LE, MatchMode.NUMERIC_EQ, MatchMode.NUMERIC_GE, MatchMode.NUMERIC_GT, MatchMode.ANY
            ),
            primaryLabel = "Expected Value",
            primaryHint = "true",
            choiceOptions = listOf("true", "false", "1", "0"),
            secondaryLabel = "Variable Name (e.g. lost_mode)",
            secondaryHint = "lost_mode"
        ),
        TriggerApiSpec(
            type = TriggerApiType.CUSTOM_BROADCAST,
            category = ApiCategory.SYSTEM,
            title = "Custom Intent Broadcast",
            subtitle = "Dynamic BroadcastReceiver Action",
            iconRes = R.drawable.ic_bolt,
            supportsLiveStateCheck = false,
            requiresContinuousService = true,
            primaryLabel = "Intent Action String",
            primaryHint = "com.example.MY_ACTION",
            secondaryLabel = "Extra Payload Filter (*)",
            secondaryHint = "*"
        )
    )

    val actionSpecs: List<ActionApiSpec> = listOf(
        ActionApiSpec(
            type = ActionApiType.FETCH_LOCATION,
            category = ApiCategory.LOCATION,
            title = "Fetch Location (GPS + 3-Tower Fallback)",
            subtitle = "LocationManager + UnwiredLabs / CellTowerTriangulator",
            iconRes = R.drawable.ic_location,
            runtimePermissions = listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ),
            fields = listOf(
                ActionFieldSpec("timeout_sec", "GPS Timeout (seconds)", "10", ActionFieldKind.NUMBER, "10", supportsWildcards = false),
                ActionFieldSpec("use_cell_fallback", "Use 3-Tower Cell Fallback", "true", ActionFieldKind.BOOLEAN, "true", listOf("true", "false"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.FLASHLIGHT_CONTROL,
            category = ApiCategory.DEVICE,
            title = "Flashlight / Strobe",
            subtitle = "CameraManager.setTorchMode",
            iconRes = R.drawable.ic_flashlight,
            fields = listOf(
                ActionFieldSpec("mode", "Flash Mode", "STROBE", ActionFieldKind.CHOICE, "STROBE", listOf("STROBE", "SOS", "ON", "OFF", "TOGGLE"), false),
                ActionFieldSpec("duration_sec", "Strobe / ON Duration (sec)", "15", ActionFieldKind.NUMBER, "15", supportsWildcards = false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.LOCK_SCREEN,
            category = ApiCategory.DEVICE,
            title = "Lock Screen Immediately",
            subtitle = "DevicePolicyManager.lockNow() / Accessibility",
            iconRes = R.drawable.ic_lock,
            specialAccess = SpecialAccess.DEVICE_ADMIN
        ),
        ActionApiSpec(
            type = ActionApiType.SET_ALL_VOLUMES_MAX,
            category = ApiCategory.AUDIO,
            title = "Set Volumes to Max / Level",
            subtitle = "AudioManager.setStreamVolume + DND Clear",
            iconRes = R.drawable.ic_volume,
            specialAccess = SpecialAccess.DND_POLICY,
            fields = listOf(
                ActionFieldSpec("stream", "Audio Stream", "ALL", ActionFieldKind.CHOICE, "ALL", listOf("ALL", "RING", "MEDIA", "ALARM", "NOTIFICATION", "SYSTEM"), false),
                ActionFieldSpec("percent", "Volume % (0-100)", "100", ActionFieldKind.NUMBER, "100", supportsWildcards = false),
                ActionFieldSpec("clear_dnd", "Override DND / Silent", "true", ActionFieldKind.BOOLEAN, "true", listOf("true", "false"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.PLAY_ALARM_SIREN,
            category = ApiCategory.AUDIO,
            title = "Play Alarm Siren",
            subtitle = "MediaPlayer (USAGE_ALARM) + Anti-Silence",
            iconRes = R.drawable.ic_volume,
            specialAccess = SpecialAccess.DND_POLICY,
            fields = listOf(
                ActionFieldSpec("duration_sec", "Siren Duration (sec)", "15", ActionFieldKind.NUMBER, "15", supportsWildcards = false),
                ActionFieldSpec("anti_silence", "Pin Alarm Volume Max", "true", ActionFieldKind.BOOLEAN, "true", listOf("true", "false"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.PLAY_MUSIC_ALARM,
            category = ApiCategory.AUDIO,
            title = "Play Music as Alarm",
            subtitle = "MediaPlayer (USAGE_ALARM + Selected Song / Ringtone)",
            iconRes = R.drawable.ic_volume,
            specialAccess = SpecialAccess.DND_POLICY,
            fields = listOf(
                ActionFieldSpec("track_name", "Selected Music / Track", "Default Alarm Sound", ActionFieldKind.TEXT, "Default Alarm Sound", supportsWildcards = false),
                ActionFieldSpec("audio_uri", "Audio File / Ringtone URI", "", ActionFieldKind.TEXT, "", supportsWildcards = false),
                ActionFieldSpec("duration_sec", "Alarm Play Duration (sec)", "30", ActionFieldKind.NUMBER, "30", supportsWildcards = false),
                ActionFieldSpec("percent", "Alarm Volume % (1-100)", "100", ActionFieldKind.NUMBER, "100", supportsWildcards = false),
                ActionFieldSpec("loop_music", "Loop Music Continuously", "true", ActionFieldKind.BOOLEAN, "true", listOf("true", "false"), false),
                ActionFieldSpec("clear_dnd", "Override DND / Silent Mode", "true", ActionFieldKind.BOOLEAN, "true", listOf("true", "false"), false),
                ActionFieldSpec("anti_silence", "Pin Alarm Volume Until Stopped", "true", ActionFieldKind.BOOLEAN, "true", listOf("true", "false"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SHOW_LOST_SCREEN,
            category = ApiCategory.DEVICE,
            title = "Show Lost-Device Screen",
            subtitle = "LostAlertActivity (Full-Screen Lock Overlay)",
            iconRes = R.drawable.ic_warning,
            fields = listOf(
                ActionFieldSpec("message", "Recovery Message", "This phone is lost! Please contact {sender}.", ActionFieldKind.MULTILINE, "This phone is lost! Please contact {sender}."),
                ActionFieldSpec("contact", "Callback Number / Info", "{sender}", ActionFieldKind.TEXT, "{sender}")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SEND_SMS,
            category = ApiCategory.COMMUNICATION,
            title = "Send SMS",
            subtitle = "SmsManager.sendMultipartTextMessage",
            iconRes = R.drawable.ic_sms,
            runtimePermissions = listOf(Manifest.permission.SEND_SMS),
            fields = listOf(
                ActionFieldSpec("recipient", "Recipient Number (or {sender})", "{sender}", ActionFieldKind.TEXT, "{sender}"),
                ActionFieldSpec("message", "Message Body (supports wildcards)", "Location: {maps_link} ({location_source}) Bat: {battery}%", ActionFieldKind.MULTILINE, "Location: {maps_link} ({location_source}) Bat: {battery}%")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.POST_NOTIFICATION,
            category = ApiCategory.NOTIFICATIONS,
            title = "Post Notification",
            subtitle = "NotificationManager.notify",
            iconRes = R.drawable.ic_notifications,
            runtimePermissions = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList(),
            fields = listOf(
                ActionFieldSpec("title", "Title", "If Then Alert", ActionFieldKind.TEXT, "If Then Alert"),
                ActionFieldSpec("body", "Body", "Rule triggered by {sender}: {message}", ActionFieldKind.MULTILINE, "Rule triggered by {sender}: {message}")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.TEXT_TO_SPEECH,
            category = ApiCategory.AUDIO,
            title = "Speak Text Aloud (TTS)",
            subtitle = "android.speech.tts.TextToSpeech",
            iconRes = R.drawable.ic_volume,
            fields = listOf(
                ActionFieldSpec("text", "Text to Speak", "Attention! This device has been marked lost.", ActionFieldKind.MULTILINE, "Attention! This device has been marked lost.")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.END_CALL,
            category = ApiCategory.COMMUNICATION,
            title = "End / Reject Active Call",
            subtitle = "TelecomManager.endCall()",
            iconRes = R.drawable.ic_phone,
            runtimePermissions = listOf(Manifest.permission.ANSWER_PHONE_CALLS)
        ),
        ActionApiSpec(
            type = ActionApiType.SET_RINGER_MODE,
            category = ApiCategory.AUDIO,
            title = "Set Ringer Mode",
            subtitle = "AudioManager.ringerMode",
            iconRes = R.drawable.ic_volume,
            specialAccess = SpecialAccess.DND_POLICY,
            fields = listOf(
                ActionFieldSpec("mode", "Ringer Mode", "NORMAL", ActionFieldKind.CHOICE, "NORMAL", listOf("NORMAL", "VIBRATE", "SILENT"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SET_DND_MODE,
            category = ApiCategory.AUDIO,
            title = "Set Do Not Disturb",
            subtitle = "NotificationManager.setInterruptionFilter",
            iconRes = R.drawable.ic_volume,
            specialAccess = SpecialAccess.DND_POLICY,
            fields = listOf(
                ActionFieldSpec("mode", "DND Mode", "ALL", ActionFieldKind.CHOICE, "ALL", listOf("ALL", "PRIORITY", "ALARMS", "NONE"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.VIBRATE_PATTERN,
            category = ApiCategory.DEVICE,
            title = "Vibrate Device",
            subtitle = "Vibrator / VibratorManager",
            iconRes = R.drawable.ic_sensors,
            fields = listOf(
                ActionFieldSpec("pattern", "Pattern", "SOS", ActionFieldKind.CHOICE, "SOS", listOf("SINGLE", "DOUBLE", "SOS"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SET_BRIGHTNESS,
            category = ApiCategory.DEVICE,
            title = "Set Screen Brightness",
            subtitle = "Settings.System.SCREEN_BRIGHTNESS",
            iconRes = R.drawable.ic_flashlight,
            specialAccess = SpecialAccess.WRITE_SETTINGS,
            fields = listOf(
                ActionFieldSpec("level", "Brightness (0-255 or AUTO)", "255", ActionFieldKind.TEXT, "255", supportsWildcards = false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SET_SCREEN_TIMEOUT,
            category = ApiCategory.DEVICE,
            title = "Set Screen Timeout",
            subtitle = "Settings.System.SCREEN_OFF_TIMEOUT",
            iconRes = R.drawable.ic_schedule,
            specialAccess = SpecialAccess.WRITE_SETTINGS,
            fields = listOf(
                ActionFieldSpec("timeout", "Screen Off Timeout", "30s", ActionFieldKind.CHOICE, "30s", listOf("15s", "30s", "1m", "2m", "5m", "10m"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SET_AUTO_ROTATE,
            category = ApiCategory.DEVICE,
            title = "Set Auto-Rotate Screen",
            subtitle = "Settings.System.ACCELEROMETER_ROTATION",
            iconRes = R.drawable.ic_sensors,
            specialAccess = SpecialAccess.WRITE_SETTINGS,
            fields = listOf(
                ActionFieldSpec("mode", "Auto-Rotate", "TOGGLE", ActionFieldKind.CHOICE, "TOGGLE", listOf("ON", "OFF", "TOGGLE"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.OPEN_QUICK_SETTINGS_PANEL,
            category = ApiCategory.SYSTEM,
            title = "Open Quick Settings Panel",
            subtitle = "Settings.Panel (Internet, Volume, NFC, Wi-Fi)",
            iconRes = R.drawable.ic_wifi,
            fields = listOf(
                ActionFieldSpec("panel", "Settings Panel", "INTERNET", ActionFieldKind.CHOICE, "INTERNET", listOf("INTERNET", "VOLUME", "NFC", "WIFI"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.WAKE_SCREEN,
            category = ApiCategory.DEVICE,
            title = "Wake Screen",
            subtitle = "PowerManager (ACQUIRE_CAUSES_WAKEUP)",
            iconRes = R.drawable.ic_bolt
        ),
        ActionApiSpec(
            type = ActionApiType.MEDIA_CONTROL,
            category = ApiCategory.AUDIO,
            title = "Media Playback Control",
            subtitle = "AudioManager.dispatchMediaKeyEvent",
            iconRes = R.drawable.ic_play,
            fields = listOf(
                ActionFieldSpec("command", "Command", "PLAY_PAUSE", ActionFieldKind.CHOICE, "PLAY_PAUSE", listOf("PLAY_PAUSE", "NEXT", "PREVIOUS", "STOP"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SET_CLIPBOARD,
            category = ApiCategory.SYSTEM,
            title = "Copy to Clipboard",
            subtitle = "ClipboardManager.setPrimaryClip",
            iconRes = R.drawable.ic_apps,
            fields = listOf(
                ActionFieldSpec("text", "Clipboard Text", "{maps_link}", ActionFieldKind.MULTILINE, "{maps_link}")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.OPEN_APP,
            category = ApiCategory.SYSTEM,
            title = "Open App",
            subtitle = "PackageManager.getLaunchIntentForPackage",
            iconRes = R.drawable.ic_apps,
            fields = listOf(
                ActionFieldSpec("package_name", "App Package Name", "com.android.settings", ActionFieldKind.TEXT, "com.android.settings")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.OPEN_URL,
            category = ApiCategory.SYSTEM,
            title = "Open URL / Link",
            subtitle = "Intent.ACTION_VIEW",
            iconRes = R.drawable.ic_wifi,
            fields = listOf(
                ActionFieldSpec("url", "URL", "https://maps.google.com/?q={lat},{lng}", ActionFieldKind.TEXT, "https://maps.google.com/?q={lat},{lng}")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.HTTP_WEBHOOK,
            category = ApiCategory.CONNECTIVITY,
            title = "HTTP Webhook Request",
            subtitle = "HttpURLConnection (GET / POST JSON)",
            iconRes = R.drawable.ic_wifi,
            fields = listOf(
                ActionFieldSpec("method", "HTTP Method", "POST", ActionFieldKind.CHOICE, "POST", listOf("POST", "GET"), false),
                ActionFieldSpec("url", "Webhook URL", "https://httpbin.org/post", ActionFieldKind.TEXT, "https://httpbin.org/post"),
                ActionFieldSpec("body", "JSON Payload (for POST)", "{\"sender\":\"{sender}\",\"lat\":\"{lat}\",\"lng\":\"{lng}\",\"battery\":\"{battery}\"}", ActionFieldKind.MULTILINE, "{\"sender\":\"{sender}\",\"lat\":\"{lat}\",\"lng\":\"{lng}\",\"battery\":\"{battery}\"}")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SEND_BROADCAST_INTENT,
            category = ApiCategory.SYSTEM,
            title = "Send Broadcast Intent",
            subtitle = "Context.sendBroadcast()",
            iconRes = R.drawable.ic_bolt,
            fields = listOf(
                ActionFieldSpec("action", "Intent Action", "work.mohitpatel.ifthen.CUSTOM_EVENT", ActionFieldKind.TEXT, "work.mohitpatel.ifthen.CUSTOM_EVENT"),
                ActionFieldSpec("extra_key", "Extra Key", "payload", ActionFieldKind.TEXT, "payload"),
                ActionFieldSpec("extra_value", "Extra Value", "{message}", ActionFieldKind.TEXT, "{message}")
            )
        ),
        ActionApiSpec(
            type = ActionApiType.TOGGLE_SYSTEM_SECURE,
            category = ApiCategory.SYSTEM,
            title = "System Toggle (ADB Secure)",
            subtitle = "Settings.Secure / Settings Panel Fallback",
            iconRes = R.drawable.ic_shield,
            fields = listOf(
                ActionFieldSpec("setting", "System Setting", "LOCATION_HIGH_ACCURACY", ActionFieldKind.CHOICE, "LOCATION_HIGH_ACCURACY", listOf("LOCATION_HIGH_ACCURACY", "OPEN_WIFI_SETTINGS", "OPEN_LOCATION_SETTINGS", "AIRPLANE_MODE_ON", "AIRPLANE_MODE_OFF"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.SET_VARIABLE,
            category = ApiCategory.SYSTEM,
            title = "Set Persistent Variable",
            subtitle = "RuleVariableStore (Cross-Rule State Flag)",
            iconRes = R.drawable.ic_edit,
            fields = listOf(
                ActionFieldSpec("key", "Variable Name", "lost_mode", ActionFieldKind.TEXT, "lost_mode", supportsWildcards = false),
                ActionFieldSpec("value", "Value (leave empty to clear)", "true", ActionFieldKind.TEXT, "true"),
                ActionFieldSpec("trigger_rules", "Trigger matching IF Variable rules", "false", ActionFieldKind.BOOLEAN, "false", listOf("true", "false"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.DELAY_WAIT,
            category = ApiCategory.TIME,
            title = "Delay / Wait",
            subtitle = "Coroutine Delay Between Actions",
            iconRes = R.drawable.ic_schedule,
            fields = listOf(
                ActionFieldSpec("seconds", "Wait Seconds", "3", ActionFieldKind.NUMBER, "3", supportsWildcards = false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.FOR_LOOP,
            category = ApiCategory.TIME,
            title = "FOR Loop (Repeat N Times)",
            subtitle = "Flow Control • Choose how many times THEN actions run",
            iconRes = R.drawable.ic_schedule,
            fields = listOf(
                ActionFieldSpec("times", "How many times to run (1–100)", "3", ActionFieldKind.NUMBER, "3", supportsWildcards = false),
                ActionFieldSpec("delay_sec", "Delay between runs (sec)", "1", ActionFieldKind.NUMBER, "1", supportsWildcards = false),
                ActionFieldSpec("scope", "Loop Scope", "UNTIL_END_FOR", ActionFieldKind.CHOICE, "UNTIL_END_FOR", listOf("UNTIL_END_FOR", "NEXT_ACTION", "PREVIOUS_ACTION"), false)
            )
        ),
        ActionApiSpec(
            type = ActionApiType.END_FOR,
            category = ApiCategory.TIME,
            title = "END FOR (Close Loop Block)",
            subtitle = "Marks end of a FOR Loop block (optional if looping to end)",
            iconRes = R.drawable.ic_check
        )
    )

    fun triggerSpec(type: TriggerApiType): TriggerApiSpec =
        triggerSpecs.first { it.type == type }

    fun actionSpec(type: ActionApiType): ActionApiSpec =
        actionSpecs.first { it.type == type }
}

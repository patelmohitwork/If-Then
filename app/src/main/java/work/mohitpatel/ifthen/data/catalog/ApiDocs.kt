package work.mohitpatel.ifthen.data.catalog

import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.SpecialAccess
import work.mohitpatel.ifthen.data.model.TriggerApiType

data class ApiDocInfo(
    val whatItDoes: String,
    val howItIsCalled: String,
    val howToUse: String
)

object ApiDocs {

    fun forTrigger(spec: TriggerApiSpec): ApiDocInfo {
        val permHint = buildList {
            if (spec.runtimePermissions.isNotEmpty()) {
                add("Permissions: ${spec.runtimePermissions.joinToString { it.substringAfterLast('.') }}")
            }
            if (spec.specialAccess != SpecialAccess.NONE) {
                add("Special Access: ${spec.specialAccess.name.replace('_', ' ')}")
            }
            if (isEmpty()) add("No special permissions required")
        }.joinToString(" • ")

        val base = triggerDocs[spec.type] ?: ApiDocInfo(
            whatItDoes = "Listens for ${spec.title} events from Android.",
            howItIsCalled = "${spec.subtitle} ($permHint)",
            howToUse = "Add to your IF block, set a pattern or threshold, and join multiple conditions with AND / OR."
        )
        return base.copy(howItIsCalled = "${base.howItIsCalled}\n\n$permHint")
    }

    fun forAction(spec: ActionApiSpec): ApiDocInfo {
        val permHint = buildList {
            if (spec.runtimePermissions.isNotEmpty()) {
                add("Permissions: ${spec.runtimePermissions.joinToString { it.substringAfterLast('.') }}")
            }
            if (spec.specialAccess != SpecialAccess.NONE) {
                add("Special Access: ${spec.specialAccess.name.replace('_', ' ')}")
            }
            if (isEmpty()) add("No special permissions required")
        }.joinToString(" • ")

        val base = actionDocs[spec.type] ?: ApiDocInfo(
            whatItDoes = "Runs ${spec.title} on the device.",
            howItIsCalled = "${spec.subtitle} ($permHint)",
            howToUse = "Add to THEN, set fields or dynamic wildcards like {sender} or {maps_link}, and set Repeat Times if needed."
        )
        return base.copy(howItIsCalled = "${base.howItIsCalled}\n\n$permHint")
    }

    private val triggerDocs: Map<TriggerApiType, ApiDocInfo> = mapOf(
        TriggerApiType.SMS_RECEIVED to ApiDocInfo(
            whatItDoes = "Fires whenever an incoming SMS arrives and matches your text pattern and sender filter.",
            howItIsCalled = "Event-driven BroadcastReceiver (Telephony.Sms.Intents.SMS_RECEIVED_ACTION) — wakes only when an SMS arrives (no persistent service while idle).",
            howToUse = "Set Message Pattern to *LOST* (wildcard) and Sender Filter to * (any device). Enable Trigger Password in Security so strangers cannot trigger it. Populates {sender} and {message}."
        ),
        TriggerApiType.PHONE_CALL_INCOMING to ApiDocInfo(
            whatItDoes = "Detects incoming call states (RINGING, OFFHOOK, IDLE) and matches caller phone numbers.",
            howItIsCalled = "BroadcastReceiver on TelephonyManager.ACTION_PHONE_STATE_CHANGED (also supports on-demand AND state checks).",
            howToUse = "Use Caller Pattern like +91* or * and pick RINGING. Pair with THEN -> End Call or Send SMS."
        ),
        TriggerApiType.NOTIFICATION_RECEIVED to ApiDocInfo(
            whatItDoes = "Reads incoming notifications from any app (WhatsApp, Gmail, Messages, etc.) and matches title/body text.",
            howItIsCalled = "System-bound IfThenNotificationListenerService.onNotificationPosted (bound only when a notification rule is enabled).",
            howToUse = "Set Text Pattern to *urgent* or *OTP* and App Package Filter to *whatsapp* or *. Populates {title}, {message}, {package}."
        ),
        TriggerApiType.NOTIFICATION_REMOVED to ApiDocInfo(
            whatItDoes = "Fires when a matching notification is dismissed by the user or system.",
            howItIsCalled = "System-bound IfThenNotificationListenerService.onNotificationRemoved.",
            howToUse = "Filter by App Package (* for all) and text pattern to log or react when alerts are cleared."
        ),
        TriggerApiType.BATTERY_LEVEL to ApiDocInfo(
            whatItDoes = "Triggers when battery percentage crosses a threshold (<, <=, ==, >=, >). Also works as a live AND check with 0 extra listeners.",
            howItIsCalled = "BatteryManager / Intent.ACTION_BATTERY_CHANGED + ACTION_BATTERY_LOW.",
            howToUse = "Example: IF SMS *LOST* AND Battery <= 20, or IF Battery <= 5 AND Discharging -> Fetch Location + Send SMS."
        ),
        TriggerApiType.CHARGING_STATE to ApiDocInfo(
            whatItDoes = "Triggers when charger is plugged/unplugged (CHARGING, DISCHARGING, AC, USB, WIRELESS).",
            howItIsCalled = "Manifest BroadcastReceiver on ACTION_POWER_CONNECTED / DISCONNECTED + live BatteryManager state check.",
            howToUse = "Pair with Time Window using AND (e.g. Night 23:00–07:00 AND Charging -> Set DND)."
        ),
        TriggerApiType.SCREEN_STATE to ApiDocInfo(
            whatItDoes = "Detects SCREEN_ON, SCREEN_OFF, UNLOCKED, or LOCKED states.",
            howItIsCalled = "Dynamic BroadcastReceiver in EngineForegroundService (or live PowerManager/KeyguardManager check inside AND rules).",
            howToUse = "Use SCREEN_OFF in an AND condition so alerts only fire when the screen is off."
        ),
        TriggerApiType.HEADSET_PLUG to ApiDocInfo(
            whatItDoes = "Triggers when wired headphones or USB audio headset are connected or disconnected.",
            howItIsCalled = "AudioManager.ACTION_HEADSET_PLUG + live AudioManager output device check.",
            howToUse = "Pick CONNECTED -> THEN Open App (Spotify) AND Set Volume."
        ),
        TriggerApiType.USB_DEVICE_ATTACHED to ApiDocInfo(
            whatItDoes = "Triggers when a USB OTG device or accessory is plugged into the phone.",
            howItIsCalled = "Manifest BroadcastReceiver on UsbManager.ACTION_USB_DEVICE_ATTACHED.",
            howToUse = "Leave pattern * for any USB device or filter by product name."
        ),
        TriggerApiType.DND_STATE_CHANGED to ApiDocInfo(
            whatItDoes = "Fires when Do Not Disturb turns ON or OFF.",
            howItIsCalled = "NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED + live interruption filter check.",
            howToUse = "Pick DND_ON or DND_OFF."
        ),
        TriggerApiType.BOOT_COMPLETED to ApiDocInfo(
            whatItDoes = "Runs once right after the phone finishes booting up.",
            howItIsCalled = "Manifest BootReceiver on Intent.ACTION_BOOT_COMPLETED (Android 15/16 compliant).",
            howToUse = "Great for checking SIM state or posting a startup confirmation."
        ),
        TriggerApiType.SIM_STATE_CHANGED to ApiDocInfo(
            whatItDoes = "Detects SIM card removal/changes (ABSENT, READY, PIN_REQUIRED).",
            howItIsCalled = "BroadcastReceiver on android.intent.action.SIM_STATE_CHANGED + TelephonyManager.simState.",
            howToUse = "Use ABSENT to detect if a SIM card is pulled out."
        ),
        TriggerApiType.SIM_SWAPPED to ApiDocInfo(
            whatItDoes = "Fires automatically on reboot or SIM reload if a different SIM card is inserted compared to your salted SHA-256 baseline fingerprint.",
            howItIsCalled = "SubscriptionManager active subscription ID + carrier + MCC/MNC fingerprint checked in BootReceiver & PowerBatteryReceiver.",
            howToUse = "Keep pattern as * and pair with THEN -> Fetch Location + Lock Screen + Send SMS to your trusted emergency contact."
        ),
        TriggerApiType.WIFI_STATE to ApiDocInfo(
            whatItDoes = "Triggers on Wi-Fi or cellular connectivity changes (CONNECTED, DISCONNECTED, WIFI_CONNECTED, MOBILE_CONNECTED).",
            howItIsCalled = "ConnectivityManager NetworkCapabilities check + ConnectivityReceiver.",
            howToUse = "Use WIFI_CONNECTED or DISCONNECTED in AND/OR rules (e.g. HTTP Webhook OR Send SMS fallback)."
        ),
        TriggerApiType.BLUETOOTH_DEVICE to ApiDocInfo(
            whatItDoes = "Triggers when a Bluetooth device (car stereo, earbuds, watch) connects or disconnects.",
            howItIsCalled = "BroadcastReceiver on BluetoothDevice.ACTION_ACL_CONNECTED / DISCONNECTED.",
            howToUse = "Set Device Name pattern like *Car* and State CONNECTED -> Open Maps."
        ),
        TriggerApiType.AIRPLANE_MODE to ApiDocInfo(
            whatItDoes = "Detects Airplane Mode turned ON or OFF.",
            howItIsCalled = "Intent.ACTION_AIRPLANE_MODE_CHANGED + Settings.Global.AIRPLANE_MODE_ON.",
            howToUse = "Pick ON or OFF."
        ),
        TriggerApiType.SENSOR_SHAKE to ApiDocInfo(
            whatItDoes = "Triggers when you shake the phone above a G-force threshold (default 2.4G).",
            howItIsCalled = "SensorManager (TYPE_ACCELEROMETER) inside EngineForegroundService while this rule is enabled.",
            howToUse = "Set G-force to 2.4 -> THEN Flashlight TOGGLE."
        ),
        TriggerApiType.SENSOR_PROXIMITY to ApiDocInfo(
            whatItDoes = "Triggers when an object/pocket covers the proximity sensor (NEAR / FAR).",
            howItIsCalled = "SensorManager (TYPE_PROXIMITY) inside EngineForegroundService.",
            howToUse = "Pick NEAR or FAR."
        ),
        TriggerApiType.SENSOR_LIGHT to ApiDocInfo(
            whatItDoes = "Triggers when ambient brightness drops below or rises above a Lux threshold.",
            howItIsCalled = "SensorManager (TYPE_LIGHT) inside EngineForegroundService.",
            howToUse = "Use < 15 lux for dark room automation."
        ),
        TriggerApiType.SENSOR_ORIENTATION_FLIP to ApiDocInfo(
            whatItDoes = "Detects flipping the phone FACE_DOWN or FACE_UP on a table.",
            howItIsCalled = "SensorManager gravity Z-axis monitoring.",
            howToUse = "Pick FACE_DOWN -> THEN Set DND Mode."
        ),
        TriggerApiType.LOCATION_GEOFENCE to ApiDocInfo(
            whatItDoes = "Triggers on ENTER or EXIT of a circular radius around lat,lng coordinates.",
            howItIsCalled = "Passive low-power LocationManager listener + Haversine distance check.",
            howToUse = "Enter coordinates as 23.8000,72.4000 and Radius in meters (e.g. 250)."
        ),
        TriggerApiType.TIME_SCHEDULE to ApiDocInfo(
            whatItDoes = "Triggers at an exact daily time (24h HH:mm).",
            howItIsCalled = "AlarmManager.setExactAndAllowWhileIdle (event-driven wake; no persistent service).",
            howToUse = "Set HH:mm like 22:30 -> THEN Set Ringer Mode SILENT."
        ),
        TriggerApiType.TIME_WINDOW to ApiDocInfo(
            whatItDoes = "Evaluates whether current time is between Start and End (supports overnight like 23:00 to 07:00).",
            howItIsCalled = "On-demand Calendar time check inside AND/OR chains (no extra background service).",
            howToUse = "Pair with another IF trigger using AND."
        ),
        TriggerApiType.DATE_WEEKDAY_MONTH to ApiDocInfo(
            whatItDoes = "Matches days of the week (Weekday dropdown checkboxes for Mon–Fri, Sat–Sun, or custom days), specific months (Month dropdown checkboxes for Jan–Dec, Q1–Q4, or 1–12), monthly day numbers (1–31 or LAST), recurring calendar dates (MM-dd like 12-25), or exact dates (yyyy-MM-dd).",
            howItIsCalled = "On-demand java.time.LocalDate check inside AND/OR rules, or scheduled once daily at Check Time when used standalone via AlarmManager.",
            howToUse = "Pick WEEKDAY or MONTH and use the dropdown checkboxes, or pick DATE / DAY_OF_MONTH. Pair with Exact Scheduled Time using AND for scheduled day/month rules!"
        ),
        TriggerApiType.APP_OPENED to ApiDocInfo(
            whatItDoes = "Triggers when a specific app package moves to the foreground.",
            howItIsCalled = "IfThenAccessibilityService (TYPE_WINDOW_STATE_CHANGED).",
            howToUse = "Enter package wildcard like *youtube* or com.whatsapp (or tap Pick Installed App)."
        ),
        TriggerApiType.NFC_TAG to ApiDocInfo(
            whatItDoes = "Triggers instantly when you tap any NFC sticker or card (e.g., bedside tag -> DND + dim screen, car tag -> Open Maps + Media).",
            howItIsCalled = "OS-dispatched NfcTriggerActivity enabled ONLY while at least one NFC rule is active (no background service when idle).",
            howToUse = "Leave pattern as * for any tag, tap once to see the Tag UID hex in Execution Logs, or write a text keyword like bedside/car onto an NDEF sticker."
        ),
        TriggerApiType.IF_VARIABLE to ApiDocInfo(
            whatItDoes = "Checks or reacts to a cross-rule persistent variable (e.g., lost_mode == true) stored in SQLite.",
            howItIsCalled = "Live SQLite lookup in ConditionStateChecker during AND/OR rules, or reactive dispatch when SET_VARIABLE updates it (no persistent service).",
            howToUse = "Set Variable Name to lost_mode and Expected Value to true, then pair with Battery <= 15 using AND. Read inside actions with {var:lost_mode}."
        ),
        TriggerApiType.CUSTOM_BROADCAST to ApiDocInfo(
            whatItDoes = "Listens for any custom Android broadcast Intent action string.",
            howItIsCalled = "Dynamic BroadcastReceiver registered for your custom action.",
            howToUse = "Enter the Intent Action (e.g. com.example.ALERT) and optional extra payload filter."
        )
    )

    private val actionDocs: Map<ActionApiType, ApiDocInfo> = mapOf(
        ActionApiType.FETCH_LOCATION to ApiDocInfo(
            whatItDoes = "Gets the device location using GPS + Network first, falling back to 3-Tower Cell Triangulation (UnwiredLabs + local SQLite cell cache) if GPS fails.",
            howItIsCalled = "LocationManager (GPS/Network) -> CellTowerTriangulator (TelephonyManager + UnwiredLabs v2 / local cell_towers SQLite).",
            howToUse = "Put this BEFORE Send SMS or Webhook in THEN. It fills {lat}, {lng}, {accuracy}, {maps_link}, {location_source}, {cell_towers}, {tower_count}."
        ),
        ActionApiType.FLASHLIGHT_CONTROL to ApiDocInfo(
            whatItDoes = "Controls the rear camera LED flash (ON, OFF, TOGGLE, rapid STROBE, or SOS blink).",
            howItIsCalled = "CameraManager.setTorchMode() (runs STROBE/SOS asynchronously so later THEN actions run immediately).",
            howToUse = "Choose STROBE and 15 seconds for lost-device visibility, or TOGGLE for a shake shortcut."
        ),
        ActionApiType.LOCK_SCREEN to ApiDocInfo(
            whatItDoes = "Locks the device screen immediately and requires PIN/biometric to unlock.",
            howItIsCalled = "DevicePolicyManager.lockNow() (Device Admin), falling back to Accessibility GLOBAL_ACTION_LOCK_SCREEN.",
            howToUse = "Enable Device Admin in Permissions Hub. No parameters needed."
        ),
        ActionApiType.SET_ALL_VOLUMES_MAX to ApiDocInfo(
            whatItDoes = "Sets Ring, Media, Alarm, Notification, and System volumes (or a single stream) to 100% or a chosen %, optionally clearing Silent/DND.",
            howItIsCalled = "AudioManager.setStreamVolume() + NotificationManager.setInterruptionFilter(INTERRUPTION_FILTER_ALL).",
            howToUse = "Pick ALL, 100%, and Clear DND = true so lost-device alerts ring loudly even if the phone was on silent."
        ),
        ActionApiType.PLAY_ALARM_SIREN to ApiDocInfo(
            whatItDoes = "Plays the alarm siren at full Alarm volume and optionally pins Alarm volume to max every 500ms so a finder cannot mute it.",
            howItIsCalled = "MediaPlayer on AudioAttributes.USAGE_ALARM inside a non-blocking alert coroutine.",
            howToUse = "Set Duration (e.g. 15s) and Pin Alarm Volume Max = true."
        ),
        ActionApiType.PLAY_MUSIC_ALARM to ApiDocInfo(
            whatItDoes = "Plays any music file or ringtone you pick from your phone through the Android Alarm audio channel (works even on Silent/DND and includes a Stop Alarm notification action).",
            howItIsCalled = "Storage Access Framework (persisted audio/* URI) + MediaPlayer(USAGE_ALARM) inside ActionExecutionService.",
            howToUse = "Tap Choose Music File (or System Alarm Sound), set Duration (5–300s), Volume %, and Loop. Great with Time Schedule for morning wake-up music or NFC/SMS alarms!"
        ),
        ActionApiType.SHOW_LOST_SCREEN to ApiDocInfo(
            whatItDoes = "Displays a full-screen white/red LOST DEVICE ALERT banner over the lock screen with your callback contact and Silence button.",
            howItIsCalled = "Launches LostAlertActivity via high-priority fullScreenIntent notification (protected by App PIN if enabled).",
            howToUse = "Use {sender} in Callback Number so whoever finds the phone sees the number to call back."
        ),
        ActionApiType.SEND_SMS to ApiDocInfo(
            whatItDoes = "Sends an SMS (auto-splitting long messages into multipart SMS) with full dynamic wildcard substitution.",
            howItIsCalled = "SmsManager.sendTextMessage / sendMultipartTextMessage (with 60s echo-loop protection).",
            howToUse = "Set Recipient to {sender} to reply automatically to whoever texted you, and Body to: Lost! {maps_link} ({location_source}) Bat: {battery}%."
        ),
        ActionApiType.POST_NOTIFICATION to ApiDocInfo(
            whatItDoes = "Posts a high-priority local notification banner with dynamic wildcards.",
            howItIsCalled = "NotificationManager.notify() on channel ifthen_alerts.",
            howToUse = "Great as an OR fallback if Send SMS has no number or fails."
        ),
        ActionApiType.TEXT_TO_SPEECH to ApiDocInfo(
            whatItDoes = "Speaks custom text aloud through the phone speaker and releases TTS memory right after speaking.",
            howItIsCalled = "android.speech.tts.TextToSpeech (shut down immediately on utterance completion).",
            howToUse = "Write a message like: Attention, this device is lost. Battery {battery} percent."
        ),
        ActionApiType.END_CALL to ApiDocInfo(
            whatItDoes = "Rejects or hangs up the current active/ringing phone call.",
            howItIsCalled = "TelecomManager.endCall() (Android 9+).",
            howToUse = "Pair with IF Phone Call State (RINGING) for spam/number blocking."
        ),
        ActionApiType.SET_RINGER_MODE to ApiDocInfo(
            whatItDoes = "Switches ringer between NORMAL, VIBRATE, and SILENT.",
            howItIsCalled = "AudioManager.setRingerMode().",
            howToUse = "Requires Do Not Disturb Policy Access for SILENT/NORMAL transitions."
        ),
        ActionApiType.SET_DND_MODE to ApiDocInfo(
            whatItDoes = "Sets Do Not Disturb interruption filter (ALL, PRIORITY, ALARMS, NONE).",
            howItIsCalled = "NotificationManager.setInterruptionFilter().",
            howToUse = "Grant Do Not Disturb Policy Access in Permissions Hub."
        ),
        ActionApiType.VIBRATE_PATTERN to ApiDocInfo(
            whatItDoes = "Vibrates the phone in SINGLE, DOUBLE, or SOS Morse pattern.",
            howItIsCalled = "VibratorManager / Vibrator.vibrate(VibrationEffect).",
            howToUse = "Combine with Repeat Option (Times = 3) for repeated pulses."
        ),
        ActionApiType.SET_BRIGHTNESS to ApiDocInfo(
            whatItDoes = "Sets screen brightness (0–255) or AUTO mode.",
            howItIsCalled = "Settings.System.SCREEN_BRIGHTNESS (requires Modify System Settings).",
            howToUse = "Use 255 for full brightness or AUTO."
        ),
        ActionApiType.SET_SCREEN_TIMEOUT to ApiDocInfo(
            whatItDoes = "Changes how quickly the display sleeps (15s, 30s, 1m, 2m, 5m, or 10m).",
            howItIsCalled = "Settings.System.SCREEN_OFF_TIMEOUT (requires Modify System Settings).",
            howToUse = "Grant Modify System Settings in Permissions Hub, then choose your desired timeout (e.g. 5m while reading)."
        ),
        ActionApiType.SET_AUTO_ROTATE to ApiDocInfo(
            whatItDoes = "Turns screen auto-rotation ON, OFF, or TOGGLEs the current setting.",
            howItIsCalled = "Settings.System.ACCELEROMETER_ROTATION (requires Modify System Settings).",
            howToUse = "Pair with App Opened (e.g. YouTube -> Auto-Rotate ON, Home -> Auto-Rotate OFF)."
        ),
        ActionApiType.OPEN_QUICK_SETTINGS_PANEL to ApiDocInfo(
            whatItDoes = "Pops up Android's floating bottom Settings Panel (Internet/Mobile Data, Volume Sliders, NFC, or Wi-Fi) directly over your current app.",
            howItIsCalled = "android.provider.Settings.Panel (Android 10+; falls back to standard Settings screens on Android 8–9).",
            howToUse = "Pick INTERNET, VOLUME, NFC, or WIFI with no special permissions required."
        ),
        ActionApiType.WAKE_SCREEN to ApiDocInfo(
            whatItDoes = "Wakes the phone display briefly for 5 seconds.",
            howItIsCalled = "PowerManager WakeLock (ACQUIRE_CAUSES_WAKEUP).",
            howToUse = "No parameters needed."
        ),
        ActionApiType.MEDIA_CONTROL to ApiDocInfo(
            whatItDoes = "Sends media playback keys (PLAY_PAUSE, NEXT, PREVIOUS, STOP) to your active music/video player.",
            howItIsCalled = "AudioManager.dispatchMediaKeyEvent(KeyEvent).",
            howToUse = "Pair with Headset Plug or Shake triggers."
        ),
        ActionApiType.SET_CLIPBOARD to ApiDocInfo(
            whatItDoes = "Copies resolved text (e.g. {maps_link}) to the system clipboard.",
            howItIsCalled = "ClipboardManager.setPrimaryClip().",
            howToUse = "Supports all wildcards."
        ),
        ActionApiType.OPEN_APP to ApiDocInfo(
            whatItDoes = "Launches any installed app by its Android package name.",
            howItIsCalled = "PackageManager.getLaunchIntentForPackage(pkg).",
            howToUse = "Enter package name like com.google.android.apps.maps."
        ),
        ActionApiType.OPEN_URL to ApiDocInfo(
            whatItDoes = "Opens a web URL or deep link in the default browser/app.",
            howItIsCalled = "Intent(Intent.ACTION_VIEW, Uri.parse(url)).",
            howToUse = "Supports wildcards like https://maps.google.com/?q={lat},{lng}."
        ),
        ActionApiType.HTTP_WEBHOOK to ApiDocInfo(
            whatItDoes = "Sends a lightweight GET or POST JSON request to your server/webhook (no heavy HTTP library RAM).",
            howItIsCalled = "java.net.HttpURLConnection on Dispatchers.IO.",
            howToUse = "Put Send SMS right after this with OR (Fallback) so if internet is off, SMS still fires!"
        ),
        ActionApiType.SEND_BROADCAST_INTENT to ApiDocInfo(
            whatItDoes = "Broadcasts a custom Android Intent action + payload string to other apps or rules.",
            howItIsCalled = "Context.sendBroadcast(Intent).",
            howToUse = "Set Action string and Extra Key/Value (supports wildcards)."
        ),
        ActionApiType.TOGGLE_SYSTEM_SECURE to ApiDocInfo(
            whatItDoes = "Silently enables High-Accuracy Location or toggles Airplane Mode when WRITE_SECURE_SETTINGS is granted (or opens Settings panel otherwise).",
            howItIsCalled = "Settings.Secure / Settings.Global via WRITE_SECURE_SETTINGS (grantable on same device via Termux ADB guide).",
            howToUse = "Grant WRITE_SECURE_SETTINGS once in Permissions -> Same-Device ADB Setup, then select LOCATION_HIGH_ACCURACY."
        ),
        ActionApiType.SET_VARIABLE to ApiDocInfo(
            whatItDoes = "Saves a persistent key-value variable (or clears it when empty) across rules and reboots.",
            howItIsCalled = "RuleVariableStore (SQLite rule_variables table). Optionally fires IF_VARIABLE rules when toggled ON.",
            howToUse = "Set Name = lost_mode and Value = true in your Lost SMS rule, then check IF Variable(lost_mode == true) in other rules or use {var:lost_mode}."
        ),
        ActionApiType.DELAY_WAIT to ApiDocInfo(
            whatItDoes = "Pauses execution for N seconds before running the next THEN action.",
            howItIsCalled = "Non-blocking Kotlin coroutine delay().",
            howToUse = "Wait 1–120 seconds between steps."
        ),
        ActionApiType.FOR_LOOP to ApiDocInfo(
            whatItDoes = "Repeats THEN actions a chosen number of times (1–100) with an optional delay between runs.",
            howItIsCalled = "ActionChainExecutor loop engine exposing {loop_index} and {loop_count} wildcards.",
            howToUse = "Set Times (e.g. 3), Delay (e.g. 2s), and Scope (UNTIL_END_FOR loops all steps until END FOR or end of list; NEXT_ACTION loops just the next step)."
        ),
        ActionApiType.END_FOR to ApiDocInfo(
            whatItDoes = "Closes a FOR Loop block so actions placed after END FOR run only once after the loop finishes.",
            howItIsCalled = "Loop delimiter inside ActionChainExecutor.",
            howToUse = "Place below the actions you want inside your FOR loop (optional if looping to the end)."
        )
    )
}

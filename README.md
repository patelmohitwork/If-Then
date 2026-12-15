# If-Then

**If-Then** (`work.mohitpatel.ifthen`) is an ultra-low-RAM, pure-white Material 3 Android automation app built with an event-driven architecture (`IF` triggers → `THEN` actions), compound `AND`/`OR` Boolean logic, wildcards, anti-theft recovery, and zero developer servers.

## Features

- **28 Triggers (`IF`) Across 10 Categories**:
  - **Messages & Calls**: SMS received, incoming phone calls, notification posted / dismissed (with installed app picker).
  - **Device & Hardware**: Battery level, charging state, power connected / disconnected, USB attached, screen on / off / unlocked, headset plug, Do Not Disturb changes, device boot, SIM state & SIM swap detection (`SimSwapDetector`).
  - **Connectivity & Location**: Wi-Fi / network state, Bluetooth device connect / disconnect, Airplane Mode, GPS Geofence (with 1-tap current location fill), continuous sensors (Shake, Proximity, Light, Flip), and NFC tag taps.
  - **Time & Logic**: Exact scheduled time, time window, Date / Weekday / Month (with collapsible Weekday `MON–SUN` and Month `JAN–DEC` dropdown checkboxes), foreground app launch, persistent `{var:key}` checks, custom broadcasts, Quick Settings tile, and 1-tap home-screen rule widgets.
- **30 Actions (`THEN`) & Control Flow**:
  - Fetch Location, Flashlight / Strobe / SOS, Lock Screen, Maximize All Volumes + Override DND, Anti-Silence Alarm Siren, Play Music / Ringtone as Alarm, Full-Screen Lost-Device Alert, Send SMS, Post Notification, Text-to-Speech (TTS), Reject Call, Ringer Mode / DND, Vibrate, Brightness, Screen Timeout, Auto-Rotate, Open Quick Settings Panels, Wake Screen, Media Controls, Clipboard Copy, Open App / URL, HTTP Webhook (`HttpURLConnection`), Send Broadcast, Secure System Toggle (`WRITE_SECURE_SETTINGS`), Set Persistent Variable, Delay, and `FOR_LOOP` / `END_FOR` loops (`1–100` repeat count).
- **Boolean Chaining & Wildcards**:
  - Combine multiple `IF` conditions and `THEN` actions with `AND` / `OR` (`OR` in `THEN` executes as a fallback when the previous step fails).
  - Supports `*` / `?` wildcard matching with `{capture_1}`–`{capture_5}` and dynamic variables such as `{sender}`, `{sender_name}`, `{message}`, `{lat}`, `{lng}`, `{accuracy}`, `{maps_link}`, `{location_source}`, `{cell_towers}`, `{tower_count}`, `{battery}`, `{wifi_ssid}`, `{storage_free}`, `{uptime}`, `{device_model}`, `{network}`, and `{var:key}`.
- **Event-Driven Background Engine (0 Persistent Services While Idle)**:
  - Event-driven triggers rely on OS-dispatched receivers, `AlarmManager`, Notification Listener, Accessibility, Quick Settings Tile, and Home-Screen Shortcuts—keeping foreground services stopped while idle (`EngineCoordinator` dynamically enables/disables manifest components).
  - `EngineForegroundService` runs only when continuous sensor/geofence rules or Persistent Mode are enabled.
- **Lost-Device Recovery & 3-Tower Cell Fallback**:
  - Tries GPS / Network location first, then falls back to `CellTowerTriangulator` using an offline local `cell_towers` SQLite cache, optional OpenCelliD CSV import, passive GPS-to-cell learning (`CellLearningWorker`), or optional UnwiredLabs v2 lookup using a user-provided personal API token.
- **Privacy, Zero-Server Guarantee & Security**:
  - **Zero Developer Servers & Zero Bundled API Tokens**: Includes a first-launch and on-demand **Zero-Server & Privacy Warning** screen (`PrivacyNoticeActivity`). No developer server, analytics, ad SDK, or bundled API token exists in this app—all rules, logs, Keystore-protected secrets, variables, and cell caches remain locally on your device.
  - Supports Trigger Passwords for incoming SMS/notifications/broadcasts, App Lock PIN & Biometric unlock, Running Rule Stop Popup (`StopRulePopupActivity`), up to 3 Trusted Contacts, JSON rule backup export/import, and a built-in same-device Termux Wireless Debugging ADB guide for granting `WRITE_SECURE_SETTINGS` without a PC or root.

## Tech Stack

- **Language & Build**: Kotlin, Android Gradle Plugin `9.4.1`, Gradle `9.8.2`, JVM 17 bytecode target
- **Android SDK**: `minSdk = 26` (Android 8.0), `targetSdk = 36`, `compileSdk = 36`
- **UI**: Pure White Material 3 Light (`AppCompatDelegate.MODE_NIGHT_NO`), XML Views, `ViewBinding`, `RecyclerView`
- **Persistence & Networking**: Raw `SQLiteOpenHelper` (`WAL`, `DB_VERSION = 3`), `SharedPreferences` + Android Keystore (`AES/GCM/NoPadding`), and `java.net.HttpURLConnection`

## Build & Test

### Windows (PowerShell)
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

### macOS / Linux
```bash
./gradlew testDebugUnitTest assembleDebug
```

- **Debug APK Output**: `app/build/outputs/apk/debug/app-debug.apk`
- **Unit Tests**: **11** JVM test suites (**25** tests) under `app/src/test/java/work/mohitpatel/ifthen/`
- **Developer Guide**: See [handof.md](./handof.md) for architecture details and contributor guidelines.

## License & Free Guarantee
**If-Then** is and will always remain **100% free to use**—no paywalls, no subscriptions, ever.  
You are welcome to contribute via Pull Requests. If you host or fork this project, you must display a clickable link to `https://github.com/patelmohitwork/If-Then` on your app's main screen. See [LICENSE](./LICENSE) for full terms.

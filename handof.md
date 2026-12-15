# Developer & AI Agent Handoff Guide — **If Then** (`work.mohitpatel.ifthen`)

> **Audience**: Software engineers and AI coding agents maintaining, debugging, or extending the **If Then** Android automation application.
> **Rule of Thumb**: Preserve the **low-overhead event-driven architecture (0 persistent foreground services when idle)**, the **Pure White Material 3 Light UI**, **Android 8–16 (`minSdk = 26`, `targetSdk = 36`) compatibility**, and the **`ApiCatalog` ↔ `ApiDocs` 1:1 test contract**.

---

## 1. Project Identity, Toolchain & Build Gotchas

| Property | Value | Source |
| :--- | :--- | :--- |
| **App Display Name** | `If Then` | [strings.xml](file:///a:/if-then/app/src/main/res/values/strings.xml) |
| **Application ID & Namespace** | `work.mohitpatel.ifthen` | [app/build.gradle.kts](file:///a:/if-then/app/build.gradle.kts) |
| **SDK Levels** | `minSdk = 26` (Android 8.0), `targetSdk = 36`, `compileSdk = 36` | [app/build.gradle.kts](file:///a:/if-then/app/build.gradle.kts) |
| **Gradle & AGP** | Gradle `9.8.2`, Android Gradle Plugin `9.4.1` (built-in Kotlin) | [gradle-wrapper.properties](file:///a:/if-then/gradle/wrapper/gradle-wrapper.properties), [libs.versions.toml](file:///a:/if-then/gradle/libs.versions.toml) |
| **JVM Target** | `JavaVersion.VERSION_17`, Kotlin `JvmTarget.JVM_17` | [app/build.gradle.kts](file:///a:/if-then/app/build.gradle.kts) |
| **UI Stack** | XML Views, `ViewBinding`, `RecyclerView`, Material 3 `1.12.0` (no Compose) | [app/build.gradle.kts](file:///a:/if-then/app/build.gradle.kts) |
| **Persistence** | Raw `SQLiteOpenHelper` (`WAL` enabled, `DB_VERSION = 3`) + `SharedPreferences` (no Room) | [IfThenDatabaseHelper.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/db/IfThenDatabaseHelper.kt) |
| **Networking** | `java.net.HttpURLConnection` (no OkHttp/Retrofit) | [ActionRunner.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/ActionRunner.kt), [CellTowerTriangulator.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/CellTowerTriangulator.kt) |

### Critical Build Constraints
1. **AGP `9.4.1` Built-In Kotlin**: Do **not** apply `org.jetbrains.kotlin.android` in [build.gradle.kts](file:///a:/if-then/build.gradle.kts) or [app/build.gradle.kts](file:///a:/if-then/app/build.gradle.kts). Kotlin compilation uses AGP's built-in support configured via `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }`.
2. **Do Not Use `jvmToolchain(17)`**: The build host runs on Android Studio JBR (Java 25) without a separate JDK 17 toolchain download. Setting `jvmToolchain(17)` will break Gradle builds; keep `compileOptions` and `compilerOptions.jvmTarget` pinned to `17` instead.
3. **Package Naming Rule**: Android `applicationId` and Java/Kotlin package names forbid hyphens (`-`). Keep `work.mohitpatel.ifthen` (do not reintroduce `com.ifthen.app` or hyphens).
4. **Zero Bundled API Tokens**: Do **not** read `UNWIRED_LABS_TOKEN` from `local.properties`, compile tokens into `BuildConfig`, or hardcode secret tokens in Kotlin/Markdown files. `AppSecurityManager.cellApiToken` defaults to empty (`""`) so 3-tower lookup stays 100% offline unless a user manually enters their own token in `PermissionsActivity`.

---

## 2. Core Architectural Principles (Non-Negotiable)

1. **Zero Idle Foreground Service When Event-Driven**:
   - Event-driven triggers (`SMS_RECEIVED`, `PHONE_CALL_INCOMING`, `CHARGING_STATE`, `POWER_*`, `BOOT_COMPLETED`, `SIM_STATE_CHANGED`, `SIM_SWAPPED`, `WIFI_STATE`, `BLUETOOTH_DEVICE`, `TIME_SCHEDULE`, `NOTIFICATION_*`, `APP_OPENED`, `NFC_TAG`, `IF_VARIABLE`, `IfThenTileService`, Home-Screen Widget) rely solely on OS-dispatched intents/receivers/system-bound services.
   - `EngineForegroundService` runs **only** when at least one enabled rule needs a continuous listener (`requiresContinuousService = true`) or the user enables **Persistent Anti-Kill Mode** (`AppSecurityManager.isPersistentMode`).
   - Manifest components are dynamically enabled/disabled via `PackageManager.setComponentEnabledSetting(..., DONT_KILL_APP)` inside [EngineCoordinator.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/EngineCoordinator.kt).
2. **Android 14–16 Boot & Background Execution Rules**:
   - `BootReceiver` **never** starts a foreground service directly from `BOOT_COMPLETED` (`fromBoot = true` skips `EngineForegroundService.startOrUpdate(...)` and enqueues `RuleFallbackWorker` via `WorkManager` instead).
   - Long/background-restricted emergency actions (`FETCH_LOCATION`, `FLASHLIGHT_CONTROL`, `PLAY_ALARM_SIREN`, `PLAY_MUSIC_ALARM`, `SHOW_LOST_SCREEN`) attempt promotion via `ActionExecutionService.tryStartForExecution(...)` and cleanly fall back to coroutine execution (guarded by `goAsync()` where triggered from a `BroadcastReceiver`) if background FGS launch is denied by OS/OEM battery policy.
3. **Pure White Material 3 Light Theme**:
   - Enforced globally in [IfThenApp.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/IfThenApp.kt) via `AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)`.
   - All screens use [colors.xml](file:///a:/if-then/app/src/main/res/values/colors.xml) (`surface_white = #FFFFFF`, `surface_subtle = #F8FAFC`), [EdgeToEdgeHelper.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/EdgeToEdgeHelper.kt), and `RecyclerView` lists/adapters.
4. **Text-Free Enlarged Brand Icons**:
   - Launcher and brand icons ([ic_launcher_foreground.png](file:///a:/if-then/app/src/main/res/drawable-xxxhdpi/ic_launcher_foreground.png), [ic_brand_logo.png](file:///a:/if-then/app/src/main/res/drawable-nodpi/ic_brand_logo.png), [ic_brand_mark.png](file:///a:/if-then/app/src/main/res/drawable-nodpi/ic_brand_mark.png), `mipmap-*/ic_launcher*.png`) render only the infinity-arrow mark (with `"If-Then"` text removed). Keep the symbol centered inside the adaptive safe zone (~65% width on `432x432`).

---

## 3. Codebase Map

Root source directory: `app/src/main/java/work/mohitpatel/ifthen/`

### Application Root & DI Graph
- [IfThenApp.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/IfThenApp.kt): Lazy singletons (`dbHelper`, `securityManager`, `towerStore`, `variableStore`, `activeIndex`, `stateChecker`, `coordinator`, `repository`, `triangulator`, `actionRunner`, `evaluator`). Also wires `actionRunner.onVariableUpdated` to emit `TriggerApiType.IF_VARIABLE` events and calls `RuleShortcutWidgetProvider.refreshAllWidgets(this)` on repository mutations.

### `data/` — Persistence, Models, Security & Catalog
- [model/RuleModels.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/model/RuleModels.kt):
  - Enums: `LogicalOp` (`AND`, `OR`), `MatchMode` (11 modes: `WILDCARD`, `CONTAINS`, `EXACT`, `STARTS_WITH`, `REGEX`, `NUMERIC_*`, `ANY`), `ApiCategory` (10), `SpecialAccess` (8), `TriggerApiType` (**28** triggers), `ActionApiType` (**30** actions).
  - Data classes: `TriggerCondition`, `ActionStep` (includes `repeatCount`, `repeatDelaySec`, `joinOpWithPrevious`), `Rule` (includes `cooldownSec`, `requireTriggerPassword`, `lastTriggeredAt`), `ExecutionLog`.
  - `RuleJsonSerializer`: JSON serialization for DB columns and JSON backup (`schemaVersion = 1`).
- [db/IfThenDatabaseHelper.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/db/IfThenDatabaseHelper.kt): SQLite WAL (`ifthen.db`, `DB_VERSION = 3`).
- [db/CellTowerStore.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/db/CellTowerStore.kt): Upsert/lookup + `importOpenCellIdCsv` (`radio,mcc,net,area,cell,unit,lon,lat,range,...`) + LRU cap at `5000` rows.
- [db/RuleVariableStore.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/db/RuleVariableStore.kt): Thread-safe key-value persistence implementing `RuleVariableDelegate` + pure JVM `RuleVariableMatcher`.
- [RuleRepository.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/RuleRepository.kt): `StateFlow<List<Rule>>` and `StateFlow<List<ExecutionLog>>` (caps logs at `200`), invoking `onRulesChanged` callback.
- [RuleBackupManager.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/RuleBackupManager.kt): Thin wrapper around `RuleJsonSerializer.rulesToJson` / `rulesFromJson`.
- [security/AppSecurityManager.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/security/AppSecurityManager.kt): `SharedPreferences("ifthen_prefs")` backing engine flags, `hasAcceptedPrivacyNotice`, Keystore AES-256-GCM secrets (`getTriggerPassword`, `getAppPin` + salted SHA-256 `verifyPin`), `trustedContacts` (max 3), SIM swap salt/hash, passive cell learning toggle, and optional user-entered UnwiredLabs token/region (defaults to `""`).
- [catalog/ApiCatalog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/catalog/ApiCatalog.kt): Authoritative UI metadata (`triggerSpecs`, `actionSpecs`, `availableWildcards`).
- [catalog/ApiDocs.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/catalog/ApiDocs.kt): Per-API `whatItDoes`, `howItIsCalled`, and `howToUse` explanations powering every `i` button.
- [catalog/PresetTemplates.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/catalog/PresetTemplates.kt): One-tap presets (`lostDeviceSmsRule()` and `lastGaspBatteryRule()`).

### `engine/` — Evaluation, Matching, Location & Execution
- [ActiveRuleIndex.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/ActiveRuleIndex.kt): Indexes enabled rules by `TriggerApiType`. **Smart pruning**: inside an `AND`-clause containing event triggers (`supportsLiveStateCheck == false`) paired with live state conditions (`supportsLiveStateCheck == true`), only the event trigger(s) are registered in the index/manifest; live states are evaluated on-demand by `ConditionStateChecker`. Clauses consisting solely of `supportsLiveStateCheck == true` conditions register all their conditions.
- [EngineCoordinator.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/EngineCoordinator.kt): Syncs `SmsTriggerReceiver`, `CallStateReceiver`, `PowerBatteryReceiver`, `ConnectivityReceiver`, `NfcTriggerActivity`, daily `AlarmManager` schedules (`setExactAndAllowWhileIdle` or `setAndAllowWhileIdle` fallback), `NotificationListenerService.requestRebind`/`unbind`, baseline `SimSwapDetector`, and `EngineForegroundService`.
- [WildcardMatcher.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/WildcardMatcher.kt): Converts `*` -> `(.*?)` and `?` -> `(.)` with `DOT_MATCHES_ALL` + optional `IGNORE_CASE`, extracting `captures` (`{capture_1..5}`), plus regex and numeric comparators (`NUMERIC_LT`..`NUMERIC_GT`, float tolerance `0.0001` for `NUMERIC_EQ`).
- [BooleanEvaluator.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/BooleanEvaluator.kt): Splits `conditions` on `LogicalOp.OR` (`AND` binds tighter than `OR`), evaluates an incoming `TriggerEvent`, and verifies remaining conditions in the active `AND`-clause via `ConditionStateDelegate.checkLiveState(...)` or a `15_000L` ms `hasRecentMatchingEvent(...)` sliding buffer.
- [ConditionStateChecker.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/ConditionStateChecker.kt): Implements `ConditionStateDelegate` (24-event ring buffer + live OS queries for Battery, Charging, Screen/Keyguard, Headset, DND, Airplane, Network, Bluetooth adapter, SIM state, Call state, Time window, Accessibility foreground package, `IF_VARIABLE`, and Haversine geofence check).
- [TriggerPasswordVerifier.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/TriggerPasswordVerifier.kt):
  - `TriggerPasswordVerifier`: Boundary-aware & quote-aware password verification (`verify`), log/screen redaction (`redact`), phone normalization/trusted-contact matching (`normalizePhone`, `parseTrustedContacts`, `isTrustedSender`), and incoming traffic check (`SMS_RECEIVED`, `NOTIFICATION_RECEIVED`, `NOTIFICATION_REMOVED`, `CUSTOM_BROADCAST`).
  - `StopRuleVerifier`: Gates `StopRulePopupActivity` using configured passwords/biometrics or literal `"stop"` (case-insensitive) when no password is set.
- [RuleEvaluator.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/RuleEvaluator.kt): Enforces cooldowns, Boolean evaluation, Trigger Password / Trusted Contact bypass, FGS promotion via `ActionExecutionService`, per-rule `supervisorScope` job tracking (`runningRuleJobs`), `"Rule \"<name>\" is working"` / `"ran"` notifications pointing to `StopRulePopupActivity`, `stopAndPauseRule(...)`, automated trusted-contact backup location SMS, and sanitized `ExecutionLog` persistence.
- [ActionRunner.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/ActionRunner.kt):
  - `ActionChainExecutor`: Executes THEN chains honoring `AND`/`OR` fallback, `FOR_LOOP` (`UNTIL_END_FOR`, `NEXT_ACTION`, `PREVIOUS_ACTION`) / `END_FOR` block scoping, and per-step `repeatCount` (`1..100`) & `repeatDelaySec` (`0..300`).
  - `ActionRunner`: Implements all **30** `ActionApiType` handlers, `DeviceRuntimeInfoProvider`, on-demand GPS/Network + `CellTowerTriangulator` location acquisition, `startAlarmAudioJob` (`PLAY_ALARM_SIREN` + `PLAY_MUSIC_ALARM` with `AudioAttributes.USAGE_ALARM` & `"Stop Alarm"` notification), outgoing SMS echo guard (`recentOutgoingSms`, 60s window), and `stopActiveAlerts()`.
- [VariableResolver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/VariableResolver.kt): Lazily resolves placeholders only when present in a template (location fetched once per `ExecutionContext`, cached into `context.location`). Supports `{sender}`, `{sender_name}`, `{message}`, `{title}`, `{package}`, `{lat}`, `{lng}`, `{accuracy}`, `{location}`, `{maps_link}`, `{location_source}`, `{cell_towers}`, `{tower_count}`, `{battery}`, `{charging}`, `{wifi_ssid}`, `{storage_free}`, `{uptime}`, `{device_model}`, `{time}`, `{date}`, `{network}`, `{loop_index}`, `{loop_count}`, `{tag_id}`, `{nfc_payload}`, `{capture_1..5}`, and `{var:key}`.
- [DateRuleMatcher.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/DateRuleMatcher.kt): Evaluates `TriggerApiType.DATE_WEEKDAY_MONTH` (`WEEKDAY`, `WEEKDAYS`, `WEEKENDS`, `MONTH`, `DAY_OF_MONTH` / `LAST`, and `DATE` `yyyy-MM-dd` / `dd-MM-yyyy` / `MM-dd`) via `java.time.LocalDate`.
- [CellTowerTriangulator.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/CellTowerTriangulator.kt): Reads `TelephonyManager` cell info (including Android Q+ `requestCellInfoUpdate`), normalizes via pure `normalizeRawTowers(...)` (inheriting serving tower or `networkOperator` MCC/MNC onto neighbors when missing and `cid > 0`), queries UnwiredLabs v2 (`ap1` + `us1` fallback) caching resolved serving tower coords locally, then falls back to CDMA coordinates or local `CellTowerStore` weighted centroid (`computeWeightedCentroid`).
- [SimSwapDetector.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/engine/SimSwapDetector.kt): Reads `SubscriptionManager` / `TelephonyManager` when `SIM_STATE_READY`, computes salted SHA-256 fingerprint (`computeFingerprint`), updates baseline on first init or swap, and emits `TriggerApiType.SIM_SWAPPED`.

### `service/` & `widget/` — OS Entry Points
- **Manifest BroadcastReceivers**:
  - [SmsTriggerReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/SmsTriggerReceiver.kt) (priority `999`, groups multipart PDUs by sender, drops 60s outgoing echoes)
  - [CallStateReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/CallStateReceiver.kt) (toggled dynamically)
  - [PowerBatteryReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/PowerBatteryReceiver.kt) (Power, Battery Low, Airplane, USB attached, DND, `SIM_STATE_CHANGED` + triggers `SimSwapDetector`; toggled dynamically)
  - [ConnectivityReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/ConnectivityReceiver.kt) (`WIFI_STATE`, `CONNECTIVITY_CHANGE`, `BluetoothDevice.ACTION_ACL_*`; toggled dynamically)
  - [AlarmTriggerReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/AlarmTriggerReceiver.kt) (`TIME_SCHEDULE` alarms + `ACTION_STOP_ALERTS`)
  - [BootReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/BootReceiver.kt) (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED` — Android 15/16 compliant FGS-free boot sync + WorkManager scheduling + `BOOT_COMPLETED` / `SIM_SWAPPED` checks)
  - [IfThenDeviceAdminReceiver.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/IfThenDeviceAdminReceiver.kt) (Device Admin lock screen)
- **Services, Workers & Tag Entry**:
  - [EngineForegroundService.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/EngineForegroundService.kt) (`specialUse|location`, runs only for continuous triggers or persistent mode)
  - [ActionExecutionService.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/ActionExecutionService.kt) (`location|specialUse`, ephemeral FIFO task queue auto-stopping on finish)
  - [IfThenNotificationListenerService.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/IfThenNotificationListenerService.kt), [IfThenAccessibilityService.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/IfThenAccessibilityService.kt), [IfThenTileService.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/IfThenTileService.kt)
  - [CellLearningWorker.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/CellLearningWorker.kt) (`15`-minute periodic `WorkManager`, caches serving tower if passive GPS/Network fix age `<= 1h` and accuracy `<= 300m`)
  - [RuleFallbackWorker.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/RuleFallbackWorker.kt) (re-syncs continuous service post-boot safely)
  - [NfcTriggerActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/service/NfcTriggerActivity.kt) (`Theme.IfThen.Transparent`, toggled dynamically by `EngineCoordinator` only when `NFC_TAG` rules exist)
- **Home-Screen Widget (`widget/`)**:
  - [RuleShortcutWidgetProvider.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/widget/RuleShortcutWidgetProvider.kt) & [RuleWidgetConfigureActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/widget/RuleWidgetConfigureActivity.kt): Uses `SharedPreferences("ifthen_widget_prefs")`. Pinning uses an explicit component `Intent` with `FLAG_MUTABLE` (compliant with Android 14+ PendingIntent security rules).

### `ui/` — Activities, Adapters & Dialogs
- **Main**: [MainActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/main/MainActivity.kt), [RulesAdapter.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/main/RulesAdapter.kt), [PinLockDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/main/PinLockDialog.kt), [AppHelpDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/main/AppHelpDialog.kt), [TriggerSimulatorDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/main/TriggerSimulatorDialog.kt), [PrivacyNoticeActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/privacy/PrivacyNoticeActivity.kt) (first-launch & on-demand zero-server privacy/warning page).
- **Editor**: [RuleEditorActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/RuleEditorActivity.kt) (collapsible drawers `ifDrawerExpanded` / `thenDrawerExpanded`, `OpenDocument("audio/*")` + `ACTION_RINGTONE_PICKER` launchers), [IfConditionConfigDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/IfConditionConfigDialog.kt) (with **Pick Installed App** & **Use Current GPS**), [ActionConfigBottomSheet.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/ActionConfigBottomSheet.kt) (dynamic field builder + wildcard chips + **Choose Music File** / **System Alarm** + repeat count), [AppPickerDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/AppPickerDialog.kt), [ApiInfoDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/ApiInfoDialog.kt), [ApiPickersAdapter.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/ApiPickersAdapter.kt), [IfConditionsAdapter.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/IfConditionsAdapter.kt), [ThenActionsAdapter.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/editor/ThenActionsAdapter.kt).
- **Emergency / Control Popups**: [LostAlertActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/lost/LostAlertActivity.kt) & [StopRulePopupActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/lost/StopRulePopupActivity.kt).
- **Logs & Permissions**: [ExecutionLogsActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/logs/ExecutionLogsActivity.kt), [PermissionsActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/permissions/PermissionsActivity.kt), [AdbTermuxGuideDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/permissions/AdbTermuxGuideDialog.kt).

---

## 4. Database Schema (`ifthen.db`, `DB_VERSION = 3`)

Managed in [IfThenDatabaseHelper.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/db/IfThenDatabaseHelper.kt):

1. **`rules`**:
   `id TEXT PRIMARY KEY`, `name TEXT`, `enabled INTEGER`, `cooldown_sec INTEGER`, `last_triggered_at INTEGER`, `require_trigger_password INTEGER` *(added in v2)*, `conditions_json TEXT`, `actions_json TEXT`, `created_at INTEGER`, `updated_at INTEGER`.
2. **`execution_logs`**:
   `id INTEGER PRIMARY KEY AUTOINCREMENT`, `rule_id TEXT`, `rule_name TEXT`, `trigger_summary TEXT`, `actions_summary TEXT`, `success INTEGER`, `detail TEXT`, `executed_at INTEGER` (+ `idx_logs_executed_at` DESC).
3. **`cell_towers`**:
   `(mcc, mnc, area, cid)` `PRIMARY KEY`, `radio TEXT`, `lat REAL`, `lng REAL`, `accuracy_m REAL DEFAULT 600.0`, `updated_at INTEGER`.
4. **`rule_variables`** *(added in v3)*:
   `var_key TEXT PRIMARY KEY`, `var_value TEXT`, `updated_at INTEGER`.

> Always increment `DB_VERSION` and add idempotent `ALTER TABLE` / `CREATE TABLE IF NOT EXISTS` handling in `onUpgrade` when adding columns or tables so existing installs never crash.

---

## 5. How to Add a New IF Trigger or THEN Action

Every change to the trigger/action catalog **must** follow this checklist:

1. **Enum**: Add entry to `TriggerApiType` or `ActionApiType` in [RuleModels.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/model/RuleModels.kt).
2. **Catalog Spec**: Add a matching `TriggerApiSpec` or `ActionApiSpec` in [ApiCatalog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/catalog/ApiCatalog.kt).
3. **API Info Docs (`i` button)**: Add an explicit `ApiDocInfo` entry in [ApiDocs.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/data/catalog/ApiDocs.kt).
   - **Enforced by Test**: [ApiDocsTest.kt](file:///a:/if-then/app/src/test/java/work/mohitpatel/ifthen/ApiDocsTest.kt) asserts `TriggerApiType.entries.size == ApiCatalog.triggerSpecs.size`, `ActionApiType.entries.size == ApiCatalog.actionSpecs.size`, and non-blank docs for every entry.
4. **Execution / Detection**:
   - **Triggers**: Wire OS event receiver or `EngineForegroundService` listener + `ConditionStateChecker.checkLiveState` (if `supportsLiveStateCheck == true`) + toggle the component in `EngineCoordinator.syncEngineState(...)`. Avoid enabling continuous background services unless strictly required by OS API restrictions.
   - **Actions**: Implement inside `ActionRunner.executeSingle(...)`. If the action needs location, background audio, camera torch, or lock-screen UI while backgrounded, add it to `needsForegroundSvc` in `RuleEvaluator.dispatchEvent(...)`.
5. **Security & Redaction**:
   - If the trigger accepts external/untrusted messages or payloads, add it to `TriggerPasswordVerifier.isIncomingTrafficTrigger(...)`.
   - Never log raw Trigger Passwords or App Passwords; sanitize via `TriggerPasswordVerifier.redact(...)`.
6. **Manifest / Permissions / Help / UI**:
   - Declare `<uses-permission>` / receiver / service in [AndroidManifest.xml](file:///a:/if-then/app/src/main/AndroidManifest.xml).
   - Add runtime/special permission checks in [PermissionsActivity.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/permissions/PermissionsActivity.kt) if needed.
   - If `RuleEditorActivity` needs an OS activity-result picker (e.g., document/ringtone picker), register the `ActivityResultLauncher` inside `RuleEditorActivity` (not dynamically inside dialogs) and pass a callback down.
   - Update section counts/descriptions in [AppHelpDialog.kt](file:///a:/if-then/app/src/main/java/work/mohitpatel/ifthen/ui/main/AppHelpDialog.kt).
7. **Unit Tests**: Keep Android-free evaluation/matching logic in pure Kotlin `object`/companion helpers under `engine/` or `data/` so JVM unit tests in `app/src/test/java/work/mohitpatel/ifthen/` can verify them without Robolectric.

---

## 6. Build, Testing & Device Deployment

### Run All Unit Tests & Build Debug APK
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```
- Output APK: `app\build\outputs\apk\debug\app-debug.apk`
- Test Reports: `app\build\test-results\testDebugUnitTest\TEST-*.xml`

### Current JVM Unit Test Suites (11 Suites, 25 Tests)
Located under `app/src/test/java/work/mohitpatel/ifthen/`:
- `ActionRunnerChainTest` (4 tests): `AND`/`OR` fallback, outgoing SMS echo guard, `FOR_LOOP`/`END_FOR` + `repeatCount`, and `NEXT_ACTION` loop scope.
- `ApiDocsTest` (1 test): Exhaustive 1:1 `TriggerApiType`/`ActionApiType` ↔ `ApiCatalog` ↔ `ApiDocs` coverage.
- `BooleanEvaluatorTest` (1 test): Compound `(A AND B) OR (C AND D)` precedence & captures.
- `CellTowerTriangulatorTest` (2 tests): Weighted centroid bias + neighbor `MCC/MNC` inheritance (`normalizeRawTowers`).
- `DateRuleMatcherTest` (4 tests): Weekday/weekend/month/day-of-month/date matching, compound `TIME_SCHEDULE AND DATE_WEEKDAY_MONTH` evaluation, and weekday/month dropdown checkbox parsing/formatting.
- `RuleBackupSerializationTest` (1 test): JSON round-trip of compound rules, `repeatCount`, `PLAY_MUSIC_ALARM`, `requireTriggerPassword`.
- `RuleVariableStoreTest` (1 test): Variable matcher + `BATTERY_LEVEL AND IF_VARIABLE` evaluation.
- `SimSwapDetectorTest` (1 test): Salted SHA-256 baseline init, unchanged, swapped, unavailable outcomes.
- `TriggerPasswordVerifierTest` (5 tests): Password verification/redaction, incoming traffic detection, trusted contacts parsing/matching, `StopRuleVerifier` (`password` vs `"STOP"`).
- `VariableResolverTest` (2 tests): Lazy location invocation, `{capture_N}`, diagnostics wildcards, `{var:key}`, `formatUptimeDuration`.
- `WildcardMatcherTest` (3 tests): `*`/`?` glob captures, special-char escaping, numeric comparisons.

### Physical Device & OEM Verification Notes (`adb` on Windows)
- `adb` is typically located at `$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe` (not always on global `PATH`).
- **ColorOS / Oppo / Realme (`CPH2487`, Android 16) Quirk**: `adb install -r` can pause on ColorOS's `com.oplus.stdsp/.extappdetail.model.scan.ui.InstallGuideActivity` confirmation dialog on the phone screen; never attempt to bypass OS security prompts.
- **Same-Device `WRITE_SECURE_SETTINGS` (No Root)**: Users grant via Termux Wireless Debugging (`Disable permission monitoring` required on Oppo/OnePlus/Realme before `adb pair`):
  `adb shell pm grant work.mohitpatel.ifthen android.permission.WRITE_SECURE_SETTINGS`
- **Android 13+ Sideloaded Apps**: Notification Listener & Accessibility toggles require opening *App Info → ⋮ → Allow restricted settings* first.

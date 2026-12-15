package work.mohitpatel.ifthen.ui.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.databinding.ActivityPermissionsBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets
import work.mohitpatel.ifthen.service.CellLearningWorker
import work.mohitpatel.ifthen.service.IfThenAccessibilityService
import work.mohitpatel.ifthen.service.IfThenDeviceAdminReceiver
import work.mohitpatel.ifthen.service.IfThenNotificationListenerService
import kotlinx.coroutines.launch

class PermissionsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPermissionsBinding
    private lateinit var app: IfThenApp
    private lateinit var adapter: PermissionItemAdapter

    private val requestPermsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshPermissions() }

    private val csvImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val count = runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    app.towerStore.importOpenCellIdCsv(stream)
                } ?: 0
            }.getOrDefault(0)
            binding.tvTowerCacheCount.text = "Offline cached towers: ${app.towerStore.count()}"
            Toast.makeText(this@PermissionsActivity, "Imported $count cell tower(s)", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPermissionsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)
        app = application as IfThenApp

        adapter = PermissionItemAdapter()
        binding.permissionsRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.permissionsRecyclerView.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }

        binding.switchPersistentMode.isChecked = app.securityManager.isPersistentMode
        binding.switchPersistentMode.setOnCheckedChangeListener { _, checked ->
            app.securityManager.isPersistentMode = checked
            app.coordinator.syncEngineState(app.repository.rules.value)
        }

        binding.switchPassiveCellLearning.isChecked = app.securityManager.isPassiveCellLearningEnabled
        binding.switchPassiveCellLearning.setOnCheckedChangeListener { _, checked ->
            app.securityManager.isPassiveCellLearningEnabled = checked
            CellLearningWorker.syncSchedule(this, checked, runImmediateOnce = checked)
            Toast.makeText(
                this,
                if (checked) "Passive cell-cache learning enabled" else "Passive cell-cache learning paused",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.etCellToken.setText(app.securityManager.cellApiToken)
        binding.etCellRegion.setText(app.securityManager.cellApiRegion)

        binding.btnSaveCellConfig.setOnClickListener {
            val tokenInput = binding.etCellToken.text?.toString().orEmpty().trim()
            app.securityManager.cellApiToken = tokenInput
            app.securityManager.cellApiRegion = binding.etCellRegion.text?.toString().orEmpty().ifBlank { "ap1" }
            Toast.makeText(
                this,
                if (tokenInput.isEmpty()) "Cell API token cleared (offline cache mode)" else "Cell API settings saved",
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.btnImportCsv.setOnClickListener {
            csvImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/*"))
        }

        binding.btnTestCellTowers.setOnClickListener {
            binding.tvCellTestOutput.visibility = View.VISIBLE
            binding.tvCellTestOutput.text = "Scanning visible cell towers & triangulating..."
            lifecycleScope.launch {
                val towers = app.triangulator.readVisibleTowers()
                val res = app.triangulator.triangulate()
                binding.tvTowerCacheCount.text = "Offline cached towers: ${app.towerStore.count()}"
                binding.tvCellTestOutput.text = if (res != null) {
                    "Success (${res.source}): ${res.lat}, ${res.lng} (±${res.accuracyM.toInt()}m)\nTowers (${res.towerCount}): ${res.towersSummary}\n${res.address ?: ""}"
                } else {
                    "Visible towers (${towers.size}): ${work.mohitpatel.ifthen.engine.CellTowerTriangulator.formatTowersSummary(towers.take(3))}"
                }
            }
        }

        binding.btnCopyAdb.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ADB Command", binding.tvAdbCommand.text))
            Toast.makeText(this, "Copied ADB command", Toast.LENGTH_SHORT).show()
        }

        binding.btnFullAdbGuide.setOnClickListener {
            AdbTermuxGuideDialog.show(this) { refreshPermissions() }
        }

        binding.btnOpenDevSettingsCard.setOnClickListener {
            AdbTermuxGuideDialog.openDeveloperOrAboutSettings(this)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
    }

    @SuppressLint("BatteryLife")
    private fun refreshPermissions() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminCn = ComponentName(this, IfThenDeviceAdminReceiver::class.java)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val smsOk = hasPerms(Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS, Manifest.permission.READ_SMS)
        val fineLocOk = hasPerms(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val bgLocOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPerms(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else fineLocOk
        val phoneOk = hasPerms(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS)
        val contactsOk = hasPerms(Manifest.permission.READ_CONTACTS)
        val postNotifOk = if (Build.VERSION.SDK_INT >= 33) hasPerms(Manifest.permission.POST_NOTIFICATIONS) else true
        val btOk = if (Build.VERSION.SDK_INT >= 31) hasPerms(Manifest.permission.BLUETOOTH_CONNECT) else true
        val adminOk = dpm.isAdminActive(adminCn)
        val notifListenerOk = isNotificationListenerEnabled()
        val a11yOk = IfThenAccessibilityService.isConnected()
        val dndOk = nm.isNotificationPolicyAccessGranted
        val writeSettingsOk = Settings.System.canWrite(this)
        val batteryIgnoreOk = pm.isIgnoringBatteryOptimizations(packageName)
        val exactAlarmOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        val fullScreenOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nm.canUseFullScreenIntent()
        } else true

        val items = listOf(
            PermissionStatusItem(
                "sms",
                "SMS Receive & Send",
                "Required for SMS keyword/wildcard triggers and {sender} replies.",
                smsOk
            ) {
                requestPermsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS, Manifest.permission.READ_SMS))
            },
            PermissionStatusItem(
                "loc",
                "Location (GPS & Cell Towers)",
                "Required for GPS fixes, Geofences, and TelephonyManager cell tower reads.",
                fineLocOk
            ) {
                requestPermsLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            PermissionStatusItem(
                "bgloc",
                "Background Location (Allow all the time)",
                "Needed on Android 10–16 to fetch GPS when screen is off or locked.",
                bgLocOk
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    requestPermsLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                }
            },
            PermissionStatusItem(
                "battery",
                "Unrestricted Battery (Android 14–16 FGS Exemption)",
                "Allows background triggers (like SMS) to launch GPS/Torch services reliably.",
                batteryIgnoreOk
            ) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                }
            },
            PermissionStatusItem(
                "admin",
                "Device Admin (Lock Screen)",
                "Required to lock the phone screen immediately on emergency triggers.",
                adminOk
            ) {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminCn)
                    putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Allows If Then rules to lock your screen immediately.")
                }
                startActivity(intent)
            },
            PermissionStatusItem(
                "nls",
                "Notification Listener",
                "Required to listen to incoming app notifications (e.g. WhatsApp/Messages).",
                notifListenerOk
            ) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
            PermissionStatusItem(
                "dnd",
                "Do Not Disturb Policy Access",
                "Required to override Silent/DND mode and maximize all volumes.",
                dndOk
            ) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            },
            PermissionStatusItem(
                "notif",
                "Post Notifications",
                "Required on Android 13+ for rule alert banners and foreground execution status.",
                postNotifOk
            ) {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            },
            PermissionStatusItem(
                "fullscreen",
                "Full-Screen Lost Alert (Android 14+)",
                "Allows Lost-Device emergency screen to appear over the lock screen.",
                fullScreenOk
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                }
            },
            PermissionStatusItem(
                "phone",
                "Phone State & End Call",
                "Required for Incoming Call triggers, SIM state, and Reject Call action.",
                phoneOk
            ) {
                requestPermsLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS))
            },
            PermissionStatusItem(
                "contacts",
                "Contacts Lookup ({sender_name})",
                "Optional: resolves phone numbers to contact names.",
                contactsOk
            ) {
                requestPermsLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
            },
            PermissionStatusItem(
                "bt",
                "Bluetooth Connect",
                "Required on Android 12+ for Bluetooth device connect/disconnect triggers.",
                btOk
            ) {
                if (Build.VERSION.SDK_INT >= 31) {
                    requestPermsLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                }
            },
            PermissionStatusItem(
                "a11y",
                "Accessibility Service (App Launch & Lock Fallback)",
                "Optional: detects foreground app launches and provides screen-lock fallback.",
                a11yOk
            ) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            PermissionStatusItem(
                "writesettings",
                "Modify System Settings (Brightness / Timeout / Rotate)",
                "Required to adjust screen brightness, screen timeout, and auto-rotate via rules.",
                writeSettingsOk
            ) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            },
            PermissionStatusItem(
                "alarm",
                "Exact Alarms",
                "Required for exact HH:mm scheduled automation rules.",
                exactAlarmOk
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                }
            }
        )
        adapter.submit(items)

        binding.tvTowerCacheCount.text = "Offline cached towers: ${app.towerStore.count()}"
        val secureOk = hasPerms(Manifest.permission.WRITE_SECURE_SETTINGS)
        binding.tvAdbSecureStatus.text = if (secureOk) {
            "Enable Advanced System Controls (No Root): GRANTED"
        } else {
            "Enable Advanced System Controls (No Root): Not Granted"
        }
    }

    private fun hasPerms(vararg perms: String): Boolean =
        perms.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

    private fun isNotificationListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        return enabled.contains(ComponentName(this, IfThenNotificationListenerService::class.java).flattenToString()) ||
            IfThenNotificationListenerService.isConnected()
    }
}

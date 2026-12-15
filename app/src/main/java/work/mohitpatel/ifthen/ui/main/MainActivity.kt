package work.mohitpatel.ifthen.ui.main

import android.content.Intent
import android.os.Bundle
import android.os.Debug
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.RuleBackupManager
import work.mohitpatel.ifthen.data.catalog.PresetTemplates
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.databinding.ActivityMainBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets
import work.mohitpatel.ifthen.ui.editor.RuleEditorActivity
import work.mohitpatel.ifthen.ui.logs.ExecutionLogsActivity
import work.mohitpatel.ifthen.ui.permissions.PermissionsActivity
import work.mohitpatel.ifthen.ui.privacy.PrivacyNoticeActivity
import work.mohitpatel.ifthen.widget.RuleShortcutWidgetProvider
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var app: IfThenApp
    private lateinit var adapter: RulesAdapter

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val json = RuleBackupManager.exportJson(app.repository.rules.value)
            contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            Toast.makeText(this, "Exported ${app.repository.rules.value.size} rule(s)", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, "Export failed: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            val json = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val rules = RuleBackupManager.parseJson(json)
            val count = app.repository.importRules(rules)
            Toast.makeText(this, "Imported $count rule(s)", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)
        app = application as IfThenApp

        setupRecyclerView()
        setupHeaderActions()
        observeRules()

        if (!sessionUnlocked && app.securityManager.isAppLockActive()) {
            PinLockDialog.requireUnlock(this, app.securityManager) {
                sessionUnlocked = true
                maybeShowPrivacyNotice()
            }
        } else {
            sessionUnlocked = true
            maybeShowPrivacyNotice()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatusAndRam()
    }

    private fun setupRecyclerView() {
        adapter = RulesAdapter(
            onToggleEnabled = { rule, enabled ->
                app.repository.setRuleEnabled(rule.id, enabled)
                refreshStatusAndRam()
            },
            onPinWidget = { rule ->
                val ok = RuleShortcutWidgetProvider.requestPinRuleWidget(this, rule.id)
                Toast.makeText(
                    this,
                    if (ok) "Confirm widget pin on your home screen" else "Add \"If Then Rule Shortcut\" from your launcher's Widgets menu",
                    Toast.LENGTH_LONG
                ).show()
            },
            onTestRule = { rule ->
                TriggerSimulatorDialog.show(this, rule) { simulated ->
                    app.evaluator.executeSingleRuleDirect(rule, simulated)
                    Toast.makeText(this, "Executing \"${rule.name}\"...", Toast.LENGTH_SHORT).show()
                }
            },
            onEditRule = { rule ->
                val intent = Intent(this, RuleEditorActivity::class.java).apply {
                    putExtra(RuleEditorActivity.EXTRA_RULE_ID, rule.id)
                }
                startActivity(intent)
            },
            onDeleteRule = { rule -> confirmDelete(rule) }
        )
        binding.rulesRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.rulesRecyclerView.adapter = adapter
    }

    private fun setupHeaderActions() {
        binding.switchMasterEngine.setOnCheckedChangeListener(null)
        binding.switchMasterEngine.isChecked = app.securityManager.isEngineEnabled
        binding.switchMasterEngine.setOnCheckedChangeListener { _, checked ->
            app.securityManager.isEngineEnabled = checked
            app.coordinator.syncEngineState(app.repository.rules.value)
            refreshStatusAndRam()
        }

        binding.fabNewRule.setOnClickListener {
            startActivity(Intent(this, RuleEditorActivity::class.java))
        }

        binding.btnPermissions.setOnClickListener {
            startActivity(Intent(this, PermissionsActivity::class.java))
        }

        binding.btnLogs.setOnClickListener {
            startActivity(Intent(this, ExecutionLogsActivity::class.java))
        }

        binding.btnHelp.setOnClickListener {
            AppHelpDialog.show(this)
        }

        binding.btnLockSettings.setOnClickListener {
            PinLockDialog.showSetup(this, app.securityManager) {
                refreshStatusAndRam()
            }
        }

        binding.tvTriggerPwBadge.setOnClickListener {
            PinLockDialog.showSetup(this, app.securityManager) {
                refreshStatusAndRam()
            }
        }

        binding.tvPrivacyNoticeBadge.setOnClickListener {
            startActivity(PrivacyNoticeActivity.createIntent(this, requireAck = false))
        }

        binding.btnBackup.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Rules Backup (JSON)")
                .setItems(arrayOf("Export Rules to JSON", "Import Rules from JSON")) { _, which ->
                    if (which == 0) {
                        exportLauncher.launch("ifthen-rules-backup.json")
                    } else {
                        importLauncher.launch(arrayOf("application/json", "text/*"))
                    }
                }
                .show()
        }

        binding.btnPresetLost.setOnClickListener {
            val preset = PresetTemplates.lostDeviceSmsRule()
            app.repository.saveRule(preset)
            Toast.makeText(this, "Added Lost Device Recovery (SMS) rule", Toast.LENGTH_SHORT).show()
            refreshStatusAndRam()
        }

        binding.btnPresetBattery.setOnClickListener {
            val preset = PresetTemplates.lastGaspBatteryRule()
            app.repository.saveRule(preset)
            Toast.makeText(this, "Added Last-Gasp Battery rule (edit SMS recipient)", Toast.LENGTH_SHORT).show()
            refreshStatusAndRam()
        }
    }

    private fun observeRules() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.repository.rules.collect { list ->
                    adapter.submitList(list)
                    binding.emptyStateView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                    refreshStatusAndRam()
                }
            }
        }
    }

    private fun confirmDelete(rule: Rule) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Delete Rule?")
            .setMessage("Remove \"${rule.name}\"?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                app.repository.deleteRule(rule.id)
                refreshStatusAndRam()
            }
            .show()
    }

    private fun refreshStatusAndRam() {
        binding.tvEngineStatus.text = app.coordinator.engineStatusSummary()
        val memInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(memInfo)
        val pssMb = memInfo.totalPss / 1024.0
        binding.tvRamBadge.text = String.format(Locale.US, "UI PSS: %.1f MB", pssMb)

        if (app.securityManager.hasTriggerPassword()) {
            binding.tvTriggerPwBadge.text = "Trigger PW: Active"
            binding.tvTriggerPwBadge.setBackgroundResource(work.mohitpatel.ifthen.R.drawable.bg_pill_and)
            binding.tvTriggerPwBadge.setTextColor(
                androidx.core.content.ContextCompat.getColor(this, work.mohitpatel.ifthen.R.color.and_pill_text)
            )
        } else {
            binding.tvTriggerPwBadge.text = "Set Trigger PW"
            binding.tvTriggerPwBadge.setBackgroundResource(work.mohitpatel.ifthen.R.drawable.bg_pill_or)
            binding.tvTriggerPwBadge.setTextColor(
                androidx.core.content.ContextCompat.getColor(this, work.mohitpatel.ifthen.R.color.or_pill_text)
            )
        }
    }

    private fun maybeShowPrivacyNotice() {
        if (!app.securityManager.hasAcceptedPrivacyNotice && !privacyPromptShownThisSession) {
            privacyPromptShownThisSession = true
            startActivity(PrivacyNoticeActivity.createIntent(this, requireAck = true))
        }
    }

    companion object {
        private var sessionUnlocked = false
        private var privacyPromptShownThisSession = false
    }
}

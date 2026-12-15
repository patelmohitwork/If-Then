package work.mohitpatel.ifthen.ui.editor

import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.ApiCategory
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.databinding.ActivityRuleEditorBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets
import work.mohitpatel.ifthen.ui.main.TriggerSimulatorDialog
import java.util.Collections
import java.util.UUID

class RuleEditorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRuleEditorBinding
    private lateinit var app: IfThenApp

    private var editingRuleId: String? = null
    private var createdAt: Long = System.currentTimeMillis()
    private val conditions = ArrayList<TriggerCondition>()
    private val actions = ArrayList<ActionStep>()

    private lateinit var ifConditionsAdapter: IfConditionsAdapter
    private lateinit var thenActionsAdapter: ThenActionsAdapter
    private lateinit var ifApiAdapter: IfApiAdapter
    private lateinit var thenApiAdapter: ThenApiAdapter

    private var ifDrawerExpanded = true
    private var thenDrawerExpanded = true
    private var pendingFinishAfterPerms = false
    private var pendingMusicCallback: ((uri: String, label: String) -> Unit)? = null

    private val requestPermsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (pendingFinishAfterPerms) {
            pendingFinishAfterPerms = false
            finish()
        }
    }

    private val pickMusicFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val cb = pendingMusicCallback
        pendingMusicCallback = null
        if (uri == null || cb == null) return@registerForActivityResult
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val label = resolveAudioDisplayName(uri)
        cb(uri.toString(), label)
    }

    private val pickRingtoneLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = pendingMusicCallback
        pendingMusicCallback = null
        if (result.resultCode != RESULT_OK || cb == null) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val pickedUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        } ?: return@registerForActivityResult
        val title = runCatching {
            RingtoneManager.getRingtone(this, pickedUri)?.getTitle(this)
        }.getOrNull().orEmpty().ifBlank { "Alarm Sound" }
        cb(pickedUri.toString(), title)
    }

    private val audioPickerHandler: (Boolean, (String, String) -> Unit) -> Unit = { useRingtone, cb ->
        pendingMusicCallback = cb
        if (useRingtone) {
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Select Alarm Sound")
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            }
            pickRingtoneLauncher.launch(intent)
        } else {
            pickMusicFileLauncher.launch(arrayOf("audio/*"))
        }
    }

    private fun resolveAudioDisplayName(uri: Uri): String {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Selected Music" } ?: "Selected Music"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRuleEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)
        app = application as IfThenApp

        editingRuleId = intent.getStringExtra(EXTRA_RULE_ID)
        val isNewRule = editingRuleId == null
        ifDrawerExpanded = isNewRule
        thenDrawerExpanded = isNewRule
        loadExistingIfEditing()
        setupLists()
        setupPickers()
        setupDrawers()
        setupButtons()
        refreshEmptyHints()
    }

    private fun loadExistingIfEditing() {
        val id = editingRuleId ?: return
        val rule = app.repository.getRule(id) ?: return
        createdAt = rule.createdAt
        binding.tvEditorTitle.text = "Edit Rule"
        binding.etRuleName.setText(rule.name)
        binding.etCooldown.setText(rule.cooldownSec.toString())
        binding.switchDraftEnabled.isChecked = rule.enabled
        binding.switchRequireTriggerPassword.isChecked = rule.requireTriggerPassword
        conditions.addAll(rule.conditions)
        actions.addAll(rule.actions)
    }

    private fun setupLists() {
        ifConditionsAdapter = IfConditionsAdapter(
            onToggleJoinOp = { idx ->
                val cur = conditions[idx]
                conditions[idx] = cur.copy(
                    joinOpWithPrevious = if (cur.joinOpWithPrevious == LogicalOp.AND) LogicalOp.OR else LogicalOp.AND
                )
                ifConditionsAdapter.submit(conditions)
            },
            onInfo = { idx ->
                ApiInfoDialog.showTrigger(this, ApiCatalog.triggerSpec(conditions[idx].triggerType))
            },
            onEdit = { idx ->
                val cond = conditions[idx]
                val spec = ApiCatalog.triggerSpec(cond.triggerType)
                IfConditionConfigDialog.show(this, spec, cond, idx > 0) { updated ->
                    conditions[idx] = updated
                    ifConditionsAdapter.submit(conditions)
                }
            },
            onRemove = { idx ->
                conditions.removeAt(idx)
                ifConditionsAdapter.submit(conditions)
                refreshEmptyHints()
            }
        )
        binding.ifConditionsRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.ifConditionsRecyclerView.adapter = ifConditionsAdapter
        ifConditionsAdapter.submit(conditions)

        thenActionsAdapter = ThenActionsAdapter(
            onToggleJoinOp = { idx ->
                val cur = actions[idx]
                actions[idx] = cur.copy(
                    joinOpWithPrevious = if (cur.joinOpWithPrevious == LogicalOp.AND) LogicalOp.OR else LogicalOp.AND
                )
                thenActionsAdapter.submit(actions)
            },
            onMoveUp = { idx ->
                if (idx > 0) {
                    Collections.swap(actions, idx, idx - 1)
                    thenActionsAdapter.submit(actions)
                }
            },
            onMoveDown = { idx ->
                if (idx < actions.size - 1) {
                    Collections.swap(actions, idx, idx + 1)
                    thenActionsAdapter.submit(actions)
                }
            },
            onInfo = { idx ->
                ApiInfoDialog.showAction(this, ApiCatalog.actionSpec(actions[idx].actionType))
            },
            onEdit = { idx ->
                val step = actions[idx]
                val spec = ApiCatalog.actionSpec(step.actionType)
                ActionConfigBottomSheet.show(this, spec, step, idx > 0, audioPickerHandler) { updated ->
                    actions[idx] = updated
                    thenActionsAdapter.submit(actions)
                }
            },
            onRemove = { idx ->
                actions.removeAt(idx)
                thenActionsAdapter.submit(actions)
                refreshEmptyHints()
            }
        )
        binding.thenActionsRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.thenActionsRecyclerView.adapter = thenActionsAdapter
        thenActionsAdapter.submit(actions)
    }

    private fun setupPickers() {
        ifApiAdapter = IfApiAdapter(
            allSpecs = ApiCatalog.triggerSpecs,
            onPick = { spec ->
                IfConditionConfigDialog.show(this, spec, null, conditions.isNotEmpty()) { added ->
                    conditions.add(added)
                    ifConditionsAdapter.submit(conditions)
                    refreshEmptyHints()
                }
            },
            onInfo = { spec ->
                ApiInfoDialog.showTrigger(this, spec)
            }
        )
        binding.ifApiRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.ifApiRecyclerView.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))
        binding.ifApiRecyclerView.adapter = ifApiAdapter

        thenApiAdapter = ThenApiAdapter(
            allSpecs = ApiCatalog.actionSpecs,
            onPick = { spec ->
                ActionConfigBottomSheet.show(this, spec, null, actions.isNotEmpty(), audioPickerHandler) { added ->
                    actions.add(added)
                    thenActionsAdapter.submit(actions)
                    refreshEmptyHints()
                }
            },
            onInfo = { spec ->
                ApiInfoDialog.showAction(this, spec)
            }
        )
        binding.thenApiRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.thenApiRecyclerView.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))
        binding.thenApiRecyclerView.adapter = thenApiAdapter

        binding.btnIfSectionInfo.setOnClickListener { ApiInfoDialog.showIfSectionInfo(this) }
        binding.btnThenSectionInfo.setOnClickListener { ApiInfoDialog.showThenSectionInfo(this) }

        setupCategoryChips(binding.chipGroupIfCategory) { cat ->
            ifApiAdapter.filter(query = binding.etSearchIfApi.text?.toString().orEmpty(), category = cat)
        }
        setupCategoryChips(binding.chipGroupThenCategory) { cat ->
            thenApiAdapter.filter(query = binding.etSearchThenApi.text?.toString().orEmpty(), category = cat)
        }

        binding.etSearchIfApi.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                ifApiAdapter.filter(query = s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etSearchThenApi.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                thenApiAdapter.filter(query = s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupDrawers() {
        binding.tvIfPickerCount.text = "${ApiCatalog.triggerSpecs.size} APIs"
        binding.tvThenPickerCount.text = "${ApiCatalog.actionSpecs.size} APIs"
        applyDrawerStates()

        binding.btnToggleIfPicker.setOnClickListener {
            ifDrawerExpanded = !ifDrawerExpanded
            applyDrawerStates()
        }
        binding.btnToggleThenPicker.setOnClickListener {
            thenDrawerExpanded = !thenDrawerExpanded
            applyDrawerStates()
        }
    }

    private fun applyDrawerStates() {
        binding.layoutIfPickerDrawer.visibility = if (ifDrawerExpanded) View.VISIBLE else View.GONE
        binding.ivIfDrawerChevron.setImageResource(
            if (ifDrawerExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
        )
        binding.layoutThenPickerDrawer.visibility = if (thenDrawerExpanded) View.VISIBLE else View.GONE
        binding.ivThenDrawerChevron.setImageResource(
            if (thenDrawerExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
        )
    }

    private fun setupCategoryChips(
        chipGroup: com.google.android.material.chip.ChipGroup,
        onCategory: (ApiCategory) -> Unit
    ) {
        for (cat in ApiCategory.entries) {
            val chip = Chip(this).apply {
                text = cat.label
                isCheckable = true
                isChecked = cat == ApiCategory.ALL
                setOnClickListener { onCategory(cat) }
            }
            chipGroup.addView(chip)
        }
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnTestDraft.setOnClickListener {
            val draft = buildDraftRule() ?: return@setOnClickListener
            TriggerSimulatorDialog.show(this, draft) { sim ->
                app.evaluator.executeSingleRuleDirect(draft, sim)
                Toast.makeText(this, "Running test...", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnSaveRule.setOnClickListener {
            val rule = buildDraftRule() ?: return@setOnClickListener
            app.repository.saveRule(rule)

            val neededPerms = LinkedHashSet<String>()
            for (c in rule.conditions) {
                neededPerms.addAll(ApiCatalog.triggerSpec(c.triggerType).runtimePermissions)
            }
            for (a in rule.actions) {
                neededPerms.addAll(ApiCatalog.actionSpec(a.actionType).runtimePermissions)
            }
            val missing = neededPerms.filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isNotEmpty()) {
                pendingFinishAfterPerms = true
                requestPermsLauncher.launch(missing.toTypedArray())
            } else {
                if (rule.requireTriggerPassword && !app.securityManager.hasTriggerPassword()) {
                    Toast.makeText(
                        this,
                        "Rule saved — tap the Lock icon on home screen to set your Trigger Password",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(this, "Rule saved", Toast.LENGTH_SHORT).show()
                }
                finish()
            }
        }
    }

    private fun buildDraftRule(): Rule? {
        if (conditions.isEmpty()) {
            Toast.makeText(this, "Add at least one IF condition", Toast.LENGTH_SHORT).show()
            return null
        }
        if (actions.isEmpty()) {
            Toast.makeText(this, "Add at least one THEN action", Toast.LENGTH_SHORT).show()
            return null
        }
        val defaultName = "${ApiCatalog.triggerSpec(conditions.first().triggerType).title} → ${ApiCatalog.actionSpec(actions.first().actionType).title}"
        val name = binding.etRuleName.text?.toString().orEmpty().trim().ifBlank { defaultName }
        val cooldown = binding.etCooldown.text?.toString()?.toIntOrNull()?.coerceAtLeast(0) ?: 5

        return Rule(
            id = editingRuleId ?: UUID.randomUUID().toString(),
            name = name,
            enabled = binding.switchDraftEnabled.isChecked,
            cooldownSec = cooldown,
            requireTriggerPassword = binding.switchRequireTriggerPassword.isChecked,
            conditions = conditions.toList(),
            actions = actions.toList(),
            createdAt = createdAt
        )
    }

    private fun refreshEmptyHints() {
        binding.tvIfEmptyHint.visibility = if (conditions.isEmpty()) View.VISIBLE else View.GONE
        binding.tvThenEmptyHint.visibility = if (actions.isEmpty()) View.VISIBLE else View.GONE
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
    }
}

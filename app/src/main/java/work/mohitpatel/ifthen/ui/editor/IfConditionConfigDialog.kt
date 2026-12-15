package work.mohitpatel.ifthen.ui.editor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.TriggerApiSpec
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.MatchMode
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.databinding.DialogIfConditionConfigBinding
import work.mohitpatel.ifthen.engine.DateRuleMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Month
import java.util.Locale

object IfConditionConfigDialog {

    fun show(
        context: Context,
        spec: TriggerApiSpec,
        existing: TriggerCondition?,
        showJoinOp: Boolean,
        onSave: (TriggerCondition) -> Unit
    ) {
        val binding = DialogIfConditionConfigBinding.inflate(LayoutInflater.from(context))
        val dialogScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        binding.tvDialogTitle.text = spec.title
        binding.tvDialogSubtitle.text = spec.subtitle

        if (showJoinOp) {
            binding.layoutJoinChoice.visibility = View.VISIBLE
            val join = existing?.joinOpWithPrevious ?: LogicalOp.AND
            binding.rbAnd.isChecked = join == LogicalOp.AND
            binding.rbOr.isChecked = join == LogicalOp.OR
        }

        val modeLabels = spec.allowedMatchModes.map { it.label }
        binding.spinnerMatchMode.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            modeLabels
        )
        val initialMode = existing?.matchMode ?: spec.defaultMatchMode
        val modeIdx = spec.allowedMatchModes.indexOf(initialMode).coerceAtLeast(0)
        binding.spinnerMatchMode.setSelection(modeIdx)

        binding.tvPrimaryLabel.text = spec.primaryLabel
        binding.etPrimaryPattern.hint = spec.primaryHint
        val initialPrimary = if (spec.type == TriggerApiType.DATE_WEEKDAY_MONTH && existing != null) {
            when (existing.primaryPattern().trim().uppercase(Locale.US)) {
                "WEEKDAYS", "WEEKENDS" -> "WEEKDAY"
                "MONTHS" -> "MONTH"
                else -> existing.primaryPattern()
            }
        } else {
            existing?.primaryPattern() ?: spec.choiceOptions.firstOrNull().orEmpty()
        }
        binding.etPrimaryPattern.setText(initialPrimary)

        if (spec.type == TriggerApiType.APP_OPENED) {
            binding.btnPickPrimaryApp.visibility = View.VISIBLE
            binding.btnPickPrimaryApp.setOnClickListener {
                AppPickerDialog.show(context, launchableOnly = false, title = "Pick App to Detect") { pkg ->
                    binding.etPrimaryPattern.setText(pkg)
                }
            }
        }

        if (spec.choiceOptions.isNotEmpty()) {
            binding.scrollChoicePresets.visibility = View.VISIBLE
            for (opt in spec.choiceOptions) {
                val chip = Chip(context).apply {
                    text = opt
                    isClickable = true
                    setOnClickListener {
                        binding.etPrimaryPattern.setText(opt)
                    }
                }
                binding.chipGroupPrimaryChoices.addView(chip)
            }
        } else {
            binding.scrollChoicePresets.visibility = View.GONE
        }

        if (spec.secondaryLabel != null) {
            binding.layoutSecondary.visibility = View.VISIBLE
            binding.tvSecondaryLabel.text = spec.secondaryLabel
            binding.etSecondaryPattern.hint = spec.secondaryHint.orEmpty()
            val initialSecondary = if (spec.type == TriggerApiType.DATE_WEEKDAY_MONTH && existing != null) {
                val rawP = existing.primaryPattern().trim().uppercase(Locale.US)
                if (rawP == "WEEKDAYS" || rawP == "WEEKENDS") {
                    DateRuleMatcher.formatWeekdays(DateRuleMatcher.parseSelectedWeekdays(rawP, existing.secondaryPattern()))
                } else {
                    existing.secondaryPattern()
                }
            } else {
                existing?.secondaryPattern().orEmpty()
            }
            binding.etSecondaryPattern.setText(initialSecondary)

            if (spec.type == TriggerApiType.DATE_WEEKDAY_MONTH) {
                bindDatePickers(binding)
            }

            if (spec.type == TriggerApiType.NOTIFICATION_RECEIVED || spec.type == TriggerApiType.NOTIFICATION_REMOVED) {
                binding.btnPickSecondaryApp.visibility = View.VISIBLE
                binding.btnPickSecondaryApp.setOnClickListener {
                    AppPickerDialog.show(context, launchableOnly = false, title = "Filter by App Package") { pkg ->
                        binding.etSecondaryPattern.setText(pkg)
                    }
                }
            }

            if (spec.type == TriggerApiType.LOCATION_GEOFENCE) {
                binding.btnUseCurrentGps.visibility = View.VISIBLE
                binding.btnUseCurrentGps.setOnClickListener {
                    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    if (!hasLoc) {
                        Toast.makeText(context, "Grant Location permission in Permissions Hub first", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    binding.btnUseCurrentGps.isEnabled = false
                    binding.btnUseCurrentGps.text = "Locating..."
                    dialogScope.launch {
                        val app = context.applicationContext as IfThenApp
                        val snap = runCatching {
                            app.actionRunner.fetchLocationOnDemand(timeoutSec = 8, useCellFallback = true)
                        }.getOrNull()
                        if (snap?.lat != null && snap.lng != null) {
                            binding.etSecondaryPattern.setText(String.format(Locale.US, "%.6f,%.6f", snap.lat, snap.lng))
                            Toast.makeText(context, "Filled from ${snap.source}", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Could not fetch current location", Toast.LENGTH_SHORT).show()
                        }
                        binding.btnUseCurrentGps.isEnabled = true
                        binding.btnUseCurrentGps.text = "Use Current GPS"
                    }
                }
            }
        }

        if (spec.extraFieldLabel != null) {
            binding.layoutExtra.visibility = View.VISIBLE
            binding.tvExtraLabel.text = spec.extraFieldLabel
            binding.etExtraValue.hint = spec.extraFieldHint.orEmpty()
            binding.etExtraValue.setText(existing?.params?.get("extra").orEmpty())
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (existing == null) "Add to IF" else "Update IF") { _, _ ->
                val selectedMode: MatchMode = spec.allowedMatchModes.getOrElse(binding.spinnerMatchMode.selectedItemPosition) {
                    spec.defaultMatchMode
                }
                val params = LinkedHashMap<String, String>()
                params["pattern"] = binding.etPrimaryPattern.text?.toString().orEmpty().trim()
                if (spec.secondaryLabel != null) {
                    params["secondary"] = binding.etSecondaryPattern.text?.toString().orEmpty().trim()
                }
                if (spec.extraFieldLabel != null) {
                    params["extra"] = binding.etExtraValue.text?.toString().orEmpty().trim()
                }
                val joinOp = if (showJoinOp && binding.rbOr.isChecked) LogicalOp.OR else LogicalOp.AND
                val cond = (existing ?: TriggerCondition(triggerType = spec.type)).copy(
                    triggerType = spec.type,
                    matchMode = selectedMode,
                    params = params,
                    joinOpWithPrevious = joinOp
                )
                onSave(cond)
            }
            .create()
        dialog.setOnDismissListener { dialogScope.cancel() }
        dialog.show()
    }

    private fun bindDatePickers(binding: DialogIfConditionConfigBinding) {
        val dayCheckboxes = listOf(
            DayOfWeek.MONDAY to binding.cbMon,
            DayOfWeek.TUESDAY to binding.cbTue,
            DayOfWeek.WEDNESDAY to binding.cbWed,
            DayOfWeek.THURSDAY to binding.cbThu,
            DayOfWeek.FRIDAY to binding.cbFri,
            DayOfWeek.SATURDAY to binding.cbSat,
            DayOfWeek.SUNDAY to binding.cbSun
        )
        val weekdayPresets = listOf(
            binding.btnPresetWeekdays to setOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
            ),
            binding.btnPresetWeekends to setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            binding.btnPresetAllDays to DayOfWeek.entries.toSet(),
            binding.btnPresetClearDays to emptySet()
        )
        val syncWeekdays = bindCheckboxDropdownPicker(
            containerView = binding.layoutWeekdayPickerContainer,
            toggleView = binding.btnToggleWeekdayDropdown,
            listView = binding.layoutWeekdayDropdownList,
            summaryView = binding.tvWeekdayDropdownSummary,
            chevronView = binding.ivWeekdayDropdownChevron,
            etPrimary = binding.etPrimaryPattern,
            etSecondary = binding.etSecondaryPattern,
            items = dayCheckboxes,
            presets = weekdayPresets,
            emptySummary = "Select Weekdays (Tap to pick)",
            summaryPrefix = "Days",
            parseSelected = DateRuleMatcher::parseSelectedWeekdays,
            formatSelected = DateRuleMatcher::formatWeekdays
        )

        val monthCheckboxes = listOf(
            Month.JANUARY to binding.cbJan,
            Month.FEBRUARY to binding.cbFeb,
            Month.MARCH to binding.cbMar,
            Month.APRIL to binding.cbApr,
            Month.MAY to binding.cbMay,
            Month.JUNE to binding.cbJun,
            Month.JULY to binding.cbJul,
            Month.AUGUST to binding.cbAug,
            Month.SEPTEMBER to binding.cbSep,
            Month.OCTOBER to binding.cbOct,
            Month.NOVEMBER to binding.cbNov,
            Month.DECEMBER to binding.cbDec
        )
        val monthPresets = listOf(
            binding.btnPresetQ1 to setOf(Month.JANUARY, Month.FEBRUARY, Month.MARCH),
            binding.btnPresetQ2 to setOf(Month.APRIL, Month.MAY, Month.JUNE),
            binding.btnPresetQ3 to setOf(Month.JULY, Month.AUGUST, Month.SEPTEMBER),
            binding.btnPresetQ4 to setOf(Month.OCTOBER, Month.NOVEMBER, Month.DECEMBER),
            binding.btnPresetAllMonths to Month.entries.toSet(),
            binding.btnPresetClearMonths to emptySet()
        )
        val syncMonths = bindCheckboxDropdownPicker(
            containerView = binding.layoutMonthPickerContainer,
            toggleView = binding.btnToggleMonthDropdown,
            listView = binding.layoutMonthDropdownList,
            summaryView = binding.tvMonthDropdownSummary,
            chevronView = binding.ivMonthDropdownChevron,
            etPrimary = binding.etPrimaryPattern,
            etSecondary = binding.etSecondaryPattern,
            items = monthCheckboxes,
            presets = monthPresets,
            emptySummary = "Select Months (Tap to pick)",
            summaryPrefix = "Months",
            parseSelected = { _, secondary -> DateRuleMatcher.parseSelectedMonths(secondary) },
            formatSelected = DateRuleMatcher::formatMonths
        )

        fun updateDatePickerVisibility() {
            val mode = binding.etPrimaryPattern.text?.toString().orEmpty().trim().uppercase(Locale.US)
            val isWeekdayMode = mode.isEmpty() || mode == "WEEKDAY" || mode == "WEEKDAYS" ||
                mode == "WEEKENDS" || mode == "DAYS" || mode == "DAY_OF_WEEK"
            val isMonthMode = mode == "MONTH" || mode == "MONTHS"
            binding.layoutWeekdayPickerContainer.visibility = if (isWeekdayMode) View.VISIBLE else View.GONE
            binding.layoutMonthPickerContainer.visibility = if (isMonthMode) View.VISIBLE else View.GONE
            binding.etSecondaryPattern.hint = secondaryHintForDateMode(mode)
            if (isWeekdayMode) syncWeekdays()
            if (isMonthMode) syncMonths()
        }

        binding.etPrimaryPattern.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateDatePickerVisibility()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        binding.etSecondaryPattern.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (binding.layoutWeekdayPickerContainer.visibility == View.VISIBLE) syncWeekdays()
                if (binding.layoutMonthPickerContainer.visibility == View.VISIBLE) syncMonths()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        updateDatePickerVisibility()
    }

    private fun <T> bindCheckboxDropdownPicker(
        containerView: View,
        toggleView: View,
        listView: View,
        summaryView: TextView,
        chevronView: ImageView,
        etPrimary: EditText,
        etSecondary: EditText,
        items: List<Pair<T, CheckBox>>,
        presets: List<Pair<View, Set<T>>>,
        emptySummary: String,
        summaryPrefix: String,
        parseSelected: (primary: String, secondary: String) -> Set<T>,
        formatSelected: (Set<T>) -> String
    ): () -> Unit {
        var dropdownExpanded = false
        var isSyncing = false

        fun updateSummary(selected: Set<T>) {
            summaryView.text = if (selected.isEmpty()) {
                emptySummary
            } else {
                "$summaryPrefix: ${formatSelected(selected)}"
            }
        }

        fun syncFromText() {
            if (isSyncing) return
            isSyncing = true
            val selected = parseSelected(
                etPrimary.text?.toString().orEmpty(),
                etSecondary.text?.toString().orEmpty()
            )
            for ((item, cb) in items) {
                cb.isChecked = selected.contains(item)
            }
            updateSummary(selected)
            isSyncing = false
        }

        fun writeSecondaryText(selected: Set<T>) {
            val formatted = formatSelected(selected)
            if (etSecondary.text?.toString() != formatted) {
                etSecondary.setText(formatted)
            }
            updateSummary(selected)
        }

        fun applySelection(selected: Set<T>) {
            isSyncing = true
            for ((item, cb) in items) {
                cb.isChecked = selected.contains(item)
            }
            writeSecondaryText(selected)
            isSyncing = false
        }

        fun pushFromCheckboxes() {
            if (isSyncing || containerView.visibility != View.VISIBLE) return
            isSyncing = true
            val selected = items.filter { it.second.isChecked }.map { it.first }.toSet()
            writeSecondaryText(selected)
            isSyncing = false
        }

        toggleView.setOnClickListener {
            dropdownExpanded = !dropdownExpanded
            listView.visibility = if (dropdownExpanded) View.VISIBLE else View.GONE
            chevronView.setImageResource(
                if (dropdownExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
            )
        }

        for ((_, cb) in items) {
            cb.setOnCheckedChangeListener { _, _ -> pushFromCheckboxes() }
        }

        for ((presetBtn, presetSet) in presets) {
            presetBtn.setOnClickListener { applySelection(presetSet) }
        }

        return ::syncFromText
    }

    private fun secondaryHintForDateMode(mode: String): String = when (mode) {
        "MONTH", "MONTHS" -> "e.g. JAN,DEC or 1,6,12"
        "DATE", "EXACT_DATE", "MONTH_DAY" -> "e.g. 2026-12-25 or 12-25"
        "DAY_OF_MONTH", "DAY" -> "e.g. 1,15 or LAST"
        else -> "MON,TUE,WED,THU,FRI"
    }
}

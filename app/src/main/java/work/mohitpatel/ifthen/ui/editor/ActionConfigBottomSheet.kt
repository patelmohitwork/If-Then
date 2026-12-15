package work.mohitpatel.ifthen.ui.editor

import android.content.Context
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ActionApiSpec
import work.mohitpatel.ifthen.data.catalog.ActionFieldKind
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.databinding.BottomSheetActionConfigBinding

object ActionConfigBottomSheet {

    fun show(
        context: Context,
        spec: ActionApiSpec,
        existing: ActionStep?,
        showJoinOp: Boolean,
        onPickMusic: ((useSystemRingtone: Boolean, onPicked: (uri: String, label: String) -> Unit) -> Unit)? = null,
        onSave: (ActionStep) -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val binding = BottomSheetActionConfigBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.tvActionTitle.text = spec.title
        binding.tvActionSubtitle.text = spec.subtitle

        if (showJoinOp) {
            binding.layoutActionJoin.visibility = View.VISIBLE
            val join = existing?.joinOpWithPrevious ?: LogicalOp.AND
            binding.rbActionAnd.isChecked = join == LogicalOp.AND
            binding.rbActionOr.isChecked = join == LogicalOp.OR
        }

        val valueExtractors = LinkedHashMap<String, () -> String>()
        val textEditors = LinkedHashMap<String, EditText>()
        var focusedEditText: EditText? = null
        var anyWildcardField = false

        for (field in spec.fields) {
            val currentValue = existing?.params?.get(field.key) ?: field.defaultValue
            when (field.kind) {
                ActionFieldKind.CHOICE -> {
                    val label = TextView(context).apply {
                        text = field.label
                        textSize = 12f
                        setPadding(0, 14, 0, 4)
                    }
                    val spinner = Spinner(context).apply {
                        adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, field.options)
                        val idx = field.options.indexOf(currentValue).coerceAtLeast(0)
                        setSelection(idx)
                    }
                    binding.containerFields.addView(label)
                    binding.containerFields.addView(spinner)
                    valueExtractors[field.key] = {
                        field.options.getOrElse(spinner.selectedItemPosition) { field.defaultValue }
                    }
                }
                ActionFieldKind.BOOLEAN -> {
                    val sw = MaterialSwitch(context).apply {
                        text = field.label
                        isChecked = currentValue.equals("true", ignoreCase = true)
                        setPadding(0, 12, 0, 8)
                    }
                    binding.containerFields.addView(sw)
                    valueExtractors[field.key] = { if (sw.isChecked) "true" else "false" }
                }
                else -> {
                    if (field.supportsWildcards) anyWildcardField = true
                    val til = TextInputLayout(
                        context,
                        null,
                        com.google.android.material.R.attr.textInputOutlinedStyle
                    ).apply {
                        hint = field.label
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = 12 }
                    }
                    val et = TextInputEditText(til.context).apply {
                        setText(currentValue)
                        inputType = when (field.kind) {
                            ActionFieldKind.NUMBER -> InputType.TYPE_CLASS_NUMBER
                            ActionFieldKind.MULTILINE -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                            else -> InputType.TYPE_CLASS_TEXT
                        }
                        if (field.kind == ActionFieldKind.MULTILINE) {
                            minLines = 2
                            maxLines = 5
                        }
                        setOnFocusChangeListener { _, hasFocus ->
                            if (hasFocus) focusedEditText = this
                        }
                    }
                    if (focusedEditText == null && field.supportsWildcards) {
                        focusedEditText = et
                    }
                    til.addView(et)
                    binding.containerFields.addView(til)
                    textEditors[field.key] = et
                    if (spec.type == ActionApiType.OPEN_APP && field.key == "package_name") {
                        val pickBtn = com.google.android.material.button.MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle
                        ).apply {
                            text = "Pick Installed App"
                            textSize = 12f
                            setIconResource(R.drawable.ic_apps)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = 8 }
                            setOnClickListener {
                                AppPickerDialog.show(context, launchableOnly = true, title = "Choose App to Launch") { pkg ->
                                    et.setText(pkg)
                                }
                            }
                        }
                        binding.containerFields.addView(pickBtn)
                    } else if (spec.type == ActionApiType.PLAY_MUSIC_ALARM && field.key == "audio_uri") {
                        val btnRow = LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = 8 }
                        }
                        val btnFile = com.google.android.material.button.MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle
                        ).apply {
                            text = "Choose Music File"
                            textSize = 11.5f
                            setIconResource(R.drawable.ic_volume)
                            setOnClickListener {
                                onPickMusic?.invoke(false) { uri, label ->
                                    et.setText(uri)
                                    textEditors["track_name"]?.setText(label)
                                }
                            }
                        }
                        val btnRingtone = com.google.android.material.button.MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle
                        ).apply {
                            text = "System Alarm"
                            textSize = 11.5f
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply { marginStart = 12 }
                            setOnClickListener {
                                onPickMusic?.invoke(true) { uri, label ->
                                    et.setText(uri)
                                    textEditors["track_name"]?.setText(label)
                                }
                            }
                        }
                        btnRow.addView(btnFile)
                        btnRow.addView(btnRingtone)
                        binding.containerFields.addView(btnRow)
                    }
                    valueExtractors[field.key] = { et.text?.toString().orEmpty() }
                }
            }
        }

        if (anyWildcardField) {
            binding.tvWildcardHeader.visibility = View.VISIBLE
            binding.chipGroupWildcards.visibility = View.VISIBLE
            for (token in ApiCatalog.availableWildcards) {
                val chip = Chip(context).apply {
                    text = token
                    isClickable = true
                    setChipBackgroundColorResource(R.color.if_badge_bg)
                    setOnClickListener {
                        val target = focusedEditText ?: return@setOnClickListener
                        val start = target.selectionStart.coerceAtLeast(0)
                        val end = target.selectionEnd.coerceAtLeast(0)
                        target.text?.replace(minOf(start, end), maxOf(start, end), token)
                    }
                }
                binding.chipGroupWildcards.addView(chip)
            }
        } else {
            binding.tvWildcardHeader.visibility = View.GONE
            binding.chipGroupWildcards.visibility = View.GONE
        }

        val isLoopControl = spec.type == ActionApiType.FOR_LOOP || spec.type == ActionApiType.END_FOR
        binding.layoutRepeatOptions.visibility = if (isLoopControl) View.GONE else View.VISIBLE
        binding.etRepeatCount.setText((existing?.repeatCount ?: 1).toString())
        binding.etRepeatDelay.setText((existing?.repeatDelaySec ?: 0).toString())

        binding.btnCancelAction.setOnClickListener { dialog.dismiss() }
        binding.btnConfirmAction.setOnClickListener {
            val params = LinkedHashMap<String, String>()
            for ((k, fn) in valueExtractors) {
                params[k] = fn()
            }
            val joinOp = if (showJoinOp && binding.rbActionOr.isChecked) LogicalOp.OR else LogicalOp.AND
            val repCount = if (isLoopControl) 1 else (binding.etRepeatCount.text?.toString()?.toIntOrNull() ?: 1).coerceIn(1, 100)
            val repDelay = if (isLoopControl) 0 else (binding.etRepeatDelay.text?.toString()?.toIntOrNull() ?: 0).coerceIn(0, 300)
            val step = (existing ?: ActionStep(actionType = spec.type)).copy(
                actionType = spec.type,
                params = params,
                joinOpWithPrevious = joinOp,
                repeatCount = repCount,
                repeatDelaySec = repDelay
            )
            dialog.dismiss()
            onSave(step)
        }

        dialog.show()
    }
}

package work.mohitpatel.ifthen.ui.main

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.databinding.ItemRuleCardBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RulesAdapter(
    private val onToggleEnabled: (Rule, Boolean) -> Unit,
    private val onPinWidget: (Rule) -> Unit,
    private val onTestRule: (Rule) -> Unit,
    private val onEditRule: (Rule) -> Unit,
    private val onDeleteRule: (Rule) -> Unit
) : ListAdapter<Rule, RulesAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRuleCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemRuleCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(rule: Rule) {
            binding.tvRuleName.text = if (rule.requireTriggerPassword) "${rule.name} 🔒" else rule.name
            binding.switchRuleEnabled.setOnCheckedChangeListener(null)
            binding.switchRuleEnabled.isChecked = rule.enabled
            binding.switchRuleEnabled.setOnCheckedChangeListener { _, checked ->
                onToggleEnabled(rule, checked)
            }

            binding.tvIfSummary.text = buildIfSummary(rule)
            binding.tvThenSummary.text = buildThenSummary(rule)
            binding.tvLastTriggered.text = if (rule.lastTriggeredAt > 0L) {
                val fmt = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
                "Last run: ${fmt.format(Date(rule.lastTriggeredAt))}"
            } else {
                "Never run"
            }

            binding.btnPinWidget.setOnClickListener { onPinWidget(rule) }
            binding.btnTestRule.setOnClickListener { onTestRule(rule) }
            binding.btnEditRule.setOnClickListener { onEditRule(rule) }
            binding.btnDeleteRule.setOnClickListener { onDeleteRule(rule) }
            binding.root.setOnClickListener { onEditRule(rule) }
        }

        private fun buildIfSummary(rule: Rule): String {
            if (rule.conditions.isEmpty()) return "IF (no conditions)"
            val sb = StringBuilder("IF ")
            rule.conditions.forEachIndexed { idx, c ->
                if (idx > 0) sb.append(" ${c.joinOpWithPrevious.name} ")
                val title = ApiCatalog.triggerSpec(c.triggerType).title
                val pat = c.primaryPattern().ifBlank { "*" }
                val sec = c.secondaryPattern()
                val label = if (c.triggerType == work.mohitpatel.ifthen.data.model.TriggerApiType.DATE_WEEKDAY_MONTH && sec.isNotBlank()) {
                    "$pat: $sec"
                } else {
                    pat
                }
                sb.append("$title ($label)")
            }
            return sb.toString()
        }

        private fun buildThenSummary(rule: Rule): String {
            if (rule.actions.isEmpty()) return "THEN (no actions)"
            val sb = StringBuilder("THEN ")
            rule.actions.forEachIndexed { idx, a ->
                if (idx > 0) sb.append(" ${a.joinOpWithPrevious.name} ")
                val title = ApiCatalog.actionSpec(a.actionType).title
                val timesSuffix = when {
                    a.actionType == work.mohitpatel.ifthen.data.model.ActionApiType.FOR_LOOP -> " [×${a.params["times"] ?: "3"}]"
                    a.repeatCount > 1 -> " [×${a.repeatCount}]"
                    else -> ""
                }
                sb.append("$title$timesSuffix")
            }
            return sb.toString()
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Rule>() {
            override fun areItemsTheSame(oldItem: Rule, newItem: Rule): Boolean = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: Rule, newItem: Rule): Boolean = oldItem == newItem
        }
    }
}

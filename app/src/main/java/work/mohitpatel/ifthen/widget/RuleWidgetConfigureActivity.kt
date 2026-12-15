package work.mohitpatel.ifthen.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.Rule
import work.mohitpatel.ifthen.databinding.ActivityWidgetConfigureBinding
import work.mohitpatel.ifthen.databinding.ItemWidgetRuleChoiceBinding
import work.mohitpatel.ifthen.ui.applyWhiteEdgeToEdgeInsets

class RuleWidgetConfigureActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWidgetConfigureBinding
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        binding = ActivityWidgetConfigureBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyWhiteEdgeToEdgeInsets(binding.root)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val app = application as IfThenApp
        val rules = app.repository.rules.value
        binding.tvWidgetEmpty.visibility = if (rules.isEmpty()) View.VISIBLE else View.GONE

        binding.widgetRulesRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.widgetRulesRecyclerView.adapter = ChoiceAdapter(rules) { chosen ->
            RuleShortcutWidgetProvider.bindRuleToWidget(this, appWidgetId, chosen.id)
            RuleShortcutWidgetProvider.updateWidget(
                this,
                AppWidgetManager.getInstance(this),
                appWidgetId
            )
            val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            setResult(RESULT_OK, resultIntent)
            finish()
        }
    }

    private class ChoiceAdapter(
        private val items: List<Rule>,
        private val onPick: (Rule) -> Unit
    ) : RecyclerView.Adapter<ChoiceAdapter.VH>() {

        class VH(val binding: ItemWidgetRuleChoiceBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return VH(ItemWidgetRuleChoiceBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val rule = items[position]
            holder.binding.tvChoiceRuleName.text = rule.name
            val actionsStr = rule.actions.joinToString(" -> ") {
                ApiCatalog.actionSpec(it.actionType).title
            }
            holder.binding.tvChoiceRuleSummary.text = "THEN $actionsStr"
            holder.binding.root.setOnClickListener { onPick(rule) }
        }

        override fun getItemCount(): Int = items.size
    }
}

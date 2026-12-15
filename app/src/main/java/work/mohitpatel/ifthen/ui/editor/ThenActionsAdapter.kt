package work.mohitpatel.ifthen.ui.editor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.databinding.ItemThenActionCardBinding

class ThenActionsAdapter(
    private val onToggleJoinOp: (Int) -> Unit,
    private val onMoveUp: (Int) -> Unit,
    private val onMoveDown: (Int) -> Unit,
    private val onInfo: (Int) -> Unit,
    private val onEdit: (Int) -> Unit,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<ThenActionsAdapter.ViewHolder>() {

    private val items = ArrayList<ActionStep>()
    private val indentDepths = ArrayList<Int>()

    fun submit(list: List<ActionStep>) {
        items.clear()
        items.addAll(list)
        indentDepths.clear()
        var depth = 0
        for (s in items) {
            if (s.actionType == ActionApiType.END_FOR && depth > 0) depth--
            indentDepths.add(depth)
            if (s.actionType == ActionApiType.FOR_LOOP && (s.params["scope"] ?: "UNTIL_END_FOR") == "UNTIL_END_FOR") {
                depth++
            }
        }
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemThenActionCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val binding: ItemThenActionCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(step: ActionStep, position: Int) {
            val ctx = binding.root.context
            if (position == 0) {
                binding.btnJoinOp.visibility = View.GONE
            } else {
                binding.btnJoinOp.visibility = View.VISIBLE
                val isOr = step.joinOpWithPrevious == LogicalOp.OR
                binding.btnJoinOp.text = if (isOr) "OR • Fallback if prev fails" else "AND • Also run"
                binding.btnJoinOp.setBackgroundResource(if (isOr) R.drawable.bg_pill_or else R.drawable.bg_pill_and)
                binding.btnJoinOp.setTextColor(
                    ContextCompat.getColor(ctx, if (isOr) R.color.or_pill_text else R.color.and_pill_text)
                )
                binding.btnJoinOp.setOnClickListener { onToggleJoinOp(position) }
            }

            val depth = indentDepths.getOrElse(position) { 0 }
            val lp = binding.root.layoutParams as? ViewGroup.MarginLayoutParams
            lp?.marginStart = (depth * 18 * ctx.resources.displayMetrics.density).toInt()
            binding.root.layoutParams = lp

            val spec = ApiCatalog.actionSpec(step.actionType)
            binding.tvStepIndex.text = (position + 1).toString()
            binding.ivIcon.setImageResource(spec.iconRes)
            val repeatTag = if (step.repeatCount > 1) " ×${step.repeatCount}" else ""
            binding.tvTitle.text = "${spec.title}$repeatTag"
            binding.tvDetail.text = when {
                step.actionType == ActionApiType.FOR_LOOP -> {
                    val t = step.params["times"] ?: "3"
                    val d = step.params["delay_sec"] ?: "1"
                    val sc = step.params["scope"] ?: "UNTIL_END_FOR"
                    "Runs $t time(s) • ${d}s gap • $sc"
                }
                step.params.isEmpty() && step.repeatCount <= 1 -> spec.subtitle
                else -> {
                    val base = step.params.entries.joinToString(" • ") { "${it.key}=${it.value.take(28)}" }
                    if (step.repeatCount > 1) {
                        val gap = if (step.repeatDelaySec > 0) " (${step.repeatDelaySec}s gap)" else ""
                        "Run ×${step.repeatCount}$gap" + if (base.isNotBlank()) " • $base" else ""
                    } else {
                        base
                    }
                }
            }

            binding.btnMoveUp.visibility = if (position > 0) View.VISIBLE else View.INVISIBLE
            binding.btnMoveDown.visibility = if (position < items.size - 1) View.VISIBLE else View.INVISIBLE
            binding.btnMoveUp.setOnClickListener { onMoveUp(position) }
            binding.btnMoveDown.setOnClickListener { onMoveDown(position) }
            binding.btnInfo.setOnClickListener { onInfo(position) }
            binding.btnEdit.setOnClickListener { onEdit(position) }
            binding.root.setOnClickListener { onEdit(position) }
            binding.btnRemove.setOnClickListener { onRemove(position) }
        }
    }
}

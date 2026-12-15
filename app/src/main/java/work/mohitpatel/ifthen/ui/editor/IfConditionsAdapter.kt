package work.mohitpatel.ifthen.ui.editor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.data.model.TriggerCondition
import work.mohitpatel.ifthen.databinding.ItemIfConditionCardBinding

class IfConditionsAdapter(
    private val onToggleJoinOp: (Int) -> Unit,
    private val onInfo: (Int) -> Unit,
    private val onEdit: (Int) -> Unit,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<IfConditionsAdapter.ViewHolder>() {

    private val items = ArrayList<TriggerCondition>()

    fun submit(list: List<TriggerCondition>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemIfConditionCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val binding: ItemIfConditionCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(cond: TriggerCondition, position: Int) {
            val ctx = binding.root.context
            if (position == 0) {
                binding.btnJoinOp.visibility = View.GONE
            } else {
                binding.btnJoinOp.visibility = View.VISIBLE
                val isOr = cond.joinOpWithPrevious == LogicalOp.OR
                binding.btnJoinOp.text = if (isOr) "OR (tap to switch)" else "AND (tap to switch)"
                binding.btnJoinOp.setBackgroundResource(if (isOr) R.drawable.bg_pill_or else R.drawable.bg_pill_and)
                binding.btnJoinOp.setTextColor(
                    ContextCompat.getColor(ctx, if (isOr) R.color.or_pill_text else R.color.and_pill_text)
                )
                binding.btnJoinOp.setOnClickListener { onToggleJoinOp(position) }
            }

            val spec = ApiCatalog.triggerSpec(cond.triggerType)
            binding.ivIcon.setImageResource(spec.iconRes)
            binding.tvTitle.text = spec.title

            val p = cond.primaryPattern().ifBlank { "*" }
            val s = cond.secondaryPattern()
            val detail = buildString {
                append("${cond.matchMode.label}: $p")
                if (s.isNotBlank()) append(" | Filter: $s")
            }
            binding.tvDetail.text = detail

            binding.btnInfo.setOnClickListener { onInfo(position) }
            binding.btnEdit.setOnClickListener { onEdit(position) }
            binding.root.setOnClickListener { onEdit(position) }
            binding.btnRemove.setOnClickListener { onRemove(position) }
        }
    }
}

package work.mohitpatel.ifthen.ui.logs

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.model.ExecutionLog
import work.mohitpatel.ifthen.databinding.ItemExecutionLogBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExecutionLogAdapter : ListAdapter<ExecutionLog, ExecutionLogAdapter.ViewHolder>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemExecutionLogBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemExecutionLogBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(log: ExecutionLog) {
            val ctx = binding.root.context
            binding.tvLogRuleName.text = log.ruleName
            binding.tvLogStatus.text = if (log.success) "OK" else "PARTIAL"
            binding.tvLogStatus.setBackgroundResource(if (log.success) R.drawable.bg_pill_and else R.drawable.bg_pill_or)
            binding.tvLogStatus.setTextColor(
                ContextCompat.getColor(ctx, if (log.success) R.color.and_pill_text else R.color.or_pill_text)
            )
            binding.tvLogTrigger.text = "IF: ${log.triggerSummary} • ${log.actionsSummary}"
            binding.tvLogDetail.text = log.detail
            val fmt = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
            binding.tvLogTime.text = fmt.format(Date(log.executedAt))
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ExecutionLog>() {
            override fun areItemsTheSame(oldItem: ExecutionLog, newItem: ExecutionLog): Boolean = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: ExecutionLog, newItem: ExecutionLog): Boolean = oldItem == newItem
        }
    }
}

package work.mohitpatel.ifthen.ui.permissions

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.databinding.ItemPermissionRowBinding

data class PermissionStatusItem(
    val id: String,
    val title: String,
    val description: String,
    val granted: Boolean,
    val onGrantClick: () -> Unit
)

class PermissionItemAdapter : RecyclerView.Adapter<PermissionItemAdapter.ViewHolder>() {

    private val items = ArrayList<PermissionStatusItem>()

    fun submit(list: List<PermissionStatusItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPermissionRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val binding: ItemPermissionRowBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: PermissionStatusItem) {
            val ctx = binding.root.context
            binding.tvPermTitle.text = item.title
            binding.tvPermDesc.text = item.description
            if (item.granted) {
                binding.btnPermAction.text = "Granted"
                binding.btnPermAction.setTextColor(ContextCompat.getColor(ctx, R.color.and_pill_text))
                binding.btnPermAction.isEnabled = false
            } else {
                binding.btnPermAction.text = "Grant"
                binding.btnPermAction.setTextColor(ContextCompat.getColor(ctx, R.color.primary_blue))
                binding.btnPermAction.isEnabled = true
                binding.btnPermAction.setOnClickListener { item.onGrantClick() }
            }
        }
    }
}

package work.mohitpatel.ifthen.ui.editor

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.catalog.ActionApiSpec
import work.mohitpatel.ifthen.data.catalog.TriggerApiSpec
import work.mohitpatel.ifthen.data.model.ApiCategory
import work.mohitpatel.ifthen.databinding.ItemApiPickerBinding

class IfApiAdapter(
    private val allSpecs: List<TriggerApiSpec>,
    private val onPick: (TriggerApiSpec) -> Unit,
    private val onInfo: (TriggerApiSpec) -> Unit
) : RecyclerView.Adapter<IfApiAdapter.ViewHolder>() {

    private var filtered: List<TriggerApiSpec> = allSpecs
    private var currentQuery: String = ""
    private var currentCategory: ApiCategory = ApiCategory.ALL

    fun filter(query: String = currentQuery, category: ApiCategory = currentCategory) {
        currentQuery = query
        currentCategory = category
        val q = query.trim().lowercase()
        filtered = allSpecs.filter { spec ->
            val catOk = category == ApiCategory.ALL || spec.category == category
            val qOk = q.isEmpty() ||
                spec.title.lowercase().contains(q) ||
                spec.subtitle.lowercase().contains(q) ||
                spec.type.name.lowercase().contains(q)
            catOk && qOk
        }
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemApiPickerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(filtered[position])
    }

    override fun getItemCount(): Int = filtered.size

    inner class ViewHolder(private val binding: ItemApiPickerBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(spec: TriggerApiSpec) {
            val ctx = binding.root.context
            binding.ivApiIcon.setImageResource(spec.iconRes)
            binding.ivApiIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.primary_blue))
            binding.tvApiTitle.text = spec.title
            val liveHint = if (spec.supportsLiveStateCheck) " • AND-ready" else ""
            binding.tvApiSubtitle.text = "${spec.category.label}$liveHint"
            binding.tvApiBadge.text = "+ IF"
            binding.tvApiBadge.setBackgroundResource(R.drawable.bg_pill_if)
            binding.tvApiBadge.setTextColor(ContextCompat.getColor(ctx, R.color.if_badge_text))
            binding.btnApiInfo.setOnClickListener { onInfo(spec) }
            binding.root.setOnClickListener { onPick(spec) }
        }
    }
}

class ThenApiAdapter(
    private val allSpecs: List<ActionApiSpec>,
    private val onPick: (ActionApiSpec) -> Unit,
    private val onInfo: (ActionApiSpec) -> Unit
) : RecyclerView.Adapter<ThenApiAdapter.ViewHolder>() {

    private var filtered: List<ActionApiSpec> = allSpecs
    private var currentQuery: String = ""
    private var currentCategory: ApiCategory = ApiCategory.ALL

    fun filter(query: String = currentQuery, category: ApiCategory = currentCategory) {
        currentQuery = query
        currentCategory = category
        val q = query.trim().lowercase()
        filtered = allSpecs.filter { spec ->
            val catOk = category == ApiCategory.ALL || spec.category == category
            val qOk = q.isEmpty() ||
                spec.title.lowercase().contains(q) ||
                spec.subtitle.lowercase().contains(q) ||
                spec.type.name.lowercase().contains(q)
            catOk && qOk
        }
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemApiPickerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(filtered[position])
    }

    override fun getItemCount(): Int = filtered.size

    inner class ViewHolder(private val binding: ItemApiPickerBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(spec: ActionApiSpec) {
            val ctx = binding.root.context
            binding.ivApiIcon.setImageResource(spec.iconRes)
            binding.ivApiIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.then_badge_text))
            binding.tvApiTitle.text = spec.title
            binding.tvApiSubtitle.text = spec.category.label
            binding.tvApiBadge.text = "+ THEN"
            binding.tvApiBadge.setBackgroundResource(R.drawable.bg_pill_then)
            binding.tvApiBadge.setTextColor(ContextCompat.getColor(ctx, R.color.then_badge_text))
            binding.btnApiInfo.setOnClickListener { onInfo(spec) }
            binding.root.setOnClickListener { onPick(spec) }
        }
    }
}

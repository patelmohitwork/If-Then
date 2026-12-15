package work.mohitpatel.ifthen.ui.editor

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import work.mohitpatel.ifthen.databinding.DialogAppPickerBinding
import work.mohitpatel.ifthen.databinding.ItemAppPickerBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledAppEntry(
    val label: String,
    val packageName: String,
    val appInfo: ApplicationInfo
)

object AppPickerDialog {

    fun show(
        context: Context,
        launchableOnly: Boolean = false,
        title: String = "Choose Installed App",
        onPicked: (packageName: String) -> Unit
    ) {
        val binding = DialogAppPickerBinding.inflate(LayoutInflater.from(context))
        binding.tvAppPickerTitle.text = title

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val iconCache = LruCache<String, Drawable>(64)
        val pm = context.packageManager

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setNegativeButton("Cancel", null)
            .create()

        val adapter = AppsAdapter(pm, iconCache) { chosen ->
            dialog.dismiss()
            onPicked(chosen.packageName)
        }
        binding.appsRecyclerView.layoutManager = LinearLayoutManager(context)
        binding.appsRecyclerView.addItemDecoration(DividerItemDecoration(context, DividerItemDecoration.VERTICAL))
        binding.appsRecyclerView.adapter = adapter

        binding.etSearchApp.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adapter.filter(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.setOnDismissListener {
            scope.cancel()
            iconCache.evictAll()
        }

        dialog.show()

        scope.launch {
            val apps = withContext(Dispatchers.IO) {
                loadInstalledApps(pm, launchableOnly)
            }
            binding.progressApps.visibility = View.GONE
            adapter.submitAll(apps)
        }
    }

    private fun loadInstalledApps(pm: PackageManager, launchableOnly: Boolean): List<InstalledAppEntry> {
        val installed = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        val entries = ArrayList<InstalledAppEntry>(installed.size)
        for (info in installed) {
            val hasLaunch = pm.getLaunchIntentForPackage(info.packageName) != null
            val isUserApp = (info.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            if (launchableOnly && !hasLaunch) continue
            if (!launchableOnly && !isUserApp && !hasLaunch) continue
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
            entries.add(InstalledAppEntry(label = label, packageName = info.packageName, appInfo = info))
        }
        return entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    private class AppsAdapter(
        private val pm: PackageManager,
        private val iconCache: LruCache<String, Drawable>,
        private val onClick: (InstalledAppEntry) -> Unit
    ) : RecyclerView.Adapter<AppsAdapter.VH>() {

        private var fullList: List<InstalledAppEntry> = emptyList()
        private var filtered: List<InstalledAppEntry> = emptyList()

        class VH(val binding: ItemAppPickerBinding) : RecyclerView.ViewHolder(binding.root)

        fun submitAll(list: List<InstalledAppEntry>) {
            fullList = list
            filtered = list
            notifyDataSetChanged()
        }

        fun filter(query: String) {
            val q = query.trim().lowercase()
            filtered = if (q.isEmpty()) {
                fullList
            } else {
                fullList.filter {
                    it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            return VH(ItemAppPickerBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = filtered[position]
            holder.binding.tvAppLabel.text = item.label
            holder.binding.tvAppPackage.text = item.packageName
            val cached = iconCache.get(item.packageName)
            if (cached != null) {
                holder.binding.ivAppIcon.setImageDrawable(cached)
            } else {
                val icon = runCatching { item.appInfo.loadIcon(pm) }.getOrNull()
                if (icon != null) {
                    iconCache.put(item.packageName, icon)
                    holder.binding.ivAppIcon.setImageDrawable(icon)
                } else {
                    holder.binding.ivAppIcon.setImageResource(work.mohitpatel.ifthen.R.drawable.ic_apps)
                }
            }
            holder.binding.root.setOnClickListener { onClick(item) }
        }

        override fun getItemCount(): Int = filtered.size
    }
}

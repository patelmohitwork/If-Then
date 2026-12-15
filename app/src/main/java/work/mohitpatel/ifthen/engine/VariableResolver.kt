package work.mohitpatel.ifthen.engine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

interface DeviceRuntimeInfoProvider {
    fun getBatteryPercent(): Int
    fun getNetworkSummary(): String
    fun resolveContactName(phoneNumber: String): String
    suspend fun fetchLocationOnDemand(timeoutSec: Int = 10, useCellFallback: Boolean = true): LocationSnapshot?
    fun getWifiSsid(): String = "Unknown"
    fun getChargingStatus(): String = "Unknown"
    fun getStorageFreeSummary(): String = "Unknown"
    fun getUptimeSummary(): String = "Unknown"
    fun getDeviceModel(): String = "Android"
    fun getRuleVariable(key: String): String = ""
}

data class LocationSnapshot(
    val lat: Double?,
    val lng: Double?,
    val accuracyM: Float?,
    val source: String,
    val cellTowers: String = "",
    val towerCount: Int = 0
) {
    fun mapsLink(): String =
        if (lat != null && lng != null) {
            "https://maps.google.com/?q=${String.format(Locale.US, "%.6f,%.6f", lat, lng)}"
        } else {
            "Location unavailable ($source)"
        }
}

class ExecutionContext(
    val triggerVars: MutableMap<String, String> = LinkedHashMap(),
    var captures: List<String> = emptyList(),
    var location: LocationSnapshot? = null,
    val sentSmsRecipients: MutableSet<String> = LinkedHashSet(),
    val ruleId: String = "",
    val ruleName: String = ""
)

class VariableResolver(private val runtimeProvider: DeviceRuntimeInfoProvider) {

    suspend fun resolve(template: String, context: ExecutionContext): String {
        if (!template.contains('{')) return template

        val needsLocation = LOCATION_KEYS.any { template.contains(it) }
        if (needsLocation && context.location == null) {
            context.location = runtimeProvider.fetchLocationOnDemand(timeoutSec = 10, useCellFallback = true)
        }

        val sender = context.triggerVars["sender"].orEmpty()
        val senderName = context.triggerVars["sender_name"] ?: if (sender.isNotBlank()) {
            runtimeProvider.resolveContactName(sender).also { context.triggerVars["sender_name"] = it }
        } else {
            ""
        }

        val now = Date()
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now)

        val loc = context.location
        val latStr = loc?.lat?.let { String.format(Locale.US, "%.6f", it) } ?: "N/A"
        val lngStr = loc?.lng?.let { String.format(Locale.US, "%.6f", it) } ?: "N/A"
        val accStr = loc?.accuracyM?.toInt()?.toString() ?: "N/A"
        val mapsLink = loc?.mapsLink() ?: "Location unavailable"
        val locSource = loc?.source ?: "Not queried"
        val cellTowers = loc?.cellTowers.orEmpty()
        val towerCount = loc?.towerCount?.toString() ?: "0"

        var out = template
        val replacements = linkedMapOf(
            "{sender}" to sender,
            "{from}" to sender,
            "{sender_name}" to senderName,
            "{message}" to context.triggerVars["message"].orEmpty(),
            "{text}" to context.triggerVars["message"].orEmpty(),
            "{title}" to context.triggerVars["title"].orEmpty(),
            "{package}" to context.triggerVars["package"].orEmpty(),
            "{lat}" to latStr,
            "{lng}" to lngStr,
            "{accuracy}" to accStr,
            "{location}" to if (loc?.lat != null) "$latStr,$lngStr" else cellTowers.ifBlank { "Unavailable" },
            "{maps_link}" to mapsLink,
            "{location_source}" to locSource,
            "{cell_towers}" to cellTowers,
            "{tower_count}" to towerCount,
            "{battery}" to runtimeProvider.getBatteryPercent().toString(),
            "{time}" to timeStr,
            "{date}" to dateStr,
            "{network}" to runtimeProvider.getNetworkSummary(),
            "{loop_index}" to (context.triggerVars["loop_index"] ?: "1"),
            "{loop_count}" to (context.triggerVars["loop_count"] ?: "1")
        )
        if (out.contains("{wifi_ssid}")) replacements["{wifi_ssid}"] = runtimeProvider.getWifiSsid()
        if (out.contains("{charging}")) replacements["{charging}"] = runtimeProvider.getChargingStatus()
        if (out.contains("{storage_free}")) replacements["{storage_free}"] = runtimeProvider.getStorageFreeSummary()
        if (out.contains("{uptime}")) replacements["{uptime}"] = runtimeProvider.getUptimeSummary()
        if (out.contains("{device_model}")) replacements["{device_model}"] = runtimeProvider.getDeviceModel()
        if (out.contains("{tag_id}")) replacements["{tag_id}"] = context.triggerVars["tag_id"].orEmpty()
        if (out.contains("{nfc_payload}")) replacements["{nfc_payload}"] = context.triggerVars["nfc_payload"].orEmpty()

        for ((k, v) in replacements) {
            if (out.contains(k)) {
                out = out.replace(k, v)
            }
        }
        if (out.contains("{var:")) {
            out = Regex("\\{var:([^}]+)}").replace(out) { m ->
                runtimeProvider.getRuleVariable(m.groupValues[1].trim())
            }
        }
        for (idx in 1..5) {
            val token = "{capture_$idx}"
            if (out.contains(token)) {
                out = out.replace(token, context.captures.getOrElse(idx - 1) { "" })
            }
        }
        return out
    }

    companion object {
        private val LOCATION_KEYS = listOf(
            "{lat}", "{lng}", "{accuracy}", "{location}", "{maps_link}",
            "{location_source}", "{cell_towers}", "{tower_count}"
        )

        fun formatUptimeDuration(elapsedMs: Long): String {
            val totalMin = (elapsedMs / 60_000L).coerceAtLeast(0L)
            val days = totalMin / (24 * 60)
            val hours = (totalMin % (24 * 60)) / 60
            val mins = totalMin % 60
            return buildString {
                if (days > 0) append("${days}d ")
                if (hours > 0 || days > 0) append("${hours}h ")
                append("${mins}m")
            }.trim()
        }
    }
}

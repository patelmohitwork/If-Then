package work.mohitpatel.ifthen.engine

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.CellIdentityCdma
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityWcdma
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.TelephonyManager
import work.mohitpatel.ifthen.data.db.CellTowerStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class RawCellObservation(
    val radio: String,
    val mcc: Int?,
    val mnc: Int?,
    val area: Int,
    val cid: Long,
    val pci: Int = 0,
    val dbm: Int = -100,
    val isRegistered: Boolean = false,
    val cdmaLat: Double? = null,
    val cdmaLng: Double? = null
)

data class ObservedCellTower(
    val radio: String,
    val mcc: Int,
    val mnc: Int,
    val area: Int,
    val cid: Long,
    val pci: Int = 0,
    val dbm: Int = -100,
    val cdmaLat: Double? = null,
    val cdmaLng: Double? = null
)

data class ResolvedTower(
    val tower: ObservedCellTower,
    val lat: Double,
    val lng: Double,
    val accuracyM: Float = 600f
)

data class TriangulationResult(
    val lat: Double,
    val lng: Double,
    val accuracyM: Float,
    val source: String,
    val towerCount: Int,
    val towersSummary: String,
    val address: String? = null
)

class CellTowerTriangulator(
    private val context: Context,
    private val towerStore: CellTowerStore,
    private val tokenProvider: () -> String,
    private val regionProvider: () -> String
) {

    @SuppressLint("MissingPermission")
    suspend fun readVisibleTowers(): List<ObservedCellTower> = withContext(Dispatchers.IO) {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return@withContext emptyList()

        val rawList: List<CellInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            withTimeoutOrNull(2_500L) {
                suspendCancellableCoroutine { cont ->
                    try {
                        tm.requestCellInfoUpdate(context.mainExecutor, object : TelephonyManager.CellInfoCallback() {
                            override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                                if (cont.isActive) cont.resume(cellInfo)
                            }

                            override fun onError(errorCode: Int, detail: Throwable?) {
                                if (cont.isActive) cont.resume(tm.allCellInfo ?: emptyList())
                            }
                        })
                    } catch (_: SecurityException) {
                        if (cont.isActive) cont.resume(emptyList())
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(tm.allCellInfo ?: emptyList())
                    }
                }
            } ?: runCatching { tm.allCellInfo }.getOrNull().orEmpty()
        } else {
            runCatching { tm.allCellInfo }.getOrNull().orEmpty()
        }

        val opStr = runCatching { tm.networkOperator }.getOrNull().orEmpty()
        val opMcc = if (opStr.length >= 5) opStr.substring(0, 3).toIntOrNull() ?: 0 else 0
        val opMnc = if (opStr.length >= 5) opStr.substring(3).toIntOrNull() ?: 0 else 0
        parseAndRankCellInfos(rawList, opMcc, opMnc)
    }

    suspend fun triangulate(maxTowers: Int = 6): TriangulationResult? = withContext(Dispatchers.IO) {
        val towers = readVisibleTowers()
        if (towers.isEmpty()) return@withContext null

        val topTowers = towers.take(maxTowers)
        val summary = formatTowersSummary(topTowers.take(3))

        // 1. Try UnwiredLabs / OpenCelliD v2 Multi-Cell API (sends up to top 6 towers together)
        val token = tokenProvider().trim()
        if (token.isNotBlank()) {
            val apiResult = queryUnwiredLabs(token, regionProvider(), topTowers)
            if (apiResult != null) {
                // Cache resolved centroid against the primary serving tower for future offline use
                val primary = topTowers.first()
                towerStore.upsertTower(
                    mcc = primary.mcc,
                    mnc = primary.mnc,
                    area = primary.area,
                    cid = primary.cid,
                    radio = primary.radio,
                    lat = apiResult.lat,
                    lng = apiResult.lng,
                    accuracyM = apiResult.accuracyM
                )
                return@withContext apiResult.copy(
                    towersSummary = summary,
                    towerCount = topTowers.size
                )
            }
        }

        // 2. Offline Fallback: Resolve each tower via CDMA coordinates or local CellTowerStore cache
        val resolved = ArrayList<ResolvedTower>()
        for (t in topTowers) {
            if (t.cdmaLat != null && t.cdmaLng != null) {
                resolved.add(ResolvedTower(t, t.cdmaLat, t.cdmaLng, 500f))
            } else {
                val cached = towerStore.lookupTower(t.mcc, t.mnc, t.area, t.cid)
                if (cached != null) {
                    resolved.add(ResolvedTower(t, cached.lat, cached.lng, cached.accuracyM))
                }
            }
        }

        if (resolved.isNotEmpty()) {
            val centroid = computeWeightedCentroid(resolved, summary)
            if (centroid != null) return@withContext centroid
        }

        null
    }

    suspend fun learnFromGpsFix(lat: Double, lng: Double, accuracyM: Float) = withContext(Dispatchers.IO) {
        val towers = readVisibleTowers()
        val serving = towers.firstOrNull() ?: return@withContext
        towerStore.upsertTower(
            mcc = serving.mcc,
            mnc = serving.mnc,
            area = serving.area,
            cid = serving.cid,
            radio = serving.radio,
            lat = lat,
            lng = lng,
            accuracyM = max(accuracyM, 300f)
        )
    }

    private fun queryUnwiredLabs(
        token: String,
        preferredRegion: String,
        towers: List<ObservedCellTower>
    ): TriangulationResult? {
        val primary = towers.firstOrNull { it.mcc > 0 && it.cid > 0 } ?: return null
        val cellsArray = JSONArray()
        for (t in towers) {
            if (t.cid <= 0) continue
            val cell = JSONObject().apply {
                put("lac", t.area)
                put("cid", t.cid)
                put("signal", t.dbm)
                if (t.pci > 0) put("psc", t.pci)
            }
            cellsArray.put(cell)
        }
        if (cellsArray.length() == 0) return null

        val payload = JSONObject().apply {
            put("token", token)
            put("radio", primary.radio)
            put("mcc", primary.mcc)
            put("mnc", primary.mnc)
            put("cells", cellsArray)
            put("address", 1)
        }.toString()

        val regions = listOf(preferredRegion.ifBlank { "ap1" }, "us1").distinct()
        for (region in regions) {
            val urlStr = "https://$region.unwiredlabs.com/v2/process.php"
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5_000
                    readTimeout = 6_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                if (conn.responseCode in 200..299) {
                    val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                    val json = JSONObject(body)
                    if (json.optString("status") == "ok") {
                        val lat = json.optDouble("lat", Double.NaN)
                        val lon = json.optDouble("lon", Double.NaN)
                        val acc = json.optDouble("accuracy", 800.0).toFloat()
                        val addr = json.optString("address").takeIf { it.isNotBlank() }
                        if (!lat.isNaN() && !lon.isNaN()) {
                            return TriangulationResult(
                                lat = lat,
                                lng = lon,
                                accuracyM = acc,
                                source = "3-Tower Cell API ($region)",
                                towerCount = cellsArray.length(),
                                towersSummary = "",
                                address = addr
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                // Try fallback region or local cache
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    private fun parseAndRankCellInfos(
        rawList: List<CellInfo>,
        operatorMcc: Int = 0,
        operatorMnc: Int = 0
    ): List<ObservedCellTower> {
        val observations = rawList.mapNotNull { extractRawObservation(it) }
        return normalizeRawTowers(observations, operatorMcc, operatorMnc)
    }

    private fun extractRawObservation(info: CellInfo): RawCellObservation? {
        return when (info) {
            is CellInfoLte -> {
                val id: CellIdentityLte = info.cellIdentity
                @Suppress("DEPRECATION")
                val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.mccString?.toIntOrNull()
                } else {
                    id.mcc.takeIf { it > 0 && it != Int.MAX_VALUE }
                }
                @Suppress("DEPRECATION")
                val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.mncString?.toIntOrNull()
                } else {
                    id.mnc.takeIf { it >= 0 && it != Int.MAX_VALUE }
                }
                val tac = id.tac.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                val ci = id.ci.takeIf { it != Int.MAX_VALUE }?.toLong() ?: return null
                val pci = id.pci.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                if (ci <= 0L) return null
                RawCellObservation("lte", mcc, mnc, tac, ci, pci, info.cellSignalStrength.dbm, info.isRegistered)
            }
            is CellInfoWcdma -> {
                val id: CellIdentityWcdma = info.cellIdentity
                @Suppress("DEPRECATION")
                val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.mccString?.toIntOrNull()
                } else {
                    id.mcc.takeIf { it > 0 && it != Int.MAX_VALUE }
                }
                @Suppress("DEPRECATION")
                val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.mncString?.toIntOrNull()
                } else {
                    id.mnc.takeIf { it >= 0 && it != Int.MAX_VALUE }
                }
                val lac = id.lac.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                val cid = id.cid.takeIf { it != Int.MAX_VALUE }?.toLong() ?: return null
                val psc = id.psc.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                if (cid <= 0L) return null
                RawCellObservation("umts", mcc, mnc, lac, cid, psc, info.cellSignalStrength.dbm, info.isRegistered)
            }
            is CellInfoGsm -> {
                val id: CellIdentityGsm = info.cellIdentity
                @Suppress("DEPRECATION")
                val mcc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.mccString?.toIntOrNull()
                } else {
                    id.mcc.takeIf { it > 0 && it != Int.MAX_VALUE }
                }
                @Suppress("DEPRECATION")
                val mnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    id.mncString?.toIntOrNull()
                } else {
                    id.mnc.takeIf { it >= 0 && it != Int.MAX_VALUE }
                }
                val lac = id.lac.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                val cid = id.cid.takeIf { it != Int.MAX_VALUE }?.toLong() ?: return null
                if (cid <= 0L) return null
                RawCellObservation("gsm", mcc, mnc, lac, cid, 0, info.cellSignalStrength.dbm, info.isRegistered)
            }
            is CellInfoCdma -> {
                val id: CellIdentityCdma = info.cellIdentity
                val nid = id.networkId.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                val bid = id.basestationId.takeIf { it != Int.MAX_VALUE }?.toLong() ?: return null
                val sid = id.systemId.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                val lat = id.latitude.takeIf { it != Int.MAX_VALUE }?.let { it / 14400.0 }
                val lng = id.longitude.takeIf { it != Int.MAX_VALUE }?.let { it / 14400.0 }
                if (bid <= 0L) return null
                RawCellObservation("cdma", sid, 0, nid, bid, 0, info.cellSignalStrength.dbm, info.isRegistered, lat, lng)
            }
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr) {
                    val id = info.cellIdentity as? CellIdentityNr ?: return null
                    val mcc = id.mccString?.toIntOrNull()
                    val mnc = id.mncString?.toIntOrNull()
                    val tac = id.tac.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                    val nci = id.nci.takeIf { it != Long.MAX_VALUE } ?: return null
                    val pci = id.pci.takeIf { it != Int.MAX_VALUE && it >= 0 } ?: 0
                    if (nci <= 0L) return null
                    RawCellObservation("nr", mcc, mnc, tac, nci, pci, info.cellSignalStrength.dbm, info.isRegistered)
                } else {
                    null
                }
            }
        }
    }

    companion object {
        fun normalizeRawTowers(
            observations: List<RawCellObservation>,
            operatorMcc: Int = 0,
            operatorMnc: Int = 0
        ): List<ObservedCellTower> {
            val servingSource = observations.firstOrNull {
                it.radio != "cdma" && it.isRegistered && (it.mcc ?: 0) > 0
            } ?: observations.firstOrNull {
                it.radio != "cdma" && (it.mcc ?: 0) > 0
            }
            val fallbackMcc = servingSource?.mcc ?: operatorMcc
            val fallbackMnc = servingSource?.mnc ?: operatorMnc

            val seen = LinkedHashMap<String, Pair<Boolean, ObservedCellTower>>()
            for (obs in observations) {
                if (obs.cid <= 0L) continue
                val tower = if (obs.radio == "cdma") {
                    ObservedCellTower(
                        radio = "cdma",
                        mcc = obs.mcc ?: 0,
                        mnc = 0,
                        area = obs.area,
                        cid = obs.cid,
                        pci = 0,
                        dbm = obs.dbm,
                        cdmaLat = obs.cdmaLat,
                        cdmaLng = obs.cdmaLng
                    )
                } else {
                    val mcc = obs.mcc?.takeIf { it > 0 } ?: fallbackMcc
                    if (mcc <= 0) continue
                    val mnc = obs.mnc?.takeIf { it >= 0 }
                        ?: if (mcc == fallbackMcc && fallbackMnc >= 0) fallbackMnc else 0
                    ObservedCellTower(
                        radio = obs.radio,
                        mcc = mcc,
                        mnc = mnc,
                        area = obs.area,
                        cid = obs.cid,
                        pci = obs.pci,
                        dbm = obs.dbm
                    )
                }
                val key = "${tower.radio}:${tower.mcc}:${tower.mnc}:${tower.area}:${tower.cid}"
                val existing = seen[key]
                if (existing == null ||
                    (obs.isRegistered && !existing.first) ||
                    (obs.isRegistered == existing.first && tower.dbm > existing.second.dbm)
                ) {
                    seen[key] = obs.isRegistered to tower
                }
            }
            return seen.values
                .sortedWith(
                    compareByDescending<Pair<Boolean, ObservedCellTower>> { it.first }
                        .thenByDescending { it.second.dbm }
                )
                .map { it.second }
        }

        fun formatTowersSummary(towers: List<ObservedCellTower>): String {
            if (towers.isEmpty()) return "No visible cell towers"
            return towers.joinToString("; ") { t ->
                "${t.radio.uppercase(Locale.US)} ${t.mcc}-${t.mnc} LAC:${t.area} CID:${t.cid} (${t.dbm}dBm)"
            }
        }

        /**
         * Pure signal-weighted centroid calculation over 1..N (optimally 3+) resolved towers.
         * Uses weight w_i = 10^(clampedDbm / 15.0) to bias closer / stronger-signal towers.
         */
        fun computeWeightedCentroid(
            resolved: List<ResolvedTower>,
            towersSummary: String = ""
        ): TriangulationResult? {
            if (resolved.isEmpty()) return null
            var weightSum = 0.0
            var latSum = 0.0
            var lngSum = 0.0

            for (item in resolved) {
                val clampedDbm = item.tower.dbm.coerceIn(-140, -30)
                val weight = 10.0.pow(clampedDbm / 15.0)
                weightSum += weight
                latSum += item.lat * weight
                lngSum += item.lng * weight
            }

            if (weightSum <= 0.0) return null
            val centerLat = latSum / weightSum
            val centerLng = lngSum / weightSum

            var spreadAccum = 0.0
            for (item in resolved) {
                val clampedDbm = item.tower.dbm.coerceIn(-140, -30)
                val weight = 10.0.pow(clampedDbm / 15.0)
                val dist = haversineMeters(centerLat, centerLng, item.lat, item.lng)
                spreadAccum += weight * dist * dist
            }
            val rmsRadius = sqrt(spreadAccum / weightSum).toFloat()
            val estimatedAccuracy = if (resolved.size == 1) {
                max(resolved.first().accuracyM, 600f)
            } else {
                max(250f, rmsRadius)
            }

            val label = if (resolved.size >= 3) {
                "${resolved.size}-Tower Triangulation"
            } else {
                "${resolved.size}-Tower Cell Cache"
            }

            return TriangulationResult(
                lat = centerLat,
                lng = centerLng,
                accuracyM = estimatedAccuracy,
                source = label,
                towerCount = resolved.size,
                towersSummary = towersSummary.ifBlank {
                    formatTowersSummary(resolved.map { it.tower })
                }
            )
        }

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
            return r * c
        }
    }
}

package work.mohitpatel.ifthen.engine

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.db.RuleVariableDelegate
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.ActionStep
import work.mohitpatel.ifthen.data.model.LogicalOp
import work.mohitpatel.ifthen.service.AlarmTriggerReceiver
import work.mohitpatel.ifthen.service.IfThenAccessibilityService
import work.mohitpatel.ifthen.service.IfThenDeviceAdminReceiver
import work.mohitpatel.ifthen.ui.lost.LostAlertActivity
import work.mohitpatel.ifthen.ui.lost.StopRulePopupActivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

data class ActionResult(
    val actionType: ActionApiType,
    val success: Boolean,
    val detail: String,
    val asyncAlertJob: Job? = null
)

object ActionChainExecutor {
    /**
     * Executes THEN actions honoring:
     * - AND (always execute) and OR (fallback only if previous failed)
     * - FOR_LOOP / END_FOR blocks (with UNTIL_END_FOR, NEXT_ACTION, or PREVIOUS_ACTION scopes)
     * - Per-action repeatCount & repeatDelaySec
     */
    suspend fun executeChain(
        steps: List<ActionStep>,
        onLoopIteration: ((index: Int, total: Int) -> Unit)? = null,
        runStep: suspend (ActionStep) -> ActionResult
    ): List<ActionResult> {
        val results = ArrayList<ActionResult>(steps.size)
        var lastSucceeded = true
        var i = 0
        while (i < steps.size && kotlin.coroutines.coroutineContext.isActive) {
            val step = steps[i]
            val shouldRun = i == 0 || step.joinOpWithPrevious == LogicalOp.AND || !lastSucceeded

            if (step.actionType == ActionApiType.FOR_LOOP) {
                val scope = step.params["scope"]?.uppercase() ?: "UNTIL_END_FOR"
                val times = step.params["times"]?.toIntOrNull()?.coerceIn(1, 100) ?: 1
                val delaySec = step.params["delay_sec"]?.toLongOrNull()?.coerceIn(0L, 60L) ?: 0L

                val (body, jumpToIndex) = when (scope) {
                    "NEXT_ACTION" -> {
                        if (i + 1 < steps.size) listOf(steps[i + 1]) to (i + 2)
                        else emptyList<ActionStep>() to (i + 1)
                    }
                    "PREVIOUS_ACTION" -> {
                        val extraRuns = (times - 1).coerceAtLeast(0)
                        if (i > 0 && shouldRun && extraRuns > 0) {
                            val prev = steps[i - 1]
                            for (iter in 2..times) {
                                if (!kotlin.coroutines.coroutineContext.isActive) break
                                onLoopIteration?.invoke(iter, times)
                                val r = runWithRepeat(prev, onLoopIteration, runStep)
                                results.add(r)
                                lastSucceeded = r.success
                                if (iter < times && delaySec > 0) delay(delaySec * 1000L)
                            }
                        }
                        results.add(ActionResult(step.actionType, true, "FOR loop ($times× PREVIOUS_ACTION)"))
                        i++
                        continue
                    }
                    else -> {
                        val endIdx = findMatchingEndFor(steps, i + 1)
                        val slice = if (i + 1 < endIdx) steps.subList(i + 1, endIdx) else emptyList()
                        val nextIdx = if (endIdx < steps.size && steps[endIdx].actionType == ActionApiType.END_FOR) {
                            endIdx + 1
                        } else {
                            endIdx
                        }
                        slice to nextIdx
                    }
                }

                if (!shouldRun) {
                    results.add(ActionResult(step.actionType, true, "Skipped OR FOR_LOOP (previous succeeded)"))
                    i = jumpToIndex
                    continue
                }

                if (body.isEmpty()) {
                    results.add(ActionResult(step.actionType, true, "FOR loop ($times× empty block)"))
                } else {
                    var anyLoopOk = false
                    for (iter in 1..times) {
                        if (!kotlin.coroutines.coroutineContext.isActive) break
                        onLoopIteration?.invoke(iter, times)
                        val iterResults = executeChain(body, onLoopIteration, runStep)
                        results.addAll(iterResults)
                        if (iterResults.isNotEmpty()) {
                            lastSucceeded = iterResults.last().success
                            if (lastSucceeded) anyLoopOk = true
                        }
                        if (iter < times && delaySec > 0) delay(delaySec * 1000L)
                    }
                    results.add(ActionResult(step.actionType, anyLoopOk || body.isEmpty(), "FOR loop completed $times×"))
                }
                i = jumpToIndex
                continue
            }

            if (step.actionType == ActionApiType.END_FOR) {
                results.add(ActionResult(step.actionType, true, "END_FOR"))
                i++
                continue
            }

            if (!shouldRun) {
                results.add(
                    ActionResult(
                        actionType = step.actionType,
                        success = true,
                        detail = "Skipped OR fallback (previous succeeded)"
                    )
                )
                i++
                continue
            }

            val res = runWithRepeat(step, onLoopIteration, runStep)
            results.add(res)
            lastSucceeded = res.success
            i++
        }
        return results
    }

    private suspend fun runWithRepeat(
        step: ActionStep,
        onLoopIteration: ((index: Int, total: Int) -> Unit)?,
        runStep: suspend (ActionStep) -> ActionResult
    ): ActionResult {
        val count = step.repeatCount.coerceIn(1, 100)
        if (count == 1) return runStep(step)
        val delayMs = step.repeatDelaySec.coerceIn(0, 300) * 1000L
        var lastResult = ActionResult(step.actionType, false, "Not run")
        var okCount = 0
        for (iter in 1..count) {
            if (!kotlin.coroutines.coroutineContext.isActive) break
            onLoopIteration?.invoke(iter, count)
            lastResult = runStep(step)
            if (lastResult.success) okCount++
            if (iter < count && delayMs > 0L) delay(delayMs)
        }
        return ActionResult(
            actionType = step.actionType,
            success = okCount > 0,
            detail = "Ran ${count}× ($okCount ok): ${lastResult.detail}",
            asyncAlertJob = lastResult.asyncAlertJob
        )
    }

    private fun findMatchingEndFor(steps: List<ActionStep>, startIndex: Int): Int {
        var depth = 0
        for (idx in startIndex until steps.size) {
            val s = steps[idx]
            if (s.actionType == ActionApiType.FOR_LOOP &&
                (s.params["scope"]?.uppercase() ?: "UNTIL_END_FOR") == "UNTIL_END_FOR"
            ) {
                depth++
            } else if (s.actionType == ActionApiType.END_FOR) {
                if (depth == 0) return idx
                depth--
            }
        }
        return steps.size
    }
}

class ActionRunner(
    private val context: Context,
    private val stateChecker: ConditionStateChecker,
    private val triangulator: CellTowerTriangulator,
    private val variableDelegate: RuleVariableDelegate? = null
) : DeviceRuntimeInfoProvider {

    var onVariableUpdated: ((key: String, value: String) -> Unit)? = null

    private val alertScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val activeAlertJobs = CopyOnWriteArrayList<Job>()
    private val notifyCounter = AtomicInteger(200)
    private var torchIsOn = false

    private val resolver = VariableResolver(this)

    suspend fun runActions(steps: List<ActionStep>, execContext: ExecutionContext): List<ActionResult> {
        val results = ActionChainExecutor.executeChain(
            steps = steps,
            onLoopIteration = { idx, total ->
                execContext.triggerVars["loop_index"] = idx.toString()
                execContext.triggerVars["loop_count"] = total.toString()
            }
        ) { step ->
            executeSingle(step, execContext)
        }
        return results
    }

    suspend fun awaitActiveAlerts() {
        val snapshot = activeAlertJobs.toList()
        for (job in snapshot) {
            runCatching { job.join() }
        }
    }

    fun stopActiveAlerts() {
        for (job in activeAlertJobs) {
            job.cancel()
        }
        activeAlertJobs.clear()
        setTorch(false)
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(MUSIC_ALARM_NOTIF_ID)
        }
    }

    private suspend fun executeSingle(step: ActionStep, execContext: ExecutionContext): ActionResult {
        return try {
            when (step.actionType) {
                ActionApiType.FETCH_LOCATION -> {
                    val timeoutSec = step.params["timeout_sec"]?.toIntOrNull()?.coerceIn(3, 30) ?: 10
                    val useCellFallback = step.params["use_cell_fallback"]?.toBooleanStrictOrNull() ?: true
                    val snap = fetchLocationOnDemand(timeoutSec, useCellFallback)
                    execContext.location = snap
                    if (snap?.lat != null && snap.lng != null) {
                        ActionResult(step.actionType, true, "${snap.source}: ${snap.lat},${snap.lng} (~${snap.accuracyM?.toInt() ?: 0}m)")
                    } else if (!snap?.cellTowers.isNullOrBlank()) {
                        ActionResult(step.actionType, true, "Cell IDs captured (${snap?.towerCount} towers)")
                    } else {
                        ActionResult(step.actionType, false, "Location & cell info unavailable")
                    }
                }
                ActionApiType.FLASHLIGHT_CONTROL -> runFlashlight(step)
                ActionApiType.LOCK_SCREEN -> lockScreen()
                ActionApiType.SET_ALL_VOLUMES_MAX -> setVolumes(step)
                ActionApiType.PLAY_ALARM_SIREN -> playAlarmSiren(step, execContext)
                ActionApiType.PLAY_MUSIC_ALARM -> playMusicAlarm(step, execContext)
                ActionApiType.SHOW_LOST_SCREEN -> showLostScreen(step, execContext)
                ActionApiType.SEND_SMS -> sendSms(step, execContext)
                ActionApiType.POST_NOTIFICATION -> postNotification(step, execContext)
                ActionApiType.TEXT_TO_SPEECH -> speakTts(step, execContext)
                ActionApiType.END_CALL -> endActiveCall()
                ActionApiType.SET_RINGER_MODE -> setRingerMode(step)
                ActionApiType.SET_DND_MODE -> setDndMode(step)
                ActionApiType.VIBRATE_PATTERN -> vibrateDevice(step)
                ActionApiType.SET_BRIGHTNESS -> setBrightness(step)
                ActionApiType.SET_SCREEN_TIMEOUT -> setScreenTimeout(step)
                ActionApiType.SET_AUTO_ROTATE -> setAutoRotate(step)
                ActionApiType.OPEN_QUICK_SETTINGS_PANEL -> openQuickSettingsPanel(step)
                ActionApiType.WAKE_SCREEN -> wakeScreen()
                ActionApiType.MEDIA_CONTROL -> dispatchMedia(step)
                ActionApiType.SET_CLIPBOARD -> setClipboard(step, execContext)
                ActionApiType.OPEN_APP -> openApp(step, execContext)
                ActionApiType.OPEN_URL -> openUrl(step, execContext)
                ActionApiType.HTTP_WEBHOOK -> runHttpWebhook(step, execContext)
                ActionApiType.SEND_BROADCAST_INTENT -> sendCustomBroadcast(step, execContext)
                ActionApiType.TOGGLE_SYSTEM_SECURE -> toggleSystemSecure(step)
                ActionApiType.SET_VARIABLE -> setPersistentVariable(step, execContext)
                ActionApiType.DELAY_WAIT -> {
                    val secs = step.params["seconds"]?.toLongOrNull()?.coerceIn(1L, 120L) ?: 3L
                    delay(secs * 1000L)
                    ActionResult(step.actionType, true, "Waited ${secs}s")
                }
                ActionApiType.FOR_LOOP, ActionApiType.END_FOR -> {
                    ActionResult(step.actionType, true, step.actionType.name)
                }
            }
        } catch (t: Throwable) {
            ActionResult(step.actionType, false, t.message ?: t::class.java.simpleName)
        }
    }

    override fun getBatteryPercent(): Int = stateChecker.readBatteryPercent()

    override fun getNetworkSummary(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return "Offline"
        return when {
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            else -> "Connected"
        }
    }

    @SuppressLint("MissingPermission")
    override fun getWifiSsid(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val onWifi = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        if (!onWifi) return "Not connected"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val info = caps.transportInfo as? WifiInfo
            val ssid = info?.ssid?.trim()?.removePrefix("\"")?.removeSuffix("\"").orEmpty()
            if (ssid.isNotBlank() && !ssid.equals("<unknown ssid>", ignoreCase = true)) {
                return ssid
            }
        }
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val legacy = wm?.connectionInfo?.ssid?.trim()?.removePrefix("\"")?.removeSuffix("\"").orEmpty()
        if (legacy.isNotBlank() && !legacy.equals("<unknown ssid>", ignoreCase = true)) {
            return legacy
        }
        return "Wi-Fi (Hidden)"
    }

    override fun getChargingStatus(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        if (status == BatteryManager.BATTERY_STATUS_FULL) return "Full"
        return when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Charging (AC)"
            BatteryManager.BATTERY_PLUGGED_USB -> "Charging (USB)"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Charging (Wireless)"
            else -> if (status == BatteryManager.BATTERY_STATUS_CHARGING) "Charging" else "Discharging"
        }
    }

    override fun getStorageFreeSummary(): String {
        return runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
            String.format(Locale.US, "%.1f GB free", freeGb)
        }.getOrDefault("Unknown")
    }

    override fun getUptimeSummary(): String =
        VariableResolver.formatUptimeDuration(SystemClock.elapsedRealtime())

    override fun getDeviceModel(): String {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(mfg, ignoreCase = true)) model else "$mfg $model".trim()
    }

    override fun getRuleVariable(key: String): String =
        variableDelegate?.getVariable(key).orEmpty()

    @SuppressLint("MissingPermission")
    override fun resolveContactName(phoneNumber: String): String {
        if (phoneNumber.isBlank()) return ""
        return runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber))
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else phoneNumber
            } ?: phoneNumber
        }.getOrDefault(phoneNumber)
    }

    @SuppressLint("MissingPermission")
    override suspend fun fetchLocationOnDemand(timeoutSec: Int, useCellFallback: Boolean): LocationSnapshot? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val towers = runCatching { triangulator.readVisibleTowers() }.getOrDefault(emptyList())
        val towersSummary = CellTowerTriangulator.formatTowersSummary(towers.take(3))

        // 1. Fresh GPS or Network location
        val fresh = requestFreshLocation(lm, timeoutSec * 1000L)
        if (fresh != null) {
            triangulator.learnFromGpsFix(fresh.latitude, fresh.longitude, fresh.accuracy)
            return LocationSnapshot(
                lat = fresh.latitude,
                lng = fresh.longitude,
                accuracyM = fresh.accuracy,
                source = if (fresh.provider == LocationManager.GPS_PROVIDER) "GPS" else "Network",
                cellTowers = towersSummary,
                towerCount = towers.size
            )
        }

        // 2. 3-Tower Cell Triangulation fallback (UnwiredLabs Multi-Cell API or local weighted centroid)
        if (useCellFallback) {
            val tri = triangulator.triangulate()
            if (tri != null) {
                return LocationSnapshot(
                    lat = tri.lat,
                    lng = tri.lng,
                    accuracyM = tri.accuracyM,
                    source = tri.source,
                    cellTowers = tri.towersSummary,
                    towerCount = tri.towerCount
                )
            }
        }

        // 3. Last-Known OS location + 3-tower raw fingerprint
        val lastKnown = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
        }.getOrNull()

        return if (lastKnown != null) {
            LocationSnapshot(
                lat = lastKnown.latitude,
                lng = lastKnown.longitude,
                accuracyM = lastKnown.accuracy,
                source = "Last Known",
                cellTowers = towersSummary,
                towerCount = towers.size
            )
        } else if (towers.isNotEmpty()) {
            LocationSnapshot(
                lat = null,
                lng = null,
                accuracyM = null,
                source = "Cell IDs Only",
                cellTowers = towersSummary,
                towerCount = towers.size
            )
        } else {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(lm: LocationManager, timeoutMs: Long): Location? {
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) return null

        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
                val listeners = ArrayList<LocationListener>()
                var completed = false

                fun deliver(loc: Location?) {
                    if (loc == null || completed) return
                    completed = true
                    signal.cancel()
                    listeners.forEach { runCatching { lm.removeUpdates(it) } }
                    if (cont.isActive) cont.resume(loc)
                }

                cont.invokeOnCancellation {
                    signal.cancel()
                    listeners.forEach { runCatching { lm.removeUpdates(it) } }
                }

                for (provider in providers) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        runCatching {
                            lm.getCurrentLocation(provider, signal, context.mainExecutor) { loc ->
                                deliver(loc)
                            }
                        }
                    } else {
                        val listener = object : LocationListener {
                            override fun onLocationChanged(location: Location) {
                                deliver(location)
                            }
                            override fun onProviderDisabled(provider: String) {}
                            override fun onProviderEnabled(provider: String) {}
                            @Deprecated("Deprecated in Java")
                            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                        }
                        listeners.add(listener)
                        runCatching {
                            lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                        }
                    }
                }
            }
        }
    }

    private fun runFlashlight(step: ActionStep): ActionResult {
        val mode = step.params["mode"]?.uppercase() ?: "STROBE"
        val durationSec = step.params["duration_sec"]?.toIntOrNull()?.coerceIn(1, 60) ?: 15
        val camId = findFlashCameraId() ?: return ActionResult(step.actionType, false, "No camera flash hardware")

        return when (mode) {
            "ON" -> {
                setTorch(true, camId)
                ActionResult(step.actionType, true, "Flashlight ON")
            }
            "OFF" -> {
                setTorch(false, camId)
                ActionResult(step.actionType, true, "Flashlight OFF")
            }
            "TOGGLE" -> {
                setTorch(!torchIsOn, camId)
                ActionResult(step.actionType, true, "Flashlight toggled ${if (torchIsOn) "ON" else "OFF"}")
            }
            "STROBE", "SOS" -> {
                val job = alertScope.launch {
                    val endAt = System.currentTimeMillis() + durationSec * 1000L
                    try {
                        var state = true
                        while (isActive && System.currentTimeMillis() < endAt) {
                            setTorch(state, camId)
                            state = !state
                            delay(if (mode == "SOS") 220L else 180L)
                        }
                    } finally {
                        setTorch(false, camId)
                    }
                }
                activeAlertJobs.add(job)
                job.invokeOnCompletion { activeAlertJobs.remove(job) }
                ActionResult(step.actionType, true, "Flashlight $mode started (${durationSec}s)", job)
            }
            else -> ActionResult(step.actionType, false, "Unknown flash mode $mode")
        }
    }

    private fun findFlashCameraId(): String? {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    private fun setTorch(on: Boolean, camId: String? = findFlashCameraId()) {
        if (camId == null) return
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        runCatching {
            cm.setTorchMode(camId, on)
            torchIsOn = on
        }
    }

    private fun lockScreen(): ActionResult {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(context, IfThenDeviceAdminReceiver::class.java)
        if (dpm.isAdminActive(admin)) {
            dpm.lockNow()
            return ActionResult(ActionApiType.LOCK_SCREEN, true, "Locked via Device Admin")
        }
        val a11yOk = IfThenAccessibilityService.lockScreenNow()
        return if (a11yOk) {
            ActionResult(ActionApiType.LOCK_SCREEN, true, "Locked via Accessibility Service")
        } else {
            ActionResult(ActionApiType.LOCK_SCREEN, false, "Enable Device Admin or Accessibility in Permissions")
        }
    }

    private fun setVolumes(step: ActionStep): ActionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val clearDnd = step.params["clear_dnd"]?.toBooleanStrictOrNull() ?: true
        val pct = (step.params["percent"]?.toIntOrNull() ?: 100).coerceIn(0, 100)
        val streamChoice = step.params["stream"]?.uppercase() ?: "ALL"

        if (clearDnd && nm.isNotificationPolicyAccessGranted) {
            runCatching {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                am.ringerMode = AudioManager.RINGER_MODE_NORMAL
            }
        }

        val streams = when (streamChoice) {
            "RING" -> listOf(AudioManager.STREAM_RING)
            "MEDIA" -> listOf(AudioManager.STREAM_MUSIC)
            "ALARM" -> listOf(AudioManager.STREAM_ALARM)
            "NOTIFICATION" -> listOf(AudioManager.STREAM_NOTIFICATION)
            "SYSTEM" -> listOf(AudioManager.STREAM_SYSTEM)
            else -> listOf(
                AudioManager.STREAM_RING,
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_ALARM,
                AudioManager.STREAM_NOTIFICATION,
                AudioManager.STREAM_SYSTEM
            )
        }
        for (s in streams) {
            val maxVol = am.getStreamMaxVolume(s)
            val target = (maxVol * pct / 100f).toInt().coerceIn(0, maxVol)
            runCatching { am.setStreamVolume(s, target, 0) }
        }
        return ActionResult(step.actionType, true, "Set $streamChoice volume to $pct%")
    }

    private fun playAlarmSiren(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val durationSec = step.params["duration_sec"]?.toIntOrNull()?.coerceIn(2, 60) ?: 15
        val antiSilence = step.params["anti_silence"]?.toBooleanStrictOrNull() ?: true
        return startAlarmAudioJob(
            actionType = step.actionType,
            primaryUri = null,
            trackLabel = "Alarm Siren",
            durationSec = durationSec,
            volumePercent = 100,
            loop = true,
            clearDnd = false,
            antiSilence = antiSilence,
            showStopNotification = false,
            execContext = execContext
        )
    }

    private fun playMusicAlarm(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val rawUri = step.params["audio_uri"]?.trim().orEmpty()
        val parsedUri = rawUri.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val trackName = step.params["track_name"]?.trim().orEmpty().ifBlank {
            if (parsedUri != null) "Selected Music" else "Default Alarm Sound"
        }
        val durationSec = step.params["duration_sec"]?.toIntOrNull()?.coerceIn(5, 300) ?: 30
        val percent = step.params["percent"]?.toIntOrNull()?.coerceIn(1, 100) ?: 100
        val loopMusic = step.params["loop_music"]?.toBooleanStrictOrNull() ?: true
        val clearDnd = step.params["clear_dnd"]?.toBooleanStrictOrNull() ?: true
        val antiSilence = step.params["anti_silence"]?.toBooleanStrictOrNull() ?: true

        return startAlarmAudioJob(
            actionType = step.actionType,
            primaryUri = parsedUri,
            trackLabel = trackName,
            durationSec = durationSec,
            volumePercent = percent,
            loop = loopMusic,
            clearDnd = clearDnd,
            antiSilence = antiSilence,
            showStopNotification = true,
            execContext = execContext
        )
    }

    private fun startAlarmAudioJob(
        actionType: ActionApiType,
        primaryUri: Uri?,
        trackLabel: String,
        durationSec: Int,
        volumePercent: Int,
        loop: Boolean,
        clearDnd: Boolean,
        antiSilence: Boolean,
        showStopNotification: Boolean,
        execContext: ExecutionContext
    ): ActionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (clearDnd && nm.isNotificationPolicyAccessGranted) {
            runCatching {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        }

        val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(
                if (primaryUri != null) AudioAttributes.CONTENT_TYPE_MUSIC
                else AudioAttributes.CONTENT_TYPE_SONIFICATION
            )
            .build()

        val maxAlarm = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        val targetVol = (maxAlarm * volumePercent / 100f).toInt().coerceIn(1, maxAlarm.coerceAtLeast(1))
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0) }

        if (showStopNotification) {
            postStopAlarmNotification(nm, trackLabel, execContext)
        }

        val job = alertScope.launch {
            var player: MediaPlayer? = null
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(alarmAttrs)
                .setWillPauseWhenDucked(false)
                .build()
            runCatching { am.requestAudioFocus(focusReq) }

            try {
                var playbackDone = false
                player = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    val loadedPrimary = if (primaryUri != null) {
                        runCatching { setDataSource(context, primaryUri); true }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (!loadedPrimary && fallbackUri != null) {
                        setDataSource(context, fallbackUri)
                    }
                    isLooping = loop
                    setOnCompletionListener {
                        if (!loop) playbackDone = true
                    }
                    prepare()
                    start()
                }
                val endAt = System.currentTimeMillis() + durationSec * 1000L
                while (isActive && !playbackDone && System.currentTimeMillis() < endAt) {
                    if (antiSilence) {
                        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0) }
                    }
                    delay(500L)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { am.abandonAudioFocusRequest(focusReq) }
                runCatching {
                    player?.stop()
                    player?.release()
                }
                if (showStopNotification) {
                    runCatching { nm.cancel(MUSIC_ALARM_NOTIF_ID) }
                }
            }
        }
        activeAlertJobs.add(job)
        job.invokeOnCompletion { activeAlertJobs.remove(job) }
        val verb = if (showStopNotification) "Music alarm '$trackLabel'" else "Alarm siren"
        return ActionResult(actionType, true, "$verb playing (${durationSec}s @ $volumePercent%)", job)
    }

    private fun postStopAlarmNotification(
        nm: NotificationManager,
        trackLabel: String,
        execContext: ExecutionContext
    ) {
        ensureAlertChannel(nm)
        val stopIntent = Intent(context, StopRulePopupActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(StopRulePopupActivity.EXTRA_RULE_ID, execContext.ruleId)
            putExtra(StopRulePopupActivity.EXTRA_RULE_NAME, execContext.ruleName.ifBlank { trackLabel })
        }
        val stopPi = PendingIntent.getActivity(
            context,
            MUSIC_ALARM_NOTIF_ID,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_volume)
            .setContentTitle("Alarm Playing: $trackLabel")
            .setContentText("Tap Stop Alarm to authenticate and pause rule")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(stopPi)
            .addAction(R.drawable.ic_lock, "Stop Alarm", stopPi)
            .build()
        runCatching { nm.notify(MUSIC_ALARM_NOTIF_ID, notif) }
    }

    private suspend fun showLostScreen(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val msg = resolver.resolve(step.params["message"] ?: "This phone is lost!", execContext)
        val contact = resolver.resolve(step.params["contact"] ?: "{sender}", execContext)

        val intent = Intent(context, LostAlertActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(LostAlertActivity.EXTRA_MESSAGE, msg)
            putExtra(LostAlertActivity.EXTRA_CONTACT, contact)
        }

        // Also post a high-priority fullScreenIntent notification so Android 10-16 displays it reliably over lockscreen
        val pi = PendingIntent.getActivity(
            context,
            901,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureAlertChannel(nm)
        val notif = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_warning)
            .setContentTitle("LOST DEVICE ALERT")
            .setContentText(msg)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(901, notif) }
        runCatching { context.startActivity(intent) }
        return ActionResult(step.actionType, true, "Lost screen alert displayed")
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendSms(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val recipientRaw = step.params["recipient"].orEmpty().ifBlank { "{sender}" }
        val recipient = resolver.resolve(recipientRaw, execContext).trim()
        if (recipient.isBlank() || recipient == "{sender}") {
            return ActionResult(step.actionType, false, "No recipient phone number")
        }
        val bodyTemplate = step.params["message"].orEmpty().ifBlank { "Alert from If Then: {maps_link}" }
        val body = resolver.resolve(bodyTemplate, execContext)
        execContext.sentSmsRecipients.add(TriggerPasswordVerifier.normalizePhone(recipient))
        return dispatchSmsText(step.actionType, recipient, body)
    }

    @SuppressLint("MissingPermission")
    suspend fun sendTrustedBackupLocationSms(
        ruleName: String,
        execContext: ExecutionContext,
        trustedContacts: List<String>
    ): String? {
        if (trustedContacts.isEmpty()) return null
        val hasSendSms = context.checkSelfPermission(android.Manifest.permission.SEND_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasSendSms) return "Trusted backup skipped: SEND_SMS permission missing"

        if (execContext.location == null) {
            execContext.location = fetchLocationOnDemand(timeoutSec = 8, useCellFallback = true)
        }
        val template = "If-Then Backup ($ruleName): {maps_link} ({location_source}, Bat:{battery}%) {cell_towers}"
        val body = resolver.resolve(template, execContext)
        val sentTo = ArrayList<String>()
        for (rawNum in trustedContacts) {
            val norm = TriggerPasswordVerifier.normalizePhone(rawNum)
            if (norm.length < 6 || execContext.sentSmsRecipients.contains(norm)) continue
            val res = dispatchSmsText(ActionApiType.SEND_SMS, rawNum, body)
            if (res.success) {
                execContext.sentSmsRecipients.add(norm)
                sentTo.add(rawNum)
            }
        }
        return if (sentTo.isNotEmpty()) "Trusted backup SMS -> ${sentTo.joinToString(", ")}" else null
    }

    @SuppressLint("MissingPermission")
    private fun dispatchSmsText(actionType: ActionApiType, recipient: String, body: String): ActionResult {
        val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        } ?: return ActionResult(actionType, false, "SmsManager unavailable")

        val parts = smsManager.divideMessage(body)
        recordOutgoingSms(recipient, body)
        if (parts.size > 1) {
            smsManager.sendMultipartTextMessage(recipient, null, parts, null, null)
        } else {
            smsManager.sendTextMessage(recipient, null, body, null, null)
        }
        return ActionResult(actionType, true, "SMS sent to $recipient (${body.length} chars)")
    }

    private suspend fun postNotification(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val title = resolver.resolve(step.params["title"] ?: "If Then Alert", execContext)
        val body = resolver.resolve(step.params["body"] ?: "{message}", execContext)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureAlertChannel(nm)
        val notif = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(notifyCounter.incrementAndGet(), notif)
        return ActionResult(step.actionType, true, "Notification posted: $title")
    }

    private suspend fun speakTts(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val text = resolver.resolve(step.params["text"] ?: "Alert triggered", execContext)
        val done = CompletableDeferred<Boolean>()
        var tts: TextToSpeech? = null
        withContext(Dispatchers.Main) {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.getDefault()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) { done.complete(true) }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) { done.complete(false) }
                    })
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ifthen_tts")
                } else {
                    done.complete(false)
                }
            }
        }
        val ok = withTimeoutOrNull(10_000L) { done.await() } ?: false
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        return ActionResult(step.actionType, ok, if (ok) "Spoke TTS" else "TTS failed/timeout")
    }

    @SuppressLint("MissingPermission")
    private fun endActiveCall(): ActionResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            @Suppress("DEPRECATION")
            val ok = runCatching { telecom?.endCall() == true }.getOrDefault(false)
            return ActionResult(ActionApiType.END_CALL, ok, if (ok) "Call ended" else "No active call or permission missing")
        }
        return ActionResult(ActionApiType.END_CALL, false, "Requires Android 9+")
    }

    private fun setRingerMode(step: ActionStep): ActionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val mode = step.params["mode"]?.uppercase() ?: "NORMAL"
        if ((mode == "SILENT" || mode == "NORMAL") && !nm.isNotificationPolicyAccessGranted) {
            return ActionResult(step.actionType, false, "Grant Notification Policy (DND) access")
        }
        am.ringerMode = when (mode) {
            "VIBRATE" -> AudioManager.RINGER_MODE_VIBRATE
            "SILENT" -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        return ActionResult(step.actionType, true, "Ringer set to $mode")
    }

    private fun setDndMode(step: ActionStep): ActionResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            return ActionResult(step.actionType, false, "Grant Notification Policy (DND) access")
        }
        val mode = step.params["mode"]?.uppercase() ?: "ALL"
        val filter = when (mode) {
            "PRIORITY" -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            "ALARMS" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            "NONE" -> NotificationManager.INTERRUPTION_FILTER_NONE
            else -> NotificationManager.INTERRUPTION_FILTER_ALL
        }
        nm.setInterruptionFilter(filter)
        return ActionResult(step.actionType, true, "DND set to $mode")
    }

    private fun vibrateDevice(step: ActionStep): ActionResult {
        val patternName = step.params["pattern"]?.uppercase() ?: "SOS"
        val timings = when (patternName) {
            "SINGLE" -> longArrayOf(0, 350)
            "DOUBLE" -> longArrayOf(0, 200, 120, 200)
            else -> longArrayOf(0, 150, 100, 150, 100, 150, 200, 400, 100, 400, 100, 400, 200, 150, 100, 150, 100, 150)
        }
        val effect = VibrationEffect.createWaveform(timings, -1)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator.vibrate(effect)
        } else {
            @Suppress("DEPRECATION")
            val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vib.vibrate(effect)
        }
        return ActionResult(step.actionType, true, "Vibrated ($patternName)")
    }

    private fun setBrightness(step: ActionStep): ActionResult {
        if (!Settings.System.canWrite(context)) {
            return ActionResult(step.actionType, false, "Grant Modify System Settings permission")
        }
        val raw = step.params["level"]?.trim()?.uppercase() ?: "255"
        if (raw == "AUTO") {
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
            return ActionResult(step.actionType, true, "Brightness set to AUTO")
        }
        val level = (raw.toIntOrNull() ?: 255).coerceIn(1, 255)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
        return ActionResult(step.actionType, true, "Brightness set to $level")
    }

    private fun setScreenTimeout(step: ActionStep): ActionResult {
        if (!Settings.System.canWrite(context)) {
            return ActionResult(step.actionType, false, "Grant Modify System Settings permission")
        }
        val choice = step.params["timeout"]?.trim()?.lowercase(Locale.US) ?: "30s"
        val ms = when (choice) {
            "15s" -> 15_000
            "30s" -> 30_000
            "1m" -> 60_000
            "2m" -> 120_000
            "5m" -> 300_000
            "10m" -> 600_000
            else -> (choice.toIntOrNull()?.coerceIn(5, 1800) ?: 30) * 1000
        }
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
        return ActionResult(step.actionType, true, "Screen timeout set to $choice")
    }

    private fun setAutoRotate(step: ActionStep): ActionResult {
        if (!Settings.System.canWrite(context)) {
            return ActionResult(step.actionType, false, "Grant Modify System Settings permission")
        }
        val mode = step.params["mode"]?.trim()?.uppercase(Locale.US) ?: "TOGGLE"
        val enable = when (mode) {
            "ON" -> true
            "OFF" -> false
            else -> Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 0
        }
        Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (enable) 1 else 0)
        return ActionResult(step.actionType, true, "Auto-Rotate ${if (enable) "ON" else "OFF"}")
    }

    private fun openQuickSettingsPanel(step: ActionStep): ActionResult {
        val panel = step.params["panel"]?.trim()?.uppercase(Locale.US) ?: "INTERNET"
        val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (panel) {
                "VOLUME" -> Settings.Panel.ACTION_VOLUME
                "NFC" -> Settings.Panel.ACTION_NFC
                "WIFI" -> Settings.Panel.ACTION_WIFI
                else -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            }
        } else {
            when (panel) {
                "VOLUME" -> Settings.ACTION_SOUND_SETTINGS
                "NFC" -> Settings.ACTION_NFC_SETTINGS
                "WIFI" -> Settings.ACTION_WIFI_SETTINGS
                else -> Settings.ACTION_WIRELESS_SETTINGS
            }
        }
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return ActionResult(step.actionType, true, "Opened $panel settings panel")
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen(): ActionResult {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "ifthen:wake"
        )
        wl.acquire(5_000L)
        return ActionResult(ActionApiType.WAKE_SCREEN, true, "Screen woken")
    }

    private fun dispatchMedia(step: ActionStep): ActionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val code = when (step.params["command"]?.uppercase()) {
            "NEXT" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "PREVIOUS" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "STOP" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return ActionResult(step.actionType, true, "Media ${step.params["command"] ?: "PLAY_PAUSE"}")
    }

    private suspend fun setClipboard(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val text = resolver.resolve(step.params["text"].orEmpty(), execContext)
        withContext(Dispatchers.Main) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("IfThen", text))
        }
        return ActionResult(step.actionType, true, "Copied to clipboard")
    }

    private suspend fun openApp(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val pkg = resolver.resolve(step.params["package_name"].orEmpty(), execContext).trim()
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return ActionResult(step.actionType, false, "App not found: $pkg")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return ActionResult(step.actionType, true, "Opened $pkg")
    }

    private suspend fun openUrl(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val url = resolver.resolve(step.params["url"].orEmpty(), execContext).trim()
        if (url.isBlank()) return ActionResult(step.actionType, false, "Empty URL")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return ActionResult(step.actionType, true, "Opened URL")
    }

    private suspend fun runHttpWebhook(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val urlStr = resolver.resolve(step.params["url"].orEmpty(), execContext).trim()
        if (urlStr.isBlank()) return ActionResult(step.actionType, false, "Webhook URL empty")
        val method = step.params["method"]?.uppercase() ?: "POST"
        val body = resolver.resolve(step.params["body"].orEmpty(), execContext)
        return withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    if (method == "POST") {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                    }
                }
                if (method == "POST") {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
                }
                val code = conn.responseCode
                ActionResult(step.actionType, code in 200..299, "HTTP $method -> $code")
            } catch (t: Throwable) {
                ActionResult(step.actionType, false, "HTTP error: ${t.message}")
            } finally {
                conn?.disconnect()
            }
        }
    }

    private suspend fun sendCustomBroadcast(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val action = step.params["action"].orEmpty().trim()
        if (action.isBlank()) return ActionResult(step.actionType, false, "Empty broadcast action")
        val key = step.params["extra_key"].orEmpty().ifBlank { "payload" }
        val value = resolver.resolve(step.params["extra_value"].orEmpty(), execContext)
        val intent = Intent(action).apply {
            putExtra(key, value)
        }
        context.sendBroadcast(intent)
        return ActionResult(step.actionType, true, "Sent broadcast $action")
    }

    private fun toggleSystemSecure(step: ActionStep): ActionResult {
        val setting = step.params["setting"]?.uppercase() ?: "OPEN_LOCATION_SETTINGS"
        val hasSecure = context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hasSecure) {
            when (setting) {
                "LOCATION_HIGH_ACCURACY" -> {
                    Settings.Secure.putInt(context.contentResolver, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_HIGH_ACCURACY)
                    return ActionResult(step.actionType, true, "GPS Location mode enabled via WRITE_SECURE_SETTINGS")
                }
                "AIRPLANE_MODE_ON" -> {
                    Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 1)
                    return ActionResult(step.actionType, true, "Airplane Mode ON via WRITE_SECURE_SETTINGS")
                }
                "AIRPLANE_MODE_OFF" -> {
                    Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
                    return ActionResult(step.actionType, true, "Airplane Mode OFF via WRITE_SECURE_SETTINGS")
                }
            }
        }
        val settingsAction = when (setting) {
            "OPEN_WIFI_SETTINGS" -> Settings.ACTION_WIFI_SETTINGS
            else -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        }
        val intent = Intent(settingsAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return ActionResult(step.actionType, true, "Opened settings panel ($setting)")
    }

    private suspend fun setPersistentVariable(step: ActionStep, execContext: ExecutionContext): ActionResult {
        val key = step.params["key"]?.trim().orEmpty()
        if (key.isBlank()) return ActionResult(step.actionType, false, "Variable name cannot be blank")
        val resolvedVal = resolver.resolve(step.params["value"].orEmpty(), execContext).trim()
        val store = variableDelegate ?: return ActionResult(step.actionType, false, "Variable store unavailable")
        store.setVariable(key, resolvedVal)
        val triggerRules = step.params["trigger_rules"]?.toBooleanStrictOrNull() == true
        if (triggerRules) {
            onVariableUpdated?.invoke(key, resolvedVal)
        }
        val stateDesc = if (resolvedVal.isEmpty()) "cleared" else "= $resolvedVal"
        return ActionResult(step.actionType, true, "Variable '$key' $stateDesc")
    }

    private fun ensureAlertChannel(nm: NotificationManager) {
        if (nm.getNotificationChannel(ALERT_CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                ALERT_CHANNEL_ID,
                context.getString(R.string.alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.alert_channel_desc)
            }
            nm.createNotificationChannel(ch)
        }
    }

    companion object {
        const val ALERT_CHANNEL_ID = "ifthen_alerts"
        const val MUSIC_ALARM_NOTIF_ID = 902
        private val recentOutgoingSms = java.util.concurrent.ConcurrentHashMap<String, Long>()

        fun recordOutgoingSms(recipient: String, body: String) {
            val now = System.currentTimeMillis()
            recentOutgoingSms.entries.removeIf { now - it.value > 60_000L }
            recentOutgoingSms["${normalizePhone(recipient)}:${body.trim()}"] = now
        }

        fun isRecentOutgoingEcho(sender: String, body: String): Boolean {
            val now = System.currentTimeMillis()
            val key = "${normalizePhone(sender)}:${body.trim()}"
            val ts = recentOutgoingSms[key] ?: return false
            return (now - ts) <= 60_000L
        }

        private fun normalizePhone(num: String): String =
            num.filter { it.isDigit() }.takeLast(10).ifBlank { num.trim() }
    }
}

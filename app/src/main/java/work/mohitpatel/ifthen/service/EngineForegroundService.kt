package work.mohitpatel.ifthen.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.R
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent
import work.mohitpatel.ifthen.ui.main.MainActivity
import kotlin.math.sqrt

/**
 * Runs ONLY when active rules require continuous listeners (sensors, screen events,
 * battery percentage polling, geofence, custom broadcast, or user-enabled persistent mode).
 */
class EngineForegroundService : Service(), SensorEventListener {

    private var sensorManager: SensorManager? = null
    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null
    private var dynamicReceiver: BroadcastReceiver? = null
    private var customBroadcastReceiver: BroadcastReceiver? = null

    private var lastShakeAt = 0L
    private var lastNear: Boolean? = null
    private var lastFaceDown: Boolean? = null
    private var lastLuxTriggered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        registerNeededListeners()
        return START_STICKY
    }

    private fun startForegroundSafe() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.engine_channel_name),
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = getString(R.string.engine_channel_desc)
                    setShowBadge(false)
                }
            )
        }
        val pi = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val app = applicationContext as IfThenApp
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle("If Then Active")
            .setContentText(app.coordinator.engineStatusSummary())
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasLocPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val needsGeo = app.activeIndex.hasTrigger(TriggerApiType.LOCATION_GEOFENCE) && hasLocPerm
            val type = if (needsGeo) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIF_ID, notif, type)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun registerNeededListeners() {
        unregisterAllListeners()
        val app = applicationContext as IfThenApp
        val types = app.activeIndex.activeTriggerTypes()
        if (types.isEmpty() && !app.securityManager.isPersistentMode) {
            stopSelf()
            return
        }

        // Sensors (only register exact hardware sensors referenced by active rules)
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sensorManager = sm
        if (types.contains(TriggerApiType.SENSOR_SHAKE) || types.contains(TriggerApiType.SENSOR_ORIENTATION_FLIP)) {
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
        if (types.contains(TriggerApiType.SENSOR_PROXIMITY)) {
            sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
                sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }
        if (types.contains(TriggerApiType.SENSOR_LIGHT)) {
            sm.getDefaultSensor(Sensor.TYPE_LIGHT)?.let {
                sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        }

        // Dynamic system broadcasts (Screen, Battery level, Headset)
        val filter = IntentFilter()
        var needsDynamic = false
        if (types.contains(TriggerApiType.SCREEN_STATE)) {
            filter.addAction(Intent.ACTION_SCREEN_ON)
            filter.addAction(Intent.ACTION_SCREEN_OFF)
            filter.addAction(Intent.ACTION_USER_PRESENT)
            needsDynamic = true
        }
        if (types.contains(TriggerApiType.BATTERY_LEVEL)) {
            filter.addAction(Intent.ACTION_BATTERY_CHANGED)
            needsDynamic = true
        }
        if (types.contains(TriggerApiType.HEADSET_PLUG)) {
            filter.addAction(Intent.ACTION_HEADSET_PLUG)
            needsDynamic = true
        }
        if (needsDynamic) {
            dynamicReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    handleDynamicBroadcast(intent)
                }
            }
            ContextCompat.registerReceiver(this, dynamicReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        // Custom broadcast actions defined in active rules
        if (types.contains(TriggerApiType.CUSTOM_BROADCAST)) {
            val customFilter = IntentFilter()
            var hasCustom = false
            for (rule in app.activeIndex.rulesFor(TriggerApiType.CUSTOM_BROADCAST)) {
                for (c in rule.conditions) {
                    if (c.triggerType == TriggerApiType.CUSTOM_BROADCAST && c.primaryPattern().isNotBlank()) {
                        customFilter.addAction(c.primaryPattern())
                        hasCustom = true
                    }
                }
            }
            if (hasCustom) {
                customBroadcastReceiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        val action = intent.action.orEmpty()
                        val payload = intent.getStringExtra("payload")
                            ?: intent.extras?.keySet()?.joinToString(",") { "$it=${intent.extras?.get(it)}" }.orEmpty()
                        app.evaluator.dispatchEvent(
                            TriggerEvent(
                                type = TriggerApiType.CUSTOM_BROADCAST,
                                primaryValue = action,
                                secondaryValue = payload,
                                vars = mapOf("message" to payload, "title" to action)
                            )
                        )
                    }
                }
                ContextCompat.registerReceiver(this, customBroadcastReceiver, customFilter, ContextCompat.RECEIVER_EXPORTED)
            }
        }

        // Passive/low-power Geofence listener
        if (types.contains(TriggerApiType.LOCATION_GEOFENCE) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager = lm
            val listener = object : LocationListener {
                override fun onLocationChanged(location: android.location.Location) {
                    val mode = if (app.stateChecker.checkLiveState(
                            app.activeIndex.rulesFor(TriggerApiType.LOCATION_GEOFENCE).firstOrNull()?.conditions?.firstOrNull()
                                ?: return
                        )
                    ) "ENTER" else "EXIT"
                    app.evaluator.dispatchEvent(
                        TriggerEvent(
                            type = TriggerApiType.LOCATION_GEOFENCE,
                            primaryValue = mode,
                            secondaryValue = "${location.latitude},${location.longitude}",
                            vars = mapOf("message" to "${location.latitude},${location.longitude}")
                        )
                    )
                }
                override fun onProviderDisabled(provider: String) {}
                override fun onProviderEnabled(provider: String) {}
                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            locationListener = listener
            runCatching {
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 30_000L, 50f, listener, Looper.getMainLooper())
            }
        }
    }

    private fun handleDynamicBroadcast(intent: Intent) {
        val app = applicationContext as IfThenApp
        when (intent.action) {
            Intent.ACTION_SCREEN_ON -> app.evaluator.dispatchEvent(
                TriggerEvent(TriggerApiType.SCREEN_STATE, primaryValue = "SCREEN_ON", vars = mapOf("message" to "SCREEN_ON"))
            )
            Intent.ACTION_SCREEN_OFF -> app.evaluator.dispatchEvent(
                TriggerEvent(TriggerApiType.SCREEN_STATE, primaryValue = "SCREEN_OFF", vars = mapOf("message" to "SCREEN_OFF"))
            )
            Intent.ACTION_USER_PRESENT -> app.evaluator.dispatchEvent(
                TriggerEvent(TriggerApiType.SCREEN_STATE, primaryValue = "UNLOCKED", vars = mapOf("message" to "UNLOCKED"))
            )
            Intent.ACTION_BATTERY_CHANGED -> {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (level >= 0 && scale > 0) {
                    val pct = (level * 100) / scale
                    app.evaluator.dispatchEvent(
                        TriggerEvent(
                            TriggerApiType.BATTERY_LEVEL,
                            primaryValue = pct.toString(),
                            numericValue = pct.toDouble(),
                            vars = mapOf("message" to "$pct%")
                        )
                    )
                }
            }
            Intent.ACTION_HEADSET_PLUG -> {
                val state = intent.getIntExtra("state", 0)
                val valStr = if (state == 1) "CONNECTED" else "DISCONNECTED"
                app.evaluator.dispatchEvent(
                    TriggerEvent(TriggerApiType.HEADSET_PLUG, primaryValue = valStr, vars = mapOf("message" to valStr))
                )
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        val app = applicationContext as IfThenApp
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                if (g >= 2.1f && now - lastShakeAt > 1200L && app.activeIndex.hasTrigger(TriggerApiType.SENSOR_SHAKE)) {
                    lastShakeAt = now
                    app.evaluator.dispatchEvent(
                        TriggerEvent(
                            TriggerApiType.SENSOR_SHAKE,
                            primaryValue = g.toString(),
                            numericValue = g.toDouble(),
                            vars = mapOf("message" to "Shake ${"%.1f".format(g)}G")
                        )
                    )
                }
                if (app.activeIndex.hasTrigger(TriggerApiType.SENSOR_ORIENTATION_FLIP)) {
                    val isDown = z < -7.5f
                    val isUp = z > 7.5f
                    if (isDown && lastFaceDown != true) {
                        lastFaceDown = true
                        app.evaluator.dispatchEvent(
                            TriggerEvent(TriggerApiType.SENSOR_ORIENTATION_FLIP, primaryValue = "FACE_DOWN", vars = mapOf("message" to "FACE_DOWN"))
                        )
                    } else if (isUp && lastFaceDown != false) {
                        lastFaceDown = false
                        app.evaluator.dispatchEvent(
                            TriggerEvent(TriggerApiType.SENSOR_ORIENTATION_FLIP, primaryValue = "FACE_UP", vars = mapOf("message" to "FACE_UP"))
                        )
                    }
                }
            }
            Sensor.TYPE_PROXIMITY -> {
                val near = event.values[0] < event.sensor.maximumRange
                if (near != lastNear) {
                    lastNear = near
                    val str = if (near) "NEAR" else "FAR"
                    app.evaluator.dispatchEvent(
                        TriggerEvent(TriggerApiType.SENSOR_PROXIMITY, primaryValue = str, vars = mapOf("message" to str))
                    )
                }
            }
            Sensor.TYPE_LIGHT -> {
                val lux = event.values[0].toDouble()
                if (!lastLuxTriggered || lux > 0) {
                    lastLuxTriggered = true
                    app.evaluator.dispatchEvent(
                        TriggerEvent(
                            TriggerApiType.SENSOR_LIGHT,
                            primaryValue = lux.toInt().toString(),
                            numericValue = lux,
                            vars = mapOf("message" to "${lux.toInt()} lux")
                        )
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun unregisterAllListeners() {
        runCatching { sensorManager?.unregisterListener(this) }
        dynamicReceiver?.let { runCatching { unregisterReceiver(it) } }
        dynamicReceiver = null
        customBroadcastReceiver?.let { runCatching { unregisterReceiver(it) } }
        customBroadcastReceiver = null
        locationListener?.let { l -> runCatching { locationManager?.removeUpdates(l) } }
        locationListener = null
    }

    override fun onDestroy() {
        unregisterAllListeners()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "ifthen_engine"
        private const val NOTIF_ID = 101

        fun startOrUpdate(context: Context, types: Set<TriggerApiType>) {
            val intent = Intent(context, EngineForegroundService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, EngineForegroundService::class.java))
            }
        }
    }
}

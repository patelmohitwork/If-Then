package work.mohitpatel.ifthen.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.provider.Settings
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.SimSwapDetector
import work.mohitpatel.ifthen.engine.TriggerEvent
import java.util.concurrent.atomic.AtomicInteger

class PowerBatteryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as IfThenApp
        val isSimEvent = intent.action == "android.intent.action.SIM_STATE_CHANGED"
        val event: TriggerEvent = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> TriggerEvent(
                type = TriggerApiType.CHARGING_STATE,
                primaryValue = "CHARGING",
                vars = mapOf("message" to "CHARGING")
            )
            Intent.ACTION_POWER_DISCONNECTED -> TriggerEvent(
                type = TriggerApiType.CHARGING_STATE,
                primaryValue = "DISCHARGING",
                vars = mapOf("message" to "DISCHARGING")
            )
            Intent.ACTION_BATTERY_LOW -> {
                val pct = app.stateChecker.readBatteryPercent()
                TriggerEvent(
                    type = TriggerApiType.BATTERY_LEVEL,
                    primaryValue = pct.toString(),
                    numericValue = pct.toDouble(),
                    vars = mapOf("message" to "$pct%")
                )
            }
            Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                val on = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
                val valStr = if (on) "ON" else "OFF"
                TriggerEvent(TriggerApiType.AIRPLANE_MODE, primaryValue = valStr, vars = mapOf("message" to valStr))
            }
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                val device = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                val name = device?.productName ?: device?.deviceName ?: "USB Device"
                TriggerEvent(TriggerApiType.USB_DEVICE_ATTACHED, primaryValue = name, vars = mapOf("message" to name))
            }
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val dnd = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                val valStr = if (dnd) "DND_ON" else "DND_OFF"
                TriggerEvent(TriggerApiType.DND_STATE_CHANGED, primaryValue = valStr, vars = mapOf("message" to valStr))
            }
            "android.intent.action.SIM_STATE_CHANGED" -> {
                val ss = intent.getStringExtra("ss").orEmpty().ifBlank { "CHANGED" }
                TriggerEvent(TriggerApiType.SIM_STATE_CHANGED, primaryValue = ss, vars = mapOf("message" to ss))
            }
            else -> return
        }

        val checkSwap = isSimEvent && app.activeIndex.hasTrigger(TriggerApiType.SIM_SWAPPED)
        val pending = goAsync()
        val remaining = AtomicInteger(if (checkSwap) 2 else 1)
        val finishOne = {
            if (remaining.decrementAndGet() <= 0) {
                runCatching { pending.finish() }
            }
        }
        app.evaluator.dispatchEvent(event) {
            finishOne()
        }
        if (checkSwap) {
            SimSwapDetector.checkAndDispatchIfSwapped(app, allowServiceLaunch = true) {
                finishOne()
            }
        }
    }
}

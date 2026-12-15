package work.mohitpatel.ifthen.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent

class ConnectivityReceiver : BroadcastReceiver() {

    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as IfThenApp
        val event: TriggerEvent = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED,
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                val device = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                val name = runCatching { device?.name }.getOrNull() ?: device?.address ?: "Bluetooth"
                val state = if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) "CONNECTED" else "DISCONNECTED"
                TriggerEvent(
                    type = TriggerApiType.BLUETOOTH_DEVICE,
                    primaryValue = name,
                    secondaryValue = state,
                    vars = mapOf("message" to "$name $state")
                )
            }
            else -> {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                val state = when {
                    caps == null -> "DISCONNECTED"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI_CONNECTED"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "MOBILE_CONNECTED"
                    else -> "CONNECTED"
                }
                TriggerEvent(
                    type = TriggerApiType.WIFI_STATE,
                    primaryValue = state,
                    vars = mapOf("message" to state)
                )
            }
        }

        val pending = goAsync()
        app.evaluator.dispatchEvent(event) {
            runCatching { pending.finish() }
        }
    }
}

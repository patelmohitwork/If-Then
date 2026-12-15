package work.mohitpatel.ifthen.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent

class CallStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty()

        val mappedState = when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> "RINGING"
            TelephonyManager.EXTRA_STATE_OFFHOOK -> "OFFHOOK"
            else -> "IDLE"
        }

        val app = context.applicationContext as IfThenApp
        val pending = goAsync()
        app.evaluator.dispatchEvent(
            TriggerEvent(
                type = TriggerApiType.PHONE_CALL_INCOMING,
                primaryValue = number,
                secondaryValue = mappedState,
                vars = mapOf(
                    "sender" to number,
                    "message" to mappedState,
                    "title" to "Call $mappedState"
                )
            )
        ) {
            runCatching { pending.finish() }
        }
    }
}

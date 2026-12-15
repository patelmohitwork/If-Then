package work.mohitpatel.ifthen.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent

class SmsTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Concatenate multipart SMS bodies grouped by originating address
        val bySender = LinkedHashMap<String, StringBuilder>()
        for (msg in messages) {
            val sender = msg.originatingAddress.orEmpty()
            val body = msg.messageBody.orEmpty()
            bySender.getOrPut(sender) { StringBuilder() }.append(body)
        }

        val app = context.applicationContext as IfThenApp
        val pending = goAsync()
        var pendingRemaining = bySender.size

        if (pendingRemaining == 0) {
            pending.finish()
            return
        }

        for ((sender, bodyBuilder) in bySender) {
            val body = bodyBuilder.toString()
            if (work.mohitpatel.ifthen.engine.ActionRunner.isRecentOutgoingEcho(sender, body)) {
                synchronized(this) {
                    pendingRemaining--
                    if (pendingRemaining <= 0) {
                        runCatching { pending.finish() }
                    }
                }
                continue
            }
            val event = TriggerEvent(
                type = TriggerApiType.SMS_RECEIVED,
                primaryValue = body,
                secondaryValue = sender,
                vars = mapOf(
                    "sender" to sender,
                    "message" to body,
                    "title" to "SMS from $sender"
                )
            )
            app.evaluator.dispatchEvent(event, allowServiceLaunch = true) {
                synchronized(this) {
                    pendingRemaining--
                    if (pendingRemaining <= 0) {
                        runCatching { pending.finish() }
                    }
                }
            }
        }
    }
}

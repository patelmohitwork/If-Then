package work.mohitpatel.ifthen.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent

class IfThenNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        handleNotification(sbn, TriggerApiType.NOTIFICATION_RECEIVED)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        handleNotification(sbn, TriggerApiType.NOTIFICATION_REMOVED)
    }

    private fun handleNotification(sbn: StatusBarNotification?, type: TriggerApiType) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        val app = applicationContext as IfThenApp
        if (!app.activeIndex.hasTrigger(type)) return

        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val combined = listOf(title, text).filter { it.isNotBlank() }.joinToString(" - ")

        app.evaluator.dispatchEvent(
            TriggerEvent(
                type = type,
                primaryValue = combined,
                secondaryValue = sbn.packageName.orEmpty(),
                vars = mapOf(
                    "sender" to sbn.packageName.orEmpty(),
                    "package" to sbn.packageName.orEmpty(),
                    "title" to title,
                    "message" to text.ifBlank { title }
                )
            )
        )
    }

    companion object {
        @Volatile
        private var instance: IfThenNotificationListenerService? = null

        fun isConnected(): Boolean = instance != null

        fun unbindIfRunning() {
            runCatching { instance?.requestUnbind() }
        }
    }
}

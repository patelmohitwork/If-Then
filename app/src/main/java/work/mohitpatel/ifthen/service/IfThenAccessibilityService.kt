package work.mohitpatel.ifthen.service

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.TriggerEvent

class IfThenAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        lastForegroundPackage = pkg

        val app = applicationContext as IfThenApp
        if (!app.activeIndex.hasTrigger(TriggerApiType.APP_OPENED)) return

        app.evaluator.dispatchEvent(
            TriggerEvent(
                type = TriggerApiType.APP_OPENED,
                primaryValue = pkg,
                secondaryValue = pkg,
                vars = mapOf(
                    "package" to pkg,
                    "message" to pkg,
                    "title" to "App Opened"
                )
            )
        )
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var instance: IfThenAccessibilityService? = null

        @Volatile
        var lastForegroundPackage: String? = null

        fun isConnected(): Boolean = instance != null

        fun lockScreenNow(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val svc = instance ?: return false
            return svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        }
    }
}

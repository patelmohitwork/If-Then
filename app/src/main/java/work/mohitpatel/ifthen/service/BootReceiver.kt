package work.mohitpatel.ifthen.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import work.mohitpatel.ifthen.IfThenApp
import work.mohitpatel.ifthen.data.model.TriggerApiType
import work.mohitpatel.ifthen.engine.SimSwapDetector
import work.mohitpatel.ifthen.engine.TriggerEvent
import java.util.concurrent.atomic.AtomicInteger

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val app = context.applicationContext as IfThenApp
        val rules = app.repository.rules.value
        // Android 15/16 safe: sync alarms & component states without launching banned FGS from BOOT_COMPLETED
        app.coordinator.syncEngineState(rules, fromBoot = true)

        if (app.securityManager.isPassiveCellLearningEnabled) {
            CellLearningWorker.syncSchedule(context, true)
        }

        if (app.activeIndex.requiresContinuousService()) {
            // Defer continuous sensor service check safely through WorkManager
            WorkManager.getInstance(context).enqueue(
                OneTimeWorkRequestBuilder<RuleFallbackWorker>().build()
            )
        }

        val fireBoot = action == Intent.ACTION_BOOT_COMPLETED && app.activeIndex.hasTrigger(TriggerApiType.BOOT_COMPLETED)
        val checkSimSwap = app.activeIndex.hasTrigger(TriggerApiType.SIM_SWAPPED)
        if (fireBoot || checkSimSwap) {
            val pending = goAsync()
            val remaining = AtomicInteger((if (fireBoot) 1 else 0) + (if (checkSimSwap) 1 else 0))
            val onDone = {
                if (remaining.decrementAndGet() <= 0) {
                    runCatching { pending.finish() }
                }
            }
            if (fireBoot) {
                app.evaluator.dispatchEvent(
                    TriggerEvent(TriggerApiType.BOOT_COMPLETED, primaryValue = "*", vars = mapOf("message" to "BOOT_COMPLETED")),
                    allowServiceLaunch = false
                ) {
                    onDone()
                }
            }
            if (checkSimSwap) {
                SimSwapDetector.checkAndDispatchIfSwapped(app, allowServiceLaunch = false) {
                    onDone()
                }
            }
        }
    }
}

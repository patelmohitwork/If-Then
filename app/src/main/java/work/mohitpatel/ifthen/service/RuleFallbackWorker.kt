package work.mohitpatel.ifthen.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import work.mohitpatel.ifthen.IfThenApp

class RuleFallbackWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as IfThenApp
        app.coordinator.syncEngineState(app.repository.rules.value, fromBoot = false)
        return Result.success()
    }
}

package work.mohitpatel.ifthen.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import work.mohitpatel.ifthen.IfThenApp
import java.util.concurrent.TimeUnit

/**
 * Periodically inspects OS last-known/passive GPS fixes (0 active GPS battery drain)
 * and caches serving cell tower coordinates into SQLite when user opts in.
 */
class CellLearningWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val app = applicationContext as IfThenApp
        if (!app.securityManager.isPassiveCellLearningEnabled) return Result.success()

        val hasLoc = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasLoc) return Result.success()

        val lm = applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return Result.success()

        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }

        val now = System.currentTimeMillis()
        val best: Location = candidates
            .filter { loc ->
                val ageMs = now - loc.time
                ageMs in 0..MAX_FIX_AGE_MS && loc.hasAccuracy() && loc.accuracy in 1f..MAX_ACCURACY_METERS
            }
            .minByOrNull { it.accuracy }
            ?: return Result.success()

        runCatching {
            app.triangulator.learnFromGpsFix(best.latitude, best.longitude, best.accuracy)
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "ifthen_passive_cell_learning"
        private const val MAX_FIX_AGE_MS = 60 * 60 * 1000L
        private const val MAX_ACCURACY_METERS = 300f

        fun syncSchedule(context: Context, enabled: Boolean, runImmediateOnce: Boolean = false) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<CellLearningWorker>(15, TimeUnit.MINUTES).build()
                wm.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
                if (runImmediateOnce) {
                    wm.enqueue(OneTimeWorkRequestBuilder<CellLearningWorker>().build())
                }
            } else {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
            }
        }
    }
}

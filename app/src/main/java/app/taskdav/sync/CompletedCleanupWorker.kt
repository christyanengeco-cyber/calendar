package app.taskdav.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.taskdav.TaskDavApp
import java.util.concurrent.TimeUnit

/** Deletes completed tasks that have been done for more than a day. */
class CompletedCleanupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TaskDavApp
        return try {
            app.repository.purgeCompletedTasks()
            app.notifyWidgetsChanged()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_PERIODIC = "taskdav_completed_cleanup"
        const val UNIQUE_ONCE = "taskdav_completed_cleanup_once"

        fun enqueuePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<CompletedCleanupWorker>(6, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun enqueueNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<CompletedCleanupWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_ONCE,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}

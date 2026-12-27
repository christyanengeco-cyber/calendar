package app.taskdav.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object WidgetUpdater {
    private const val UNIQUE_WORK = "taskdav_widget_update"

    /** Glance sessions don't survive concurrent updates; run them one at a time. */
    private val mutex = Mutex()

    /**
     * WorkManager instead of a bare coroutine: the system restarts the process
     * to run it, so Samsung's freezer can't drop the update when we go background.
     */
    fun updateAll(context: Context) {
        val request = OneTimeWorkRequestBuilder<WidgetUpdateWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    suspend fun updateAllNow(context: Context) {
        val appContext = context.applicationContext
        mutex.withLock {
            withContext(Dispatchers.Default) {
                runCatching { TasksWidget.publishAll(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "publish tasks failed", it) }
                runCatching { AgendaCalendarWidget.publishLatest(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "publish agenda failed", it) }
                runCatching { CalendarWidget.publishLatest(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "publish today failed", it) }
                runCatching { TasksWidget().updateAll(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "update tasks widget failed", it) }
                runCatching { AgendaCalendarWidget().updateAll(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "update agenda widget failed", it) }
                runCatching { LockAgendaCalendarWidget().updateAll(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "update lock agenda widget failed", it) }
                runCatching { CalendarWidget().updateAll(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "update today widget failed", it) }
                runCatching { NotesWidget().updateAll(appContext) }
                    .onFailure { Log.w("WidgetUpdater", "update notes widget failed", it) }
            }
        }
    }
}

class WidgetUpdateWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        WidgetUpdater.updateAllNow(applicationContext)
        return Result.success()
    }
}

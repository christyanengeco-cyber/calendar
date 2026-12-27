package app.taskdav.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.taskdav.data.TaskDavDatabase
import app.taskdav.domain.TaskTreeBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** AlarmManager alarms die on reboot; re-arm them from the stored reminder time. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = TaskDavDatabase.get(context)
                db.tasks().getActive()
                    .filter { !it.isCategory && !TaskTreeBuilder.isCompleted(it) }
                    .forEach {
                        Reminders.syncOffsets(
                            context,
                            it.id,
                            isEvent = false,
                            Reminders.offsetsOf(it.reminderOffsets, it.reminderMillis, it.dueMillis),
                            it.dueMillis,
                            it.summary,
                        )
                    }
                db.events().getActive()
                    .forEach {
                        Reminders.syncOffsets(
                            context,
                            it.id,
                            isEvent = true,
                            Reminders.offsetsOf(it.reminderOffsets, it.reminderMillis, it.dtStartMillis),
                            it.dtStartMillis,
                            it.summary,
                        )
                    }
            } finally {
                pending.finish()
            }
        }
    }
}

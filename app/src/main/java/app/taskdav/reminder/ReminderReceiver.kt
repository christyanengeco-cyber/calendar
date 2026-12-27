package app.taskdav.reminder

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.taskdav.MainActivity
import app.taskdav.R

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        Reminders.ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, Reminders.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(context.getString(R.string.reminder_notification_title))
            .setContentText(title)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(intent.getIntExtra(EXTRA_NOTIF_ID, title.hashCode()), notification)
        } catch (_: SecurityException) {
            // Permission revoked after scheduling: nothing to show.
        }
    }

    companion object {
        const val EXTRA_TITLE = "app.taskdav.EXTRA_REMINDER_TITLE"
        const val EXTRA_NOTIF_ID = "app.taskdav.EXTRA_REMINDER_ID"
    }
}

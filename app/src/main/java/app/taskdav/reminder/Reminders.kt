package app.taskdav.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import app.taskdav.R

/** Local reminders: one alarm slot per "minutes before" offset of an item. */
object Reminders {
    const val CHANNEL_ID = "taskdav_reminders"

    /** Slots kept per item; offsets beyond this are ignored. */
    const val MAX_SLOTS = 8

    fun canNotify(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.reminder_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
    }

    fun parseOffsets(raw: String?): List<Long> =
        raw.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.filter { it >= 0 }

    fun encodeOffsets(offsets: Collection<Long>?): String? =
        offsets.orEmpty()
            .filter { it >= 0 }
            .distinct()
            .sorted()
            .take(MAX_SLOTS)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(",")

    /** Stored offsets, or a single offset derived from the legacy reminder time. */
    fun offsetsOf(stored: String?, legacyMillis: Long?, baseMillis: Long?): List<Long> {
        val parsed = parseOffsets(stored)
        if (parsed.isNotEmpty()) return parsed
        val reminder = legacyMillis ?: return emptyList()
        val base = baseMillis ?: return emptyList()
        return listOf(((base - reminder) / 60_000L).coerceAtLeast(0))
    }

    /**
     * Schedules every offset relative to [baseMillis] and cancels the leftover
     * slots, so removing an offset also removes its alarm.
     */
    fun syncOffsets(
        context: Context,
        id: Long,
        isEvent: Boolean,
        offsets: List<Long>,
        baseMillis: Long?,
        title: String,
    ) {
        for (slot in 0 until MAX_SLOTS) {
            val at = offsets.getOrNull(slot)?.let { minutes ->
                baseMillis?.let { base -> base - minutes * 60_000L }
            }
            setSlot(context, slotCode(id, isEvent, slot), at, title)
        }
    }

    fun cancel(context: Context, id: Long, isEvent: Boolean) {
        syncOffsets(context, id, isEvent, emptyList(), null, "")
    }

    private fun setSlot(context: Context, code: Int, triggerAtMillis: Long?, title: String) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(ReminderReceiver.EXTRA_TITLE, title)
            .putExtra(ReminderReceiver.EXTRA_NOTIF_ID, code)
        val pending = PendingIntent.getBroadcast(
            context,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (triggerAtMillis == null || triggerAtMillis <= System.currentTimeMillis()) {
            alarm.cancel(pending)
            pending.cancel()
            // Drop an already-posted notification for the same item.
            androidx.core.app.NotificationManagerCompat.from(context).cancel(code)
            return
        }
        ensureChannel(context)
        if (android.os.Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()) {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        } else {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    private fun slotCode(id: Long, isEvent: Boolean, slot: Int): Int {
        var hash = id.hashCode()
        hash = hash * 31 + if (isEvent) 1 else 0
        hash = hash * 31 + slot
        return hash
    }
}

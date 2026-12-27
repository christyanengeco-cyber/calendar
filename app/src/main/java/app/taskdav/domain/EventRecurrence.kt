package app.taskdav.domain

import app.taskdav.data.EventEntity
import net.fortuna.ical4j.model.Date
import net.fortuna.ical4j.model.DateTime
import net.fortuna.ical4j.model.Recur
import net.fortuna.ical4j.model.parameter.Value
import java.util.concurrent.TimeUnit

/**
 * Build / parse simple RRULEs for the event editor, and expand
 * occurrences for calendar display.
 */
object EventRecurrence {
    enum class Mode {
        NONE,
        DAILY,
        WEEKLY,
        MONTHLY,
        YEARLY,
        /** Keep an RRULE we don't fully model in the simple UI. */
        OTHER,
    }

    data class EditState(
        val mode: Mode = Mode.NONE,
        /** Repeat every N days/weeks/months/years, depending on [mode]. */
        val interval: Int = 1,
        val count: Int? = null,
        val otherRrule: String? = null,
    ) {
        fun toRrule(): String? = when (mode) {
            Mode.NONE -> null
            Mode.DAILY -> buildSimple("DAILY", interval, count)
            Mode.WEEKLY -> buildSimple("WEEKLY", interval, count)
            Mode.MONTHLY -> buildSimple("MONTHLY", interval, count)
            Mode.YEARLY -> buildSimple("YEARLY", interval, count)
            Mode.OTHER -> otherRrule?.takeIf { it.isNotBlank() }
        }
    }

    fun fromRrule(rrule: String?): EditState {
        if (rrule.isNullOrBlank()) return EditState()
        val parts = rrule.split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .associate { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) part.uppercase() to ""
                else part.substring(0, idx).uppercase() to part.substring(idx + 1)
            }
        val freq = parts["FREQ"]?.uppercase()
        val interval = parts["INTERVAL"]?.toIntOrNull() ?: 1
        val count = parts["COUNT"]?.toIntOrNull()
        val hasUntil = parts.containsKey("UNTIL")
        val hasBy = parts.keys.any { it.startsWith("BY") }
        if (!hasUntil && !hasBy) {
            val mode = when (freq) {
                "DAILY" -> Mode.DAILY
                "WEEKLY" -> Mode.WEEKLY
                "MONTHLY" -> Mode.MONTHLY
                "YEARLY" -> Mode.YEARLY
                else -> null
            }
            if (mode != null) {
                return EditState(
                    mode = mode,
                    interval = interval.coerceAtLeast(1),
                    count = count,
                )
            }
        }
        return EditState(Mode.OTHER, otherRrule = rrule)
    }

    fun buildSimple(freq: String, interval: Int = 1, count: Int?): String {
        val safeInterval = interval.coerceAtLeast(1)
        return buildString {
            append("FREQ=").append(freq.uppercase())
            if (safeInterval != 1) append(";INTERVAL=").append(safeInterval)
            if (count != null && count > 0) append(";COUNT=").append(count)
        }
    }

    /**
     * Returns event copies with occurrence start/end in [rangeStart, rangeEnd).
     * Non-recurring events are returned as-is when they overlap the range.
     */
    fun expandInRange(
        event: EventEntity,
        rangeStart: Long,
        rangeEnd: Long,
        defaultDurationMs: Long = TimeUnit.HOURS.toMillis(1),
    ): List<EventEntity> {
        val start = event.dtStartMillis ?: return emptyList()
        val end = event.dtEndMillis?.takeIf { it > start }
            ?: if (event.allDay) start + TimeUnit.DAYS.toMillis(1) else start + defaultDurationMs
        val duration = end - start
        val rrule = event.rrule?.takeIf { it.isNotBlank() }
        if (rrule == null) {
            return if (start < rangeEnd && end > rangeStart) listOf(event) else emptyList()
        }
        return try {
            val recur = Recur(rrule)
            val seed = toIcalDate(start, event.allDay)
            val periodStart = toIcalDate(rangeStart, event.allDay)
            val periodEnd = toIcalDate(rangeEnd, event.allDay)
            val value = if (event.allDay) Value.DATE else Value.DATE_TIME
            @Suppress("DEPRECATION")
            val dates = recur.getDates(seed, periodStart, periodEnd, value)
            val excluded = exdatesOf(event)
            dates.mapNotNull { date ->
                val occStart = date.time
                if (occStart in excluded) return@mapNotNull null
                val occEnd = occStart + duration
                if (occStart < rangeEnd && occEnd > rangeStart) {
                    event.copy(dtStartMillis = occStart, dtEndMillis = occEnd)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            if (start < rangeEnd && end > rangeStart) listOf(event) else emptyList()
        }
    }

    fun expandAll(
        events: List<EventEntity>,
        rangeStart: Long,
        rangeEnd: Long,
        defaultDurationMs: Long = TimeUnit.HOURS.toMillis(1),
    ): List<EventEntity> =
        events.flatMap { expandInRange(it, rangeStart, rangeEnd, defaultDurationMs) }
            .sortedBy { it.dtStartMillis ?: Long.MAX_VALUE }

    /** Occurrence starts deleted from the series. */
    fun exdatesOf(event: EventEntity): Set<Long> =
        event.exdates.orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .toSet()

    /** Last occurrence that starts before [beforeMillis], or null if none. */
    fun previousOccurrence(event: EventEntity, beforeMillis: Long): Long? {
        val start = event.dtStartMillis ?: return null
        val rrule = event.rrule?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val recur = Recur(rrule)
            val seed = toIcalDate(start, event.allDay)
            val value = if (event.allDay) Value.DATE else Value.DATE_TIME
            @Suppress("DEPRECATION")
            val dates = recur.getDates(
                seed,
                seed,
                toIcalDate(beforeMillis - 1, event.allDay),
                value,
            )
            dates.map { it.time }.filter { it < beforeMillis }.maxOrNull()
        } catch (_: Exception) {
            null
        }
    }

    /** RRULE value for the DATE / DATE-TIME form the event uses. */
    fun untilToken(millis: Long, allDay: Boolean): String {
        val pattern = if (allDay) "yyyyMMdd" else "yyyyMMdd'T'HHmmss'Z'"
        val fmt = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
        if (!allDay) fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return fmt.format(java.util.Date(millis))
    }

    /** Replaces COUNT/UNTIL on [rrule] with the given UNTIL token. */
    fun withUntil(rrule: String, until: String): String {
        val kept = rrule.split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { part ->
                val key = part.substringBefore('=').uppercase()
                key == "UNTIL" || key == "COUNT"
            }
        return (kept + "UNTIL=$until").joinToString(";")
    }

    private fun toIcalDate(millis: Long, allDay: Boolean): Date {
        return if (allDay) {
            Date(millis)
        } else {
            DateTime(millis).also { it.isUtc = true }
        }
    }
}

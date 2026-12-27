package app.taskdav.domain

import app.taskdav.data.EventEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class EventRecurrenceTest {
    private fun event(startMillis: Long, rrule: String?) = EventEntity(
        uid = "test-uid",
        href = null,
        etag = null,
        collectionId = 1,
        summary = "Test",
        description = null,
        dtStartMillis = startMillis,
        dtEndMillis = startMillis + TimeUnit.HOURS.toMillis(1),
        rrule = rrule,
        icsRaw = null,
    )

    @Test
    fun fromRruleKeepsIntervalAndCount() {
        val state = EventRecurrence.fromRrule("FREQ=DAILY;INTERVAL=3;COUNT=4")
        assertEquals(EventRecurrence.Mode.DAILY, state.mode)
        assertEquals(3, state.interval)
        assertEquals(4, state.count)
        assertEquals("FREQ=DAILY;INTERVAL=3;COUNT=4", state.toRrule())
    }

    @Test
    fun fromRruleUnmodeledBecomesOther() {
        val state = EventRecurrence.fromRrule("FREQ=WEEKLY;BYDAY=MO,WE")
        assertEquals(EventRecurrence.Mode.OTHER, state.mode)
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE", state.toRrule())
    }

    @Test
    fun withUntilReplacesCount() {
        assertEquals(
            "FREQ=WEEKLY;INTERVAL=2;UNTIL=20261224T120000Z",
            EventRecurrence.withUntil("FREQ=WEEKLY;INTERVAL=2;COUNT=5", "20261224T120000Z"),
        )
    }

    @Test
    fun previousOccurrenceSkipsSelectedDay() {
        val start = 1_798_000_000_000L
        val day = TimeUnit.DAYS.toMillis(1)
        val prev = EventRecurrence.previousOccurrence(
            event(start, "FREQ=DAILY"),
            beforeMillis = start + 4 * day + TimeUnit.HOURS.toMillis(1),
        )
        assertEquals(start + 4 * day, prev)
    }

    @Test
    fun exdatesOfParsesCsv() {
        val ev = event(0L, "FREQ=DAILY").copy(exdates = "10, 20,bad")
        assertEquals(setOf(10L, 20L), EventRecurrence.exdatesOf(ev))
    }
}

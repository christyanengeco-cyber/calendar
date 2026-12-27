package app.taskdav.reminder

import org.junit.Assert.assertEquals
import org.junit.Test

class RemindersTest {
    @Test
    fun encodeOffsetsSortsDedupesAndCapsSlots() {
        val offsets = listOf(43200L, 60L, 60L, 10080L, 2880L, 1440L, 120L, 30L, 15L, 10L, 5L)
        assertEquals("5,10,15,30,60,120,1440,2880", Reminders.encodeOffsets(offsets))
        assertEquals(null, Reminders.encodeOffsets(emptyList()))
    }

    @Test
    fun offsetsOfReadsStoredCustomOffsetsBeforeLegacy() {
        assertEquals(listOf(60L, 43200L), Reminders.offsetsOf("60,43200", 1000L, 2000L))
        // Legacy single reminder still resolves through the old millis field.
        assertEquals(listOf(30L), Reminders.offsetsOf(null, 10_000L, 10_000L + 30 * 60_000L))
        assertEquals(emptyList<Long>(), Reminders.offsetsOf(null, null, 10_000L))
    }
}

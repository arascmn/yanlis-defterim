package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZonedDateTime

class ReminderScheduleTest {
    @Test
    fun nextReminderUsesLocalEvening() {
        val now = ZonedDateTime.parse("2026-12-13T18:42:00+03:00[Europe/Istanbul]")
        assertEquals(now.withHour(19).withMinute(0), nextReminder(now))
    }

    @Test
    fun nextReminderMovesToTomorrowAfterEveningBoundary() {
        val now = ZonedDateTime.parse("2026-12-13T19:00:00+03:00[Europe/Istanbul]")
        assertEquals(now.plusDays(1), nextReminder(now))
    }
}

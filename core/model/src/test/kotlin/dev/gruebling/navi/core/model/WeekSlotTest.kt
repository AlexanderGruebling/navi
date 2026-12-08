package dev.gruebling.navi.core.model

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekSlotTest {
    // 2026-12-08 is a Tuesday.
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, day, hour, minute)

    @Test
    fun `day parts change at 6, 12 and 17`() {
        assertEquals(WeekSlot(2, DayPart.Morning), WeekSlot.at(at(8, 6)))
        assertEquals(WeekSlot(2, DayPart.Morning), WeekSlot.at(at(8, 11, 59)))
        assertEquals(WeekSlot(2, DayPart.Afternoon), WeekSlot.at(at(8, 12)))
        assertEquals(WeekSlot(2, DayPart.Afternoon), WeekSlot.at(at(8, 16, 59)))
        assertEquals(WeekSlot(2, DayPart.Evening), WeekSlot.at(at(8, 17)))
        assertEquals(WeekSlot(2, DayPart.Evening), WeekSlot.at(at(8, 23, 59)))
    }

    @Test
    fun `after midnight is still the evening before`() {
        assertEquals(WeekSlot(2, DayPart.Evening), WeekSlot.at(at(9, 0, 30)))
        assertEquals(WeekSlot(2, DayPart.Evening), WeekSlot.at(at(9, 5, 59)))
        // Monday 01:00 belongs to Sunday evening.
        assertEquals(WeekSlot(7, DayPart.Evening), WeekSlot.at(at(7, 1)))
    }

    @Test
    fun `next change is the next boundary`() {
        assertEquals(at(8, 12), WeekSlot.nextChange(at(8, 9, 15)))
        assertEquals(at(8, 17), WeekSlot.nextChange(at(8, 12)))
        assertEquals(at(9, 6), WeekSlot.nextChange(at(8, 20, 45)))
        assertEquals(at(9, 6), WeekSlot.nextChange(at(9, 3)))
    }
}

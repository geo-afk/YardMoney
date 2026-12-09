package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecurringScheduleTest {
    @Test
    fun monthlyAndQuarterlyReturnToOriginalDayAfterShortMonth() {
        val first = LocalDate.of(2026, 1, 31)
        val feb = RecurringSchedule.nextAfter(first, "MONTHLY", first)
        assertEquals(LocalDate.of(2026, 2, 28), feb)
        assertEquals(LocalDate.of(2026, 3, 31), RecurringSchedule.nextAfter(feb, "MONTHLY", first))
        val april = RecurringSchedule.nextAfter(first, "QUARTERLY", first)
        assertEquals(LocalDate.of(2026, 4, 30), april)
        assertEquals(
            LocalDate.of(2026, 7, 31),
            RecurringSchedule.nextAfter(april, "QUARTERLY", first),
        )
    }

    @Test
    fun yearlyLeapDayReturnsInNextLeapYear() {
        val first = LocalDate.of(2024, 2, 29)
        var date = first
        repeat(4) { date = RecurringSchedule.nextAfter(date, "YEARLY", first) }
        assertEquals(LocalDate.of(2028, 2, 29), date)
    }

    @Test
    fun fixedPeriodsCrossYearBoundary() {
        val first = LocalDate.of(2026, 12, 31)
        assertEquals(first.plusDays(1), RecurringSchedule.nextAfter(first, "DAILY", first))
        assertEquals(first.plusDays(7), RecurringSchedule.nextAfter(first, "WEEKLY", first))
        assertEquals(first.plusDays(14), RecurringSchedule.nextAfter(first, "FORTNIGHTLY", first))
    }
}

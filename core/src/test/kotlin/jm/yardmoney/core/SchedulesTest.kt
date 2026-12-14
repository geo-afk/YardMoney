package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SchedulesTest {
    @Test
    fun everyRecurringFrequencyIsAlsoAPlanFrequencyPlusTheFixedDayOption() {
        assertTrue(Schedules.frequencies.containsAll(RecurringSchedule.frequencies))
        assertTrue("CUSTOM" in Schedules.frequencies)
    }

    @Test
    fun periodsPerYearMatchTheCalendar() {
        assertEquals(365, Schedules.periodsPerYear("DAILY"))
        assertEquals(52, Schedules.periodsPerYear("WEEKLY"))
        assertEquals(26, Schedules.periodsPerYear("FORTNIGHTLY"))
        assertEquals(12, Schedules.periodsPerYear("MONTHLY"))
        assertEquals(4, Schedules.periodsPerYear("QUARTERLY"))
        assertEquals(1, Schedules.periodsPerYear("YEARLY"))
        // A fixed-day repeat is approximated, which is why interest never uses it.
        assertEquals(36, Schedules.periodsPerYear("CUSTOM", 10))
        assertEquals(1, Schedules.periodsPerYear("CUSTOM", 400))
        assertThrows(IllegalStateException::class.java) { Schedules.periodsPerYear("SOMETIMES") }
    }

    @Test
    fun aFixedDayRepeatSimplyAddsItsDays() {
        val first = LocalDate.of(2026, 1, 31)
        assertEquals(LocalDate.of(2026, 2, 10), Schedules.next(first, "CUSTOM", first, 10))
        // Everything else keeps the behaviour recurring payments already have.
        assertEquals(LocalDate.of(2026, 2, 28), Schedules.next(first, "MONTHLY", first))
    }

    @Test
    fun aCountOfDatesStartsAtTheFirstOne() {
        val first = LocalDate.of(2026, 1, 5)
        val dates = Schedules.dates(first, "WEEKLY", 4)
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 19),
                LocalDate.of(2026, 1, 26),
            ),
            dates,
        )
        assertTrue(Schedules.dates(first, "WEEKLY", 0).isEmpty())
    }

    @Test
    fun theUpcomingDateSkipsPastOnesAndStopsAtTheEnd() {
        val first = LocalDate.of(2026, 1, 5)
        val last = LocalDate.of(2026, 3, 1)
        // Today itself counts as upcoming when a date falls on it.
        assertEquals(first, Schedules.upcoming(first, "WEEKLY", first, last))
        assertEquals(
            LocalDate.of(2026, 1, 26),
            Schedules.upcoming(first, "WEEKLY", LocalDate.of(2026, 1, 20), last),
        )
        // Nothing is left once the plan has run out.
        assertNull(Schedules.upcoming(first, "WEEKLY", LocalDate.of(2026, 4, 1), last))
    }

    @Test
    fun frequenciesReadAsPlainWords() {
        assertEquals("monthly", Schedules.describe("MONTHLY"))
        assertEquals("every 10 days", Schedules.describe("CUSTOM", 10))
        assertEquals("daily", Schedules.describe("CUSTOM", 1))
        assertTrue(Schedules.frequencies.all { Schedules.describe(it).isNotBlank() })
    }
}

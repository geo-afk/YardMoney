package jm.yardmoney.ui.charts

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ChartMathTest {
    @Test
    fun niceMaxRoundsUpToOneTwoOrFive() {
        assertEquals(1L, ChartMath.niceMax(0))
        assertEquals(1L, ChartMath.niceMax(1))
        assertEquals(2L, ChartMath.niceMax(2))
        assertEquals(5L, ChartMath.niceMax(3))
        assertEquals(10L, ChartMath.niceMax(10))
        assertEquals(200_000L, ChartMath.niceMax(167_000))
        assertEquals(500_000L, ChartMath.niceMax(200_001))
        assertEquals(1_000_000L, ChartMath.niceMax(500_001))
        assertTrue(ChartMath.niceMax(Long.MAX_VALUE - 1) > 0) // no overflow
    }

    @Test
    fun paceCountsTodayAsElapsed() {
        val start = LocalDate.of(2026, 10, 1)
        val end = LocalDate.of(2026, 10, 10)
        assertEquals(0f, ChartMath.paceFraction(start, end, start.minusDays(1)), 0f)
        assertEquals(.1f, ChartMath.paceFraction(start, end, start), 1e-6f)
        assertEquals(.5f, ChartMath.paceFraction(start, end, LocalDate.of(2026, 10, 5)), 1e-6f)
        assertEquals(1f, ChartMath.paceFraction(start, end, end.plusDays(3)), 0f)
        assertEquals(1f, ChartMath.paceFraction(start, start, start), 0f)
        assertEquals(0f, ChartMath.paceFraction(end, end, start), 0f) // a future one-day period
    }

    @Test
    fun meterSplitsSpentCommittedAndOver() {
        val within = ChartMath.meter(10_000, 2_500, 2_500)
        assertEquals(.25f, within.spentFraction, 1e-6f)
        assertEquals(.25f, within.committedFraction, 1e-6f)
        assertEquals(0L, within.overMinor)
        assertEquals(5_000L, within.leftMinor)

        val over = ChartMath.meter(10_000, 8_000, 4_000)
        assertEquals(.8f, over.spentFraction, 1e-6f)
        assertEquals(.2f, over.committedFraction, 1e-6f) // never past the end of the bar
        assertEquals(2_000L, over.overMinor)
        assertEquals(-2_000L, over.leftMinor)

        val noBudget = ChartMath.meter(0, 500, 0)
        assertEquals(1f, noBudget.spentFraction, 0f)
        assertEquals(500L, noBudget.overMinor)

        val committedOnly = ChartMath.meter(0, 0, 300)
        assertEquals(1f, committedOnly.committedFraction, 0f)
        assertEquals(300L, committedOnly.overMinor)
        assertEquals(-300L, committedOnly.leftMinor)
    }

    @Test
    fun rankedFoldsTheTailIntoOther() {
        val values = (1..8).map { "C$it" to it * 100L } + ("Zero" to 0L)
        val ranked = ChartMath.ranked(values, top = 5)
        assertEquals(listOf("C8", "C7", "C6", "C5", "C4", ChartMath.OTHER), ranked.map { it.first })
        assertEquals(600L, ranked.last().second) // 300 + 200 + 100
        assertEquals(3, ChartMath.ranked(values.take(3)).size)

        val withRealOther = listOf("Other" to 900L) + values
        assertEquals("Everything else", ChartMath.ranked(withRealOther, top = 2).last().first)
        assertEquals(listOf("C8", ChartMath.OTHER), ChartMath.ranked(values, top = -3).map { it.first })
    }

    @Test
    fun shortPeriodsBinByDayAndLongOnesByWeek() {
        val start = LocalDate.of(2026, 10, 3)
        val daily =
            ChartMath.periodBins(
                start,
                start.plusDays(13),
                listOf(
                    start to 100L,
                    start to 50L,
                    start.plusDays(13) to 400L,
                    start.minusDays(1) to 999L, // outside the window
                ),
            )
        assertEquals(14, daily.size)
        assertEquals(150L, daily.first().amount)
        assertEquals(2, daily.first().count)
        assertEquals(400L, daily.last().amount)
        assertEquals(550L, daily.sumOf { it.amount })

        val weekly = ChartMath.periodBins(start, start.plusDays(59), listOf(start.plusDays(58) to 10L))
        assertEquals(9, weekly.size) // eight full weeks and a four-day tail
        assertEquals(start.plusDays(56), weekly.last().start)
        assertEquals(start.plusDays(59), weekly.last().end)
        assertEquals(10L, weekly.last().amount)

        val monthly =
            ChartMath.periodBins(start, LocalDate.of(2027, 6, 2), listOf(LocalDate.of(2027, 2, 14) to 7L))
        assertEquals(9, monthly.size) // Oct 3–31, Nov … May, Jun 1–2
        assertEquals(LocalDate.of(2026, 10, 31), monthly.first().end)
        assertEquals(LocalDate.of(2027, 2, 1), monthly[4].start)
        assertEquals(7L, monthly[4].amount)
        assertEquals(LocalDate.of(2027, 6, 2), monthly.last().end)

        // Past 36 months, one bar per calendar year keeps long histories readable.
        val yearly =
            ChartMath.periodBins(
                start,
                LocalDate.of(2030, 3, 1),
                listOf(LocalDate.of(2028, 1, 1) to 4L, LocalDate.of(2028, 12, 31) to 6L),
            )
        assertEquals(5, yearly.size) // 2026 from Oct 3, 2027, 2028, 2029, 2030 to Mar 1
        assertEquals(LocalDate.of(2026, 12, 31), yearly.first().end)
        assertEquals(10L, yearly[2].amount)
        assertEquals(2, yearly[2].count)
        assertEquals(LocalDate.of(2030, 3, 1), yearly.last().end)

        assertTrue(ChartMath.periodBins(start, start.minusDays(1), emptyList()).isEmpty())
    }

    @Test
    fun comparisonNamesTheDirection() {
        assertNull(ChartMath.comparison(100, null))
        assertEquals("Same as last period", ChartMath.comparison(100, 100))
        assertEquals("J$2,100 less than last period", ChartMath.comparison(10_000, 220_000))
        assertEquals("J$5 more than last week", ChartMath.comparison(600, 100, "last week"))
        assertNull(ChartMath.average(emptyList()))
        assertEquals(200L, ChartMath.average(listOf(100, 300)))
    }

    @Test
    fun percentRoundsAndClamps() {
        assertEquals("42%", ChartMath.percent(417, 1000))
        assertEquals("100%", ChartMath.percent(5, 4))
        assertEquals("0%", ChartMath.percent(5, 0))
    }

    @Test
    fun compactAxisAmountsStayShort() {
        assertEquals("J$0", ChartMath.compact(0))
        assertEquals("J$750", ChartMath.compact(75_000))
        assertEquals("J$1.5k", ChartMath.compact(150_000))
        assertEquals("J$12k", ChartMath.compact(1_200_000))
        assertEquals("J$10k", ChartMath.compact(996_000))
        assertEquals("J$1.2M", ChartMath.compact(120_000_000))
    }

    @Test
    fun binUnitMatchesPeriodBins() {
        val start = java.time.LocalDate.of(2026, 1, 1)
        assertEquals(BinUnit.DAY, ChartMath.binUnit(start, start.plusDays(6)))
        assertEquals(BinUnit.DAY, ChartMath.binUnit(start, start.plusDays(30)))
        assertEquals(BinUnit.WEEK, ChartMath.binUnit(start, start.plusDays(60)))
        assertEquals(BinUnit.MONTH, ChartMath.binUnit(start, start.plusYears(1).minusDays(1)))
        assertEquals(
            12,
            ChartMath.periodBins(start, start.plusYears(1).minusDays(1), emptyList()).size,
        )
    }
}

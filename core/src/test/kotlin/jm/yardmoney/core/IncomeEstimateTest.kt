package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class IncomeEstimateTest {
    @Test
    fun referenceSalaryUsesEducationRate225AndNoPaye() {
        val r = IncomeEstimate.calculate(15_000_000, "MONTHLY", LocalDate.of(2026, 10, 30))
        assertEquals(5_400_000L, r.nis)
        assertEquals(3_600_000L, r.nht)
        assertEquals(3_928_500L, r.education)
        assertEquals(0L, r.paye)
        assertEquals(167_071_500L, r.net)
    }

    @Test
    fun effectiveDateSelectsThresholdAndHighEarnersUseBothBands() {
        val march = IncomeEstimate.calculate(20_000_000, "MONTHLY", LocalDate.of(2026, 3, 31))
        val april = IncomeEstimate.calculate(20_000_000, "MONTHLY", LocalDate.of(2026, 4, 1))
        assertEquals(179_937_600L, march.config.threshold)
        assertEquals(190_236_000L, april.config.threshold)
        assertTrue(march.paye > april.paye)
        val high = IncomeEstimate.calculate(100_000_000, "MONTHLY", LocalDate.of(2026, 10, 30))
        assertEquals(15_000_000L, high.nis)
        assertEquals(277_941_000L, high.paye)
    }

    @Test
    fun weeklyAndCustomAnnualisationAvoidMonthlyFourWeekError() {
        assertEquals(20_800_000L, IncomeEstimate.annual(400_000, "WEEKLY"))
        assertEquals(17_333_33L, IncomeEstimate.scale(20_800_000, 1, 12))
        assertEquals(36_500L, IncomeEstimate.annual(1000, "CUSTOM", 10))
    }
}

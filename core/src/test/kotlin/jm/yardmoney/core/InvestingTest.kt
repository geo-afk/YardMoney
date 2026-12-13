package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class InvestingTest {
    /** J$500,000 face, 7.5% a year paid twice a year, five years to maturity. */
    private val bond =
        BondTerms(
            faceValueMinor = 50_000_000,
            purchaseMinor = 48_000_000,
            couponRateBp = 750,
            frequency = "QUARTERLY",
            firstCouponDate = LocalDate.of(2026, 3, 31),
            maturityDate = LocalDate.of(2031, 3, 31),
        )

    @Test
    fun oneCouponIsTheAnnualCouponSplitAcrossTheYearsPayments() {
        // 7.5% of J$500,000 is J$37,500 a year, or J$9,375 each quarter.
        assertEquals(937_500L, BondMath.couponMinor(bond))
        assertEquals(312_500L, BondMath.couponMinor(bond.copy(frequency = "MONTHLY")))
        assertEquals(3_750_000L, BondMath.couponMinor(bond.copy(frequency = "YEARLY")))
        assertEquals(0L, BondMath.couponMinor(bond.copy(couponRateBp = 0)))
    }

    @Test
    fun couponDatesRunFromTheFirstOneToMaturity() {
        val dates = BondMath.couponDates(bond)
        // Five years of quarterly coupons, the one on the maturity date included.
        assertEquals(21, dates.size)
        assertEquals(LocalDate.of(2026, 3, 31), dates.first())
        assertEquals(LocalDate.of(2031, 3, 31), dates.last())
        assertTrue(dates.all { it <= bond.maturityDate })
    }

    @Test
    fun onlyTheCouponsStillAheadCountAsStillToCome() {
        val today = LocalDate.of(2028, 1, 1)
        val remaining = BondMath.remainingCouponDates(bond, today)
        assertTrue(remaining.all { it > today })
        assertEquals(LocalDate.of(2028, 3, 31), BondMath.nextCouponDate(bond, today))
        assertEquals(
            Math.multiplyExact(937_500L, remaining.size.toLong()),
            BondMath.remainingCouponsMinor(bond, today),
        )
        // Past maturity nothing is left to pay.
        assertNull(BondMath.nextCouponDate(bond, LocalDate.of(2032, 1, 1)))
        assertEquals(0L, BondMath.remainingCouponsMinor(bond, LocalDate.of(2032, 1, 1)))
    }

    @Test
    fun theReturnIsEveryCouponPlusTheFaceValueLessWhatWasPaid() {
        val coupons = BondMath.totalCouponsMinor(bond)
        assertEquals(Math.multiplyExact(937_500L, 21L), coupons)
        assertEquals(coupons + 50_000_000 - 48_000_000, BondMath.totalReturnMinor(bond))
        // Bought above face value, the discount turns into a premium paid back.
        val premium = bond.copy(purchaseMinor = 52_000_000)
        assertEquals(coupons - 2_000_000, BondMath.totalReturnMinor(premium))
    }

    @Test
    fun maturityIsCountedInDaysAndThenPassed() {
        assertEquals(365L, BondMath.daysToMaturity(bond, LocalDate.of(2030, 3, 31)))
        assertFalse(BondMath.matured(bond, LocalDate.of(2031, 3, 30)))
        assertTrue(BondMath.matured(bond, LocalDate.of(2031, 3, 31)))
        assertTrue(BondMath.daysToMaturity(bond, LocalDate.of(2032, 1, 1)) < 0)
    }

    @Test
    fun bondTermsAreCheckedBeforeTheyAreUsed() {
        assertThrows(IllegalArgumentException::class.java) {
            BondMath.validate(bond.copy(faceValueMinor = 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BondMath.validate(bond.copy(maturityDate = LocalDate.of(2026, 1, 1)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BondMath.validate(bond.copy(frequency = "WHENEVER"))
        }
        // Daily coupons over five years are more than any plan can usefully list.
        assertThrows(IllegalArgumentException::class.java) {
            BondMath.validate(bond.copy(frequency = "DAILY"))
        }
    }

    @Test
    fun aHoldingsGainIsMeasuredAgainstWhatWasPaidForIt() {
        val up = HoldingGain(costMinor = 20_000_000, valueMinor = 23_000_000)
        assertEquals(3_000_000L, up.gainMinor)
        assertEquals(1_500, up.gainBp)
        val down = HoldingGain(costMinor = 20_000_000, valueMinor = 17_000_000)
        assertEquals(-3_000_000L, down.gainMinor)
        assertEquals(-1_500, down.gainBp)
        // A gift or a holding with no recorded cost has no percentage to report.
        assertNull(HoldingGain(0, 5_000_000).gainBp)
        assertEquals(5_000_000L, HoldingGain(0, 5_000_000).gainMinor)
    }

    @Test
    fun aValuationCarriesItsAgeSoAStaleFigureCannotPassForACurrentOne() {
        assertEquals(
            30L,
            valuationAgeDays(LocalDate.of(2026, 11, 13), LocalDate.of(2026, 12, 13)),
        )
        assertEquals(0L, valuationAgeDays(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 13)))
        // A valuation dated ahead of today is reported as fresh rather than as negative days old.
        assertEquals(0L, valuationAgeDays(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 13)))
    }

    @Test
    fun everyHoldingKindHasAReadableName() {
        assertTrue(HoldingKinds.all.all { HoldingKinds.label(it).isNotBlank() })
        assertEquals("Unit trust", HoldingKinds.label(HoldingKinds.UNIT_TRUST))
        assertEquals("Other", HoldingKinds.label("SOMETHING_ELSE"))
    }
}

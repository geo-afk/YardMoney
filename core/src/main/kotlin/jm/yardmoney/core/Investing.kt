package jm.yardmoney.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * What a holding is worth, and what a bond will pay. The app never fetches a price: a holding's
 * value is the figure its owner last entered, and every reading of it is dated so a stale value
 * cannot pass for a current one.
 */

/** The kinds of holding a personal investor in Jamaica is likely to keep. */
object HoldingKinds {
    const val UNIT_TRUST = "UNIT_TRUST"
    const val STOCK = "STOCK"
    const val MONEY_MARKET = "MONEY_MARKET"
    const val REPO = "REPO"
    const val BOND = "BOND"
    const val OTHER = "OTHER"

    val all = listOf(UNIT_TRUST, STOCK, MONEY_MARKET, REPO, BOND, OTHER)

    val labels =
        mapOf(
            UNIT_TRUST to "Unit trust",
            STOCK to "Shares",
            MONEY_MARKET to "Money market fund",
            REPO to "Repurchase agreement",
            BOND to "Bond",
            OTHER to "Other",
        )

    fun label(kind: String) = labels[kind] ?: "Other"
}

/** A holding's gain or loss against what was paid for it. */
data class HoldingGain(val costMinor: Long, val valueMinor: Long) {
    val gainMinor
        get() = Math.subtractExact(valueMinor, costMinor)

    /** The gain as basis points of cost, or null when there is no cost to measure against. */
    val gainBp: Int?
        get() =
            if (costMinor <= 0) null
            else
                java.math.BigDecimal.valueOf(gainMinor)
                    .multiply(java.math.BigDecimal(10_000))
                    .divide(
                        java.math.BigDecimal.valueOf(costMinor),
                        0,
                        java.math.RoundingMode.HALF_UP,
                    )
                    .toLong()
                    // A holding worth many times its cost still has to fit in a percentage.
                    .coerceIn(-1_000_000L, 1_000_000L)
                    .toInt()
}

/** How old a valuation is, so a figure on screen can say when it was last touched. */
fun valuationAgeDays(valueDate: LocalDate, today: LocalDate): Long =
    ChronoUnit.DAYS.between(valueDate, today).coerceAtLeast(0)

data class BondTerms(
    /** What the issuer repays at maturity. */
    val faceValueMinor: Long,
    /** What was paid for it. */
    val purchaseMinor: Long,
    /** The coupon rate on the face value, in basis points. */
    val couponRateBp: Int,
    /** How often a coupon is paid; one of [RecurringSchedule.frequencies]. */
    val frequency: String,
    val firstCouponDate: LocalDate,
    val maturityDate: LocalDate,
)

object BondMath {
    /** Past this a bond has more coupons than a plan can usefully list. */
    const val MAX_COUPONS = 600

    fun validate(terms: BondTerms) {
        require(terms.faceValueMinor in 1..Money.MAX_MINOR) { "Enter the bond's face value." }
        require(terms.purchaseMinor in 0..Money.MAX_MINOR) { "Enter a smaller purchase price." }
        require(terms.couponRateBp in 0..100_000) {
            "Enter a coupon rate between 0% and 1,000%."
        }
        require(terms.frequency in RecurringSchedule.frequencies) {
            "Choose how often the coupon is paid."
        }
        require(terms.maturityDate >= terms.firstCouponDate) {
            "Maturity cannot come before the first coupon."
        }
        require(couponDates(terms).size <= MAX_COUPONS) {
            "This bond pays more coupons than the app can plan."
        }
    }

    /** One coupon payment: the annual coupon divided across the year's payments. */
    fun couponMinor(terms: BondTerms): Long =
        if (terms.couponRateBp <= 0) 0
        else
            IncomeEstimate.scale(
                terms.faceValueMinor,
                terms.couponRateBp,
                Math.multiplyExact(10_000, Schedules.periodsPerYear(terms.frequency)),
            )

    /** Every coupon date from the first to maturity. */
    fun couponDates(terms: BondTerms): List<LocalDate> {
        val dates = mutableListOf<LocalDate>()
        var date = terms.firstCouponDate
        while (date <= terms.maturityDate && dates.size <= MAX_COUPONS) {
            dates += date
            date = Schedules.next(date, terms.frequency, terms.firstCouponDate)
        }
        return dates
    }

    fun remainingCouponDates(terms: BondTerms, today: LocalDate): List<LocalDate> =
        couponDates(terms).filter { it > today }

    fun nextCouponDate(terms: BondTerms, today: LocalDate): LocalDate? =
        remainingCouponDates(terms, today).firstOrNull()

    /** Every coupon the bond pays over its whole life. */
    fun totalCouponsMinor(terms: BondTerms): Long =
        Math.multiplyExact(couponMinor(terms), couponDates(terms).size.toLong())

    /** Coupons still to come. */
    fun remainingCouponsMinor(terms: BondTerms, today: LocalDate): Long =
        Math.multiplyExact(couponMinor(terms), remainingCouponDates(terms, today).size.toLong())

    /** Coupons plus the face value repaid, less what was paid for the bond. */
    fun totalReturnMinor(terms: BondTerms): Long =
        Math.subtractExact(
            Math.addExact(totalCouponsMinor(terms), terms.faceValueMinor),
            terms.purchaseMinor,
        )

    fun daysToMaturity(terms: BondTerms, today: LocalDate): Long =
        ChronoUnit.DAYS.between(today, terms.maturityDate)

    fun matured(terms: BondTerms, today: LocalDate): Boolean = terms.maturityDate <= today
}

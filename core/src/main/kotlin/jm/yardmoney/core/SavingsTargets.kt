package jm.yardmoney.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Projections for money being put aside: how far a goal has to go, when it arrives at the rate it
 * is actually being fed, and how long an emergency fund would last. Every figure here comes from
 * recorded contributions, never from an assumed rate of saving.
 */

/** What a target needs, and when it would arrive. */
data class SavingsProjection(
    val savedMinor: Long,
    val targetMinor: Long,
    /** What is still to find; zero once the target is reached. */
    val remainingMinor: Long,
    /**
     * How many whole periods of [SavingsTargets.project]'s rate are still needed, or null at zero
     * rate.
     */
    val periodsToGo: Int?,
    /** The date the target is reached at that rate, or null when nothing is going in. */
    val projectedDate: LocalDate?,
) {
    val reached
        get() = remainingMinor <= 0

    val fraction
        get() =
            if (targetMinor <= 0) 0f
            else (savedMinor.toDouble() / targetMinor).toFloat().coerceIn(0f, 1f)
}

object SavingsTargets {
    /** Past this a projection is far enough out that no date is worth showing. */
    const val MAX_PERIODS = 1200

    /**
     * Where a target stands if [perPeriodMinor] keeps going in every period of [frequency],
     * starting from [from]. A rate of zero leaves the date unknown rather than inventing one.
     */
    fun project(
        savedMinor: Long,
        targetMinor: Long,
        perPeriodMinor: Long,
        frequency: String,
        from: LocalDate,
        customDays: Int = 1,
    ): SavingsProjection {
        require(targetMinor in 0..Money.MAX_MINOR) { "Enter a smaller target." }
        require(perPeriodMinor >= 0) { "Enter a contribution of zero or more." }
        val remaining = (targetMinor - savedMinor).coerceAtLeast(0)
        if (remaining == 0L) return SavingsProjection(savedMinor, targetMinor, 0, 0, from)
        if (perPeriodMinor <= 0)
            return SavingsProjection(savedMinor, targetMinor, remaining, null, null)
        val periods =
            BigDecimal.valueOf(remaining)
                .divide(BigDecimal.valueOf(perPeriodMinor), 0, RoundingMode.UP)
                .toLong()
        if (periods > MAX_PERIODS)
            return SavingsProjection(savedMinor, targetMinor, remaining, null, null)
        // The first contribution lands one period after the starting point.
        val dates = Schedules.dates(from, frequency, periods.toInt() + 1, customDays)
        return SavingsProjection(
            savedMinor,
            targetMinor,
            remaining,
            periods.toInt(),
            dates.last(),
        )
    }

    /**
     * What has to go in each period to reach [targetMinor] by [targetDate]. Null when the date has
     * passed or is too close for a whole period to fall before it.
     */
    fun requiredPerPeriodMinor(
        savedMinor: Long,
        targetMinor: Long,
        frequency: String,
        from: LocalDate,
        targetDate: LocalDate,
        customDays: Int = 1,
    ): Long? {
        require(targetMinor in 0..Money.MAX_MINOR) { "Enter a smaller target." }
        val remaining = (targetMinor - savedMinor).coerceAtLeast(0)
        if (remaining == 0L) return 0
        val periods = periodsBetween(from, targetDate, frequency, customDays)
        if (periods <= 0) return null
        return BigDecimal.valueOf(remaining)
            .divide(BigDecimal(periods), 0, RoundingMode.UP)
            .longValueExact()
    }

    /** How many whole periods of [frequency] fall in [from]..[to]. */
    fun periodsBetween(
        from: LocalDate,
        to: LocalDate,
        frequency: String,
        customDays: Int = 1,
    ): Int {
        if (!to.isAfter(from)) return 0
        var date = Schedules.next(from, frequency, from, customDays)
        var count = 0
        while (date <= to && count < MAX_PERIODS) {
            count++
            date = Schedules.next(date, frequency, from, customDays)
        }
        return count
    }

    /**
     * The rate money has actually been going in, measured over the stretch it was going in:
     * everything paid in, divided by the periods from the first payment to the last, that first one
     * counted. A skipped period lowers the rate, as it should; a gap since the last payment does
     * not, because the stretch is what is being measured, not how long ago it ended.
     *
     * Withdrawals are left out: this is the rate of saving, not the net change. Null below two
     * payments, since one payment is not yet a rate.
     */
    fun observedRateMinor(
        contributions: List<Pair<LocalDate, Long>>,
        frequency: String,
        customDays: Int = 1,
    ): Long? {
        val positive = contributions.filter { it.second > 0 }
        if (positive.size < 2) return null
        val first = positive.minOf { it.first }
        val last = positive.maxOf { it.first }
        val periods = periodsBetween(first, last, frequency, customDays) + 1
        return BigDecimal.valueOf(Money.sum(positive.map { it.second }))
            .divide(BigDecimal(periods), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /**
     * How many months of spending a fund covers, to one decimal place as tenths of a month. Null
     * when there is no spending history to measure against.
     */
    fun monthsCoveredTenths(balanceMinor: Long, monthlySpendMinor: Long): Int? {
        if (monthlySpendMinor <= 0) return null
        return BigDecimal.valueOf(balanceMinor.coerceAtLeast(0))
            .multiply(BigDecimal(10))
            .divide(BigDecimal.valueOf(monthlySpendMinor), 0, RoundingMode.DOWN)
            .toLong()
            .coerceIn(0L, 9_999L)
            .toInt()
    }

    /** Average monthly spending over [months] whole months before [today], for fund sizing. */
    fun averageMonthlySpendMinor(
        spending: List<Pair<LocalDate, Long>>,
        today: LocalDate,
        months: Int = 6,
    ): Long {
        require(months in 1..60) { "Average over 1 to 60 months." }
        val from = today.minusMonths(months.toLong()).withDayOfMonth(1)
        val to = today.withDayOfMonth(1).minusDays(1)
        if (!to.isAfter(from)) return 0
        val counted = spending.filter { it.first >= from && it.first <= to }
        if (counted.isEmpty()) return 0
        val spanMonths = (ChronoUnit.MONTHS.between(from, to) + 1).coerceAtLeast(1)
        return BigDecimal.valueOf(Money.sum(counted.map { it.second }))
            .divide(BigDecimal.valueOf(spanMonths), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }
}

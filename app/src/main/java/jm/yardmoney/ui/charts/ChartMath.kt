package jm.yardmoney.ui.charts

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import jm.yardmoney.core.Money

/**
 * Pure arithmetic behind the shared charts. Nothing here touches Compose, so every rule the
 * charts rely on (scales, pace, binning, folding) is covered by plain unit tests.
 */
internal object ChartMath {
    /** Rounds a positive maximum up to 1, 2 or 5 times a power of ten, for a readable scale. */
    fun niceMax(value: Long): Long {
        if (value <= 0) return 1
        // Past this a "nice" step would overflow; money in the app never gets near it.
        if (value > Long.MAX_VALUE / 10) return value
        var magnitude = 1L
        while (magnitude <= value / 10) magnitude *= 10
        for (step in longArrayOf(1, 2, 5, 10)) {
            val candidate = step * magnitude
            if (candidate >= value) return candidate
        }
        return 10 * magnitude
    }

    /** Share of [part] in [whole], clamped to 0..1; zero when there is no whole. */
    fun fraction(part: Long, whole: Long): Float =
        if (whole <= 0 || part <= 0) 0f else (part.toDouble() / whole).toFloat().coerceIn(0f, 1f)

    /**
     * How far through a period [today] is, counting today as elapsed: 0 before [start], 1 on or
     * after [end]. A meter's pace tick sits here.
     */
    fun paceFraction(start: LocalDate, end: LocalDate, today: LocalDate): Float {
        if (today.isBefore(start)) return 0f
        if (!end.isAfter(start)) return 1f
        val total = ChronoUnit.DAYS.between(start, end) + 1
        val elapsed = (ChronoUnit.DAYS.between(start, today) + 1).coerceIn(0, total)
        return (elapsed.toDouble() / total).toFloat()
    }

    /** Spent, committed and over-budget parts of one budget meter. */
    fun meter(total: Long, spent: Long, committed: Long): MeterParts {
        val used = spent.coerceAtLeast(0)
        val held = committed.coerceAtLeast(0)
        if (total <= 0) {
            // With no budget, everything spent or committed is over; show it as a full bar.
            val spentFraction = if (used > 0) 1f else 0f
            val committedFraction = if (used == 0L && held > 0) 1f else 0f
            return MeterParts(spentFraction, committedFraction, used + held, -(used + held))
        }
        val spentFraction = fraction(used, total)
        val committedFraction = fraction(held, total).coerceAtMost(1f - spentFraction)
        val left = total - used - held
        return MeterParts(spentFraction, committedFraction, (used + held - total).coerceAtLeast(0), left)
    }

    /**
     * Largest first; past [top] entries the rest fold into one "Other" row, so the bars stay
     * readable and no colour has to be invented for a long tail. Zero and negative rows drop out.
     */
    fun ranked(values: List<Pair<String, Long>>, top: Int = 5): List<Pair<String, Long>> {
        val keep = top.coerceAtLeast(1)
        val positive = values.filter { it.second > 0 }.sortedByDescending { it.second }
        if (positive.size <= keep) return positive
        val kept = positive.take(keep)
        val rest = Money.sum(positive.drop(keep).map { it.second })
        return kept + (foldLabel(kept.map { it.first }) to rest)
    }

    /** "Other", unless a real row already has that name. */
    fun foldLabel(kept: List<String>): String =
        if (kept.any { it.equals(OTHER, ignoreCase = true) }) "Everything else" else OTHER

    /**
     * Time bins from [start] to [end]: one per day up to 31 days, one per week up to 26 weeks
     * (the last may be shorter), and one per calendar month beyond that, so a bar chart never
     * needs more than about 31 bars on a phone. Amounts on the same day add up; dates outside
     * the window are ignored.
     */
    fun periodBins(
        start: LocalDate,
        end: LocalDate,
        entries: List<Pair<LocalDate, Long>>,
    ): List<PeriodBin> {
        if (end.isBefore(start)) return emptyList()
        val days = ChronoUnit.DAYS.between(start, end) + 1
        val width = if (days <= 31) 1L else 7L
        val bins = mutableListOf<PeriodBin>()
        val monthly = days > 26 * 7
        var from = start
        while (!from.isAfter(end)) {
            val to =
                minOf(
                    if (monthly) from.withDayOfMonth(from.lengthOfMonth())
                    else from.plusDays(width - 1),
                    end,
                )
            val inside = entries.filter { (date, _) -> !date.isBefore(from) && !date.isAfter(to) }
            bins += PeriodBin(from, to, Money.sum(inside.map { it.second }), inside.size)
            from = to.plusDays(1)
        }
        return bins
    }

    /** Mean of [values], or null when there are none: a reference line needs real history. */
    fun average(values: List<Long>): Long? =
        if (values.isEmpty()) null else Money.sum(values) / values.size

    /** "J$2,100 less than last period" style comparison; null when there is nothing to compare. */
    fun comparison(current: Long, previous: Long?, noun: String = "last period"): String? {
        if (previous == null) return null
        val change = current - previous
        return when {
            change == 0L -> "Same as $noun"
            change < 0 -> "${Money.format(-change)} less than $noun"
            else -> "${Money.format(change)} more than $noun"
        }
    }

    const val OTHER = "Other"
}

internal data class MeterParts(
    val spentFraction: Float,
    val committedFraction: Float,
    /** How far spending plus commitments exceed the total; zero when within budget. */
    val overMinor: Long,
    /** What is still free; negative when over. */
    val leftMinor: Long,
)

internal data class PeriodBin(
    val start: LocalDate,
    val end: LocalDate,
    val amount: Long,
    val count: Int,
)

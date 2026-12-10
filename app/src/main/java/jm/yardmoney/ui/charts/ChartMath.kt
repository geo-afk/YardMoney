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

    /** [fraction] as a whole-number percentage, such as "42%". */
    fun percent(part: Long, whole: Long): String = "${Math.round(fraction(part, whole) * 100)}%"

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
     * (the last may be shorter), one per calendar month up to 36 months, and one per calendar
     * year beyond that, so a bar chart stays near 31 bars or fewer on a phone. Amounts on the
     * same day add up; dates outside the window are ignored. Entries are placed in one pass,
     * so long histories stay cheap.
     */
    fun periodBins(
        start: LocalDate,
        end: LocalDate,
        entries: List<Pair<LocalDate, Long>>,
    ): List<PeriodBin> {
        if (end.isBefore(start)) return emptyList()
        val unit = binUnit(start, end)
        val bounds = mutableListOf<Pair<LocalDate, LocalDate>>()
        var from = start
        while (!from.isAfter(end)) {
            val natural =
                when (unit) {
                    BinUnit.DAY -> from
                    BinUnit.WEEK -> from.plusDays(6)
                    BinUnit.MONTH -> from.withDayOfMonth(from.lengthOfMonth())
                    BinUnit.YEAR -> from.withDayOfYear(from.lengthOfYear())
                }
            val to = minOf(natural, end)
            bounds += from to to
            from = to.plusDays(1)
        }
        val sums = LongArray(bounds.size)
        val counts = IntArray(bounds.size)
        val starts = bounds.map { it.first }
        for ((date, amount) in entries) {
            if (date.isBefore(start) || date.isAfter(end)) continue
            // Last bin whose start is on or before the date.
            val hit = starts.binarySearch(date)
            val i = if (hit >= 0) hit else -hit - 2
            sums[i] = Math.addExact(sums[i], amount)
            counts[i]++
        }
        return bounds.mapIndexed { i, (s, e) -> PeriodBin(s, e, sums[i], counts[i]) }
    }

    /** How [periodBins] groups the days from [start] to [end]. */
    fun binUnit(start: LocalDate, end: LocalDate): BinUnit {
        val days = ChronoUnit.DAYS.between(start, end) + 1
        val months = ChronoUnit.MONTHS.between(start.withDayOfMonth(1), end.withDayOfMonth(1)) + 1
        return when {
            days <= 31 -> BinUnit.DAY
            days <= 26 * 7 -> BinUnit.WEEK
            months <= 36 -> BinUnit.MONTH
            else -> BinUnit.YEAR
        }
    }

    /**
     * Short axis amount: "J$0", "J$750", "J$1.5k", "J$12k", "J$1.2M". Whole dollars only, since
     * an axis label marks a gridline rather than a record.
     */
    fun compact(minor: Long): String {
        val sign = if (minor < 0) "−" else ""
        val dollars = Math.abs(minor / 100)
        fun one(value: Long, unit: Long, suffix: String): String {
            val tenths = Math.round(value * 10.0 / unit)
            return if (tenths % 10 == 0L || tenths >= 100) "${Math.round(value.toDouble() / unit)}$suffix"
            else "${tenths / 10}.${tenths % 10}$suffix"
        }
        val text =
            when {
                dollars >= 1_000_000 -> one(dollars, 1_000_000, "M")
                dollars >= 1_000 -> one(dollars, 1_000, "k")
                else -> dollars.toString()
            }
        return sign + "J\$" + text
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

internal enum class BinUnit { DAY, WEEK, MONTH, YEAR }

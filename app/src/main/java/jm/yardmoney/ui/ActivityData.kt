package jm.yardmoney.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import jm.yardmoney.core.Money
import jm.yardmoney.data.MoneyTransaction

internal val recordKinds =
    linkedMapOf(
        "EXPENSE" to "Expenses",
        "INCOME" to "Income",
        "TRANSFER" to "Transfers",
        "REFUND" to "Refunds",
        "ADJUSTMENT" to "Adjustments",
    )
internal val activityRanges =
    linkedMapOf(
        "PERIOD" to "Pay period",
        "WEEK" to "Week",
        "MONTH" to "Month",
        "YEAR" to "Year",
        "CUSTOM" to "Custom",
        "ALL" to "All",
    )

/**
 * The dates one Activity chart covers. [from]..[to] is the whole span drawn, so a week always
 * shows seven bars even on Tuesday; records count only up to [seen], which never passes today.
 * [previous] is the same days one step earlier, for the typical line and the comparison.
 */
internal data class ActivityWindow(
    val from: LocalDate,
    val to: LocalDate,
    val seen: LocalDate,
    val title: String,
    val previous: Pair<LocalDate, LocalDate>?,
    val compareLabel: String?,
    /** True for week, month and year, which step back and forward with arrows. */
    val steps: Boolean,
)

internal fun activityWindow(
    range: String,
    offset: Int,
    periodStart: LocalDate,
    today: LocalDate,
    earliest: LocalDate?,
    customFrom: LocalDate?,
    customTo: LocalDate?,
): ActivityWindow {
    fun sameLength(from: LocalDate, to: LocalDate): Pair<Pair<LocalDate, LocalDate>, String> {
        val days = ChronoUnit.DAYS.between(from, to) + 1
        return (from.minusDays(days) to from.minusDays(1)) to "the $days days before"
    }
    fun stepped(
        from: LocalDate,
        to: LocalDate,
        back: (LocalDate) -> LocalDate,
        title: String,
        unit: String,
    ): ActivityWindow {
        val seen = minOf(to, today)
        val whole = seen == to
        return ActivityWindow(
            from,
            to,
            seen,
            title,
            // A finished month is compared with the whole month before, even when that one is
            // shorter or longer; an unfinished one with the same dates last time.
            back(from) to if (whole) from.minusDays(1) else back(seen),
            if (whole) "the $unit before" else "the same days last $unit",
            steps = true,
        )
    }
    val back = offset.coerceAtLeast(0).toLong()
    return when (range) {
        "WEEK" -> {
            val from =
                today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(back)
            stepped(
                from,
                from.plusDays(6),
                { it.minusWeeks(1) },
                when (back) {
                    0L -> "This week"
                    1L -> "Last week"
                    else -> "Week of ${from.format(dayMonthYear)}"
                },
                "week",
            )
        }
        "MONTH" -> {
            val from = today.withDayOfMonth(1).minusMonths(back)
            stepped(
                from,
                from.plusMonths(1).minusDays(1),
                { it.minusMonths(1) },
                if (back == 0L) "This month" else from.format(monthYear),
                "month",
            )
        }
        "YEAR" -> {
            val from = today.withDayOfYear(1).minusYears(back)
            stepped(
                from,
                from.plusYears(1).minusDays(1),
                { it.minusYears(1) },
                if (back == 0L) "This year" else from.year.toString(),
                "year",
            )
        }
        "CUSTOM" -> {
            val to = minOf(customTo ?: today, today)
            val from = minOf(customFrom ?: to.minusDays(29), to)
            val (previous, label) = sameLength(from, to)
            ActivityWindow(
                from,
                to,
                to,
                "${from.format(dayMonthYear)} to ${to.format(dayMonthYear)}",
                previous,
                label,
                steps = false,
            )
        }
        "ALL" -> {
            val from = minOf(earliest ?: today, today)
            ActivityWindow(from, today, today, "All recorded dates", null, null, steps = false)
        }
        else -> {
            val from = minOf(periodStart, today)
            val (previous, label) = sameLength(from, today)
            ActivityWindow(from, today, today, "This pay period", previous, label, steps = false)
        }
    }
}

private val dayMonthYear = DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.ENGLISH)
private val monthYear = DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH)

/** Records of one [kind] dated [from] through [to], newest first. */
internal fun activityRecords(
    transactions: List<MoneyTransaction>,
    kind: String,
    from: LocalDate,
    to: LocalDate,
): List<MoneyTransaction> {
    val first = from.toString()
    val last = to.toString()
    return transactions
        .filter { it.kind == kind && it.date >= first && it.date <= last }
        .sortedWith(compareByDescending<MoneyTransaction> { it.date }.thenBy { it.id })
}

internal fun activityRecords(
    transactions: List<MoneyTransaction>,
    kind: String,
    range: String,
    periodStart: LocalDate,
    today: LocalDate,
): List<MoneyTransaction> {
    val start =
        when (range) {
            "PERIOD" -> periodStart
            "SIX_MONTHS" -> today.withDayOfMonth(1).minusMonths(5)
            else -> LocalDate.MIN
        }
    return transactions
        .filter {
            it.kind == kind &&
                !LocalDate.parse(it.date).isBefore(start) &&
                it.date <= today.toString()
        }
        .sortedWith(compareByDescending<MoneyTransaction> { it.date }.thenBy { it.id })
}

internal fun activityBins(
    records: List<MoneyTransaction>,
    start: LocalDate,
    today: LocalDate,
): List<ActivityBin> {
    if (start > today) return emptyList()
    val days = ChronoUnit.DAYS.between(start, today) + 1
    val binCount = minOf(6L, days).toInt()
    val grouped = records.groupBy {
        (ChronoUnit.DAYS.between(start, LocalDate.parse(it.date)) * binCount / days).toInt()
    }
    return (0 until binCount).map { i ->
        val first = start.plusDays((i * days + binCount - 1) / binCount)
        val last = start.plusDays(((i + 1) * days + binCount - 1) / binCount - 1)
        val rows = grouped[i].orEmpty()
        ActivityBin(first, last, Money.sum(rows.map { it.amountMinor }), rows.size)
    }
}

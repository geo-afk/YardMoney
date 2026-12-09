package jm.yardmoney.ui

import java.time.LocalDate
import java.time.temporal.ChronoUnit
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
        "PERIOD" to "This pay period",
        "SIX_MONTHS" to "Last six months",
        "ALL" to "All recorded dates",
    )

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

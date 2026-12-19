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

/*
 * The Activity tabs each account shows. Bank accounts and "All accounts" keep the five record kinds;
 * every other account gets the views that make sense for it, such as a savings account's deposits
 * and withdrawals or a pardna's throws and payouts. A tab is a filter over records, so nothing is
 * stored differently: a deposit is a transfer that lands in the account in view.
 */

/** One Activity tab: its [key], the [label] on the tab, and the sign its amounts carry. */
internal data class ActivityTab(val key: String, val label: String, val sign: String = "")

/** Tab keys beyond the record kinds. */
internal object ActivityTabKeys {
    /** Every record on the account. */
    const val ALL = "ALL"
    /** Transfers into the account in view. */
    const val DEPOSIT = "DEPOSIT"
    /** Transfers out of the account in view. */
    const val WITHDRAWAL = "WITHDRAWAL"
}

private fun tab(key: String, label: String) =
    ActivityTab(
        key,
        label,
        when (key) {
            "EXPENSE",
            ActivityTabKeys.WITHDRAWAL -> "−"
            "INCOME",
            "REFUND",
            ActivityTabKeys.DEPOSIT -> "+"
            else -> ""
        },
    )

private val everydayTabs = recordKinds.map { (key, label) -> tab(key, label) }

/**
 * The tabs for an account of [kind], in order; the first is where the page opens. A null kind is
 * "All accounts". [receivesPay] is true when pay is set to land in this account, so a cash account
 * calls its income Income rather than Add cash.
 */
internal fun activityTabs(
    kind: String?,
    receivesPay: Boolean = false,
    /** True when interest has been recorded, so an emergency fund shows an Interest tab. */
    hasInterest: Boolean = false,
    /** True when a policy builds cash value, the only thing an insurance adjustment changes. */
    cashValue: Boolean = false,
): List<ActivityTab> =
    when (kind?.let(::accountFamily)) {
        null,
        AccountFamily.EVERYDAY -> everydayTabs
        AccountFamily.CASH ->
            listOf(
                tab("EXPENSE", "Expenses"),
                tab("TRANSFER", "Transfers"),
                tab(ActivityTabKeys.DEPOSIT, "Deposits"),
                tab("INCOME", if (receivesPay) "Income" else "Add cash"),
                tab("REFUND", "Refunds"),
                tab("ADJUSTMENT", "Adjustments"),
            )
        AccountFamily.SAVINGS ->
            listOf(
                tab(ActivityTabKeys.DEPOSIT, "Deposits"),
                tab(ActivityTabKeys.WITHDRAWAL, "Withdrawals"),
                tab("INCOME", "Interest"),
                tab("ADJUSTMENT", "Adjustments"),
            )
        // An emergency fund only fills up and is drawn on; interest shows once some is recorded.
        AccountFamily.EMERGENCY ->
            listOfNotNull(
                tab(ActivityTabKeys.DEPOSIT, "Top-ups"),
                tab(ActivityTabKeys.WITHDRAWAL, "Emergencies used"),
                tab("INCOME", "Interest").takeIf { hasInterest },
            )
        // A pardna takes throws and pays out a hand; nothing else moves through it.
        AccountFamily.PARDNA ->
            listOf(
                tab(ActivityTabKeys.DEPOSIT, "Throws"),
                tab(ActivityTabKeys.WITHDRAWAL, "Payout"),
            )
        AccountFamily.CARD ->
            listOf(
                tab("EXPENSE", "Purchases"),
                tab(ActivityTabKeys.DEPOSIT, "Payments"),
                tab("REFUND", "Refunds"),
                tab("ADJUSTMENT", "Adjustments"),
            )
        AccountFamily.LOAN ->
            listOf(
                tab(ActivityTabKeys.DEPOSIT, "Repayments"),
                tab("EXPENSE", "Fees and charges"),
                tab("ADJUSTMENT", "Adjustments"),
            )
        AccountFamily.INVESTMENT ->
            listOf(
                tab(ActivityTabKeys.DEPOSIT, "Contributions"),
                tab("INCOME", "Dividends"),
                tab(ActivityTabKeys.WITHDRAWAL, "Withdrawals"),
                // An investment's adjustment is a change in what it is worth.
                tab("ADJUSTMENT", "Value updates"),
            )
        AccountFamily.BOND ->
            listOf(
                tab("INCOME", "Coupons"),
                tab(ActivityTabKeys.DEPOSIT, "Bought"),
                tab(ActivityTabKeys.WITHDRAWAL, "Matured or sold"),
            )
        AccountFamily.INSURANCE ->
            listOfNotNull(
                tab("EXPENSE", "Premiums"),
                tab("INCOME", "Claims"),
                tab("ADJUSTMENT", "Adjustments").takeIf { cashValue },
            )
    }

/**
 * The tabs for what [data] shows: the chosen account's own, or the everyday five when [scope] is
 * null ("All accounts", even when there is only one account). Pay "lands" in a cash account when it
 * is the chosen income account.
 */
internal fun activityTabs(
    data: jm.yardmoney.data.FinanceSnapshot,
    scope: String?,
): List<ActivityTab> {
    val one = scope?.let { id -> data.ledger.accounts.find { it.account.id == id }?.account }
        ?: return activityTabs(null)
    val income = data.ledger.transactions.filter { it.kind == "INCOME" }.map { it.id }.toSet()
    return activityTabs(
        one.kind,
        receivesPay = data.ledger.profile?.incomeAccountId == one.id,
        hasInterest = data.accountEntries.any { it.accountId == one.id && it.transactionId in income },
        cashValue = buildsCashValue(data, one.id),
    )
}

/**
 * The sign one row shows. A tab of one direction gives its own; a mixed tab, such as an emergency
 * fund's Activity, reads which way the money moved on the account in view.
 */
internal fun activityRowSign(
    tab: ActivityTab,
    tx: MoneyTransaction,
    accountId: String?,
    entries: List<jm.yardmoney.data.AccountEntry>,
): String {
    if (tab.key != ActivityTabKeys.ALL) return tab.sign
    val signed =
        entries.filter { it.transactionId == tx.id && it.accountId == accountId }.sumOf { it.signedMinor }
    return when {
        signed > 0 -> "+"
        signed < 0 -> "−"
        else -> ""
    }
}

/**
 * Whether [tx] belongs under the tab [key]. Deposits and withdrawals need the account in view,
 * [accountId], and its entries, [entries], to tell money arriving from money leaving.
 */
internal fun activityMatches(
    key: String,
    tx: MoneyTransaction,
    accountId: String?,
    entries: Map<String, List<jm.yardmoney.data.AccountEntry>>,
): Boolean =
    when (key) {
        ActivityTabKeys.ALL -> true
        ActivityTabKeys.DEPOSIT,
        ActivityTabKeys.WITHDRAWAL -> {
            val signed =
                entries[tx.id].orEmpty().filter { it.accountId == accountId }.sumOf { it.signedMinor }
            tx.kind == "TRANSFER" &&
                accountId != null &&
                if (key == ActivityTabKeys.DEPOSIT) signed > 0 else signed < 0
        }
        else -> tx.kind == key
    }

/** Records under the tab [key] dated [from] through [to], newest first. */
internal fun activityTabRecords(
    data: jm.yardmoney.data.FinanceSnapshot,
    key: String,
    from: LocalDate,
    to: LocalDate,
    /** The account in view; null for all accounts. */
    accountId: String?,
): List<MoneyTransaction> {
    val first = from.toString()
    val last = to.toString()
    val entries = data.accountEntries.groupBy { it.transactionId }
    return data.ledger.transactions
        .filter { it.date >= first && it.date <= last && activityMatches(key, it, accountId, entries) }
        .sortedWith(compareByDescending<MoneyTransaction> { it.date }.thenBy { it.id })
}

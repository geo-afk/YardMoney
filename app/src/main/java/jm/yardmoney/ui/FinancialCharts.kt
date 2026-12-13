package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import jm.yardmoney.ui.charts.*

internal fun bucketCategories(
    splits: List<TransactionSplit>,
    transactions: List<MoneyTransaction>,
    bucket: String,
): List<Pair<String, Long>> {
    val ids =
        transactions.filter { it.kind == "EXPENSE" || it.kind == "REFUND" }.map { it.id }.toSet()
    return splits
        .filter { it.transactionId in ids && it.bucket == bucket }
        .groupBy { it.category }
        .map { (category, rows) -> category to Money.sum(rows.map { it.amountMinor }) }
        .sortedByDescending { it.second }
}

/**
 * The Insights story, top to bottom: how much went out against what came in, how that compares
 * with the same stretch before, where it went (groups, then categories, then merchants), how
 * the last six months look, and savings goals. Each chart leads with a sentence that says what
 * it shows, so the numbers never have to be decoded from shapes alone.
 */
@Composable
internal fun FinancialCharts(data: FinanceSnapshot, today: LocalDate) {
    // Arithmetic over the whole ledger runs once per data revision, not on every recomposition.
    val summary = remember(data, today) { financialSummary(data, today) } ?: return
    val period = remember(data, today) { periodInsights(data, today) } ?: return
    val colors = chartColors()
    val accent = MaterialTheme.colorScheme.primary
    val fontScale = LocalDensity.current.fontScale

    MoneyCard {
        SectionHeading("This pay period")
        val comparison =
            if (period.hasPrevious)
                ChartMath.comparison(
                    summary.spending,
                    period.previousSpending,
                    "the ${period.days} days before",
                )
            else null
        val spentTile: @Composable (Modifier) -> Unit = {
            StatTile(
                "Spent",
                summary.spending,
                it,
                comparison = comparison,
                trend = period.months.map { bin -> bin.amount },
                color = accent,
            )
        }
        val incomeTile: @Composable (Modifier) -> Unit = { StatTile("Came in", summary.income, it) }
        // Side by side only when each tile has room for a large amount on one line; otherwise
        // stack them so the figure gets the full width.
        BoxWithConstraints {
            val roomy = maxWidth / fontScale >= 340.dp && fontScale <= 1.3f
            if (roomy)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    spentTile(Modifier.weight(1f))
                    incomeTile(Modifier.weight(1f))
                }
            else
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    spentTile(Modifier.fillMaxWidth())
                    incomeTile(Modifier.fillMaxWidth())
                }
        }
        if (comparison != null)
            ChartNote("Compares recorded transactions only, so missing older records can make it incomplete.")
        if (summary.income > 0) {
            ChartHeadline(
                if (summary.spending <= summary.income)
                    "You've spent ${ChartMath.percent(summary.spending, summary.income)} of what came in."
                else "Spending is ${Money.format(summary.spending - summary.income)} ahead of income."
            )
            MeterBar("Spending against income", summary.income, summary.spending, accent)
        }
        ChartNote("Expenses less refunds. Transfers, including to savings, are not spending.")
    }

    MoneyCard {
        SectionHeading("Where it went")
        val groups =
            listOf("Needs", "Wants", "Savings").mapIndexed { i, label ->
                Segment(label, period.groups[i], colors[i])
            }
        val biggest = groups.maxByOrNull { it.amountMinor }
        if (biggest == null || biggest.amountMinor <= 0)
            Text("No spending recorded this period yet.")
        else {
            ChartHeadline(
                "${biggest.label} took the most: ${Money.format(biggest.amountMinor)}, " +
                    "${ChartMath.percent(biggest.amountMinor, Money.sum(period.groups.map { it.coerceAtLeast(0) }))}."
            )
            SegmentedBar(groups)
        }
        // A group whose refunds outweigh its purchases has no positive share to draw; say so
        // rather than let it silently vanish.
        groups.filter { it.amountMinor < 0 }.forEach {
            ChartNote("${it.label} had more refunds than purchases: ${Money.format(-it.amountMinor)} back. Shares above leave it out.")
        }
        Spacer(Modifier.height(8.dp))
        Text("By category", style = MaterialTheme.typography.titleSmall)
        RankedBars(summary.categories, accent, empty = "No categories recorded yet.")
        Spacer(Modifier.height(8.dp))
        Text("By merchant", style = MaterialTheme.typography.titleSmall)
        RankedBars(summary.merchants, accent, empty = "No merchants recorded yet.")
    }

    MoneyCard {
        SectionHeading(
            "Last six months",
            action = { ChartStyleMenu("months", "the last six months") },
        )
        var selected by rememberSaveable(data) { mutableStateOf<Int?>(null) }
        // The five finished months set the "typical" line; this month is still running.
        val finished = period.months.dropLast(1).filter { it.count > 0 }
        val typical = ChartMath.average(finished.map { it.amount })
        val thisMonth = period.months.last()
        ChartHeadline(
            if (typical == null) "${Money.format(thisMonth.amount)} spent so far this month."
            else
                "${Money.format(thisMonth.amount)} so far this month; a typical month is " +
                    "${Money.format(typical)}."
        )
        PeriodChart(
            rememberChartStyle("months"),
            period.months,
            accent,
            typicalMinor = typical,
            selected = selected,
            select = { selected = it },
            monthly = true,
        )
        ChartNote("Recorded spending only, so a month with no records shows as empty.")
    }

    SectionHeading("Savings progress")
    if (data.ledger.goals.isEmpty())
        EmptyState(
            "Make space for a goal",
            "Create a savings goal in Plan to see its progress here.",
        )
    data.ledger.goals.forEach { goal ->
        MeterBar(
            goal.goal.name,
            goal.goal.targetMinor,
            goal.savedMinor,
            colors[2],
            detail = "Recorded savings toward your target.",
            usedWord = "saved",
            leftWord = "to go",
        )
    }
}

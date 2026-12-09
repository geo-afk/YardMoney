package jm.yardmoney.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*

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

@Composable
internal fun FinancialCharts(data: FinanceSnapshot, today: LocalDate) {
    // Arithmetic over the whole ledger runs once per data revision, not on every recomposition.
    val summary = remember(data, today) { financialSummary(data, today) } ?: return
    val colors = chartColors()
    MoneyCard {
        SectionHeading("Income and spending")
        ChartBars(
            listOf("Income" to summary.income, "Spending less refunds" to summary.spending),
            colors,
        )
    }
    MoneyCard {
        SectionHeading("Spending by category")
        ChartBars(summary.categories, colors, categoryColors = true)
    }
    MoneyCard {
        SectionHeading("Spending by merchant")
        ChartBars(summary.merchants, colors)
    }
    MoneyCard {
        SectionHeading("Six-month spending trend")
        ChartBars(summary.months, colors)
        Text(
            "Recorded data only; zero months may have no records. Transfers are excluded.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    SectionHeading("Savings progress")
    if (data.ledger.goals.isEmpty())
        EmptyState(
            "Make space for a goal",
            "Create a savings goal in Plan to see its progress here.",
        )
    data.ledger.goals.forEach { goal ->
        ProgressMoneyCard(
            goal.goal.name,
            "Recorded savings toward your target",
            goal.savedMinor,
            goal.goal.targetMinor,
            categoryIdentity(goal.goal.name),
        )
    }
}

@Composable
private fun ChartBars(
    values: List<Pair<String, Long>>,
    colors: List<Color>,
    categoryColors: Boolean = false,
) {
    val motion = LocalMotion.current
    if (values.isEmpty()) {
        Text("No spending recorded yet. Add an expense or review a receipt to begin.")
        return
    }
    val max = values.maxOf { it.second }.coerceAtLeast(1)
    values.forEachIndexed { i, (label, amount) ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (categoryColors) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IdentityBadge(categoryIdentity(label))
                    Column(Modifier.weight(1f)) { AmountRow(label, amount) }
                }
            } else AmountRow(label, amount)
            val progress by
                animateFloatAsState(
                    (amount.toDouble() / max).toFloat().coerceIn(0f, 1f),
                    animationSpec = motion.floatSpec(),
                    label = "Spending bar",
                )
            LinearProgressIndicator(
                progress = { progress },
                color =
                    if (categoryColors) identityColor(categoryIdentity(label))
                    else colors[i % colors.size],
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier =
                    Modifier.fillMaxWidth().height(12.dp).semantics {
                        contentDescription = "$label: ${Money.format(amount)}"
                    },
            )
        }
    }
}

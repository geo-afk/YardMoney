package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import jm.yardmoney.ui.charts.ChartNote
import jm.yardmoney.ui.charts.MeterBar

/*
 * How a savings goal is going. Everything here comes from contributions actually recorded, so a
 * projected date is only ever shown when money has really been going in.
 */

/** Projections are read a month at a time, which is how people think about putting money aside. */
private const val GoalPeriod = "MONTHLY"

/** Where one goal stands and, at the rate it is being fed, where it is heading. */
internal data class GoalOutlook(
    val goal: GoalBalance,
    val items: List<GoalItem>,
    /** What has been going in each month, or null without enough history to say. */
    val monthlyRateMinor: Long?,
    val projection: SavingsProjection,
    /** What each month has to carry to hit a wanted-by date, or null without a usable date. */
    val requiredMonthlyMinor: Long?,
) {
    val itemTotalMinor
        get() = Money.sum(items.map { it.estimateMinor })

    /** True when a date is set and the current rate would miss it. */
    val behind
        get() =
            requiredMonthlyMinor != null &&
                requiredMonthlyMinor > 0 &&
                (monthlyRateMinor ?: 0) < requiredMonthlyMinor
}

/** Every contribution recorded against [goalId], with the date of the transfer that made it. */
internal fun goalContributionHistory(
    data: FinanceSnapshot,
    goalId: String,
): List<Pair<LocalDate, Long>> {
    val dates = data.ledger.transactions.associate { it.id to it.date }
    return data.contributions
        .filter { it.goalId == goalId }
        .mapNotNull { contribution ->
            dates[contribution.transactionId]?.let {
                LocalDate.parse(it) to contribution.amountMinor
            }
        }
}

internal fun goalOutlook(data: FinanceSnapshot, goal: GoalBalance, today: LocalDate): GoalOutlook {
    val history = goalContributionHistory(data, goal.goal.id)
    val rate = SavingsTargets.observedRateMinor(history, GoalPeriod)
    return GoalOutlook(
        goal,
        data.accountTypes.items(goal.goal.id),
        rate,
        SavingsTargets.project(
            goal.savedMinor,
            goal.goal.targetMinor,
            rate ?: 0,
            GoalPeriod,
            today,
        ),
        goal.goal.targetDate?.let(LocalDate::parse)?.let {
            SavingsTargets.requiredPerPeriodMinor(
                goal.savedMinor,
                goal.goal.targetMinor,
                GoalPeriod,
                today,
                it,
            )
        },
    )
}

/** One goal: how far along, what is left, and when it arrives at the rate it is being fed. */
@Composable
internal fun GoalProgressCard(
    outlook: GoalOutlook,
    modifier: Modifier = Modifier,
    open: ((String) -> Unit)? = null,
) {
    val goal = outlook.goal.goal
    val body: @Composable ColumnScope.() -> Unit = {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YardSpace.md),
        ) {
            Column(Modifier.weight(1f)) {
                Text(goal.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(
                            goalKindLabels[goal.kind],
                            goal.targetDate?.let { "by ${readableDate(it)}" },
                        )
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (open != null) Icon(Icons.Default.ChevronRight, null)
        }
        MeterBar(
            "Saved",
            goal.targetMinor,
            outlook.goal.savedMinor.coerceAtLeast(0),
            budgetGroupColor("SAVINGS"),
            usedWord = "saved",
            leftWord = "to go",
        )
        if (outlook.projection.reached) ChartNote("Target reached.")
        else {
            ChartNote(
                outlook.monthlyRateMinor?.let { rate ->
                    outlook.projection.projectedDate?.let {
                        "${Money.format(rate)} a month while you have been saving, so you reach " +
                            "it around ${readableDate(it.toString())}."
                    } ?: "${Money.format(rate)} a month lately, which is too slow to put a date on."
                } ?: "Record a few transfers to this goal and it will say when you get there."
            )
            outlook.requiredMonthlyMinor?.let { required ->
                ChartNote(
                    if (required == 0L) "Nothing more is needed to meet your date."
                    else if (outlook.behind)
                        "To hit ${readableDate(goal.targetDate.orEmpty())} you need " +
                            "${Money.format(required)} a month, more than you have been putting in."
                    else
                        "To hit ${readableDate(goal.targetDate.orEmpty())} you need " +
                            "${Money.format(required)} a month, which you are keeping up with."
                )
            }
                ?: goal.targetDate?.let {
                    ChartNote(
                        "Your date of ${readableDate(it)} is too close for another month's saving."
                    )
                }
        }
        if (outlook.items.isNotEmpty()) {
            val bought = outlook.items.count { it.purchased }
            Text(
                "What you are buying",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            outlook.items.take(6).forEach { item ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(YardSpace.sm),
                ) {
                    Icon(
                        if (item.purchased) Icons.Default.CheckCircle
                        else Icons.Default.RadioButtonUnchecked,
                        null,
                        Modifier.size(18.dp),
                        tint =
                            if (item.purchased) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        item.name + if (item.quantity != "1") " × ${item.quantity}" else "",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        Money.format(item.estimateMinor),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (outlook.items.size > 6) ChartNote("and ${outlook.items.size - 6} more.")
            ChartNote(
                "${Money.format(outlook.itemTotalMinor)} in all" +
                    (if (bought > 0) ", $bought already bought" else "") +
                    if (outlook.itemTotalMinor != goal.targetMinor)
                        ". The goal's target is ${Money.format(goal.targetMinor)}."
                    else "."
            )
        }
    }
    if (open == null) MoneyCard(modifier, body)
    else
        Card(
            onClick = { open("editGoal:${goal.id}") },
            modifier = modifier.fillMaxWidth(),
            shape = YardShape.card,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
        ) {
            Column(
                Modifier.padding(YardSpace.xl),
                verticalArrangement = Arrangement.spacedBy(YardSpace.md),
                content = body,
            )
        }
}

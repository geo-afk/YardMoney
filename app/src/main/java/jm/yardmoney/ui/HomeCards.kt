package jm.yardmoney.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.Money
import jm.yardmoney.data.AccountBalance
import jm.yardmoney.data.FinanceSnapshot

/*
 * The cards on the savings, emergency fund and pardna homes. Each reads its figures from
 * AccountFeatures.kt, so the screens only lay out what the rules there worked out.
 */

/** One shade per place in the savings bar, readable on light and dark surfaces. */
private val placeShades =
    listOf(0xFF7C4DFF, 0xFF00897B, 0xFFF9A825, 0xFF1E88E5, 0xFFE53935, 0xFF6D4C41).map(::Color)

@Composable
private fun FigureLine(label: String, amount: String, note: String? = null, swatch: Color? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        swatch?.let {
            Box(Modifier.size(12.dp).clip(CircleShape).background(it))
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            note?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}

/** Where the savings are: each place, its amount and share of the total, on one bar. */
@Composable
internal fun SavingsPlacesCard(all: FinanceSnapshot, today: LocalDate, open: (String) -> Unit) {
    val breakdown = remember(all, today) { savingsBreakdown(all, today) }
    val percents = remember(breakdown) { breakdown.percents() }
    val savingsId = all.ledger.accounts.firstOrNull { it.account.kind == "SAVINGS" }?.account?.id
    HomePanel {
        HomeSectionTitle("Where your savings are", Money.format(breakdown.totalMinor))
        if (breakdown.totalMinor > 0) {
            Row(
                Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).semantics {
                    contentDescription =
                        breakdown.places.indices.joinToString { "${breakdown.places[it].label} ${percents[it]}%" }
                }
            ) {
                breakdown.places.forEachIndexed { i, place ->
                    if (place.amountMinor > 0)
                        Box(
                            Modifier.weight(place.amountMinor.toFloat())
                                .fillMaxHeight()
                                .background(placeShades[i % placeShades.size])
                        )
                }
            }
        }
        if (breakdown.places.isEmpty())
            Text(
                "Nothing saved yet. Move money in, or switch on Needs, Wants and Savings for the " +
                    "account your pay lands in.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        breakdown.places.forEachIndexed { i, place ->
            FigureLine(
                place.label,
                Money.format(place.amountMinor),
                "${percents[i]}% of your savings" + if (place.waiting) " · not moved yet" else "",
                placeShades[i % placeShades.size],
            )
            if (place.waiting && savingsId != null)
                TextButton(
                    onClick = { open("saveFrom:${place.accountId}:$savingsId:${place.amountMinor}") },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Move ${Money.format(place.amountMinor)} from ${place.label.removePrefix("Waiting in ")}")
                }
        }
        if (breakdown.separate.isNotEmpty()) {
            HorizontalDivider()
            Text(
                "Kept apart, not in the total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            breakdown.separate.forEach {
                FigureLine(
                    it.account.name,
                    Money.format(it.balanceMinor),
                    accountKindLabel(it.account.kind),
                )
            }
        }
    }
}

/** What feeds savings, each with a way to change it. */
@Composable
internal fun SavingsFeedsCard(all: FinanceSnapshot, accountId: String, open: (String) -> Unit) {
    val settings = remember(all, accountId) { savingsSettings(all, accountId) }
    if (settings.isEmpty()) return
    HomePanel {
        HomeSectionTitle("What feeds your savings", "Settings")
        settings.forEach { setting ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(setting.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        setting.value,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = { open(setting.route) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Edit")
                }
            }
        }
    }
}

/** The next payday and goal target dates, soonest first. */
@Composable
internal fun SavingsDatesCard(all: FinanceSnapshot, accountId: String, today: LocalDate) {
    val dates = remember(all, accountId, today) { savingsDates(all, accountId, today) }
    HomePanel {
        HomeSectionTitle("Dates", if (dates.isEmpty()) "None set" else "${dates.size}")
        if (dates.isEmpty())
            Text(
                "Give a goal a target date to see it here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        dates.forEach { FigureLine(it.label, readableDate(it.date.toString())) }
    }
}

/** Goals with what they need each month and whether they are on track. */
@Composable
internal fun SavingsGoalsCard(
    all: FinanceSnapshot,
    view: FinanceSnapshot,
    accountId: String,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val fed = view.ledger.goals.map { it.goal.id }.toSet()
    val goals = all.ledger.goals.filter { it.goal.accountId == accountId || it.goal.id in fed }
    HomeSectionTitle("Goals", if (goals.isEmpty()) "None yet" else "${goals.size}")
    if (goals.isEmpty())
        Text(
            "Give this money a job: a goal with a target and a date shows when you'll get there.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    goals.forEach { goal ->
        val outlook = goalOutlook(all, goal, today)
        AssistChip(
            onClick = {},
            label = { Text(if (outlook.behind) "Behind" else "On track") },
            modifier = Modifier.heightIn(min = 48.dp),
            colors =
                AssistChipDefaults.assistChipColors(
                    containerColor =
                        if (outlook.behind) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.secondaryContainer
                ),
        )
        GoalProgressCard(outlook, open = open)
    }
}

/** Interest earned this year, and what the rate set on the account would bring by December. */
@Composable
internal fun InterestCard(
    all: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val earned = remember(all, row, today) { interestThisYear(all, row.account.id, today) }
    val rate = row.account.interestRateBp
    if (earned == 0L && rate == null) return
    HomePanel {
        HomeSectionTitle("Interest", rate?.let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}% a year" } ?: "")
        if (earned != 0L) FigureLine("Interest earned this year", Money.format(earned))
        if (rate != null)
            FigureLine(
                "Expected by 31 December",
                Money.format(expectedInterestRestOfYear(row.balanceMinor, rate, today)),
                "At today's balance and rate; banks pay on their own dates.",
            )
        TextButton(
            onClick = { open("editAccount:${row.account.id}") },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text("Change the rate")
        }
    }
}

/** After money came out of the fund: what was taken and how it fills again. */
@Composable
internal fun EmergencyRefillCard(all: FinanceSnapshot, row: AccountBalance, today: LocalDate) {
    val refill =
        remember(all, row, today) {
            emergencyRefill(all, row, emergencyTarget(row, essentialMonthlySpend(all, today)), today)
        } ?: return
    HomePanel {
        HomeSectionTitle("Refill your fund", Money.format(refill.gapMinor) + " to go")
        FigureLine("Taken out last time", Money.format(refill.takenMinor))
        FigureLine("Put back each month", Money.format(refill.monthlyMinor))
        FigureLine("Full again by", readableDate(refill.fullBy.toString()))
    }
}

/** A round whose throw date has passed without the throw. */
@Composable
internal fun PardnaMissedCard(
    all: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val missed =
        remember(all, row, today) {
            pardnaRounds(all, row.account.id, today).filter { it.status == RoundStatus.MISSED }
        }
    if (missed.isEmpty()) return
    HomePanel {
        HomeSectionTitle(
            if (missed.size == 1) "A throw is past due" else "${missed.size} throws are past due",
            Money.format(Money.sum(missed.map { it.amountMinor })),
        )
        missed.take(3).forEach {
            FigureLine("Round ${it.number}", Money.format(it.amountMinor), "Was due ${readableDate(it.date.toString())}")
        }
        Button(
            onClick = { open("record") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text("Record the throw")
        }
    }
}

/** Who runs the pardna, with their number one tap from a call. */
@Composable
internal fun PardnaBankerCard(all: FinanceSnapshot, row: AccountBalance) {
    val pardna = all.accountTypes.pardna(row.account.id) ?: return
    if (pardna.banker.isBlank() && pardna.bankerPhone.isBlank()) return
    val context = LocalContext.current
    HomePanel {
        HomeSectionTitle("Banker", pardna.banker.ifBlank { "Not named" })
        if (pardna.bankerPhone.isNotBlank())
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClickLabel = "Call the banker") {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(pardna.bankerPhone)))
                            )
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Default.Call, null, tint = MaterialTheme.colorScheme.primary)
                Text(pardna.bankerPhone, style = MaterialTheme.typography.titleMedium)
            }
    }
}

/** Every round in order: its date, the throw and whether it was thrown, is due or was missed. */
@Composable
internal fun PardnaRoundsList(data: FinanceSnapshot, accountId: String, today: LocalDate) {
    val rounds = remember(data, accountId, today) { pardnaRounds(data, accountId, today) }
    if (rounds.isEmpty()) return
    HomePanel {
        HomeSectionTitle(
            "Rounds",
            "${rounds.count { it.status == RoundStatus.THROWN }} of ${rounds.size} thrown",
        )
        rounds.forEach { round ->
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Round ${round.number}", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        readableDate(round.date.toString()) + " · " + Money.format(round.amountMinor),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    round.status.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color =
                        when (round.status) {
                            RoundStatus.THROWN -> MaterialTheme.colorScheme.primary
                            RoundStatus.MISSED -> MaterialTheme.colorScheme.error
                            RoundStatus.DUE -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        }
    }
}

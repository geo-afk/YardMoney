package jm.yardmoney.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.Money
import jm.yardmoney.data.CommitmentBalance
import jm.yardmoney.data.FinanceSnapshot

/*
 * The pages an account's own experience puts in slot 3 or 4 of the bar: a loan's Payoff, a
 * pardna's Hands, an emergency fund's Target and so on. Each one is the account's own tool, built
 * from parts that already exist (the account detail panels, goal cards and the payment schedule),
 * so nothing here works money out a second way.
 */

private val toolHeadings =
    mapOf(
        "Goals" to ("Goals" to "What this account is saving toward, and when you'll get there."),
        "SavingFor" to
            ("Saving for" to "The things you're putting money aside to buy, with their prices."),
        "Target" to
            ("Target" to "How far this fund would carry you, and what reaching the target takes."),
        "Payoff" to ("Payoff" to "What is owed, what it costs, and the payments still to come."),
        "Hands" to ("Hands" to "The round, your throws and when your hand comes."),
        "Holdings" to ("Holdings" to "What is held, what was paid and what it was last worth."),
        "Policies" to ("Policies" to "What you're covered for, and what it costs to keep."),
        "Renewals" to ("Renewals" to "Premiums and renewals coming up, so cover never lapses."),
    )

@Composable
internal fun AccountToolPage(
    destination: String,
    all: FinanceSnapshot,
    view: FinanceSnapshot,
    scope: String?,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val row = view.ledger.accounts.singleOrNull()?.takeIf { scope != null }
    // A bond's holdings are its coupons, so the page says so, as the bar does.
    val (title, subtitle) =
        if (destination == "Holdings" && row?.account?.kind == "BOND")
            "Coupons" to "Each bond's coupon dates, what it pays and when it matures."
        else toolHeadings[destination] ?: (destination to "")
    Page {
        SectionHeading(title, subtitle = subtitle)
        if (row == null) {
            EmptyState(
                "Choose an account",
                "This page belongs to one account. Pick it from the account button at the top.",
                icon = Icons.Default.AccountBalanceWallet,
            )
            return@Page
        }
        when (destination) {
            "Goals",
            "SavingFor" -> {
                val purchaseOnly = destination == "SavingFor"
                // Goals this account holds, and any it has fed, whether or not they name it.
                val fed = view.ledger.goals.map { it.goal.id }.toSet()
                val goals =
                    all.ledger.goals.filter {
                        (it.goal.accountId == scope || it.goal.id in fed) &&
                            (!purchaseOnly || it.goal.kind == "PURCHASE")
                    }
                if (goals.isEmpty())
                    EmptyState(
                        if (purchaseOnly) "Nothing to buy yet" else "No goals here yet",
                        if (purchaseOnly)
                            "List the things you're saving for and their prices; YardMoney tracks how close you are."
                        else "Give this money a job: a target, a date, and progress you can see.",
                        icon = Icons.Default.Flag,
                    )
                goals.forEach { goal ->
                    GoalProgressCard(goalOutlook(all, goal, today), open = open)
                }
                Button(
                    onClick = { open("goal") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (purchaseOnly) "Save for something" else "New goal")
                }
            }
            "Renewals" -> {
                AccountSchedule(all, scope!!, today, open, "Coming up")
                AccountTypeDetail(view, row, today, open)
            }
            else -> {
                AccountTypeDetail(view, row, today, open)
                if (destination == "Payoff" || destination == "Hands")
                    AccountSchedule(all, scope!!, today, open, "Payments still to come")
                if (destination == "Hands") PardnaBankerCard(all, row)
                if (destination == "Policies") ClaimsSection(all, scope!!, open)
            }
        }
    }
}

/**
 * The next payments in any recurring series this account pays or is paid down by: a loan's
 * instalments, a card's payment, a pardna's throws, a policy's premiums.
 */
@Composable
internal fun AccountSchedule(
    data: FinanceSnapshot,
    accountId: String,
    today: LocalDate,
    open: (String) -> Unit,
    title: String,
) {
    val upcoming =
        remember(data.templates, data.ledger.commitments, accountId) {
            accountScheduleRows(data, accountId)
        }
    MoneyCard {
        SectionHeading(title)
        if (upcoming.isEmpty())
            Text(
                "Nothing scheduled. Set this account's terms to have its payments made into reminders.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        upcoming.forEach { due ->
            val date = due.commitment.dueDate
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                    role = Role.Button,
                    onClickLabel = "Pay ${due.commitment.name}",
                ) {
                    open("pay:${due.commitment.id}")
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(due.commitment.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        date?.let(::readableDate) ?: "No date",
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (date != null && date < today.toString())
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Money.format(due.remainingMinor),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** The unpaid occurrences, soonest first, of every series that pays from or into this account. */
internal fun accountScheduleRows(
    data: FinanceSnapshot,
    accountId: String,
    limit: Int = 6,
): List<CommitmentBalance> {
    val series =
        data.templates
            .filter {
                it.active && (it.accountId == accountId || it.liabilityAccountId == accountId)
            }
            .map { "${it.id}@" }
    return data.ledger.commitments
        .filter { due ->
            due.remainingMinor > 0 &&
                (due.commitment.accountId == accountId ||
                    series.any { due.commitment.occurrenceKey.startsWith(it) })
        }
        .sortedBy { it.commitment.dueDate ?: "9999" }
        .take(limit)
}

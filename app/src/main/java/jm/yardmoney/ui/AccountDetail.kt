package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import jm.yardmoney.ui.charts.ChartMath
import jm.yardmoney.ui.charts.ChartNote
import jm.yardmoney.ui.charts.MeterBar

/*
 * What one account shows beyond its balance, decided by its type. Every figure here is worked out
 * from the ledger and the account's own terms; nothing is fetched and nothing is estimated beyond
 * what the terms say.
 */

/** A labelled figure in a row of them. */
@Composable
private fun DetailFigure(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(YardSpace.xs)) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Figures side by side, stacking at large text so nothing breaks mid-word. */
@Composable
private fun FigureRow(figures: List<Pair<String, String>>) {
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    if (stacked)
        Column(verticalArrangement = Arrangement.spacedBy(YardSpace.md)) {
            figures.forEach { (label, value) -> DetailFigure(label, value) }
        }
    else
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YardSpace.lg),
        ) {
            figures.forEach { (label, value) ->
                DetailFigure(label, value, Modifier.weight(1f))
            }
        }
}

/** A row that opens something, with an arrow to say so. */
@Composable
private fun DetailAction(label: String, open: () -> Unit) {
    OutlinedButton(
        onClick = open,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The panel for the one account in view, when its type has something of its own to show. */
@Composable
internal fun AccountTypeDetail(
    data: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val account = row.account
    val types = data.accountTypes
    when (account.kind) {
        "CREDIT_CARD" -> CreditCardDetail(row, types.credit(account.id), open)
        "LOAN" -> LoanDetail(row, types.loan(account.id), today, open)
        "PARDNA" -> PardnaDetail(data, row, types.pardna(account.id), today, open)
        "EMERGENCY" -> EmergencyDetail(data, row, today, open)
        "INVESTMENT",
        "BOND" -> HoldingsDetail(row, types.holdings(account.id), today, open)
        "INSURANCE" -> PoliciesDetail(data, row, types.policies(account.id), today, open)
        else -> Unit
    }
}

/** A prompt to set the terms a type needs before it can show anything. */
@Composable
private fun MissingTerms(title: String, detail: String, action: String, open: () -> Unit) {
    MoneyCard {
        SectionHeading(title, subtitle = detail)
        DetailAction(action, open)
    }
}

@Composable
private fun CreditCardDetail(
    row: AccountBalance,
    credit: CreditAccount?,
    open: (String) -> Unit,
) {
    val id = row.account.id
    if (credit == null) {
        MissingTerms(
            "Card terms",
            "Add the limit, statement and due days, and the interest rate to see what this card is costing.",
            "Set card terms",
        ) {
            open("creditTerms:$id")
        }
        return
    }
    val terms = credit.terms()
    val owed = owedMinor(row.balanceMinor)
    val statement = CreditCardMath.onDayFrom(jamaicaToday(), terms.statementDay)
    val due = CreditCardMath.onDayFrom(statement, terms.paymentDueDay)
    MoneyCard {
        SectionHeading(
            "This card",
            subtitle = credit.issuer.ifBlank { "Limit, dates and what the interest costs." },
        )
        MeterBar(
            "Limit in use",
            terms.creditLimitMinor,
            owed,
            MaterialTheme.colorScheme.primary,
            usedWord = "owed",
            leftWord = "available",
        )
        FigureRow(
            listOf(
                "Owed" to Money.format(owed),
                "Available" to
                    Money.format(CreditCardMath.availableMinor(owed, terms.creditLimitMinor)),
                "In use" to ChartMath.percent(owed, terms.creditLimitMinor),
            )
        )
        FigureRow(
            listOf(
                "Minimum due" to Money.format(CreditCardMath.minimumPaymentMinor(owed, terms)),
                "A month's interest" to
                    Money.format(CreditCardMath.monthlyInterestMinor(owed, terms.aprBp)),
                "Rate" to "${terms.aprBp / 100.0}% a year",
            )
        )
        FigureRow(
            listOf(
                "Statement closes" to readableDate(statement.toString()),
                "Payment due" to readableDate(due.toString()),
            )
        )
        if (owed > 0) {
            val payoff = CreditCardMath.minimumOnlyPayoff(owed, terms)
            ChartNote(
                if (payoff == null)
                    "Paying only the minimum would never clear this balance: the minimum does not cover the interest."
                else
                    "Paying only the minimum would take about ${payoff.months} months and cost " +
                        "${Money.format(payoff.interestMinor)} in interest."
            )
        }
        ChartNote(
            "Utilisation is read when the statement closes, not when you pay, so paying before " +
                "it closes is what lowers the figure a lender sees."
        )
        if (owed > 0) DetailAction("Record a payment") { open("payLiability:$id") }
        DetailAction("Edit card terms") { open("creditTerms:$id") }
    }
}

@Composable
private fun LoanDetail(
    row: AccountBalance,
    loan: LoanAccount?,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val id = row.account.id
    if (loan == null) {
        MissingTerms(
            "Loan terms",
            "Add what was borrowed, the rate and the instalment to see the payoff date and what the interest costs.",
            "Set loan terms",
        ) {
            open("loanTerms:$id")
        }
        return
    }
    val terms = loan.terms()
    val outstanding = owedMinor(row.balanceMinor)
    val projection = LoanMath.project(outstanding, terms, today)
    val instalment = terms.instalmentMinor.takeIf { it > 0 } ?: LoanMath.instalmentMinor(terms)
    val split =
        LoanMath.split(outstanding, instalment, terms.annualRateBp, LoanMath.periodsPerYear(terms))
    MoneyCard {
        SectionHeading(
            "This loan",
            subtitle = loan.lender.ifBlank { "What is left, and what clearing it costs." },
        )
        MeterBar(
            "Repaid",
            terms.principalMinor,
            (terms.principalMinor - outstanding).coerceAtLeast(0),
            MaterialTheme.colorScheme.primary,
            usedWord = "repaid",
            leftWord = "still owed",
        )
        FigureRow(
            listOf(
                "Still owed" to Money.format(outstanding),
                "Borrowed" to Money.format(terms.principalMinor),
                "Rate" to "${terms.annualRateBp / 100.0}% a year",
            )
        )
        FigureRow(
            listOf(
                "Instalment" to Money.format(instalment),
                "Of that, interest" to Money.format(split.interestMinor),
                "Off the debt" to Money.format(split.principalMinor),
            )
        )
        if (outstanding <= 0) ChartNote("Cleared. Nothing left outstanding.")
        else if (projection.clears)
            FigureRow(
                listOf(
                    "Clears on" to readableDate(projection.payoffDate.toString()),
                    "Payments left" to projection.periods.size.toString(),
                    "Interest still to pay" to Money.format(projection.totalInterestMinor),
                )
            )
        else
            ChartNote(
                "At this instalment the debt never clears: the payment does not cover the interest."
            )
        projection.periods.firstOrNull()?.let {
            ChartNote(
                "Next payment ${readableDate(it.date.toString())}, paid " +
                    Schedules.describe(terms.frequency) +
                    ". Recording it puts the interest in your spending and the rest against the debt."
            )
        }
        if (outstanding > 0) DetailAction("Record a payment") { open("payLiability:$id") }
        DetailAction("Edit loan terms") { open("loanTerms:$id") }
    }
}

@Composable
private fun PardnaDetail(
    data: FinanceSnapshot,
    row: AccountBalance,
    pardna: PardnaAccount?,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val id = row.account.id
    if (pardna == null) {
        MissingTerms(
            "Pardna plan",
            "Add the banker, the hand and your draw position to see your throws, your hand and what it comes to.",
            "Set up this pardna",
        ) {
            open("pardnaPlan:$id")
        }
        return
    }
    val plan = pardna.plan()
    val valid = runCatching { PardnaMath.validate(plan) }.isSuccess
    if (!valid) {
        MissingTerms(
            "Pardna plan",
            "This plan no longer adds up. Check the hands and draw positions.",
            "Fix this pardna",
        ) {
            open("pardnaPlan:$id")
        }
        return
    }
    val progress = PardnaMath.progress(plan, today)
    MoneyCard {
        SectionHeading(
            "This pardna",
            subtitle =
                pardna.banker.takeIf { it.isNotBlank() }?.let { "Banker: $it" }
                    ?: "Your throws, and when your hand comes round.",
        )
        MeterBar(
            "Rounds thrown",
            Math.multiplyExact(PardnaMath.throwMinor(plan), progress.rounds.toLong()),
            progress.expectedThrownMinor,
            MaterialTheme.colorScheme.primary,
            usedWord = "thrown",
            leftWord = "to throw",
            detail = "Round ${progress.roundsDue} of ${progress.rounds}.",
        )
        FigureRow(
            listOf(
                "Your throw" to Money.format(PardnaMath.throwMinor(plan)),
                "One hand draws" to Money.format(PardnaMath.drawMinor(plan)),
                "Hands you hold" to plan.handsHeld.toString(),
            )
        )
        FigureRow(
            listOf(
                "Thrown in so far" to Money.format(row.balanceMinor),
                "You should have thrown" to Money.format(progress.expectedThrownMinor),
                "You take in all" to Money.format(PardnaMath.totalDrawMinor(plan)),
            )
        )
        val behind = progress.expectedThrownMinor - (row.balanceMinor + progress.expectedDrawnMinor)
        if (behind > 0)
            ChartNote(
                "${Money.format(behind)} of throws is not recorded yet. Record each throw as a " +
                    "transfer into this account."
            )
        progress.nextThrowDate?.let {
            ChartNote(
                "Next throw ${readableDate(it.toString())}, " +
                    Schedules.describe(plan.frequency, plan.customDays) +
                    ". Every throw is a recurring payment, so it shows in Plan and on Home too."
            )
        }
        ChartNote(
            progress.nextDrawDate?.let { "Your hand comes round ${readableDate(it.toString())}." }
                ?: if (progress.complete) "Every hand has come round. This pardna is finished."
                else "Every hand of yours has already come round."
        )
        ChartNote(
            "A pardna pays back exactly what it takes in: " +
                "${Money.format(PardnaMath.totalThrownMinor(plan))} thrown, the same drawn. It puts " +
                "money aside on a schedule rather than adding to it."
        )
        // The oldest round still unpaid is the one to throw for now, even if it is overdue.
        val dueThrow =
            data.ledger.commitments
                .filter {
                    it.commitment.occurrenceKey.startsWith(
                        "${FinanceRepository.pardnaTemplateId(id)}@"
                    ) && it.remainingMinor > 0
                }
                .minByOrNull { it.commitment.dueDate ?: "9999" }
        dueThrow?.let { row ->
            DetailAction(
                "Record the throw due ${readableDate(row.commitment.dueDate ?: today.toString())}"
            ) {
                open("pay:${row.commitment.id}")
            }
        }
        if (progress.drawsDue > 0) DetailAction("Record a hand you drew") { open("pardnaDraw:$id") }
        // A goal that names this account is fed by the throws themselves, since each one moves
        // money the goal is tracking across into protected savings.
        val goal = data.ledger.goals.firstOrNull { it.goal.accountId == id }
        if (goal == null) {
            ChartNote(
                "Saving this pardna for something? Make a goal and keep its money in this " +
                    "account, and every throw counts towards it."
            )
            DetailAction("Save this toward a goal") { open("goal") }
        } else {
            ChartNote(
                "Counts towards ${goal.goal.name}: ${Money.format(goal.savedMinor)} of " +
                    "${Money.format(goal.goal.targetMinor)} saved."
            )
            DetailAction("Open ${goal.goal.name}") { open("editGoal:${goal.goal.id}") }
        }
        DetailAction("Edit pardna plan") { open("pardnaPlan:$id") }
        if (pardna.notes.isNotBlank()) ChartNote(pardna.notes)
    }
}

@Composable
private fun EmergencyDetail(
    data: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val monthly =
        remember(data.ledger.transactions, today) {
            SavingsTargets.averageMonthlySpendMinor(
                data.ledger.transactions
                    .filter { it.kind == "EXPENSE" }
                    .map { LocalDate.parse(it.date) to it.amountMinor },
                today,
            )
        }
    val covered = SavingsTargets.monthsCoveredTenths(row.balanceMinor, monthly)
    MoneyCard {
        SectionHeading(
            "This fund",
            subtitle = "Money kept back for an emergency, and how far it would go.",
        )
        row.account.targetMinor?.let { target ->
            MeterBar(
                "Towards your target",
                target,
                row.balanceMinor.coerceAtLeast(0),
                MaterialTheme.colorScheme.primary,
                usedWord = "set aside",
                leftWord = "to go",
            )
        }
        FigureRow(
            listOfNotNull(
                "Set aside" to Money.format(row.balanceMinor),
                row.account.targetMinor?.let { "Target" to Money.format(it) },
                covered?.let { "Covers" to "${it / 10}.${it % 10} months" },
            )
        )
        ChartNote(
            if (monthly <= 0)
                "Record a few months of spending and this will say how long the fund would last."
            else
                "Measured against ${Money.format(monthly)} a month, your average recorded spending " +
                    "over the last six whole months."
        )
        if (row.account.targetMinor == null)
            DetailAction("Set a target") { open("editAccount:${row.account.id}") }
    }
}

@Composable
private fun HoldingsDetail(
    row: AccountBalance,
    holdings: List<Holding>,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val id = row.account.id
    val cost = Money.sum(holdings.map { it.costMinor })
    val value = Money.sum(holdings.map { it.valueMinor })
    val gain = HoldingGain(cost, value)
    val oldest = holdings.minOfOrNull { it.valueDate }
    MoneyCard {
        SectionHeading(
            if (holdings.isEmpty()) "Holdings" else "What this holds",
            subtitle =
                if (holdings.isEmpty()) "Add what is in this account to track what it is worth."
                else "${holdings.size} holdings, valued as you last recorded them.",
        )
        if (holdings.isNotEmpty()) {
            FigureRow(
                listOf(
                    "Worth now" to Money.format(value),
                    "You put in" to Money.format(cost),
                    (if (gain.gainMinor >= 0) "Up" else "Down") to
                        (Money.format(kotlin.math.abs(gain.gainMinor)) +
                            (gain.gainBp?.let { " · ${it / 100.0}%" } ?: "")),
                )
            )
            ChartNote(
                "What you put in is this account's balance, from the transfers into it. What it " +
                    "is worth is what you entered per holding" +
                    (oldest?.let { ", the oldest dated ${readableDate(it)}" } ?: "") +
                    ". The app does not look prices up."
            )
        }
        holdings.forEach { holding ->
            val bond = holding.bondTerms()
            val holdingGain = holding.gain()
            Card(
                onClick = { open("editHolding:${holding.id}") },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
            ) {
                Column(
                    Modifier.padding(YardSpace.lg),
                    verticalArrangement = Arrangement.spacedBy(YardSpace.sm),
                ) {
                    Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YardSpace.md),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(holding.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                HoldingKinds.label(holding.kind) +
                                    " · ${holding.units} units" +
                                    holding.reference
                                        .takeIf { it.isNotBlank() }
                                        ?.let { " · $it" }
                                        .orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Default.ChevronRight, null)
                    }
                    Text(
                        Money.format(holding.valueMinor),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Valued ${readableDate(holding.valueDate)} · cost " +
                            Money.format(holding.costMinor) +
                            (holdingGain.gainBp?.let {
                                " · ${if (it >= 0) "up" else "down"} ${kotlin.math.abs(it) / 100.0}%"
                            } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    bond?.let { terms ->
                        Text(
                            "${Money.format(BondMath.couponMinor(terms))} " +
                                Schedules.describe(terms.frequency) +
                                " · matures ${readableDate(terms.maturityDate.toString())}" +
                                (BondMath.nextCouponDate(terms, today)?.let {
                                    " · next coupon ${readableDate(it.toString())}"
                                } ?: " · matured"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { open("revalue:${holding.id}") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Update value")
                    }
                }
            }
        }
        DetailAction("Add a holding") { open("holding:$id") }
    }
}

@Composable
private fun PoliciesDetail(
    data: FinanceSnapshot,
    row: AccountBalance,
    policies: List<InsurancePolicy>,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val id = row.account.id
    val annual = Money.sum(policies.map { PolicyMath.annualPremiumMinor(it.terms()) })
    MoneyCard {
        SectionHeading(
            if (policies.isEmpty()) "Policies" else "Your cover",
            subtitle =
                if (policies.isEmpty()) "Add a policy to track its premium, due date and renewal."
                else "${policies.size} policies · ${Money.format(annual)} a year in premiums",
        )
        if (policies.isNotEmpty())
            ChartNote(
                "Premiums are spending, recorded against the account they are paid from. This " +
                    "account holds only any surrender value the cover builds."
            )
        policies.forEach { policy ->
            val terms = policy.terms()
            val status = PolicyMath.status(terms, today)
            Card(
                onClick = { open("editPolicy:${policy.id}") },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
            ) {
                Column(
                    Modifier.padding(YardSpace.lg),
                    verticalArrangement = Arrangement.spacedBy(YardSpace.sm),
                ) {
                    Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YardSpace.md),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                PolicyTypes.label(policy.policyType),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                listOf(policy.insurer, policy.policyNumber)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Default.ChevronRight, null)
                    }
                    Text(
                        "${Money.format(policy.premiumMinor)} " +
                            Schedules.describe(policy.frequency, policy.customDays),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (policy.coverageMinor > 0)
                        Text(
                            "Covers ${Money.format(policy.coverageMinor)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    Text(
                        policyStatusText(status, terms, today),
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            when (status) {
                                PolicyStatus.LAPSED -> MaterialTheme.colorScheme.error
                                PolicyStatus.DUE,
                                PolicyStatus.IN_GRACE,
                                PolicyStatus.RENEWAL_DUE -> yardColors().warning
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        }
        DetailAction("Add a policy") { open("policy:$id") }
    }
}

/** What the accounts list totals: money held against money owed. */
internal data class AccountTotals(val heldMinor: Long, val owedMinor: Long) {
    val netMinor
        get() = Math.subtractExact(heldMinor, owedMinor)
}

internal fun accountTotals(accounts: List<AccountBalance>): AccountTotals {
    val (liabilities, assets) = accounts.partition { isLiabilityKind(it.account.kind) }
    return AccountTotals(
        // A card paid past its balance holds money rather than owing it, so it counts as held.
        Money.sum(assets.map { it.balanceMinor }) +
            Money.sum(liabilities.map { it.balanceMinor.coerceAtLeast(0) }),
        Money.sum(liabilities.map { owedMinor(it.balanceMinor) }),
    )
}

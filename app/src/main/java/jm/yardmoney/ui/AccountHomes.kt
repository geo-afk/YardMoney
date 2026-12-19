package jm.yardmoney.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/*
 * The home screen of one account that is not everyday money. Every home has the same frame (a hero
 * card in the account's colour answering the question that account is for, a row of actions that
 * fit it, then its sections) and different contents. The sections reuse the account's detail panel
 * and payment schedule, so every figure is worked out in exactly one place.
 */

/** What the hero card says: a label, the one figure that matters, and a line under it. */
internal data class AccountHero(
    val label: String,
    val figure: String,
    val detail: String,
    /** 0–1 for a progress bar under the figure, when the account has one. */
    val progress: Float? = null,
)

/** One button in the home's action row and the route it opens. */
internal data class AccountAction(val label: String, val icon: ImageVector, val route: String)

@Composable
internal fun AccountHome(
    all: FinanceSnapshot,
    view: FinanceSnapshot,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val row = view.ledger.accounts.singleOrNull() ?: return
    val account = row.account
    val family = accountFamily(account.kind)
    val hero = remember(view, all, today) { accountHero(all, view, row, today) }
    val actions = accountActions(all, row, today)
    Page {
        AccountHeroCard(hero, account.kind)
        val perRow = if (LocalDensity.current.fontScale > 1.3f) 2 else 4
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(perRow).forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    line.forEach { action ->
                        HomeAction(
                            action.label,
                            action.icon,
                            accountColor(account.kind),
                            Modifier.weight(1f),
                        ) {
                            open(action.route)
                        }
                    }
                    repeat(perRow - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        when (family) {
            AccountFamily.SAVINGS -> {
                SavingsPlacesCard(all, today, open)
                SavingsFeedsCard(all, account.id, open)
                SavingsDatesCard(all, account.id, today)
                SavingsGoalsCard(all, view, account.id, today, open)
                InterestCard(all, row, today, open)
            }
            AccountFamily.EMERGENCY -> {
                EmergencyRefillCard(all, row, today)
                EmergencyTopUp(all, row, today)
                InterestCard(all, row, today, open)
            }
            AccountFamily.CARD -> {
                AccountTypeDetail(view, row, today, open)
                CardCycleSpending(all, view, row)
            }
            AccountFamily.LOAN -> {
                LoanExtraPayment(all, row, today)
                AccountTypeDetail(view, row, today, open)
            }
            AccountFamily.PARDNA -> {
                PardnaMissedCard(all, row, today, open)
                PardnaPayoutCard(all, row, today, open)
                PardnaBankerCard(all, row)
                PardnaRounds(all, row, today)
                AccountTypeDetail(view, row, today, open)
            }
            AccountFamily.INSURANCE -> {
                AccountTypeDetail(view, row, today, open)
                ClaimsSection(all, account.id, open)
            }
            else -> AccountTypeDetail(view, row, today, open)
        }
        if (family != AccountFamily.SAVINGS && family != AccountFamily.EMERGENCY)
            AccountSchedule(all, account.id, today, open, "Coming up")
        // A savings home is about where the money is; its records stay in Search.
        val recent =
            if (family == AccountFamily.SAVINGS) emptyList()
            else view.ledger.transactions.sortedByDescending { it.date }.take(5)
        if (recent.isNotEmpty()) {
            HomeSectionTitle("Latest", "${view.ledger.transactions.size} records")
            TransactionRows(recent, view) { open("editTx:$it") }
            TextButton(onClick = { open("activity") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("See all records")
            }
        }
    }
}

@Composable
private fun AccountHeroCard(hero: AccountHero, kind: String) {
    val tokens = yardColors()
    val ink = tokens.onAccountContainer(kind)
    Card(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = "${hero.label}: ${hero.figure}. ${hero.detail}"
        },
        shape = MaterialTheme.shapes.extraLarge,
        colors =
            CardDefaults.cardColors(
                containerColor = tokens.accountContainer(kind),
                contentColor = ink,
            ),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(hero.label, style = MaterialTheme.typography.titleMedium)
            Text(
                hero.figure,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.semantics { heading() },
            )
            Text(hero.detail, style = MaterialTheme.typography.bodyMedium)
            hero.progress?.let { progress ->
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    color = tokens.account(kind),
                    trackColor = ink.copy(alpha = .18f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
    }
}

/** The figure each kind of account is for, worked out from its balance and terms. */
internal fun accountHero(
    all: FinanceSnapshot,
    view: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
): AccountHero {
    val account = row.account
    val types = all.accountTypes
    return when (accountFamily(account.kind)) {
        AccountFamily.SAVINGS -> {
            val breakdown = savingsBreakdown(all, today)
            val places = breakdown.places.size
            AccountHero(
                "Total savings",
                Money.format(breakdown.totalMinor),
                "Across $places ${if (places == 1) "place" else "places"}" +
                    if (breakdown.separate.isNotEmpty()) " · emergency fund and pardna kept apart"
                    else "",
            )
        }
        AccountFamily.EMERGENCY -> {
            // Measured against essentials (Needs), since that is what the fund has to carry.
            val essentials = essentialMonthlySpend(all, today)
            val covered = monthsCoveredTenths(row.balanceMinor, essentials)
            val target = emergencyTarget(row, essentials)
            AccountHero(
                "If income stopped, this covers",
                covered?.let { "${it / 10}.${it % 10} months" } ?: Money.format(row.balanceMinor),
                listOfNotNull(
                        Money.format(row.balanceMinor) + " set aside",
                        essentials?.let { "essentials ${Money.format(it)} a month" },
                        target?.let {
                            "target ${Money.format(it)}" +
                                (account.targetMonths?.let { m -> " ($m months)" } ?: "")
                        },
                    )
                    .joinToString(" · "),
                target?.takeIf { it > 0 }?.let { row.balanceMinor.toFloat() / it },
            )
        }
        AccountFamily.CARD -> {
            val owed = owedMinor(row.balanceMinor)
            val credit = types.credit(account.id)?.terms()
            if (credit == null)
                AccountHero(
                    "Owed on the card",
                    Money.format(owed),
                    "Add the card's terms to see its limit and due date.",
                )
            else {
                val statement = CreditCardMath.onDayFrom(jamaicaToday(), credit.statementDay)
                val due = CreditCardMath.onDayFrom(statement, credit.paymentDueDay)
                AccountHero(
                    "Owed on the card",
                    Money.format(owed),
                    "${ChartPercent.of(owed, credit.creditLimitMinor)} of the ${Money.format(credit.creditLimitMinor)} limit · due ${readableDate(due.toString())}",
                    credit.creditLimitMinor.takeIf { it > 0 }?.let { owed.toFloat() / it },
                )
            }
        }
        AccountFamily.LOAN -> {
            val owed = owedMinor(row.balanceMinor)
            val terms = types.loan(account.id)?.terms()
            if (terms == null)
                AccountHero(
                    "Still owed",
                    Money.format(owed),
                    "Add the loan's terms to see its payoff date.",
                )
            else {
                val projection = runCatching { LoanMath.project(owed, terms, today) }.getOrNull()
                val repaid = (terms.principalMinor - owed).coerceAtLeast(0)
                AccountHero(
                    "Still owed",
                    Money.format(owed),
                    "${ChartPercent.of(repaid, terms.principalMinor)} paid off" +
                        (projection?.payoffDate?.let { " · clears ${readableDate(it.toString())}" }
                            ?: ""),
                    terms.principalMinor.takeIf { it > 0 }?.let { repaid.toFloat() / it },
                )
            }
        }
        AccountFamily.PARDNA -> {
            val plan =
                types.pardna(account.id)?.plan()?.takeIf {
                    runCatching { PardnaMath.validate(it) }.isSuccess
                }
            if (plan == null)
                AccountHero(
                    "Thrown in so far",
                    Money.format(row.balanceMinor),
                    "Set up the plan to see when your hand comes.",
                )
            else {
                val progress = PardnaMath.progress(plan, today)
                val draw = progress.nextDrawDate
                AccountHero(
                    if (draw != null) "Your hand comes" else "Thrown in so far",
                    draw?.let { readableDate(it.toString()) } ?: Money.format(row.balanceMinor),
                    (if (draw != null)
                        "You draw ${Money.format(PardnaMath.drawMinor(plan))} · " +
                            "${ChronoUnit.DAYS.between(today, draw)} days away · "
                    else "") +
                        "round ${progress.roundsDue.coerceAtMost(progress.rounds)} of ${progress.rounds}",
                    progress.roundsDue.toFloat() / progress.rounds.coerceAtLeast(1),
                )
            }
        }
        AccountFamily.INVESTMENT,
        AccountFamily.BOND -> {
            val holdings = types.holdings(account.id)
            val value = Money.sum(holdings.map { it.valueMinor })
            val cost = Money.sum(holdings.map { it.costMinor })
            val gain = HoldingGain(cost, value)
            val nextCoupon =
                holdings
                    .mapNotNull { holding ->
                        holding.bondTerms()?.let { terms ->
                            BondMath.nextCouponDate(terms, today)?.let {
                                it to BondMath.couponMinor(terms)
                            }
                        }
                    }
                    .minByOrNull { it.first }
            if (accountFamily(account.kind) == AccountFamily.BOND && nextCoupon != null)
                AccountHero(
                    "Next coupon · ${readableDate(nextCoupon.first.toString())}",
                    Money.format(nextCoupon.second),
                    "Holding worth ${Money.format(value)} · put in ${Money.format(cost)}",
                )
            else
                AccountHero(
                    "Worth now",
                    Money.format(value),
                    if (holdings.isEmpty()) "Add a holding to track what this is worth."
                    else
                        (if (gain.gainMinor >= 0) "Up " else "Down ") +
                            Money.format(kotlin.math.abs(gain.gainMinor)) +
                            (gain.gainBp?.let { " (${kotlin.math.abs(it) / 100.0}%)" } ?: "") +
                            " on ${Money.format(cost)} put in",
                )
        }
        AccountFamily.INSURANCE -> {
            val next = accountScheduleRows(all, account.id, 1).firstOrNull()
            val policies = types.policies(account.id)
            if (next != null)
                AccountHero(
                    "Next premium · ${next.commitment.dueDate?.let(::readableDate) ?: "no date"}",
                    Money.format(next.remainingMinor),
                    "${policies.size} ${if (policies.size == 1) "policy" else "policies"} · " +
                        Money.format(
                            Money.sum(policies.map { PolicyMath.annualPremiumMinor(it.terms()) })
                        ) +
                        " a year",
                )
            else
                AccountHero(
                    "Your cover",
                    "${policies.size} ${if (policies.size == 1) "policy" else "policies"}",
                    if (policies.isEmpty()) "Add a policy to track its premiums and renewal."
                    else "No premium is due yet.",
                )
        }
        AccountFamily.EVERYDAY,
        AccountFamily.CASH ->
            AccountHero(
                accountBalanceLabel(account.kind),
                Money.format(row.balanceMinor),
                accountBalanceNote(account, row.balanceMinor),
            )
    }
}

/** The actions that make sense on this account, in the order they're most often used. */
internal fun accountActions(
    all: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
): List<AccountAction> {
    val id = row.account.id
    val statement = AccountAction("Statement", Icons.Default.Description, "statementImport")
    val nextPayment =
        accountScheduleRows(all, id, 1).firstOrNull()?.let { "pay:${it.commitment.id}" }
    return when (accountFamily(row.account.kind)) {
        AccountFamily.SAVINGS ->
            listOf(
                AccountAction("Put money in", Icons.Default.Savings, "record:DEPOSIT"),
                AccountAction("Take out", Icons.Default.NorthEast, "record:TRANSFER"),
                AccountAction("New goal", Icons.Default.Flag, "goal"),
                statement,
            )
        AccountFamily.EMERGENCY ->
            listOf(
                AccountAction("Top up", Icons.Default.Savings, "record:DEPOSIT"),
                AccountAction("I used some", Icons.Default.NorthEast, "emergencyUse"),
                AccountAction("Target", Icons.Default.TrackChanges, "editAccount:$id"),
                statement,
            )
        AccountFamily.CARD ->
            listOfNotNull(
                AccountAction("Pay card", Icons.Default.CreditScore, "payLiability:$id").takeIf {
                    owedMinor(row.balanceMinor) > 0
                },
                AccountAction("Purchase", Icons.Default.ShoppingCart, "record:EXPENSE"),
                AccountAction("Receipt", Icons.AutoMirrored.Filled.ReceiptLong, "scan"),
                statement,
                AccountAction("Card terms", Icons.AutoMirrored.Filled.Article, "creditTerms:$id"),
            )
        AccountFamily.LOAN ->
            listOfNotNull(
                AccountAction("Repayment", Icons.Default.Payments, "payLiability:$id").takeIf {
                    owedMinor(row.balanceMinor) > 0
                },
                AccountAction("Loan terms", Icons.AutoMirrored.Filled.Article, "loanTerms:$id"),
                AccountAction("Payoff", Icons.AutoMirrored.Filled.TrendingDown, "tab:Payoff"),
            )
        AccountFamily.PARDNA -> {
            val plan =
                all.accountTypes.pardna(id)?.plan()?.takeIf {
                    runCatching { PardnaMath.validate(it) }.isSuccess
                }
            val drawsDue = plan?.let { PardnaMath.progress(it, today).drawsDue } ?: 0
            listOfNotNull(
                AccountAction("Record throw", Icons.Default.MoveToInbox, nextPayment ?: "record:DEPOSIT"),
                AccountAction("I drew my hand", Icons.Default.Redeem, "pardnaDraw:$id").takeIf {
                    drawsDue > 0
                },
                AccountAction("Plan", Icons.AutoMirrored.Filled.Article, "pardnaPlan:$id"),
                AccountAction("Hands", Icons.Default.Groups, "tab:Hands"),
            )
        }
        AccountFamily.INVESTMENT ->
            listOf(
                AccountAction("Contribute", Icons.Default.AddChart, "record:DEPOSIT"),
                AccountAction("Add holding", Icons.Default.Add, "holding:$id"),
                AccountAction("Holdings", Icons.Default.PieChart, "tab:Holdings"),
            )
        AccountFamily.BOND ->
            listOf(
                AccountAction("Coupon in", Icons.Default.SouthWest, "record:INCOME"),
                AccountAction("Add bond", Icons.Default.Add, "holding:$id"),
                AccountAction("Coupons", Icons.Default.CalendarMonth, "tab:Holdings"),
            )
        AccountFamily.INSURANCE ->
            listOf(
                AccountAction("Pay premium", Icons.Default.VerifiedUser, nextPayment ?: "record:EXPENSE"),
                AccountAction("Add policy", Icons.Default.Add, "policy:$id"),
                AccountAction("Policies", Icons.Default.Shield, "tab:Policies"),
            )
        AccountFamily.CASH ->
            listOf(
                AccountAction("Purchase", Icons.Default.ShoppingCart, "record:EXPENSE"),
                AccountAction("Pay a bill", Icons.Default.Receipt, payBillRoute(all, id)),
                AccountAction("Add cash", Icons.Default.AddCard, "addCash"),
                AccountAction("Cash out", Icons.Default.LocalAtm, "cashOut:$id"),
                AccountAction("Statement", Icons.Default.Description, "cashStatement:$id"),
            )
        AccountFamily.EVERYDAY -> listOf(statement)
    }
}

/**
 * Paying a bill from [accountId]: the next one due from it, when there is one, otherwise a new
 * expense filed under Bills.
 */
internal fun payBillRoute(data: FinanceSnapshot, accountId: String) =
    data.ledger.commitments
        .filter {
            it.remainingMinor > 0 &&
                it.commitment.kind == "BILL" &&
                it.commitment.accountId == accountId
        }
        .minByOrNull { it.commitment.dueDate ?: "9999" }
        ?.let { "pay:${it.commitment.id}" } ?: "record:EXPENSE:Bills"

private fun averageMonthlySpend(data: FinanceSnapshot, today: LocalDate) =
    SavingsTargets.averageMonthlySpendMinor(
        data.ledger.transactions
            .filter { it.kind == "EXPENSE" }
            .map { LocalDate.parse(it.date) to it.amountMinor },
        today,
    )

/** How this pay period's savings share is landing, since savings accounts receive it. */
@Composable
private fun SavingsShare(all: FinanceSnapshot, today: LocalDate, open: (String) -> Unit) {
    if (all.ledger.profile == null) return
    val usage = remember(all, today) { budgetUsage(all, today) }
    val share = usage.allocation.getOrNull(2) ?: return
    val moved = usage.used.getOrNull(2) ?: 0
    HomePanel {
        HomeSectionTitle("Your savings share", "This pay period")
        Text(
            if (share <= 0) "Record this period's pay to see how much of it is for saving."
            else "${Money.format(moved)} of ${Money.format(share)} moved into savings.",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (share > 0) {
            LinearProgressIndicator(
                progress = { (moved.toFloat() / share).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            if (moved < share)
                Text(
                    "Move ${Money.format(share - moved)} before payday to stay on plan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
    }
}

/**
 * Saving all told: what this account holds plus the Savings share of this period's pay that is
 * still sitting in each bank account that splits its pay, listed one by one.
 */
@Composable
private fun LinkedSavingsCard(
    all: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val linked = remember(all, row, today) { linkedSavings(all, row, today) }
    HomePanel {
        HomeSectionTitle("Linked savings", Money.format(linked.totalMinor))
        Text(
            "This account and the Savings share of this pay period's income in each bank account " +
                "that splits its pay.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinkedLine(row.account.name, linked.balanceMinor, "In this account")
        if (linked.rows.isEmpty())
            Text(
                "No bank account splits its pay into Needs, Wants and Savings yet. Switch it on in " +
                    "the account's settings to link its savings share here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        // Each bank account's share moves on its own, from that account into this one.
        linked.rows.forEach { bank ->
            LinkedLine(
                bank.account.account.name,
                bank.waitingMinor,
                "${Money.format(bank.shareMinor)} share · ${Money.format(bank.movedMinor)} moved",
            )
            if (bank.waitingMinor > 0)
                TextButton(
                    onClick = {
                        open(
                            "saveFrom:${bank.account.account.id}:${row.account.id}:${bank.waitingMinor}"
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Move ${Money.format(bank.waitingMinor)} from ${bank.account.account.name}")
                }
        }
    }
}

@Composable
private fun LinkedLine(label: String, amount: Long, note: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            Money.format(amount),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * When a hand has come round, or the pardna has finished with money still in it, ask where the
 * payout goes: cash first, then any other account. Choosing one starts the transfer.
 */
@Composable
private fun PardnaPayoutCard(
    all: FinanceSnapshot,
    row: AccountBalance,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val payout = remember(all, row, today) { pardnaPayout(all, row, today) } ?: return
    val destinations = remember(all, row) { payoutDestinations(all, row.account.id) }
    var chosen by remember(destinations) {
        mutableStateOf(destinations.firstOrNull()?.account?.id.orEmpty())
    }
    HomePanel {
        HomeSectionTitle(
            if (payout.finished && payout.handsWaiting == 0) "Your pardna has finished"
            else "Your hand is ready",
            Money.format(payout.amountMinor),
        )
        Text(
            "Move ${Money.format(payout.amountMinor)} to your cash or another account?",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (destinations.isEmpty())
            Text(
                "Add a cash or bank account to move it into.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        else {
            DropdownField(
                "Move it to",
                chosen,
                destinations.associate {
                    it.account.id to "${it.account.name} · ${accountKindLabel(it.account.kind)}"
                },
            ) {
                chosen = it
            }
            Button(
                onClick = { open("pardnaDraw:${row.account.id}:$chosen:${payout.amountMinor}") },
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Move the payout")
            }
        }
    }
}

/** Goals this account holds or has fed, with when each arrives at its current pace. */
@Composable
private fun AccountGoals(
    all: FinanceSnapshot,
    view: FinanceSnapshot,
    accountId: String,
    today: LocalDate,
    open: (String) -> Unit,
) {
    val fed = view.ledger.goals.map { it.goal.id }.toSet()
    val goals = all.ledger.goals.filter { it.goal.accountId == accountId || it.goal.id in fed }
    HomeSectionTitle("Goals paid from here", if (goals.isEmpty()) "None yet" else "${goals.size}")
    if (goals.isEmpty())
        Text(
            "Give this money a job: a goal with a target and a date shows when you'll get there.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    goals.forEach { GoalProgressCard(goalOutlook(all, it, today), open = open) }
}

/** What reaching the emergency target takes each month, at the person's own spending. */
@Composable
private fun EmergencyTopUp(all: FinanceSnapshot, row: AccountBalance, today: LocalDate) {
    val target = emergencyTarget(row, essentialMonthlySpend(all, today)) ?: return
    val left = target - row.balanceMinor
    if (left <= 0) {
        HomePanel {
            Text("Target reached. This fund is full.", style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    HomePanel {
        HomeSectionTitle("To reach your target", Money.format(left) + " to go")
        listOf(3, 6, 12).forEach { months ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Within $months months", style = MaterialTheme.typography.bodyLarge)
                Text(
                    Money.format((left + months - 1) / months) + " a month",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Spending on the card since its statement last closed, by category. */
@Composable
private fun CardCycleSpending(all: FinanceSnapshot, view: FinanceSnapshot, row: AccountBalance) {
    val credit = all.accountTypes.credit(row.account.id)?.terms() ?: return
    val closes = CreditCardMath.onDayFrom(jamaicaToday(), credit.statementDay)
    val opened = closes.minusMonths(1).plusDays(1).toString()
    val spent =
        view.ledger.transactions
            .filter { it.kind == "EXPENSE" && it.date >= opened }
            .groupBy { it.category }
            .mapValues { (_, rows) -> Money.sum(rows.map { it.amountMinor }) }
            .entries
            .sortedByDescending { it.value }
    HomePanel {
        HomeSectionTitle("This cycle", "since ${readableDate(opened)}")
        if (spent.isEmpty())
            Text(
                "Nothing spent on the card this cycle.",
                style = MaterialTheme.typography.bodyMedium,
            )
        spent.take(5).forEach { (category, amount) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(category, style = MaterialTheme.typography.bodyLarge)
                Text(
                    Money.format(amount),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** What paying a little more each time would do to the payoff date and the interest. */
@Composable
private fun LoanExtraPayment(all: FinanceSnapshot, row: AccountBalance, today: LocalDate) {
    val terms = all.accountTypes.loan(row.account.id)?.terms() ?: return
    val owed = owedMinor(row.balanceMinor)
    if (owed <= 0) return
    val extras = listOf(500_000L, 1_000_000L, 2_500_000L)
    var extra by remember { mutableLongStateOf(extras.first()) }
    val base =
        remember(owed, terms, today) {
            runCatching { LoanMath.project(owed, terms, today) }.getOrNull()
        }
    val faster =
        remember(owed, terms, today, extra) {
            runCatching { LoanMath.project(owed, terms, today, extra) }.getOrNull()
        }
    if (base == null || faster == null || !base.clears || !faster.clears) return
    HomePanel {
        HomeSectionTitle("Pay a little more", "each payment")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            extras.forEach { amount ->
                FilterChip(
                    selected = extra == amount,
                    onClick = { extra = amount },
                    label = { Text("+" + Money.format(amount)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        val sooner = base.periods.size - faster.periods.size
        val saved = base.totalInterestMinor - faster.totalInterestMinor
        Text(
            "Clear it ${if (sooner == 1) "1 payment" else "$sooner payments"} sooner" +
                (faster.payoffDate?.let { ", by ${readableDate(it.toString())}," } ?: "") +
                " and save ${Money.format(saved.coerceAtLeast(0))} in interest.",
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** The pardna's rounds as a row of squares: thrown, this one, yours, still to come. */
@Composable
private fun PardnaRounds(all: FinanceSnapshot, row: AccountBalance, today: LocalDate) {
    val plan =
        all.accountTypes.pardna(row.account.id)?.plan()?.takeIf {
            runCatching { PardnaMath.validate(it) }.isSuccess
        } ?: return
    val progress = PardnaMath.progress(plan, today)
    val tokens = yardColors()
    val accent = tokens.account(row.account.kind)
    HomePanel {
        HomeSectionTitle(
            "The rounds",
            "round ${progress.roundsDue.coerceAtMost(progress.rounds)} of ${progress.rounds}",
        )
        val perLine = 8
        (1..progress.rounds).chunked(perLine).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { round ->
                    val yours = round in plan.drawPositions
                    val done = round <= progress.roundsDue
                    Box(
                        Modifier.size(32.dp)
                            .background(
                                when {
                                    yours -> accent
                                    done -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                MaterialTheme.shapes.extraSmall,
                            )
                            .semantics {
                                contentDescription =
                                    "Round $round" +
                                        (if (yours) ", your hand" else "") +
                                        if (done) ", come round" else ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$round",
                            style = MaterialTheme.typography.labelMedium,
                            color =
                                when {
                                    yours -> tokens.onHue(accountKindHue(row.account.kind))
                                    done -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        Text(
            "Filled: rounds come round. Your colour: your hand.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A whole-number percentage of one amount in another, as the hero lines say it. */
private object ChartPercent {
    fun of(part: Long, whole: Long): String =
        if (whole <= 0) "0%" else "${(part.toDouble() / whole * 100).toInt()}%"
}

package jm.yardmoney.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.Money
import jm.yardmoney.core.PardnaMath
import jm.yardmoney.core.owedMinor
import jm.yardmoney.data.*

/*
 * "Record": the one place a new record starts. What it offers depends on the account in view, so a
 * loan offers a repayment rather than income and a pardna offers a throw rather than an expense.
 * Each choice opens a screen made for it; they all save through the same record engine.
 */

/** One thing that can be recorded, grouped under a heading, and the route that opens it. */
internal data class RecordChoice(
    val label: String,
    val detail: String,
    val icon: ImageVector,
    val route: String,
    val group: String = "",
)

internal fun recordChoices(
    data: FinanceSnapshot,
    scope: String?,
    today: LocalDate,
): List<RecordChoice> {
    val row = scope?.let { id -> data.ledger.accounts.find { it.account.id == id } }
    val kind = row?.account?.kind
    val id = row?.account?.id.orEmpty()
    val paper = "From paper"
    val out = "Money out"
    val moving = "Money in and moving"
    val fixes = moving
    val receipt =
        RecordChoice(
            "Receipt",
            "One purchase, item by item",
            Icons.AutoMirrored.Filled.ReceiptLong,
            "scan",
            paper,
        )
    val statement =
        RecordChoice(
            "Bank statement",
            "Many records at once, checked against the balance",
            Icons.Default.Description,
            "statementImport",
            paper,
        )
    val fixBalance =
        RecordChoice(
            "Fix balance",
            if (kind == "CASH") "Match what you count" else "Match what the bank says",
            Icons.Default.Balance,
            "record:ADJUSTMENT",
            fixes,
        )
    val refund =
        RecordChoice(
            "Refund",
            "Money back on a purchase",
            Icons.AutoMirrored.Filled.Undo,
            "record:REFUND",
            fixes,
        )
    val nextPayment =
        row?.let { accountScheduleRows(data, it.account.id, 1).firstOrNull() }
            ?.let { "pay:${it.commitment.id}" }
    return when (kind?.let(::accountFamily) ?: AccountFamily.EVERYDAY) {
        // Cash takes in money two ways (see Add cash) and only counts pay as Income when pay is set
        // to land in it.
        AccountFamily.CASH ->
            listOfNotNull(
                RecordChoice(
                    "Expense",
                    "Money spent",
                    Icons.Default.NorthEast,
                    "record:EXPENSE",
                    out,
                ),
                RecordChoice(
                    "Pay a bill",
                    "The next bill due from this cash",
                    Icons.Default.Receipt,
                    payBillRoute(data, id),
                    out,
                ),
                RecordChoice(
                    "Add cash",
                    "From your bank, or cash you were given",
                    Icons.Default.AddCard,
                    "addCash",
                    moving,
                ),
                RecordChoice(
                        "Income",
                        "Pay that lands in this cash",
                        Icons.Default.SouthWest,
                        "record:INCOME",
                        moving,
                    )
                    .takeIf { data.ledger.profile?.incomeAccountId == id },
                RecordChoice(
                    "Move money",
                    "Between your accounts",
                    Icons.Default.SwapHoriz,
                    "record:TRANSFER",
                    moving,
                ),
                receipt,
                refund,
                fixBalance,
            )
        AccountFamily.EVERYDAY ->
            listOfNotNull(
                RecordChoice(
                    "Expense",
                    "Money spent",
                    Icons.Default.NorthEast,
                    "record:EXPENSE",
                    out,
                ),
                RecordChoice(
                    "Income",
                    "Pay, side money, gifts",
                    Icons.Default.SouthWest,
                    "record:INCOME",
                    moving,
                ),
                RecordChoice(
                    "Move money",
                    "Between your accounts",
                    Icons.Default.SwapHoriz,
                    "record:TRANSFER",
                    moving,
                ),
                RecordChoice(
                    "Cash out",
                    "ATM or cash back",
                    Icons.Default.LocalAtm,
                    "cashOut",
                    out,
                ),
                // The next bill this account pays, when one is waiting.
                row?.let { payBillRoute(data, id) }
                    ?.takeIf { it.startsWith("pay:") }
                    ?.let { RecordChoice("Pay a bill", "The next bill due from here", Icons.Default.Receipt, it, out) },
                receipt,
                statement,
                refund,
                fixBalance,
            )
        AccountFamily.CARD ->
            listOfNotNull(
                RecordChoice(
                    "Card purchase",
                    "Spending on the card",
                    Icons.Default.ShoppingCart,
                    "record:EXPENSE",
                ),
                RecordChoice(
                        "Pay the card",
                        "From an everyday account",
                        Icons.Default.CreditScore,
                        "payLiability:$id",
                    )
                    .takeIf { owedMinor(row!!.balanceMinor) > 0 },
                RecordChoice(
                    "Refund to card",
                    "Linked to the purchase",
                    Icons.AutoMirrored.Filled.Undo,
                    "record:REFUND",
                ),
                RecordChoice(
                    "Interest or fee",
                    "Charged by the bank",
                    Icons.Default.Percent,
                    "record:EXPENSE:Interest and fees",
                ),
                receipt,
                statement,
                fixBalance,
            )
        AccountFamily.LOAN ->
            listOf(
                RecordChoice(
                    "Repayment",
                    "Split into interest and principal",
                    Icons.Default.Payments,
                    "payLiability:$id",
                ),
                RecordChoice(
                    "Fee or charge",
                    "Added to what you owe",
                    Icons.Default.Percent,
                    "record:EXPENSE",
                ),
                fixBalance,
            )
        AccountFamily.PARDNA -> {
            val drawsDue =
                data.accountTypes
                    .pardna(id)
                    ?.plan()
                    ?.takeIf { runCatching { PardnaMath.validate(it) }.isSuccess }
                    ?.let { PardnaMath.progress(it, today).drawsDue } ?: 0
            listOfNotNull(
                RecordChoice(
                    "Throw",
                    "This round's hand money",
                    Icons.Default.MoveToInbox,
                    nextPayment ?: "record:DEPOSIT",
                ),
                RecordChoice(
                        "Draw my hand",
                        "The pool comes to you",
                        Icons.Default.Redeem,
                        "pardnaDraw:$id",
                    )
                    .takeIf { drawsDue > 0 },
            )
        }
        // A correction to the balance lives in the account's settings, not among everyday records.
        AccountFamily.SAVINGS ->
            listOf(
                RecordChoice(
                    "Put money in",
                    "From an everyday account",
                    Icons.Default.Savings,
                    "record:DEPOSIT",
                ),
                RecordChoice(
                    "Take out",
                    "Back to everyday money",
                    Icons.Default.NorthEast,
                    "record:TRANSFER",
                ),
                RecordChoice(
                    "Interest",
                    "Paid by the bank",
                    Icons.Default.Percent,
                    "record:INCOME",
                ),
                RecordChoice("New goal", "Something to save toward", Icons.Default.Flag, "goal"),
            )
        AccountFamily.EMERGENCY ->
            listOf(
                RecordChoice(
                    "Top up",
                    "From an everyday account",
                    Icons.Default.Savings,
                    "record:DEPOSIT",
                ),
                RecordChoice(
                    "Used for an emergency",
                    "Money taken out, and why",
                    Icons.Default.NorthEast,
                    "emergencyUse",
                ),
            )
        AccountFamily.INVESTMENT ->
            listOf(
                RecordChoice("Contribute", "Money put in", Icons.Default.AddChart, "record:DEPOSIT"),
                RecordChoice(
                    "Dividend",
                    "Paid out to you",
                    Icons.Default.SouthWest,
                    "record:INCOME",
                ),
                RecordChoice(
                    "Add a holding",
                    "A fund, share or note",
                    Icons.Default.Add,
                    "holding:$id",
                ),
                fixBalance.copy(label = "Update value", detail = "What it is worth today"),
            )
        AccountFamily.BOND ->
            listOf(
                RecordChoice(
                    "Coupon received",
                    "Interest the bond paid",
                    Icons.Default.SouthWest,
                    "record:INCOME",
                ),
                RecordChoice(
                    "Add a bond",
                    "Face value, coupon, maturity",
                    Icons.Default.Add,
                    "holding:$id",
                ),
                fixBalance,
            )
        AccountFamily.INSURANCE ->
            listOf(
                RecordChoice(
                    "Pay premium",
                    "Keeps the cover going",
                    Icons.Default.VerifiedUser,
                    nextPayment ?: "record:EXPENSE",
                ),
                RecordChoice(
                    "File a claim",
                    "Track it until the insurer pays",
                    Icons.Default.SouthWest,
                    "fileClaim:$id",
                ),
                RecordChoice(
                    "Add a policy",
                    "Premium, renewal, cover",
                    Icons.Default.Add,
                    "policy:$id",
                ),
            )
    }
}


/** The heading over a group of choices; unnamed groups take a name that fits the account. */
private fun groupTitle(group: String, kind: String?): String =
    group.ifEmpty {
        when (kind?.let(::accountFamily)) {
            AccountFamily.CARD -> "On the card"
            AccountFamily.LOAN -> "The loan"
            AccountFamily.PARDNA -> "Your hand"
            AccountFamily.SAVINGS,
            AccountFamily.EMERGENCY -> "Money in and out"
            AccountFamily.INVESTMENT,
            AccountFamily.BOND -> "Your holdings"
            AccountFamily.INSURANCE -> "Your cover"
            else -> "More"
        }
    }

/** The colour a choice's icon carries: what it does to money, else the account's own colour. */
@Composable
private fun choiceColor(choice: RecordChoice, accent: Color): Color {
    val tokens = yardColors()
    return when {
        choice.route == "record:INCOME" || choice.route == "record:REFUND" -> tokens.moneyIn
        choice.route == "record:ADJUSTMENT" -> MaterialTheme.colorScheme.onSurfaceVariant
        choice.route.startsWith("record:EXPENSE:Interest") -> tokens.overdue
        choice.route.startsWith("pay:") || choice.label == "Pay a bill" -> tokens.warning
        choice.route.startsWith("pardnaDraw:") -> tokens.moneyIn
        else -> accent
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RecordSheet(
    data: FinanceSnapshot,
    scope: String?,
    today: LocalDate,
    close: () -> Unit,
    /** Changes the account the app (and so this sheet) is about; null means All accounts. */
    switchAccount: ((String?) -> Unit)? = null,
    open: (String) -> Unit,
) {
    val summary = remember(data, scope, today) { recordSummary(data, scope, today) }
    val tokens = yardColors()
    val kind = summary.kind
    val accent = kind?.let { tokens.account(it) } ?: MaterialTheme.colorScheme.primary
    val onAccent =
        kind?.let { tokens.onHue(accountKindHue(it)) } ?: MaterialTheme.colorScheme.onPrimary
    val container = kind?.let { tokens.accountContainer(it) } ?: MaterialTheme.colorScheme.primaryContainer
    val onContainer =
        kind?.let { tokens.onAccountContainer(it) } ?: MaterialTheme.colorScheme.onPrimaryContainer
    val gap = LocalLayoutSpacing.current
    fun choose(route: String) {
        close()
        open(route)
    }
    ModalBottomSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("record-sheet"),
            verticalArrangement = Arrangement.spacedBy(gap * .7f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Record",
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (switchAccount != null) AccountSwitch(data, scope, switchAccount)
            }
            // The account this record will land on, live: what it holds or owes and what is next.
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = container,
                contentColor = onContainer,
                modifier =
                    Modifier.fillMaxWidth().testTag("record-account-card").semantics(
                        mergeDescendants = true
                    ) {},
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(shape = CircleShape, color = accent, contentColor = onAccent) {
                            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                Icon(
                                    kind?.let(::accountKindIcon) ?: Icons.Default.Wallet,
                                    null,
                                    Modifier.size(22.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                summary.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                summary.kindLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = onContainer.copy(alpha = .8f),
                            )
                        }
                    }
                    Column {
                        Text(summary.figureLabel, style = MaterialTheme.typography.labelMedium)
                        Text(
                            summary.figure,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    summary.meter?.let { fraction ->
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = accent,
                            trackColor = onContainer.copy(alpha = .16f),
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                    }
                    summary.meterLabel?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    summary.rounds?.let { RoundDotsRow(it, accent, tokens.moneyIn, onContainer) }
                    if (summary.facts.isNotEmpty())
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            summary.facts.forEach { fact ->
                                val color =
                                    when (fact.tone) {
                                        FactTone.GOOD -> tokens.moneyIn
                                        FactTone.WARN -> tokens.warning
                                        FactTone.PLAIN -> MaterialTheme.colorScheme.onSurface
                                    }
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Text(
                                        fact.text,
                                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = color,
                                    )
                                }
                            }
                        }
                }
            }
            // The record most likely wanted next, filled in the account's colour.
            summary.suggested?.let { top ->
                Button(
                    onClick = { choose(top.route) },
                    enabled = !LocalSaving.current,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("record-suggested"),
                    shape = MaterialTheme.shapes.large,
                    colors =
                        ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Icon(top.icon, null)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(top.label, style = MaterialTheme.typography.titleMedium)
                        if (summary.suggestedDetail.isNotBlank())
                            Text(summary.suggestedDetail, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
            val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
            summary.others
                .groupBy { it.group }
                .forEach { (group, items) ->
                    Text(
                        groupTitle(group, kind),
                        Modifier.padding(top = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    items.chunked(columns).forEach { line ->
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            line.forEach { choice ->
                                ChoiceTile(
                                    choice,
                                    choiceColor(choice, accent),
                                    Modifier.weight(1f).fillMaxHeight(),
                                ) {
                                    choose(choice.route)
                                }
                            }
                            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
        }
    }
}

@Composable
private fun ChoiceTile(choice: RecordChoice, color: Color, modifier: Modifier, click: () -> Unit) {
    Surface(
        onClick = click,
        enabled = !LocalSaving.current,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.heightIn(min = 72.dp).testTag("record-choice ${choice.label}"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(choice.icon, null, tint = color)
            Text(choice.label, style = MaterialTheme.typography.titleSmall)
            Text(
                choice.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A pardna's rounds: come round in the account colour, your hand in money-in green. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoundDotsRow(dots: RoundDots, done: Color, yours: Color, ink: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.semantics(mergeDescendants = true) {},
        ) {
            (1..dots.rounds.coerceAtMost(60)).forEach { round ->
                val mine = round in dots.yours
                Box(
                    Modifier.size(if (mine) 14.dp else 12.dp)
                        .background(
                            when {
                                mine -> yours
                                round <= dots.done -> done
                                else -> ink.copy(alpha = .18f)
                            },
                            CircleShape,
                        )
                )
            }
        }
        Text(dots.label, style = MaterialTheme.typography.bodySmall)
    }
}

/** "Switch account" in the sheet's header: every account, grouped as the Accounts page does. */
@Composable
private fun AccountSwitch(data: FinanceSnapshot, scope: String?, select: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Switch account")
            Icon(Icons.Default.ExpandMore, null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("All accounts") },
                leadingIcon = { Icon(Icons.Default.Wallet, null) },
                trailingIcon = { if (scope == null) Icon(Icons.Default.Check, "Selected") },
                onClick = {
                    open = false
                    select(null)
                },
            )
            data.ledger.accounts.forEach { row ->
                DropdownMenuItem(
                    text = { Text(row.account.name) },
                    leadingIcon = {
                        Icon(accountKindIcon(row.account.kind), null, tint = accountColor(row.account.kind))
                    },
                    trailingIcon = {
                        if (scope == row.account.id) Icon(Icons.Default.Check, "Selected")
                        else
                            Text(
                                Money.format(accountDisplayMinor(row.account.kind, row.balanceMinor)),
                                style = MaterialTheme.typography.labelMedium,
                            )
                    },
                    onClick = {
                        open = false
                        select(row.account.id)
                    },
                )
            }
        }
    }
}

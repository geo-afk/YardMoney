package jm.yardmoney.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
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
    val fixes = "Fix-ups"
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
                RecordChoice("Expense", "Money spent", Icons.Default.NorthEast, "record:EXPENSE"),
                RecordChoice(
                    "Pay a bill",
                    "The next bill due from this cash",
                    Icons.Default.Receipt,
                    payBillRoute(data, id),
                ),
                RecordChoice(
                    "Add cash",
                    "From your bank, or cash you were given",
                    Icons.Default.AddCard,
                    "addCash",
                ),
                RecordChoice(
                        "Income",
                        "Pay that lands in this cash",
                        Icons.Default.SouthWest,
                        "record:INCOME",
                    )
                    .takeIf { data.ledger.profile?.incomeAccountId == id },
                RecordChoice(
                    "Move money",
                    "Between your accounts",
                    Icons.Default.SwapHoriz,
                    "record:TRANSFER",
                ),
                receipt,
                refund,
                fixBalance,
            )
        AccountFamily.EVERYDAY ->
            listOf(
                RecordChoice("Expense", "Money spent", Icons.Default.NorthEast, "record:EXPENSE"),
                RecordChoice(
                    "Income",
                    "Pay, side money, gifts",
                    Icons.Default.SouthWest,
                    "record:INCOME",
                ),
                RecordChoice(
                    "Move money",
                    "Between your accounts",
                    Icons.Default.SwapHoriz,
                    "record:TRANSFER",
                ),
                RecordChoice("Cash out", "ATM or cash back", Icons.Default.LocalAtm, "cashOut"),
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
                RecordChoice(
                    "Income",
                    "Money paid into the pardna",
                    Icons.Default.SouthWest,
                    "record:INCOME",
                ),
                RecordChoice(
                    "Refund",
                    "Money the banker gave back",
                    Icons.AutoMirrored.Filled.Undo,
                    "record:REFUND",
                    fixes,
                ),
                RecordChoice(
                    "Expense",
                    "A fee or cost taken from the pardna",
                    Icons.Default.NorthEast,
                    "record:EXPENSE",
                    fixes,
                ),
                fixBalance,
            )
        }
        AccountFamily.SAVINGS,
        AccountFamily.EMERGENCY ->
            listOf(
                RecordChoice(
                    "Put money in",
                    "From an everyday account",
                    Icons.Default.Savings,
                    "record:DEPOSIT",
                ),
                RecordChoice(
                    "Take money out",
                    "Back to everyday money",
                    Icons.Default.NorthEast,
                    "record:TRANSFER",
                ),
                RecordChoice(
                    "Interest earned",
                    "Paid by the bank",
                    Icons.Default.Percent,
                    "record:INCOME",
                ),
                statement,
                fixBalance,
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
                fixBalance,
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
                    "Claim payout",
                    "Money the insurer paid",
                    Icons.Default.SouthWest,
                    "record:INCOME",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordSheet(
    data: FinanceSnapshot,
    scope: String?,
    today: LocalDate,
    close: () -> Unit,
    open: (String) -> Unit,
) {
    val row = scope?.let { id -> data.ledger.accounts.find { it.account.id == id } }
    val choices = remember(data, scope, today) { recordChoices(data, scope, today) }
    ModalBottomSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Record",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = PlanDisplayFont,
                fontWeight = FontWeight.Bold,
            )
            Text(
                row?.let { "On ${it.account.name}" } ?: "Pick what happened",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            choices
                .groupBy { it.group }
                .forEach { (group, items) ->
                    if (group.isNotEmpty())
                        Text(
                            group,
                            Modifier.padding(top = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    items.forEach { choice ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier =
                                Modifier.fillMaxWidth().clickable(role = Role.Button) {
                                    close()
                                    open(choice.route)
                                },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    .heightIn(min = 40.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    choice.icon,
                                    null,
                                    tint =
                                        row?.let { accountAccent(it.account.kind) }
                                            ?: MaterialTheme.colorScheme.primary,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(choice.label, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        choice.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }
}

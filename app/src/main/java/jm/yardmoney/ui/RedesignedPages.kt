package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.Money
import jm.yardmoney.data.*

@Composable
internal fun AccountTile(row: AccountBalance, modifier: Modifier = Modifier, open: () -> Unit) {
    val color = identityColor(accountIdentity(row.account))
    Card(
        onClick = open,
        modifier = modifier,
        shape = YardShape.card,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = .10f)),
    ) {
        Column(
            Modifier.padding(YardSpace.xl),
            verticalArrangement = Arrangement.spacedBy(YardSpace.md),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YardSpace.sm),
            ) {
                IdentityBadge(accountIdentity(row.account))
                Text(
                    row.account.name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                Icon(Icons.Default.ChevronRight, null)
            }
            Text(
                Money.format(row.balanceMinor).replace(",", ",\u200B"),
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (row.account.included) "Included in safe to spend" else "Protected money",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionRows(
    records: List<MoneyTransaction>,
    data: FinanceSnapshot,
    edit: (String) -> Unit,
) {
    var shown by rememberSaveable { mutableIntStateOf(30) }
    val accountsByTransaction =
        remember(data.accountEntries, data.ledger.accounts) {
            transactionAccounts(data.accountEntries, data.ledger.accounts)
        }
    records.take(shown).forEach { tx ->
        key(tx.id) {
            Card(
                onClick = { edit(tx.id) },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
            ) {
                Row(
                    Modifier.padding(YardSpace.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(YardSpace.md),
                ) {
                    IdentityBadge(
                        categoryIdentity(if (tx.kind == "TRANSFER") "Transfer" else tx.category)
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            tx.description.ifBlank { tx.category },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            tx.date +
                                " · " +
                                when (tx.kind) {
                                    "EXPENSE" -> "Expense"
                                    "INCOME" -> "Income"
                                    "TRANSFER" -> "Transfer"
                                    "REFUND" -> "Refund"
                                    "ADJUSTMENT" -> "Balance adjustment"
                                    else -> tx.kind.lowercase().replaceFirstChar { it.titlecase() }
                                } +
                                " · " +
                                tx.category,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            accountsByTransaction[tx.id].orEmpty().forEach { row ->
                                val identity = accountIdentity(row.account)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        identity.icon,
                                        null,
                                        Modifier.size(16.dp),
                                        tint = identityColor(identity),
                                    )
                                    Text(
                                        row.account.name,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                        Text(
                            (if (tx.kind == "EXPENSE") "−"
                            else if (tx.kind in listOf("INCOME", "REFUND")) "+" else "") +
                                Money.format(tx.amountMinor).replace(",", ",\u200B"),
                            style =
                                MaterialTheme.typography.titleLarge.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                            color =
                                if (tx.kind in listOf("INCOME", "REFUND"))
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        Icons.Default.ChevronRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (records.size > shown)
        TextButton(onClick = { shown += 30 }, modifier = Modifier.fillMaxWidth()) {
            Text("Show more records")
        }
}

@Composable
internal fun AccountsPage(
    data: FinanceSnapshot,
    today: LocalDate,
    scope: String?,
    open: (String) -> Unit,
    select: (String?) -> Unit,
) {
    Page {
        SectionHeading(
            if (scope == null) "All your money" else data.ledger.accounts.first().account.name,
            subtitle =
                if (scope == null) "One place for every account."
                else "Balance, movement and activity for this account.",
            action = {
                TextButton(onClick = { open("account") }) { Text("Add account") }
            },
        )
        MoneyCard {
            Text(
                if (scope == null) "Combined balance" else "Account balance",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                Money.format(Money.sum(data.ledger.accounts.map { it.balanceMinor })),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            InfoNote(
                if (scope == null)
                    "Includes protected accounts. Safe to spend excludes protected money."
                else if (data.ledger.accounts.first().account.included) "Included in safe to spend"
                else "Protected from everyday spending"
            )
        }
        if (scope != null)
            TextButton(onClick = { select(null) }) {
                Icon(Icons.Default.Wallet, null)
                Spacer(Modifier.width(8.dp))
                Text("Combine all accounts")
            }
        data.ledger.accounts.forEach { row ->
            AccountTile(row, Modifier.fillMaxWidth()) { select(row.account.id) }
            TextButton(onClick = { open("editAccount:" + row.account.id) }) {
                Icon(Icons.Default.Tune, null)
                Spacer(Modifier.width(8.dp))
                Text("Manage " + row.account.name)
            }
        }
        FinancialCharts(data, today)
        SectionHeading("Account activity")
        if (data.ledger.transactions.isEmpty())
            EmptyState(
                "A fresh start",
                "Record a transaction in this account to see its history.",
                icon = Icons.Default.AccountBalanceWallet,
            )
        TransactionRows(data.ledger.transactions, data) { open("editTx:$it") }
    }
}

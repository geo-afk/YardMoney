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
internal fun AccountTile(
    row: AccountBalance,
    modifier: Modifier = Modifier,
    /** What the figure is called; give the snapshot-aware label where the account's terms are known. */
    balanceLabel: String = accountBalanceLabel(row.account.kind),
    open: () -> Unit,
) {
    val color = identityColor(accountIdentity(row.account))
    val kind = row.account.kind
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
                Column(Modifier.weight(1f)) {
                    Text(row.account.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        accountKindLabel(kind),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Default.ChevronRight, null)
            }
            // The figure is labelled, because what a balance means depends on the kind: a card's
            // is what is owed, a pardna's is what has been thrown in.
            Text(
                balanceLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                Money.format(accountDisplayMinor(kind, row.balanceMinor))
                    .replace(",", ",\u200B"),
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
            )
            Text(
                accountBalanceNote(row.account, row.balanceMinor),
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
        val one = data.ledger.accounts.singleOrNull().takeIf { scope != null }
        val totals = remember(data.ledger.accounts) { accountTotals(data.ledger.accounts) }
        MoneyCard {
            Text(
                if (one == null) "What you hold, less what you owe"
                else accountBalanceLabel(one.account, data),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                Money.format(
                    if (one == null) totals.netMinor
                    else accountDisplayMinor(one.account.kind, one.balanceMinor)
                ),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            if (one == null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(YardSpace.lg),
                ) {
                    listOf("Held" to totals.heldMinor, "Owed" to totals.owedMinor).forEach {
                        (label, amount) ->
                        Column(Modifier.weight(1f)) {
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                Money.format(amount),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                InfoNote(
                    "Everything you hold, cash and protected money alike, less what is owed on " +
                        "cards and loans. Safe to spend counts only unprotected money."
                )
            } else InfoNote(accountBalanceNote(one.account, one.balanceMinor))
        }
        if (scope != null)
            TextButton(onClick = { select(null) }) {
                Icon(Icons.Default.Wallet, null)
                Spacer(Modifier.width(8.dp))
                Text("Combine all accounts")
            }
        if (one != null) AccountTypeDetail(data, one, today, open)
        // Like sits with like, so a loan is never read as money you hold.
        AccountGroup.entries.forEach { group ->
            val rows = data.ledger.accounts.filter { accountGroup(it.account.kind) == group }
            if (rows.isEmpty()) return@forEach
            if (one == null)
                SectionHeading(
                    group.title,
                    subtitle = group.detail,
                    action = {
                        Text(
                            Money.format(
                                Money.sum(
                                    rows.map {
                                        accountDisplayMinor(it.account.kind, it.balanceMinor)
                                    }
                                )
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                )
            rows.forEach { row ->
                AccountTile(row, Modifier.fillMaxWidth(), accountBalanceLabel(row.account, data)) {
                    select(row.account.id)
                }
                TextButton(onClick = { open("editAccount:" + row.account.id) }) {
                    Icon(Icons.Default.Tune, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Manage " + row.account.name)
                }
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

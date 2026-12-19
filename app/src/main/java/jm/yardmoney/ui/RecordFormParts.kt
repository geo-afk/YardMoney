package jm.yardmoney.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.core.BudgetSplit
import jm.yardmoney.core.Money
import jm.yardmoney.data.*

/*
 * The pieces every record form is built from, so each kind of record looks like itself (its own
 * colour, its own question) while all of them read the same way: who it is on, how much, what it
 * does, then one line saying where things stand after it is saved.
 */

/** The icon a kind of record carries in its header. */
internal fun recordTypeIcon(kind: String): ImageVector =
    when (kind) {
        "INCOME" -> Icons.Default.SouthWest
        "TRANSFER" -> Icons.Default.SwapHoriz
        "REFUND" -> Icons.AutoMirrored.Filled.Undo
        "ADJUSTMENT" -> Icons.Default.Balance
        "REPAYMENT" -> Icons.Default.Payments
        else -> Icons.Default.NorthEast
    }

/** The question the amount answers, in the words of the record. */
internal fun amountQuestion(kind: String): String =
    when (kind) {
        "INCOME" -> "How much came in?"
        "TRANSFER" -> "How much are you moving?"
        "REFUND" -> "How much came back?"
        "ADJUSTMENT" -> "How much is it off by?"
        "REPAYMENT" -> "How much are you paying?"
        else -> "How much did you spend?"
    }

/**
 * The top of a record form: tinted in the record's colour, with the type and the account it is on,
 * the question, the amount large and centred, and one line under it.
 */
@Composable
internal fun RecordAmountHeader(
    kind: String,
    typeLabel: String,
    accountName: String?,
    accountKind: String?,
    amount: String,
    subline: String?,
    label: String = "Amount (J$)",
    change: (String) -> Unit,
) {
    val tokens = yardColors()
    val color = tokens.recordType(kind)
    val container = tokens.recordTypeContainer(kind)
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().testTag("record-header $kind"),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(shape = CircleShape, color = color) {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            recordTypeIcon(kind),
                            null,
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.surface,
                        )
                    }
                }
                Text(typeLabel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (accountName != null)
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (accountKind != null)
                                Box(
                                    Modifier.size(10.dp)
                                        .background(tokens.account(accountKind), CircleShape)
                                )
                            Text(
                                accountName,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
            }
            MoneyField(label, amount, prominent = true, question = amountQuestion(kind)) {
                change(it)
            }
            if (!subline.isNullOrBlank())
                Text(
                    subline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
        }
    }
}

/** Needs, Wants and Savings as three buttons, each in its group's colour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetGroupButtons(bucket: String, change: (String) -> Unit) {
    val tokens = yardColors()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Budget group", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            budgetGroups.forEachIndexed { i, group ->
                val color = tokens.groups[i]
                SegmentedButton(
                    selected = bucket == group,
                    onClick = { change(group) },
                    enabled = !LocalSaving.current,
                    shape = SegmentedButtonDefaults.itemShape(i, budgetGroups.size),
                    colors =
                        SegmentedButtonDefaults.colors(
                            activeContainerColor = color.copy(alpha = .22f),
                            activeContentColor = MaterialTheme.colorScheme.onSurface,
                            activeBorderColor = color,
                        ),
                    icon = {
                        Box(Modifier.size(10.dp).background(color, CircleShape))
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("bucket $group"),
                ) {
                    Text(groupLabel(group), maxLines = 1)
                }
            }
        }
    }
}

internal fun groupLabel(group: String) =
    when (group) {
        "NEEDS" -> "Needs"
        "WANTS" -> "Wants"
        else -> "Savings"
    }

/** A few likely choices as chips, with More… opening the full list underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChoiceChips(
    title: String,
    selected: String,
    options: List<String>,
    change: (String) -> Unit,
    more: (@Composable () -> Unit)? = null,
) {
    var showMore by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { change(option) },
                    enabled = !LocalSaving.current,
                    label = { Text(option) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            if (more != null)
                FilterChip(
                    selected = showMore,
                    onClick = { showMore = !showMore },
                    enabled = !LocalSaving.current,
                    label = { Text("More…") },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
        }
        if (showMore && more != null) more()
    }
}

/** Shares of one amount drawn as one bar, with each part named and sized beneath it. */
@Composable
internal fun ShareBar(parts: List<Triple<String, Long, Color>>, modifier: Modifier = Modifier) {
    val total = parts.sumOf { it.second.coerceAtLeast(0) }
    if (total <= 0) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .height(10.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .semantics {
                    contentDescription =
                        parts.joinToString { "${it.first} ${Money.format(it.second)}" }
                }
        ) {
            parts
                .filter { it.second > 0 }
                .forEach { (_, value, color) ->
                    Box(Modifier.weight(value.toFloat()).fillMaxHeight().background(color))
                }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            parts.forEach { (name, value, color) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(Modifier.size(8.dp).background(color, CircleShape))
                    Text(
                        "$name ${Money.format(value)}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

/** One account in a move: which one, and its balance before and after. */
@Composable
internal fun MoveAccountRow(
    label: String,
    selected: String,
    options: List<IdentityOption>,
    beforeAfter: String?,
    change: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        IdentityPicker(label, selected, options) { change(it) }
        if (beforeAfter != null)
            Text(
                beforeAfter,
                Modifier.testTag("$label balance"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
    }
}

/** "J$100.00 → J$90.00" for an account, as it reads (owed for a loan or card). */
internal fun beforeAfter(row: AccountBalance, deltaMinor: Long): String {
    val kind = row.account.kind
    val before = accountDisplayMinor(kind, row.balanceMinor)
    val after = accountDisplayMinor(kind, row.balanceMinor + deltaMinor)
    return "${Money.format(before)} → ${Money.format(after)}" +
        if (isLiabilityKind(kind)) " owed" else ""
}

/**
 * The one line pinned above Save: where the budget group, the account or the debt stands once this
 * record is saved. Null until there is an amount to work from.
 */
internal fun afterThisLine(
    data: FinanceSnapshot,
    today: LocalDate,
    kind: String,
    amount: String,
    accountId: String,
    destinationId: String,
    bucket: String,
): String? {
    val minor =
        runCatching { if (kind == "ADJUSTMENT") Money.parse(amount, true) else Money.positive(amount) }
            .getOrNull() ?: return null
    val account = data.ledger.accounts.find { it.account.id == accountId } ?: return null
    val name = account.account.name
    val profile = data.ledger.profile
    fun groupLeft(delta: Long): String? {
        if (profile == null) return null
        val usage = runCatching { budgetUsage(data, today) }.getOrNull() ?: return null
        val i = budgetGroups.indexOf(bucket).takeIf { it >= 0 } ?: return null
        val left = usage.allocation[i] - usage.used[i] - delta
        return if (left >= 0) "${groupLabel(bucket)} ${Money.format(left)} left"
        else "${groupLabel(bucket)} ${Money.format(-left)} over"
    }
    return when (kind) {
        "EXPENSE" ->
            listOfNotNull(
                    groupLeft(minor),
                    if (isLiabilityKind(account.account.kind))
                        "$name ${Money.format(owedAfter(account, -minor))} owed"
                    else "$name ${Money.format(account.balanceMinor - minor)}",
                )
                .joinToString(" · ")
        "REFUND" ->
            listOfNotNull(groupLeft(-minor), "$name ${Money.format(account.balanceMinor + minor)}")
                .joinToString(" · ")
        "INCOME" -> {
            val split =
                if (profile != null && account.account.id in budgetAccountIds(data))
                    BudgetSplit(profile.needsBp, profile.wantsBp, profile.savingsBp).allocate(minor)
                else null
            listOfNotNull(
                    "$name ${Money.format(account.balanceMinor + minor)}",
                    split?.let { "${Money.format(it[0] + it[1])} to spend" },
                )
                .joinToString(" · ")
        }
        "TRANSFER" -> {
            val to = data.ledger.accounts.find { it.account.id == destinationId }
            listOfNotNull(
                    "$name ${Money.format(account.balanceMinor - minor)}",
                    to?.let {
                        if (isLiabilityKind(it.account.kind))
                            "${it.account.name} ${Money.format(owedAfter(it, minor))} owed"
                        else "${it.account.name} ${Money.format(it.balanceMinor + minor)}"
                    },
                )
                .joinToString(" · ")
        }
        else -> "$name will show ${Money.format(account.balanceMinor + minor)}"
    }
}

private fun owedAfter(row: AccountBalance, deltaMinor: Long) =
    accountDisplayMinor(row.account.kind, row.balanceMinor + deltaMinor)

/** The few categories most likely wanted: the chosen one, then the most used. */
internal fun likelyCategories(data: FinanceSnapshot, chosen: String, count: Int = 4): List<String> {
    val used =
        data.ledger.transactions
            .filter { it.kind == "EXPENSE" }
            .groupingBy { it.category }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
    return (listOf(chosen) + used + defaultCategories)
        .filter { it.isNotBlank() && it != "Other" }
        .distinct()
        .take(count)
}

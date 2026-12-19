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
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/*
 * Saving for something. A goal is either an amount to reach or a list of things to buy; a purchase
 * goal's target can be the sum of what those things are expected to cost, using prices the app has
 * actually seen on receipts.
 */

private fun parsedMoney(text: String) = runCatching {
    Money.parse(text.ifBlank { "0" })
}.getOrNull()

@Composable
private fun Hint(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

internal val goalKindLabels =
    linkedMapOf("GENERAL" to "An amount to reach", "PURCHASE" to "Specific things to buy")

/** A goal: what it is for, how much, by when, and where the money is being kept. */
@Composable
internal fun GoalDetailEditor(
    model: AppModel,
    data: FinanceSnapshot,
    existing: GoalBalance?,
    busy: Boolean,
    close: () -> Unit,
    openRoute: (String) -> Unit = {},
    delete: (() -> Unit)? = null,
) {
    val goal = existing?.goal
    val items = goal?.let { data.accountTypes.items(it.id) }.orEmpty()
    val itemTotal = Money.sum(items.map { it.estimateMinor })
    var name by rememberSaveable { mutableStateOf(goal?.name ?: "") }
    var kind by rememberSaveable { mutableStateOf(goal?.kind ?: "GENERAL") }
    var target by rememberSaveable { mutableStateOf(goal?.targetMinor?.let(Money::input) ?: "") }
    var saved by rememberSaveable { mutableStateOf("") }
    var targetDate by rememberSaveable { mutableStateOf(goal?.targetDate ?: "") }
    var account by rememberSaveable { mutableStateOf(goal?.accountId ?: "") }
    val targetMinor = parsedMoney(target)
    val savedMinor = parsedMoney(saved)
    val canSave =
        name.isNotBlank() &&
            targetMinor != null &&
            targetMinor > 0 &&
            savedMinor != null &&
            kind in FinanceRepository.GOAL_KINDS
    val accountOptions =
        listOf(
            IdentityOption(
                "",
                "Not linked",
                "Track the goal without naming an account",
                MoneyIdentity(Icons.Default.LinkOff, 0xFF00865A),
            )
        ) +
            data.ledger.accounts
                .filter { !it.account.included }
                .map {
                    IdentityOption(
                        it.account.id,
                        it.account.name,
                        accountKindLabel(it.account.kind),
                        accountIdentity(it.account),
                    )
                }
    MoneyEntrySheet(
        if (goal == null) "Savings goal" else goal.name,
        if (goal == null) "Save goal" else "Save changes",
        busy,
        canSave,
        {
            model.act(close) {
                if (goal == null)
                    model.repo.addGoal(
                        name,
                        targetMinor ?: 0,
                        savedMinor ?: 0,
                        kind,
                        targetDate.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                        account.ifBlank { null },
                    )
                else
                    model.repo.editGoal(
                        goal.id,
                        name,
                        targetMinor ?: 0,
                        kind,
                        targetDate.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                        account.ifBlank { null },
                    )
            }
        },
        close,
        dirty =
            if (goal == null) name.isNotBlank() || target.isNotBlank()
            else
                name != goal.name ||
                    kind != goal.kind ||
                    targetMinor != goal.targetMinor ||
                    targetDate != (goal.targetDate ?: "") ||
                    account != (goal.accountId ?: ""),
        keyValue = goal?.id ?: "newGoal",
    ) {
        MoneyEntrySection("Goal") {
            Field("Name", name) { name = it }
            DropdownField("What you are saving for", kind, goalKindLabels) { kind = it }
            MoneyField("Target (J$)", target, prominent = true) { target = it }
            if (kind == "PURCHASE" && items.isNotEmpty() && itemTotal != targetMinor)
                TextButton(
                    onClick = { target = Money.input(itemTotal) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Use the ${Money.format(itemTotal)} your items come to")
                }
        }
        if (kind == "PURCHASE")
            MoneyEntrySection("What you are buying") {
                if (goal == null)
                    Hint("Save the goal first, then add the things you are saving for.")
                else {
                    Hint(
                        if (items.isEmpty()) "Nothing listed yet."
                        else
                            "${items.size} ${if (items.size == 1) "item" else "items"} coming to " +
                                "${Money.format(itemTotal)}."
                    )
                    OutlinedButton(
                        onClick = { openRoute("goalItems:${goal.id}") },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(if (items.isEmpty()) "Add items" else "Edit items")
                    }
                }
            }
        MoneyEntrySection("When and where") {
            DateDropdown(
                "Wanted by (YYYY-MM-DD; optional)",
                targetDate,
                optional = true,
                window = DateWindow.Any,
            ) {
                targetDate = it
            }
            Hint("A date lets the app say what has to go in each period to get there.")
            IdentityPicker("Money kept in", account, accountOptions) { account = it }
            Hint(
                "Linking a protected account shows this goal beside it. Savings are still counted " +
                    "from the transfers you record against the goal."
            )
        }
        if (goal == null)
            MoneyEntrySection("Already saved (optional)") {
                Field("Already saved elsewhere (J$)", saved) { saved = it }
                Hint(
                    "Money you put aside before using YardMoney. It counts towards the goal but " +
                        "adds no money to your accounts."
                )
            }
        if (goal != null && delete != null)
            MoneyEntrySection("Delete goal") {
                Hint(
                    if (existing.contributedMinor != 0L)
                        "This goal has recorded savings. Delete those transfers first, or rename the goal."
                    else "Its items go with it. Nothing is removed from your accounts."
                )
                OutlinedButton(
                    onClick = delete,
                    enabled = !busy && existing.contributedMinor == 0L,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text("Delete goal")
                }
            }
    }
}

/** The things a purchase goal is being saved for, with what each is expected to cost. */
@Composable
internal fun GoalItemsSheet(
    model: AppModel,
    data: FinanceSnapshot,
    goal: GoalBalance,
    busy: Boolean,
    close: () -> Unit,
    openRoute: (String) -> Unit,
) {
    val items = data.accountTypes.items(goal.goal.id)
    val total = Money.sum(items.map { it.estimateMinor })
    val bought = Money.sum(items.filter { it.purchased }.map { it.estimateMinor })
    StagedEditSheet(goal.goal.name, goal.goal.id, busy, false, close) {
        SectionHeading(
            "What you are buying",
            subtitle =
                if (items.isEmpty()) "Add each thing and what you expect it to cost."
                else "${Money.format(total)} in all · ${Money.format(bought)} already bought",
            action = {
                IconButton(onClick = close) { Icon(Icons.Default.Close, "Close items") }
            },
        )
        if (items.isEmpty())
            EmptyState(
                "Nothing listed yet",
                "List what you are saving for, and the goal can add their prices up for you.",
                icon = Icons.Default.ShoppingBasket,
            )
        items.forEach { item ->
            Card(
                onClick = { openRoute("editGoalItem:${item.id}") },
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
                    IdentityBadge(categoryIdentity(item.name))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(
                                    item.quantity.takeIf { it != "1" }?.let { "× $it" },
                                    if (item.purchased) "Bought" else null,
                                    item.productKey?.let { "From a recorded price" },
                                )
                                .joinToString(" · ")
                                .ifBlank { "Estimated" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        Money.format(item.estimateMinor),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
        Button(
            onClick = { openRoute("goalItem:${goal.goal.id}") },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text("Add an item")
        }
        if (items.isNotEmpty() && total != goal.goal.targetMinor)
            Text(
                "These come to ${Money.format(total)}; the goal's target is " +
                    "${Money.format(goal.goal.targetMinor)}. Change the target on the goal itself " +
                    "to match.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
    }
}

/** One thing on a purchase goal, priced by hand or from a price the app has recorded. */
@Composable
internal fun GoalItemEditor(
    model: AppModel,
    data: FinanceSnapshot,
    goalId: String,
    existing: GoalItem?,
    busy: Boolean,
    close: () -> Unit,
    delete: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var quantity by rememberSaveable { mutableStateOf(existing?.quantity ?: "1") }
    var estimate by rememberSaveable {
        mutableStateOf(existing?.estimateMinor?.let(Money::input) ?: "")
    }
    var productKey by rememberSaveable { mutableStateOf(existing?.productKey ?: "") }
    var purchased by rememberSaveable { mutableStateOf(existing?.purchased == true) }
    val estimateMinor = parsedMoney(estimate)
    // The newest recorded price for anything whose name matches what is being typed.
    val suggestion =
        remember(data.receipt.prices, name) {
            val query = name.trim()
            if (query.length < 3) null
            else
                data.receipt.prices.filter { it.name.contains(query, true) }.maxByOrNull { it.date }
        }
    val canSave =
        name.isNotBlank() &&
            estimateMinor != null &&
            runCatching { Quantity.parse(quantity) }.isSuccess
    MoneyEntrySheet(
        if (existing == null) "Add item" else existing.name,
        if (existing == null) "Save item" else "Save changes",
        busy,
        canSave,
        {
            model.act(close) {
                model.repo.saveGoalItem(
                    goalId,
                    existing?.id,
                    name,
                    quantity,
                    estimateMinor ?: 0,
                    productKey.ifBlank { null },
                    purchased,
                )
            }
        },
        close,
        dirty =
            name != (existing?.name ?: "") ||
                estimate != (existing?.estimateMinor?.let(Money::input) ?: "") ||
                quantity != (existing?.quantity ?: "1") ||
                purchased != (existing?.purchased == true),
        keyValue = existing?.id ?: "newGoalItem",
    ) {
        MoneyEntrySection("The item") {
            Field("Name", name) { name = it }
            Field("Quantity", quantity) { quantity = it }
            MoneyField("What you expect it to cost (J$)", estimate, prominent = true) {
                estimate = it
            }
            Hint("For the whole quantity, not one of them.")
        }
        suggestion?.let { price ->
            MoneyEntrySection("A price you have recorded") {
                Text(
                    "${price.name} · ${Money.format(price.packPriceMinor)}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Hint(
                    "Seen at ${price.merchant.ifBlank { "a shop" }} on " +
                        readableDate(price.date) +
                        ". A recorded price is what you paid then, not today's price."
                )
                TextButton(
                    onClick = {
                        estimate = Money.input(price.packPriceMinor)
                        productKey = price.productKey
                    },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Use this price")
                }
            }
        }
        MoneyEntrySection("Progress") {
            Tick("Already bought", purchased) { purchased = it }
            Hint("Ticking it keeps the item on the list without changing what the goal needs.")
        }
        if (existing != null && delete != null)
            MoneyEntrySection("Remove item") {
                OutlinedButton(
                    onClick = delete,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text("Remove item")
                }
            }
    }
}

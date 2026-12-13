package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import jm.yardmoney.AppModel
import jm.yardmoney.core.Money
import jm.yardmoney.data.FinanceRepository
import jm.yardmoney.data.FinanceSnapshot
import jm.yardmoney.data.MoneyTransaction
import jm.yardmoney.data.Profile
import jm.yardmoney.data.RecurringGroup

internal val bucketLabels = linkedMapOf("NEEDS" to "Needs", "WANTS" to "Wants", "SAVINGS" to "Savings")

private val spendableLabels =
    linkedMapOf(
        "Included" to "Included in safe to spend",
        "Protected" to "Protected (bills and savings)",
    )

private fun parsedMoney(text: String, allowNegative: Boolean = false) =
    runCatching { Money.parse(text.ifBlank { "0" }, allowNegative) }.getOrNull()

private fun longDate(date: LocalDate) =
    date.format(DateTimeFormatter.ofPattern("EEEE d MMMM uuuu", Locale.ENGLISH))

@Composable
private fun Hint(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/** A new money account: name, type, opening balance and whether it counts towards safe to spend. */
@Composable
internal fun NewAccountEditor(model: AppModel, busy: Boolean, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("CASH") }
    var opening by rememberSaveable { mutableStateOf("") }
    var included by rememberSaveable { mutableStateOf("Included") }
    var target by rememberSaveable { mutableStateOf("") }
    val openingMinor = parsedMoney(opening, allowNegative = true)
    val targetMinor = if (target.isBlank()) null else parsedMoney(target)
    MoneyEntrySheet(
        "Add account",
        "Save account",
        busy,
        name.isNotBlank() &&
            openingMinor != null &&
            (target.isBlank() || targetMinor != null) &&
            kind in FinanceRepository.ACCOUNT_KINDS,
        {
            model.act(close) {
                model.repo.addAccount(
                    name,
                    kind,
                    openingMinor ?: 0,
                    included == "Included",
                    targetMinor,
                )
            }
        },
        close,
        dirty = name.isNotBlank() || opening.isNotBlank(),
        keyValue = "newAccount",
    ) {
        MoneyEntrySection("Details") {
            Field("Name", name) { name = it }
            AccountKindPicker(kind) { chosen ->
                kind = chosen
                // Money that is not everyday spending starts protected, which is almost always
                // what is wanted; it can still be changed below.
                included =
                    if (chosen in FinanceRepository.PROTECTED_KINDS) "Protected" else "Included"
            }
        }
        MoneyEntrySection(if (isLiabilityKind(kind)) "Starting balance" else "Opening balance") {
            Field("Opening balance (J$)", opening) { opening = it }
            Hint(
                if (isLiabilityKind(kind))
                    "What is already owed, as a negative amount such as −45000. Leave it blank if nothing is owed yet."
                else "What is in the account today. Leave it blank to start from zero."
            )
        }
        if (kind == "EMERGENCY")
            MoneyEntrySection("Target") {
                MoneyField("Target (J$)", target) { target = it }
                Hint("How big you want this fund to be. Leave it blank for no target.")
            }
        MoneyEntrySection("Spending") {
            DropdownField("Safe to spend", included, spendableLabels) { included = it }
            Hint("Protected balances stay out of safe to spend, so bill and savings money isn't counted as free.")
        }
        accountTermsRoute(kind, "new")?.let {
            Hint(
                "Save the account first, then open it from Accounts to set " +
                    when (kind) {
                        "CREDIT_CARD" -> "its limit, dates and interest rate."
                        "LOAN" -> "what was borrowed, the rate and the instalment."
                        else -> "the banker, the hand and your draw position."
                    }
            )
        }
    }
}

/** A new savings goal with an optional amount already put aside. */
@Composable
internal fun GoalEditor(model: AppModel, busy: Boolean, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    var saved by rememberSaveable { mutableStateOf("") }
    val targetMinor = parsedMoney(target)
    val savedMinor = parsedMoney(saved)
    val canSave = name.isNotBlank() && targetMinor != null && targetMinor > 0 && savedMinor != null
    MoneyEntrySheet(
        "Savings goal",
        "Save goal",
        busy,
        canSave,
        { model.act(close) { model.repo.addGoal(name, targetMinor ?: 0, savedMinor ?: 0) } },
        close,
        dirty = name.isNotBlank() || target.isNotBlank() || saved.isNotBlank(),
        keyValue = "newGoal",
    ) {
        MoneyEntrySection("Goal") {
            Field("Name", name) { name = it }
            MoneyField("Target (J$)", target, prominent = true) { target = it }
        }
        MoneyEntrySection("Already saved (optional)") {
            Field("Already saved elsewhere (J$)", saved) { saved = it }
            Hint("Money you put aside before using YardMoney. It counts towards the goal but adds no money to your accounts.")
        }
        if (targetMinor != null && targetMinor > 0 && savedMinor != null)
            Hint(
                if (savedMinor >= targetMinor) "This goal is already reached."
                else "${Money.format(targetMinor - savedMinor)} to go."
            )
    }
}

/** Names a new group for recurring bills. */
@Composable
internal fun RecurringGroupEditor(model: AppModel, busy: Boolean, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    MoneyEntrySheet(
        "New group",
        "Save group",
        busy,
        name.isNotBlank(),
        { model.act(close) { model.repo.dao.put(RecurringGroup(name.trim().take(120))) } },
        close,
        dirty = name.isNotBlank(),
        keyValue = "newGroup",
    ) {
        MoneyEntrySection("Group") {
            Field("Group name", name) { name = it }
            Hint("Groups keep related bills together on Plan, such as Utilities or Subscriptions.")
        }
    }
}

/** Starts the next budget period today and sets when the one after it begins. */
@Composable
internal fun NewPeriodEditor(
    model: AppModel,
    profile: Profile,
    busy: Boolean,
    close: () -> Unit,
) {
    val today = model.repo.today
    val suggested = remember(profile, today) { nextPayday(profile, today).toString() }
    var next by rememberSaveable { mutableStateOf(suggested) }
    val nextDate = runCatching { LocalDate.parse(next) }.getOrNull()
    MoneyEntrySheet(
        "Start a new period",
        "Start period",
        busy,
        nextDate != null && DateWindow.FromToday.allows(nextDate, today),
        { model.act(close) { model.repo.confirmPayday(nextDate ?: today, 0) } },
        close,
        dirty = next != suggested,
        keyValue = "newPeriod",
    ) {
        MoneyEntrySection("This period") {
            Text("Starts today", style = MaterialTheme.typography.titleMedium)
            Text(longDate(today), style = MaterialTheme.typography.bodyMedium)
        }
        MoneyEntrySection("Next period") {
            Field("Next payday (YYYY-MM-DD)", next) { next = it }
            nextDate?.let {
                val days = java.time.temporal.ChronoUnit.DAYS.between(today, it)
                Hint("This period lasts $days ${if (days == 1L) "day" else "days"}.")
            }
        }
        Hint("Starting a period adds no money. Record the pay you received in Activity.")
    }
}

/** Edits a saved record's details. The amount and accounts stay fixed; delete and re-enter to change them. */
@Composable
internal fun RecordEditor(
    model: AppModel,
    data: FinanceSnapshot,
    record: MoneyTransaction,
    busy: Boolean,
    close: () -> Unit,
    delete: () -> Unit,
) {
    var description by rememberSaveable { mutableStateOf(record.description) }
    var category by rememberSaveable { mutableStateOf(record.category) }
    var bucket by rememberSaveable { mutableStateOf(record.bucket) }
    var date by rememberSaveable { mutableStateOf(record.date) }
    val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()
    val categories =
        remember(data.splits, record.category) {
            (listOf(record.category) + defaultCategories + data.splits.map { it.category })
                .filter { it.isNotBlank() }
                .distinct()
                .map { IdentityOption(it, it) }
        }
    val dirty =
        description != record.description ||
            category != record.category ||
            bucket != record.bucket ||
            date != record.date
    MoneyEntrySheet(
        "Edit record",
        "Save changes",
        busy,
        dirty && category.isNotBlank() && parsedDate != null && parsedDate <= model.repo.today,
        {
            model.act(close) {
                model.repo.editRecord(record.id, description, category, bucket, parsedDate ?: model.repo.today)
            }
        },
        close,
        dirty = dirty,
        keyValue = record.id,
    ) {
        MoneyEntrySection("Amount") {
            Text(Money.format(record.amountMinor), style = MaterialTheme.typography.headlineMedium)
            Hint("To change the amount or account, delete this record and enter it again.")
        }
        MoneyEntrySection("Details") {
            Field("Description", description) { description = it }
            IdentityPicker("Category", category, categories, allowCustom = true) { category = it }
            DropdownField("Budget group", bucket, bucketLabels) { bucket = it }
            Field("Date (YYYY-MM-DD)", date) { date = it }
        }
        MoneyEntrySection("Delete record") {
            Hint("Removes the account movement, linked receipt prices and payments against bills or goals.")
            OutlinedButton(
                onClick = delete,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text("Delete record")
            }
        }
    }
}

internal val defaultCategories =
    listOf(
        "Groceries",
        "Transport",
        "Utilities",
        "Home",
        "Health",
        "Dining",
        "Entertainment",
        "Clothing",
        "Savings",
        "Other",
    )

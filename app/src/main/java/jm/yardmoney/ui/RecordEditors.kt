package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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

/** What an opening balance is called for each kind, so the question reads like the account. */
internal fun openingLabel(kind: String) =
    when (kind) {
        "CASH" -> "Cash on hand today (J$)"
        "SAVINGS" -> "Saved so far (J$)"
        "EMERGENCY" -> "In the fund today (J$)"
        "CREDIT_CARD" -> "Owed on the card today (J$)"
        "LOAN" -> "Still owed (J$)"
        "PARDNA" -> "Thrown so far this round (J$)"
        "INVESTMENT" -> "Paid in so far (J$)"
        "BOND" -> "What you paid (J$)"
        "INSURANCE" -> "Cash value, if any (J$)"
        else -> "Balance today (J$)"
    }

/** The balance stored for what was typed: owed amounts are typed as positive and held negative. */
internal fun openingMinorFor(kind: String, typedMinor: Long) =
    if (isLiabilityKind(kind)) -kotlin.math.abs(typedMinor) else typedMinor

/**
 * A new account, type first. Choosing the type sets the questions that follow, so a loan asks
 * what is still owed and a savings account asks for a target, and an account with terms goes
 * straight on to them instead of being saved half set up.
 */
@Composable
internal fun NewAccountEditor(
    model: AppModel,
    busy: Boolean,
    close: () -> Unit,
    /** A type already known from where the account was asked for, such as Cash for cash out. */
    initialKind: String? = null,
    next: (String) -> Unit = { close() },
) {
    var chosen by rememberSaveable {
        mutableStateOf(initialKind?.takeIf { it in FinanceRepository.ACCOUNT_KINDS })
    }
    val kind = chosen
    if (kind == null) {
        AccountTypeChooser(close) { chosen = it }
        return
    }
    var name by rememberSaveable(kind) { mutableStateOf("") }
    var opening by rememberSaveable(kind) { mutableStateOf("") }
    var inBudget by rememberSaveable(kind) { mutableStateOf(canFundBudget(kind)) }
    var splitsIncome by
        rememberSaveable(kind) {
            mutableStateOf(kind in FinanceRepository.SPLIT_BY_DEFAULT_KINDS)
        }
    var target by rememberSaveable(kind) { mutableStateOf("") }
    val typedMinor = parsedMoney(opening, allowNegative = !isLiabilityKind(kind))
    val targetMinor = if (target.isBlank()) null else parsedMoney(target)
    val terms = accountTermsRoute(kind, "new")
    MoneyEntrySheet(
        "New ${accountKindLabel(kind).lowercase()}",
        if (terms != null) "Save and set terms" else "Save account",
        busy,
        name.isNotBlank() &&
            typedMinor != null &&
            (target.isBlank() || targetMinor != null) &&
            kind in FinanceRepository.ACCOUNT_KINDS,
        {
            var created: String? = null
            model.act({ created?.let { accountTermsRoute(kind, it) }?.let(next) ?: close() }) {
                created =
                    model.repo.addAccount(
                        name,
                        kind,
                        openingMinorFor(kind, typedMinor ?: 0),
                        canFundBudget(kind) && inBudget,
                        targetMinor,
                        budgetSplit = canFundBudget(kind) && splitsIncome,
                    )
            }
        },
        close,
        dirty = name.isNotBlank() || opening.isNotBlank(),
        keyValue = "newAccount",
    ) {
        MoneyEntrySection("Type") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(accountKindIcon(kind), null, tint = accountAccent(kind))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(accountKindLabel(kind), style = MaterialTheme.typography.titleMedium)
                    Hint(accountKindDetail(kind))
                }
                TextButton(onClick = { chosen = null }) { Text("Change") }
            }
        }
        MoneyEntrySection("Details") {
            Field(
                when (kind) {
                    "CREDIT_CARD" -> "Card name"
                    "LOAN" -> "Loan name"
                    "PARDNA" -> "Pardna name"
                    "INSURANCE" -> "Policy or insurer"
                    else -> "Name"
                },
                name,
            ) {
                name = it
            }
            MoneyField(openingLabel(kind), opening) { opening = it }
            Hint(
                when {
                    isLiabilityKind(kind) -> "Leave it blank if nothing is owed yet."
                    kind == "PARDNA" -> "Throws from here on are recorded as you make them."
                    kind == "INSURANCE" -> "Most policies have none. Leave it blank."
                    else -> "Leave it blank to start from zero."
                }
            )
        }
        if (kind == "EMERGENCY" || kind == "SAVINGS")
            MoneyEntrySection("Target") {
                MoneyField("Target (J$)", target) { target = it }
                Hint(
                    if (kind == "EMERGENCY")
                        "How big you want this fund to be. Three to six months of needs is a common aim."
                    else "What you are building to. Leave it blank for no target."
                )
            }
        MoneyEntrySection("Your budget") {
            if (canFundBudget(kind)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Counts toward safe to spend", style = MaterialTheme.typography.titleMedium)
                        Hint("Its balance is money you can spend this pay period.")
                    }
                    Switch(checked = inBudget, onCheckedChange = { inBudget = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Use Needs, Wants and Savings", style = MaterialTheme.typography.titleMedium)
                        Hint(
                            if (kind == "CURRENT")
                                "Pay into it is split 50/30/20. On for bank accounts unless you turn it off."
                            else
                                "Off unless you want income here split 50/30/20, such as pay you get in cash."
                        )
                    }
                    Switch(checked = splitsIncome, onCheckedChange = { splitsIncome = it })
                }
            } else
                Hint(
                    when (accountExperience(kind).budgetRole) {
                        BudgetRole.SPENDS_IN ->
                            "Purchases on the card count against your Needs and Wants. Paying the card off doesn't count again."
                        BudgetRole.RECEIVES_SAVINGS ->
                            "Money put in here counts toward your savings share. Its balance stays out of safe to spend."
                        BudgetRole.PAID_AS_NEED ->
                            "Payments count as a Need. The balance stays out of safe to spend."
                        else -> "Tracked on its own. It doesn't change your budget."
                    }
                )
        }
        terms?.let {
            Hint(
                "Next you'll set " +
                    when (kind) {
                        "CREDIT_CARD" -> "the limit, statement and due dates, and the interest rate."
                        "LOAN" -> "what was borrowed, the rate and the instalment."
                        else -> "the banker, the hand and your draw position."
                    }
            )
        }
    }
}

/** The first step of a new account: every type, grouped as the Accounts list groups them. */
@Composable
private fun AccountTypeChooser(close: () -> Unit, choose: (String) -> Unit) {
    StagedEditSheet("New account", "newAccountType", busy = false, dirty = false, close = close) {
        Hint("Pick the kind of account. The questions that follow are made for it.")
        FinanceRepository.ACCOUNT_KINDS.groupBy(::accountGroup).forEach { (group, kinds) ->
            MoneyEntrySection(group.title) {
                kinds.forEach { kind ->
                    Surface(
                        onClick = { choose(kind) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier =
                            Modifier.fillMaxWidth()
                                .testTag("New account $kind"),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(accountKindIcon(kind), null, tint = accountAccent(kind))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(accountKindLabel(kind), style = MaterialTheme.typography.titleMedium)
                                Hint(accountKindDetail(kind))
                            }
                        }
                    }
                }
            }
        }
    }
}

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

package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import kotlinx.coroutines.launch

@Composable
internal fun TransactionForm(
    model: AppModel,
    data: FinanceSnapshot,
    initialKind: String,
    commitment: Commitment?,
    busy: Boolean,
    initialAccountId: String? = null,
    initialDraft: QuickAddDraft? = null,
    cashOut: Boolean = false,
    rules: List<CategorySuggestion> = emptyList(),
    saveRule: ((String, String, String, String?) -> Unit)? = null,
    returnDraft: ((QuickAddDraft) -> Unit)? = null,
    /** Opened for one kind of record from the Record sheet, so the kind can't be switched here. */
    fixedKind: Boolean = false,
    /** Where a transfer goes, when it was started from the account receiving it. */
    initialDestinationId: String? = null,
    close: () -> Unit,
) {
    val key = rememberSaveable { FinanceRepository.id() }
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    val remaining =
        data.ledger.commitments.find { it.commitment.id == commitment?.id }?.remainingMinor
    // A payment that is never quite the same starts empty rather than with a figure that is
    // probably wrong; what was reserved is said beneath it instead.
    val variableAmount = commitment?.let { templateFor(data, it)?.variableAmount } == true
    var amount by rememberSaveable {
        mutableStateOf(
            initialDraft?.amount ?: remaining?.takeIf { !variableAmount }?.let(Money::input) ?: ""
        )
    }
    var date by rememberSaveable {
        mutableStateOf(initialDraft?.date ?: model.repo.today.toString())
    }
    var description by rememberSaveable {
        mutableStateOf(initialDraft?.description ?: commitment?.name ?: "")
    }
    var category by rememberSaveable {
        mutableStateOf(
            initialDraft?.category ?: commitment?.let { templateFor(data, it)?.category } ?: "Other"
        )
    }
    var bucket by rememberSaveable {
        mutableStateOf(
            initialDraft?.bucket ?: commitment?.let { commitmentBucket(data, it) } ?: "NEEDS"
        )
    }
    var account by rememberSaveable {
        mutableStateOf(
            // Cash out draws on a bank account or wallet, never a loan or a pardna, when there is one.
            (if (cashOut)
                (data.ledger.accounts.firstOrNull {
                        it.account.kind != "CASH" && canFundBudget(it.account.kind)
                    } ?: data.ledger.accounts.firstOrNull { it.account.kind != "CASH" })
                    ?.account
                    ?.id
            else null)
                ?: initialDraft?.accountId?.takeIf { it.isNotEmpty() }
                ?: (commitment?.accountId ?: initialAccountId)?.takeIf { id ->
                    data.ledger.accounts.any { it.account.id == id } &&
                        id != commitment?.let { paymentDestinationAccountId(data, it) }
                }
                // Pay starts in the account it is set to land in.
                ?: data.ledger.profile?.incomeAccountId?.takeIf { id ->
                    initialKind == "INCOME" && data.ledger.accounts.any { it.account.id == id }
                }
                ?: data.ledger.accounts
                    .firstOrNull {
                        it.account.included &&
                            it.account.id !=
                                commitment?.let { c -> paymentDestinationAccountId(data, c) }
                    }
                    ?.account
                    ?.id
                ?: data.ledger.accounts.firstOrNull()?.account?.id.orEmpty()
        )
    }
    // A payment against a plan that names where the money goes starts there: a pardna throw pays
    // into its pardna, a loan payment into the loan.
    val plannedDestination = commitment?.let { paymentDestinationAccountId(data, it) }
    var destination by rememberSaveable {
        mutableStateOf(
            plannedDestination?.takeIf { it != account }
                ?: initialDestinationId?.takeIf { id ->
                    id != account && data.ledger.accounts.any { it.account.id == id }
                }
                ?: (if (cashOut)
                        data.ledger.accounts.firstOrNull {
                            it.account.kind == "CASH" && it.account.id != account
                        }
                    else null)
                    ?.account
                    ?.id
                ?: (if (initialDraft?.bucket == "SAVINGS" || commitment?.kind == "SAVINGS")
                    data.ledger.accounts
                        .firstOrNull { it.account.kind == "SAVINGS" && it.account.id != account }
                        ?.account
                        ?.id
                else null)
                ?: data.ledger.accounts.firstOrNull { it.account.id != account }?.account?.id
                ?: ""
        )
    }
    // A transfer into an account a goal names counts towards that goal, so it starts chosen. This
    // is what makes a pardna feed a goal: each throw moves protected money the goal is tracking.
    var goal by rememberSaveable {
        mutableStateOf(
            data.ledger.goals
                .firstOrNull { it.goal.accountId != null && it.goal.accountId == destination }
                ?.goal
                ?.id
                .orEmpty()
        )
    }
    var refund by rememberSaveable { mutableStateOf("") }
    var splits by rememberSaveable { mutableStateOf("") }
    var settleRemainder by rememberSaveable { mutableStateOf(false) }
    val originalFields = rememberSaveable {
        listOf(
            kind,
            amount,
            date,
            description,
            category,
            bucket,
            account,
            destination,
            goal,
            refund,
            splits,
        )
    }
    val accounts = data.ledger.accounts.associate { it.account.id to it.account.name }
    val accountOptions =
        data.ledger.accounts.map {
            IdentityOption(
                it.account.id,
                it.account.name,
                Money.format(it.balanceMinor),
                accountIdentity(it.account),
            )
        }
    val categories =
        (defaultCategories + data.splits.map { it.category } + listOfNotNull(initialDraft?.category?.takeIf { it.isNotBlank() }))
            .distinct()
            .map {
            IdentityOption(it, it)
        }

    var categoryChosen by rememberSaveable {
        mutableStateOf(!initialDraft?.category.isNullOrBlank())
    }
    // An account picked by hand, or fixed by where the form was opened from, is left alone.
    var accountChosen by rememberSaveable {
        mutableStateOf(
            cashOut || initialDraft != null || commitment != null || initialAccountId != null
        )
    }
    // Switching to income moves an untouched form to the account pay is set to land in.
    LaunchedEffect(kind) {
        val income = data.ledger.profile?.incomeAccountId
        if (
            kind == "INCOME" &&
                !accountChosen &&
                income != null &&
                data.ledger.accounts.any { it.account.id == income }
        )
            account = income
    }
    val snack = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    LaunchedEffect(description, account, rules, kind) {
        if (!categoryChosen && kind == "EXPENSE" && commitment == null) {
            CategoryRuleMatcher.match(description, account, rules)?.let {
                category = it.category
                bucket = it.bucket
            }
        }
    }
    var splitExpanded by rememberSaveable { mutableStateOf(false) }
    val validAmount = runCatching {
        if (kind == "ADJUSTMENT") Money.parse(amount, true) != 0L else Money.positive(amount) > 0
    }
        .getOrDefault(false)
    val canSave =
        kind in listOf("EXPENSE", "INCOME", "TRANSFER", "REFUND", "ADJUSTMENT") &&
            validAmount &&
            runCatching { DateWindow.UpToToday.allows(LocalDate.parse(date), model.repo.today) }
                .getOrDefault(false) &&
            (kind !in listOf("EXPENSE", "REFUND") || category.isNotBlank()) &&
            account in accounts &&
            (kind != "TRANSFER" || destination in accounts && destination != account)
    MoneyEntrySheet(
        title =
            commitment?.name
                ?: if (returnDraft != null) "Expense details"
                else if (fixedKind) recordTitle(kind, data.ledger.accounts.find { it.account.id == account }?.account?.kind)
                else "Record money",
        feedback = { SnackbarHost(snack) },
        action =
            when (kind) {
                "EXPENSE" -> "Save expense"
                "INCOME" -> "Record income"
                "TRANSFER" -> "Transfer money"
                "REFUND" -> "Record refund"
                else -> "Save adjustment"
            },
        busy = busy,
        canSave = canSave,
        afterThis =
            afterThisLine(
                data,
                model.repo.today,
                kind,
                amount,
                account,
                destination,
                bucket,
            ),
        close = {
            if (returnDraft != null)
                returnDraft(QuickAddDraft(amount, description, category, bucket, account, date))
            else close()
        },
        keyValue = amount,
        dirty =
            returnDraft == null &&
                listOf(
                    kind,
                    amount,
                    date,
                    description,
                    category,
                    bucket,
                    account,
                    destination,
                    goal,
                    refund,
                    splits,
                ) != originalFields,
        save = {
            model.act(close) {
                val pieces =
                    if (kind !in listOf("EXPENSE", "REFUND") || splits.isBlank()) emptyList()
                    else
                        splits.split(';').map { piece ->
                            val fields = piece.split('=')
                            require(fields.size == 2) {
                                "Use Category=amount for each split."
                            }
                            fields[0].trim() to Money.positive(fields[1])
                        }
                model.repo.post(
                    TransactionInput(
                        key,
                        kind,
                        if (kind == "ADJUSTMENT") Money.parse(amount, true)
                        else Money.positive(amount),
                        LocalDate.parse(date),
                        description,
                        category,
                        bucket,
                        account,
                        destination.takeIf { kind == "TRANSFER" },
                        commitment?.id,
                        goal.takeIf { kind == "TRANSFER" && it.isNotBlank() },
                        refund.takeIf { kind == "REFUND" && it.isNotBlank() },
                        pieces,
                        settleRemainder = settleRemainder,
                    )
                )
            }
        },
    ) {
        if (returnDraft != null)
            TextButton(
                onClick = {
                    returnDraft(QuickAddDraft(amount, description, category, bucket, account, date))
                },
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                Spacer(Modifier.width(8.dp))
                Text("Back to Quick Add")
            }
        if (commitment == null && returnDraft == null && !fixedKind)
            MoneyEntrySection("Transaction type") {
                TransactionTypePicker(kind) {
                    kind = it
                    refund = ""
                    goal = ""
                }
                Text(
                    when (kind) {
                        "TRANSFER" ->
                            "Move money between accounts without adding income or spending."
                        "ADJUSTMENT" -> "Correct a balance. Use a negative amount to reduce it."
                        "REFUND" -> "Return money from an expense. Link the original when possible."
                        "INCOME" -> "Record pay only once it has arrived."
                        else -> "Record money you spent."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        val accountRow = data.ledger.accounts.find { it.account.id == account }
        val today = model.repo.today
        RecordAmountHeader(
            kind,
            if (commitment != null) "Pay a bill" else recordTitle(kind, accountRow?.account?.kind),
            accountName = accountRow?.account?.name.takeIf { kind != "TRANSFER" },
            accountKind = accountRow?.account?.kind,
            amount = amount,
            subline =
                remember(data, kind, account, bucket, commitment, remaining) {
                    recordSubline(data, today, kind, accountRow, bucket, commitment, remaining)
                },
        ) {
            amount = it
        }
        if (variableAmount && remaining != null)
            Text(
                "This one changes each time. ${Money.format(remaining)} was reserved for it; " +
                    "enter what you actually paid.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        val accountPicker: @Composable (String) -> Unit = { label ->
            IdentityPicker(label, account, accountOptions) {
                account = it
                accountChosen = true
                if (destination == it)
                    destination = accounts.keys.firstOrNull { id -> id != it } ?: ""
            }
        }
        when (kind) {
            "EXPENSE",
            "REFUND" ->
                MoneyEntrySection(if (kind == "REFUND") "What came back" else "What for") {
                    Field("Description", description) { description = it }
                    val match =
                        if (categoryChosen || commitment != null) null
                        else CategoryRuleMatcher.match(description, account, rules)
                    if (match != null)
                        Text(
                            "Matches “${match.category}”",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    fun pickCategory(it: String) {
                        category = it
                        categoryChosen = true
                        val merchant = description.trim()
                        if (saveRule != null && merchant.isNotBlank())
                            uiScope.launch {
                                if (
                                    snack.showSnackbar(
                                        "Always use $it for '$merchant'?",
                                        "Always use",
                                        duration = SnackbarDuration.Short,
                                    ) == SnackbarResult.ActionPerformed
                                )
                                    saveRule(
                                        merchant,
                                        it,
                                        bucket,
                                        account.takeIf { a -> a.isNotBlank() },
                                    )
                            }
                    }
                    ChoiceChips(
                        "Category",
                        category,
                        remember(data.ledger.transactions, category) {
                            likelyCategories(data, category)
                        },
                        ::pickCategory,
                    ) {
                        IdentityPicker("Category", category, categories, allowCustom = true) {
                            pickCategory(it)
                        }
                    }
                    BudgetGroupButtons(bucket) { bucket = it }
                    if (kind == "REFUND")
                        IdChoice(
                            "Original expense (optional)",
                            refund,
                            mapOf("" to "Unlinked refund") +
                                data.ledger.transactions
                                    .filter { it.kind == "EXPENSE" }
                                    .associate {
                                        it.id to
                                            (it.description.ifBlank { it.category } +
                                                " · " +
                                                Money.format(it.amountMinor) +
                                                " · " +
                                                it.date)
                                    },
                        ) {
                            refund = it
                            data.ledger.transactions
                                .find { tx -> tx.id == it }
                                ?.let { original ->
                                    bucket = original.bucket
                                    category = original.category
                                }
                        }
                    // Splitting is a rare extra, so it waits behind a text action.
                    if (splitExpanded || splits.isNotBlank()) {
                        Field("Categories and amounts", splits) { splits = it }
                        Text(
                            "Example: Food=100; Transport=200. Split amounts must equal the total.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    TextButton(
                        onClick = {
                            splitExpanded = !(splitExpanded || splits.isNotBlank())
                            if (!splitExpanded) splits = ""
                        },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Icon(
                            if (splitExpanded || splits.isNotBlank()) Icons.Default.Remove
                            else Icons.Default.Add,
                            null,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (splitExpanded || splits.isNotBlank()) "Don't split it"
                            else "Split it between categories"
                        )
                    }
                }
            "INCOME" ->
                MoneyEntrySection("Where it came from") {
                    ChoiceChips(
                        "From",
                        category,
                        (listOf(category) + listOf("Salary", "Side money", "Gift", "Other"))
                            .filter { it.isNotBlank() }
                            .distinct(),
                        { category = it },
                    )
                    Field("Description", description) { description = it }
                    accountPicker("Lands in")
                    val profile = data.ledger.profile
                    val minor = runCatching { Money.positive(amount) }.getOrNull()
                    if (profile != null && minor != null && account in budgetAccountIds(data)) {
                        val split =
                            BudgetSplit(profile.needsBp, profile.wantsBp, profile.savingsBp)
                                .allocate(minor)
                        val tokens = yardColors()
                        Text("Your budget split takes", style = MaterialTheme.typography.labelLarge)
                        ShareBar(
                            listOf(
                                Triple("Needs", split[0], tokens.needs),
                                Triple("Wants", split[1], tokens.wants),
                                Triple("Savings", split[2], tokens.savings),
                            )
                        )
                    }
                }
            "TRANSFER" ->
                MoneyEntrySection("Between accounts") {
                    val minor = runCatching { Money.positive(amount) }.getOrNull() ?: 0L
                    val to = data.ledger.accounts.find { it.account.id == destination }
                    MoveAccountRow(
                        "From account",
                        account,
                        accountOptions,
                        accountRow?.let { beforeAfter(it, -minor) },
                    ) {
                        account = it
                        accountChosen = true
                        if (destination == it)
                            destination = accounts.keys.firstOrNull { id -> id != it } ?: ""
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        FilledTonalIconButton(
                            onClick = {
                                val from = account
                                account = destination
                                destination = from
                                accountChosen = true
                            },
                            enabled = !busy && destination in accounts,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(Icons.Default.SwapVert, "Swap from and to")
                        }
                    }
                    MoveAccountRow(
                        "To account",
                        destination,
                        accountOptions.filter { it.id != account },
                        to?.let { beforeAfter(it, minor) },
                    ) {
                        destination = it
                    }
                    if (data.ledger.goals.isNotEmpty())
                        IdChoice(
                            "Savings goal (optional)",
                            goal,
                            mapOf("" to "None") +
                                data.ledger.goals.associate { it.goal.id to it.goal.name },
                        ) {
                            goal = it
                        }
                    data.ledger.goals
                        .firstOrNull { it.goal.id == goal }
                        ?.takeIf { it.goal.targetMinor > 0 }
                        ?.let { chosen ->
                            val after = chosen.savedMinor + minor
                            LinearProgressIndicator(
                                progress = {
                                    (after.toFloat() / chosen.goal.targetMinor).coerceIn(0f, 1f)
                                },
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = yardColors().savings,
                                gapSize = 0.dp,
                                drawStopIndicator = {},
                            )
                            Text(
                                "${chosen.goal.name} · ${Money.format(after)} of " +
                                    Money.format(chosen.goal.targetMinor),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    Field("Description", description) { description = it }
                }
            else ->
                MoneyEntrySection("Fix the balance") {
                    accountPicker("Account")
                    val current = accountRow?.balanceMinor
                    var bankSays by rememberSaveable { mutableStateOf("") }
                    MoneyField("Or: what the bank says it holds (J$)", bankSays) { said ->
                        bankSays = said
                        val target = runCatching { Money.parse(said, true) }.getOrNull()
                        if (target != null && current != null) amount = Money.input(target - current)
                    }
                    Text(
                        "Type the balance on your bank app or statement and the difference is worked out for you.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Field("Description", description) { description = it }
                }
        }
        MoneyEntrySection("When") {
            Field("Date (YYYY-MM-DD)", date) { date = it }
            if (kind == "EXPENSE" || kind == "REFUND")
                accountPicker(if (kind == "REFUND") "Back to" else "Paid from")
        }
        RecordImpact(data, today, kind, amount, account, destination, bucket)
        if (commitment != null && remaining != null) {
            val paid = runCatching { Money.positive(amount) }.getOrNull()
            if (paid != null && paid < remaining)
                MoneyEntrySection("It came to less than reserved") {
                    Tick("This is the whole payment", settleRemainder) { settleRemainder = it }
                    Text(
                        if (settleRemainder)
                            "This payment closes at ${Money.format(paid)} and nothing stays reserved."
                        else
                            "${Money.format(remaining - paid)} stays reserved for the rest of this payment.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            if (paid != null && paid > remaining)
                Text(
                    "${Money.format(paid - remaining)} more than was reserved. The reservation is " +
                        "released and the extra is recorded as ordinary spending, counted once.",
                    style = MaterialTheme.typography.bodySmall,
                )
        }
        if (commitment != null)
            Text(
                if (plannedDestination != null)
                    "This moves the money into " +
                        (accounts[plannedDestination] ?: "the planned account") +
                        " and reduces the reservation, together in one record."
                else
                    "This payment reduces the reservation and records the account movement together.",
                style = MaterialTheme.typography.bodySmall,
            )
    }
}

/** The line under the amount: what this kind of record means for the account it is on. */
private fun recordSubline(
    data: FinanceSnapshot,
    today: LocalDate,
    kind: String,
    account: AccountBalance?,
    bucket: String,
    commitment: Commitment?,
    remaining: Long?,
): String? {
    if (commitment != null && remaining != null)
        return "${Money.format(remaining)} set aside for ${commitment.name}"
    val profile = data.ledger.profile
    return when (kind) {
        "EXPENSE" ->
            if (account != null && isLiabilityKind(account.account.kind))
                "${Money.format(owedMinor(account.balanceMinor))} owed on ${account.account.name}"
            else
                profile
                    ?.let { runCatching { safe(data, today).dailyMinor }.getOrNull() }
                    ?.let { "${Money.format(it)} safe to spend today" }
        "INCOME" ->
            profile?.typicalNetMinor?.takeIf { it > 0 }?.let {
                "Your usual pay is ${Money.format(it)}"
            }
        "TRANSFER" -> "Not spending · your budget stays the same"
        "REFUND" -> "Goes back into ${groupLabel(bucket)}"
        "ADJUSTMENT" ->
            account?.let { "${it.account.name} shows ${Money.format(it.balanceMinor)} now" }
        else -> null
    }
}

@Composable
internal fun IdChoice(
    label: String,
    id: String,
    options: Map<String, String>,
    change: (String) -> Unit,
) = DropdownField(label, id, options, change)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransactionTypePicker(selected: String, change: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
                "EXPENSE" to "Expense",
                "INCOME" to "Income",
                "TRANSFER" to "Transfer",
                "REFUND" to "Refund",
                "ADJUSTMENT" to "Adjustment",
            )
            .forEach { (id, label) ->
                val icon =
                    when (id) {
                        "EXPENSE" -> Icons.Default.NorthEast
                        "INCOME" -> Icons.Default.SouthWest
                        "TRANSFER" -> Icons.Default.SwapHoriz
                        "REFUND" -> Icons.AutoMirrored.Filled.Undo
                        else -> Icons.Default.Tune
                    }
                FilterChip(
                    selected = selected == id,
                    onClick = { change(id) },
                    enabled = !LocalSaving.current,
                    label = { Text(label) },
                    leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
    }
}

/** The title a record screen carries, in the words of the account it is on. */
internal fun recordTitle(kind: String, accountKind: String?): String {
    val family = accountKind?.let(::accountFamily)
    return when (kind) {
        "EXPENSE" ->
            when (family) {
                AccountFamily.CARD -> "Card purchase"
                AccountFamily.LOAN -> "Fee or charge"
                AccountFamily.INSURANCE -> "Pay premium"
                else -> "Expense"
            }
        "INCOME" ->
            when (family) {
                AccountFamily.BOND -> "Coupon received"
                AccountFamily.INVESTMENT -> "Dividend"
                AccountFamily.SAVINGS,
                AccountFamily.EMERGENCY -> "Interest earned"
                AccountFamily.INSURANCE -> "Claim payout"
                else -> "Income"
            }
        "TRANSFER" -> "Move money"
        "REFUND" -> "Refund"
        else -> "Fix balance"
    }
}

/**
 * One line, live as the amount is typed, saying what this record does: to safe to spend and the
 * budget group for an expense, to the 50/30/20 split for pay, to both balances for a transfer.
 */
@Composable
private fun RecordImpact(
    data: FinanceSnapshot,
    today: LocalDate,
    kind: String,
    amount: String,
    accountId: String,
    destinationId: String,
    bucket: String,
) {
    val minor =
        runCatching {
                if (kind == "ADJUSTMENT") Money.parse(amount, true) else Money.positive(amount)
            }
            .getOrNull() ?: return
    val account = data.ledger.accounts.find { it.account.id == accountId } ?: return
    val profile = data.ledger.profile
    val lines = mutableListOf<String>()
    when (kind) {
        "EXPENSE" -> {
            if (account.account.included && profile != null) {
                val before = runCatching { safe(data, today) }.getOrNull()
                if (before != null && before.days > 0)
                    lines +=
                        "Leaves about ${Money.format((before.safeMinor - minor) / before.days)} a day " +
                            "safe to spend (was ${Money.format(before.dailyMinor ?: 0)})."
            }
            if (isLiabilityKind(account.account.kind))
                lines += "Adds ${Money.format(minor)} to what you owe on ${account.account.name}."
        }
        "INCOME" ->
            if (profile != null && account.account.id !in budgetAccountIds(data)) {
                lines +=
                    "Stays out of Needs, Wants and Savings: ${account.account.name} doesn't split income."
            }
        "TRANSFER" -> {
            val to = data.ledger.accounts.find { it.account.id == destinationId }
            if (to != null) {
                lines +=
                    when (accountExperience(to.account.kind).budgetRole) {
                        BudgetRole.RECEIVES_SAVINGS -> "Counts toward your savings share. It isn't spending."
                        BudgetRole.SPENDS_IN -> "Pays the card down. The purchases already counted, so this doesn't count again."
                        BudgetRole.PAID_AS_NEED ->
                            if (to.account.kind == "LOAN")
                                "For a repayment with its interest split out, use Repayment on the loan instead."
                            else "Moves money without counting as spending."
                        else -> "Moves money without counting as income or spending."
                    }
            }
        }
        "ADJUSTMENT" ->
            lines += "A correction is never counted as income or spending."
    }
    if (lines.isEmpty()) return
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun bucketLabel(bucket: String) =
    when (bucket) {
        "NEEDS" -> "Needs"
        "WANTS" -> "Wants"
        else -> "Savings"
    }

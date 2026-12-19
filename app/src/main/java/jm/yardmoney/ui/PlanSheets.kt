package jm.yardmoney.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*

@Composable
internal fun RecurringEditor(
    model: AppModel,
    data: FinanceSnapshot,
    existing: BillTemplate?,
    scope: String?,
    busy: Boolean,
    close: () -> Unit,
) {
    RecurringEditorContent(data, existing, model.repo.today, scope, busy, close) { template, linked
        ->
        model.act(close) {
            if (existing != null) model.repo.updateRecurring(template)
            else
                model.repo.addCommitment(
                    template.name,
                    template.kind,
                    template.amountMinor,
                    LocalDate.parse(template.firstDate),
                    frequency = template.frequency,
                    submissionKey = template.id,
                    accountId = template.accountId,
                    bucket = template.bucket,
                    category = template.category,
                    groupName = template.groupName,
                    notes = template.notes,
                    customDays = template.customDays,
                    linkedTransactionId = linked,
                    dueTime = template.dueTime,
                )
        }
    }
}

@Composable
internal fun RecurringEditorContent(
    data: FinanceSnapshot,
    existing: BillTemplate?,
    today: LocalDate,
    scope: String?,
    busy: Boolean,
    close: () -> Unit,
    save: (BillTemplate, String?) -> Unit,
) {
    val key = rememberSaveable { existing?.id ?: FinanceRepository.id() }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var amount by rememberSaveable {
        mutableStateOf(existing?.amountMinor?.let { Money.format(it).removePrefix("J$") } ?: "")
    }
    var frequency by rememberSaveable { mutableStateOf(existing?.frequency ?: "MONTHLY") }
    val nextDate = existing?.let { t ->
        data.ledger.commitments
            .filter { it.commitment.occurrenceKey.startsWith("${t.id}@") && it.remainingMinor > 0 }
            .minByOrNull { it.commitment.dueDate ?: "9999" }
            ?.commitment
            ?.dueDate
    }
    var due by rememberSaveable {
        mutableStateOf(nextDate ?: existing?.firstDate ?: today.toString())
    }
    var bucket by rememberSaveable { mutableStateOf(existing?.bucket ?: "NEEDS") }
    var category by rememberSaveable { mutableStateOf(existing?.category ?: "Other") }
    var group by rememberSaveable { mutableStateOf(existing?.groupName ?: "Other") }
    var dueTime by rememberSaveable { mutableStateOf(existing?.dueTime ?: "09:00") }
    var moreOptions by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    var customDays by rememberSaveable { mutableStateOf((existing?.customDays ?: 1).toString()) }
    var account by rememberSaveable { mutableStateOf(existing?.accountId ?: scope ?: "") }
    var liability by rememberSaveable { mutableStateOf(existing?.liabilityAccountId ?: "") }
    var variableAmount by rememberSaveable { mutableStateOf(existing?.variableAmount == true) }
    var matchChoice by rememberSaveable { mutableStateOf<String?>(null) }
    val parsed = runCatching { Money.positive(amount) }.getOrNull()
    val days = customDays.toIntOrNull() ?: 0
    val valid =
        name.isNotBlank() &&
            parsed != null &&
            runCatching { LocalDate.parse(due) >= today.minusYears(1) }.getOrDefault(false) &&
            (frequency != "CUSTOM" || days in 1..3650)
    // A prior payment is linked to a historical occurrence; the next due date stays unpaid.
    val match =
        if (existing == null && parsed != null)
            data.ledger.transactions.firstOrNull { tx ->
                tx.kind == "EXPENSE" &&
                    tx.amountMinor == parsed &&
                    tx.bucket == bucket &&
                    tx.date <= due &&
                    runCatching { LocalDate.parse(tx.date) >= LocalDate.parse(due).minusDays(31) }
                        .getOrDefault(false) &&
                    tx.description.equals(name.trim(), true) &&
                    (account.isEmpty() ||
                        data.accountEntries.any {
                            it.transactionId == tx.id && it.accountId == account
                        })
            }
        else null
    PlanDesignTheme {
        MoneyEntrySheet(
            if (existing == null) "New recurring payment" else "Edit recurring payment",
            "Save payment",
            busy,
            valid,
            save = {
                save(
                    BillTemplate(
                        key,
                        name.trim(),
                        if (bucket == "SAVINGS") "SAVINGS" else "BILL",
                        requireNotNull(parsed),
                        due,
                        frequency,
                        LocalDate.parse(due).dayOfMonth,
                        active = existing?.active ?: true,
                        bucket = bucket,
                        category = category,
                        groupName = group,
                        notes = notes,
                        accountId = account.ifBlank { null },
                        customDays = days.coerceAtLeast(1),
                        dueTime = dueTime,
                        // What links this series to a plan is not edited here, so it is carried
                        // through rather than cleared.
                        variableAmount = variableAmount,
                        liabilityAccountId = liability.ifBlank { null },
                        endDate = existing?.endDate,
                    ),
                    match?.id?.takeIf { matchChoice == it },
                )
            },
            close = close,
            keyValue = "",
            dirty = name.isNotBlank() || amount.isNotBlank(),
        ) {
            val pardnaAccount = existing?.id?.let(FinanceRepository::pardnaAccountId)
            if (pardnaAccount != null)
                PlanMuted(
                    "These throws come from a pardna plan. Change the hand or how often you throw " +
                        "on the pardna account itself, in Accounts, and these dates follow."
                )
            PlanTextField("Name", name) { name = it }
            PlanMoneyField("Amount in J$", amount) { amount = it }
            PlanMuted("How often")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("DAILY", "WEEKLY", "FORTNIGHTLY", "MONTHLY", "QUARTERLY", "YEARLY", "CUSTOM")
                    .forEach { value ->
                        PlanChip(
                            frequency == value,
                            { frequency = value },
                            { Text(value.lowercase().replaceFirstChar { it.uppercase() }) },
                            shape = CircleShape,
                        )
                    }
            }
            if (frequency == "CUSTOM")
                Field("Repeat every number of days", customDays) { customDays = it }
            DateDropdown("Next payment", due, optional = false, window = DateWindow.Any) {
                due = it
            }
            PlanMuted("Budget category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("NEEDS", "WANTS", "SAVINGS").forEach { value ->
                    PlanChip(
                        bucket == value,
                        { bucket = value },
                        { Text(value.lowercase().replaceFirstChar { it.uppercase() }) },
                        shape = CircleShape,
                    )
                }
            }
            val categories =
                (listOf(
                        "Transportation",
                        "Utilities",
                        "Housing",
                        "Groceries",
                        "Dining",
                        "Entertainment",
                        "Health",
                        "Other",
                    ) + data.splits.map { it.category })
                    .distinct()
            PlanSelectField(
                "Expense category",
                category,
                (categories + category).distinct().associateWith { it },
            ) {
                category = it
            }

            val groups =
                (listOf(
                        "Housing",
                        "Transportation",
                        "Utilities",
                        "Subscriptions",
                        "Savings",
                        "Other",
                    ) + data.recurringGroups.map { it.name } + data.templates.map { it.groupName })
                    .distinct()
            PlanSelectField("Group", group, groups.associateWith { it }) { group = it }
            DropdownField(
                "Funding account",
                account,
                mapOf("" to "All accounts · unassigned") +
                    data.ledger.accounts.associate { it.account.id to it.account.name },
            ) {
                account = it
            }
            val liabilities =
                data.ledger.accounts.filter { isLiabilityKind(it.account.kind) }
            if (liabilities.isNotEmpty()) {
                DropdownField(
                    "Pays down",
                    liability,
                    mapOf("" to "Nothing · ordinary spending") +
                        liabilities.associate { it.account.id to it.account.name },
                ) {
                    liability = it
                }
                PlanMuted(
                    "Naming a loan or card makes each payment split between its interest and the " +
                        "debt, and reduce the balance."
                )
            }
            Tick("The amount changes each time", variableAmount) { variableAmount = it }
            PlanMuted(
                "For a payment that is never quite the same, such as a loan or a metered bill. " +
                    "The amount above is only what to plan for."
            )
            if (parsed != null && (frequency != "CUSTOM" || days > 0)) {
                val annual = IncomeEstimate.annual(parsed, frequency, days.coerceAtLeast(1))
                HomePanel {
                    Text(
                        "About ${Money.format(IncomeEstimate.scale(annual, 1, 12))} a month · ${Money.format(annual)} a year",
                        fontWeight = FontWeight.Bold,
                    )
                    PlanMuted(
                        "Set aside ${Money.format(IncomeEstimate.scale(annual, 1, 52))} a week."
                    )
                }
            }
            if (match != null)
                Surface(
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, yardColors().warning),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Looks like one you already recorded",
                            color = yardColors().warning,
                            fontWeight = FontWeight.Bold,
                        )
                        PlanMuted(
                            "${match.description} · ${Money.format(match.amountMinor)} · ${homeDate(match.date)} in Activity"
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlanChip(
                                matchChoice == match.id,
                                { matchChoice = match.id },
                                { Text("Link it") },
                            )
                            PlanChip(
                                matchChoice == "separate",
                                { matchChoice = "separate" },
                                { Text("Keep separate") },
                            )
                        }
                    }
                }
            PlanTextField("Notes · optional", notes, false) { notes = it }
        }
    }
}

@Composable
private fun PlanTextField(
    label: String,
    value: String,
    singleLine: Boolean = true,
    change: (String) -> Unit,
) {
    TextField(
        value,
        change,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        shape = MaterialTheme.shapes.medium,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            ),
    )
}

@Composable
internal fun SafeExplanation(
    data: FinanceSnapshot,
    today: LocalDate,
    open: (String) -> Unit,
    close: () -> Unit,
) {
    val totals = planTotals(data, today)
    val result = safe(data, today)
    val p = data.ledger.profile!!
    PlanDesignTheme {
        StagedEditSheet("How this is worked out", "", false, false, close) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Safe to spend today", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    Text(
                        Money.format(result.dailyMinor ?: 0),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = PlanDisplayFont,
                    )
                    Text(
                        if (result.days > 0)
                            "${result.days} days to payday · ${homeDate(p.nextPayday)}"
                        else "Payday has arrived. Start a new pay period."
                    )
                }
            }
            HomePanel {
                if (p.grossMinor == null && p.actualNetMinor == null) {
                    ExplanationRow(
                        "Spendable account balances",
                        "From your accounts",
                        result.availableMinor,
                    )
                    ExplanationRow(
                        "Reserved money",
                        "Unpaid bills and savings before payday",
                        -result.protectedMinor,
                    )
                } else {
                    ExplanationRow("Take-home pay", "Net, from Income", totals.income)
                    ExplanationRow(
                        "Set aside for savings",
                        "${InputFormat.percent(p.savingsBp)} target",
                        -totals.allocation[2],
                    )
                    ExplanationRow(
                        "Recurring still due",
                        "Before payday, Needs and Wants",
                        -Money.sum(totals.committed.take(2)),
                    )
                    ExplanationRow(
                        "Spent so far",
                        "Needs and Wants",
                        -Money.sum(totals.spent.take(2)),
                    )
                }
                ExplanationRow("Left to spend", "", result.safeMinor)
                if (result.days > 0)
                    PlanMuted(
                        "${Money.format(result.safeMinor)} ÷ ${result.days} days = ${Money.format(result.dailyMinor ?: 0)} a day"
                    )
            }
            PlanMuted(
                "Pay a bill and it moves from ‘still due’ to ‘spent’. Linked payments count once. Savings already moved count toward your savings target."
            )
            if (p.grossMinor == null && p.actualNetMinor == null)
                PlanMuted(
                    "Configure Income to use the take-home pay calculation. Until then, Home uses your spendable balances less reservations."
                )
            FlowRow(
                Modifier.fillMaxWidth(),
                maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { open("planIncome") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("Edit income")
                }
                OutlinedButton(
                    onClick = { open("planRecurring") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("Edit recurring")
                }
            }
        }
    }
}

@Composable
private fun ExplanationRow(label: String, subtitle: String, amount: Long) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            if (subtitle.isNotEmpty()) PlanMuted(subtitle)
        }
        Text(
            if (amount < 0) "−${Money.format(-amount)}" else Money.format(amount),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanSelectField(
    label: String,
    selected: String,
    options: Map<String, String>,
    change: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val enabled = !LocalSaving.current
    ExposedDropdownMenuBox(expanded, { if (enabled) expanded = it }, Modifier.fillMaxWidth()) {
        TextField(
            options[selected] ?: selected,
            {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier =
                Modifier.fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            shape = MaterialTheme.shapes.medium,
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { (key, value) ->
                DropdownMenuItem(
                    text = { Text(value) },
                    onClick = {
                        change(key)
                        expanded = false
                    },
                )
            }
        }
    }
}

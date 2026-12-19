package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import jm.yardmoney.AppModel
import jm.yardmoney.core.Money
import jm.yardmoney.core.PayFrequency
import jm.yardmoney.data.AccountBalance
import jm.yardmoney.data.FinanceRepository
import jm.yardmoney.data.FinanceSnapshot
import jm.yardmoney.data.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val payFrequencyLabels =
    mapOf(
        "WEEKLY" to "Weekly",
        "FORTNIGHTLY" to "Every two weeks",
        "TWICE_MONTHLY" to "Twice a month",
        "MONTHLY" to "Monthly",
        "IRREGULAR" to "Irregular",
    )

/** Every setting of one money account: name, type, opening balance, spendable, and delete. */
@Composable
internal fun AccountEditor(
    model: AppModel,
    row: AccountBalance,
    busy: Boolean,
    close: () -> Unit,
    openRoute: (String) -> Unit = {},
    /** The whole snapshot, so the balance is named from the account's own terms. */
    data: FinanceSnapshot? = null,
    delete: () -> Unit,
) {
    val account = row.account
    var name by rememberSaveable { mutableStateOf(account.name) }
    var kind by rememberSaveable { mutableStateOf(account.kind) }
    var opening by rememberSaveable { mutableStateOf(Money.input(account.openingMinor)) }
    var included by rememberSaveable { mutableStateOf(account.included) }
    var splitsIncome by rememberSaveable { mutableStateOf(account.budgetSplit) }
    var target by
        rememberSaveable { mutableStateOf(account.targetMinor?.let(Money::input) ?: "") }
    val openingMinor = runCatching { Money.parse(opening.ifBlank { "0" }, true) }.getOrNull()
    val targetMinor =
        if (target.isBlank()) null else runCatching { Money.parse(target) }.getOrNull()
    val targetValid = target.isBlank() || targetMinor != null
    // An emergency fund can aim at months of essential spending or at a fixed amount.
    val savedMode =
        when (account.targetMonths) {
            null -> if (account.targetMinor == null) "NONE" else "AMOUNT"
            3 -> "3"
            6 -> "6"
            else -> "CUSTOM"
        }
    var targetMode by rememberSaveable { mutableStateOf(savedMode) }
    var customMonths by rememberSaveable { mutableStateOf(account.targetMonths?.toString() ?: "") }
    val targetMonths =
        when (targetMode) {
            "3" -> 3
            "6" -> 6
            "CUSTOM" -> customMonths.toIntOrNull()?.takeIf { it in 1..FinanceRepository.MAX_TARGET_MONTHS }
            else -> null
        }
    val essentials = data?.let { essentialMonthlySpend(it, model.repo.today) }
    var rate by rememberSaveable {
        mutableStateOf(account.interestRateBp?.let { java.math.BigDecimal(it).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: "")
    }
    val rateBp =
        rate.trim().takeIf { it.isNotEmpty() }?.let {
            runCatching { java.math.BigDecimal(it).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).intValueExact() }
                .getOrNull()
                ?.takeIf { bp -> bp in 0..FinanceRepository.MAX_INTEREST_BP }
        }
    val rateValid = rate.isBlank() || rateBp != null
    val monthsValid = targetMode != "CUSTOM" || targetMonths != null
    val emergencyTargetMinor =
        when (targetMode) {
            "NONE" -> null
            "AMOUNT" -> targetMinor
            else -> targetMonths?.let { m -> essentials?.let { it * m } }
        }
    val dirty =
        targetMode != savedMode ||
            (targetMonths ?: -1) != (account.targetMonths ?: -1) ||
            rateBp != account.interestRateBp ||
        name != account.name ||
            kind != account.kind ||
            openingMinor != account.openingMinor ||
            included != account.included ||
            splitsIncome != account.budgetSplit ||
            target != (account.targetMinor?.let(Money::input) ?: "")
    val canSave =
        name.isNotBlank() &&
            openingMinor != null &&
            targetValid &&
            rateValid &&
            (kind != "EMERGENCY" || monthsValid) &&
            kind in FinanceRepository.ACCOUNT_KINDS
    // The balance preview follows the opening balance while it is being edited.
    val balancePreview = openingMinor?.let { row.balanceMinor - account.openingMinor + it }
    val deleteBlocker by
        produceState<String?>("Checking…", account.id, row.balanceMinor) {
            value =
                runCatching { withContext(Dispatchers.IO) { model.repo.accountDeleteBlocker(account.id) } }
                    // If the check itself fails, leave Delete available: deleteAccount checks again.
                    .getOrNull()
        }
    MoneyEntrySheet(
        "Account settings",
        "Save changes",
        busy,
        canSave,
        {
            model.act(close) {
                model.repo.editAccount(
                    account.id,
                    name,
                    included,
                    kind,
                    openingMinor ?: 0,
                    if (kind == "EMERGENCY") emergencyTargetMinor else targetMinor,
                    changeTarget = true,
                    budgetSplit = splitsIncome,
                    targetMonths = targetMonths.takeIf { kind == "EMERGENCY" && targetMode in setOf("3", "6", "CUSTOM") },
                    interestRateBp = rateBp,
                    changeInterest = true,
                )
            }
        },
        close,
        dirty = dirty,
        keyValue = account.id,
    ) {
        MoneyEntrySection(
            if (data != null && kind == account.kind) accountBalanceLabel(account, data)
            else accountBalanceLabel(kind)
        ) {
            Text(
                Money.format(accountDisplayMinor(kind, balancePreview ?: row.balanceMinor)),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                accountBalanceNote(
                    account.copy(kind = kind, included = included, targetMinor = targetMinor),
                    balancePreview ?: row.balanceMinor,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoneyEntrySection("Details") {
            Field("Account name", name) { name = it }
            AccountKindPicker(kind) { kind = it }
            if (kind != account.kind)
                Text(
                    "Changing the type clears the terms the old type carried. Records and balance stay.",
                    style = MaterialTheme.typography.bodySmall,
                )
        }
        accountTermsRoute(kind, account.id)?.let { route ->
            if (kind == account.kind)
                MoneyEntrySection(
                    when (kind) {
                        "CREDIT_CARD" -> "Card terms"
                        "LOAN" -> "Loan terms"
                        else -> "Pardna plan"
                    }
                ) {
                    Text(
                        when (kind) {
                            "CREDIT_CARD" ->
                                "The limit, statement and due days, interest rate and minimum payment."
                            "LOAN" ->
                                "What was borrowed, the rate, the instalment and when payments fall due."
                            else ->
                                "The banker, the hand, how often you throw and when your hand comes round."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(
                        onClick = { openRoute(route) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text("Edit these terms")
                    }
                }
        }
        if (kind == "EMERGENCY")
            MoneyEntrySection("Target") {
                DropdownField(
                    "Aim for",
                    targetMode,
                    linkedMapOf(
                        "3" to "3 months of essentials",
                        "6" to "6 months of essentials",
                        "CUSTOM" to "Another number of months",
                        "AMOUNT" to "A fixed amount",
                        "NONE" to "No target",
                    ),
                ) {
                    targetMode = it
                }
                if (targetMode == "CUSTOM")
                    Field("Months of essentials", customMonths) { customMonths = it.filter(Char::isDigit).take(3) }
                if (targetMode == "AMOUNT") MoneyField("Target (J$)", target) { target = it }
                Text(
                    when {
                        targetMode == "NONE" -> "No target: the fund still shows how many months it covers."
                        targetMode == "AMOUNT" -> "How big you want this fund to be."
                        essentials == null ->
                            "Essentials are your Needs spending. Record a month of it to turn months into an amount."
                        else ->
                            "Essentials (Needs) cost about ${Money.format(essentials)} a month" +
                                (emergencyTargetMinor?.let { ", so the target is ${Money.format(it)}." } ?: ".")
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        if (kind in FinanceRepository.INTEREST_KINDS)
            MoneyEntrySection("Interest") {
                Field("Interest rate (% a year)", rate) { rate = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) }
                Text(
                    if (rateValid) "What the bank pays a year. Leave it blank if you don't know."
                    else "Enter a rate between 0 and 100.",
                    style = MaterialTheme.typography.bodySmall,
                    color =
                        if (rateValid) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                )
            }
        MoneyEntrySection("Spending") {
            DropdownField(
                "Safe to spend",
                if (included) "Included" else "Protected",
                mapOf(
                    "Included" to "Included in safe to spend",
                    "Protected" to "Protected (bills and savings)",
                ),
            ) {
                included = it == "Included"
            }
            Text(
                "Protected balances stay out of safe to spend. This changes your plan, not the money in the account.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (canFundBudget(kind)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Use Needs, Wants and Savings", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Income received here is split 50/30/20. Off, it is recorded but left out of the split.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = splitsIncome, onCheckedChange = { splitsIncome = it })
                }
            }
        }
        MoneyEntrySection(if (isLiabilityKind(kind)) "Starting balance" else "Opening balance") {
            Field("Opening balance (J$)", opening) { opening = it }
            Text(
                if (isLiabilityKind(kind))
                    "What was already owed before your first YardMoney record. Enter it as a negative amount, such as −45000."
                else
                    "The amount in the account before your first YardMoney record. Changing it moves the current balance by the same amount.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        MoneyEntrySection("Fix balance") {
            Text(
                "When the balance here doesn't match the bank or what you count, record the difference.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = { openRoute("adjust:${account.id}") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(if (accountFamily(kind) == AccountFamily.INVESTMENT) "Update value" else "Fix balance")
            }
        }
        MoneyEntrySection("Delete account") {
            Text(
                deleteBlocker
                    ?: "Bills assigned to this account become unassigned. Its spending limits and category rules are removed.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = delete,
                enabled = !busy && deleteBlocker == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text("Delete account")
            }
        }
    }
}

@Composable
internal fun DeleteAccountDialog(
    model: AppModel,
    name: String,
    id: String,
    busy: Boolean,
    close: () -> Unit,
) =
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Delete $name?") },
        text = {
            Text(
                "Bills assigned to it become unassigned. Its spending limits and category rules are removed. This cannot be undone."
            )
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = { model.act(close, "Account deleted") { model.repo.deleteAccount(id) } },
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = close, shape = MaterialTheme.shapes.small) { Text("Keep") }
        },
    )

/** Your name and pay details, which setup asked for once. */
@Composable
internal fun ProfileEditor(model: AppModel, profile: Profile, busy: Boolean, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(profile.name) }
    var income by rememberSaveable {
        mutableStateOf(if (profile.typicalNetMinor == 0L) "" else Money.input(profile.typicalNetMinor))
    }
    var frequency by rememberSaveable { mutableStateOf(profile.frequency) }
    var first by rememberSaveable { mutableStateOf(profile.anchorDay.toString()) }
    var second by rememberSaveable { mutableStateOf(profile.secondDay.toString()) }
    val incomeMinor = runCatching { Money.parse(income.ifBlank { "0" }) }.getOrNull()
    val firstDay = first.toIntOrNull()
    val secondDay = second.toIntOrNull()
    val daysValid =
        firstDay != null &&
            secondDay != null &&
            firstDay in 1..31 &&
            secondDay in 1..31 &&
            (frequency != "TWICE_MONTHLY" || firstDay < secondDay)
    val dirty =
        name != profile.name ||
            incomeMinor != profile.typicalNetMinor ||
            frequency != profile.frequency ||
            firstDay != profile.anchorDay ||
            secondDay != profile.secondDay
    MoneyEntrySheet(
        "Your profile",
        "Save profile",
        busy,
        incomeMinor != null && daysValid && frequency in payFrequencyLabels,
        {
            model.act(close) {
                model.repo.editProfile(name, incomeMinor ?: 0, frequency, firstDay ?: 1, secondDay ?: 1)
            }
        },
        close,
        dirty = dirty,
        keyValue = "profile",
    ) {
        MoneyEntrySection("About you") {
            Field("What should we call you?", name) { name = it }
        }
        MoneyEntrySection("Pay") {
            Field("Typical take-home pay (J$; optional)", income) { income = it }
            Text(
                "This guides your plan; it does not add money to your account.",
                style = MaterialTheme.typography.bodySmall,
            )
            DropdownField(
                "How often are you paid?",
                frequency,
                PayFrequency.entries.associate { it.name to (payFrequencyLabels[it.name] ?: it.name) },
            ) {
                frequency = it
            }
            if (frequency == "MONTHLY" || frequency == "TWICE_MONTHLY")
                Field("Monthly pay day (1–31)", first) { first = it }
            if (frequency == "TWICE_MONTHLY") {
                Field("Second monthly pay day (1–31)", second) { second = it }
                if (!daysValid)
                    Text(
                        "The second pay day must come after the first.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
            Text(
                "Your next payday stays ${profile.nextPayday}. To change it, use Start a new period in Plan.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

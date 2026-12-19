package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/** Hosts the small forms and confirmations opened by route name (see MainPages). */
@Composable
internal fun MainForms(
    model: AppModel,
    data: FinanceSnapshot,
    scope: String?,
    busy: Boolean,
    form: String?,
    setForm: (String?) -> Unit,
) {
    val close = { setForm(null) }
    val route = form.orEmpty()
    // Everything after the first colon is a record id ("editTx:<id>").
    val id = route.substringAfter(':')
    if (route == "missingRecord") MissingRecordNotice(close)
    key(form) {
        when {
            route == "categoryRules" ->
                StagedEditSheet("Category rules", "", busy, false, close) {
                    CategoryRulesPage(
                        data.categoryRules.map { it.suggestion() },
                        edit = { setForm("editRule:$it") },
                        add = { setForm("categoryRule") },
                    )
                }
            route == "categoryRule" ->
                CategoryRuleEditor(model, data, null, busy) { setForm("categoryRules") }
            route.startsWith("editRule:") -> {
                val rule = data.categoryRules.find { it.id == id }
                if (rule == null) MissingRecordNotice(close)
                else CategoryRuleEditor(model, data, rule, busy) { setForm("categoryRules") }
            }
            route == "account" || route.startsWith("account:") ->
                NewAccountEditor(model, busy, close, route.substringAfter(':', "").ifEmpty { null }) {
                    setForm(it)
                }
            route == "goal" -> GoalDetailEditor(model, data, null, busy, close, setForm)
            route.startsWith("editGoal:") -> {
                val goal = data.ledger.goals.firstOrNull { it.goal.id == id }
                if (goal == null) MissingRecordNotice(close)
                else
                    GoalDetailEditor(model, data, goal, busy, close, setForm) {
                        setForm("deleteGoal:$id")
                    }
            }
            route.startsWith("deleteGoal:") -> {
                val goal = data.ledger.goals.firstOrNull { it.goal.id == id }
                if (goal == null) MissingRecordNotice(close)
                else
                    RemoveDialog(
                        "Delete ${goal.goal.name}?",
                        "Its items go with it. Nothing is removed from your accounts, and recorded savings stay in your activity.",
                        busy,
                        close,
                    ) {
                        model.act(close, "Goal deleted") { model.repo.deleteGoal(id) }
                    }
            }
            route.startsWith("goalItems:") -> {
                val goal = data.ledger.goals.firstOrNull { it.goal.id == id }
                if (goal == null) MissingRecordNotice(close)
                else GoalItemsSheet(model, data, goal, busy, close, setForm)
            }
            route.startsWith("goalItem:") -> {
                if (data.ledger.goals.none { it.goal.id == id }) MissingRecordNotice(close)
                else
                    GoalItemEditor(
                        model,
                        data,
                        id,
                        null,
                        busy,
                        close = { setForm("goalItems:$id") },
                    )
            }
            route.startsWith("editGoalItem:") -> {
                val item = data.accountTypes.goalItems.firstOrNull { it.id == id }
                if (item == null) MissingRecordNotice(close)
                else
                    GoalItemEditor(
                        model,
                        data,
                        item.goalId,
                        item,
                        busy,
                        close = { setForm("goalItems:${item.goalId}") },
                    ) {
                        setForm("deleteGoalItem:$id")
                    }
            }
            route.startsWith("deleteGoalItem:") -> {
                val item = data.accountTypes.goalItems.firstOrNull { it.id == id }
                if (item == null) MissingRecordNotice(close)
                else
                    RemoveDialog(
                        "Remove ${item.name}?",
                        "It comes off this goal's list. The goal's target does not change.",
                        busy,
                        close,
                    ) {
                        model.act({ setForm("goalItems:${item.goalId}") }, "Item removed") {
                            model.repo.deleteGoalItem(id)
                        }
                    }
            }
            route == "safeExplanation" ->
                SafeExplanation(
                    scopedFinance(data, scope),
                    model.repo.today,
                    { setForm(it) },
                    close,
                )
            route == "recurring" -> RecurringEditor(model, data, null, scope, busy, close)
            route.startsWith("editRecurring:") -> {
                val template = data.templates.find { it.id == id }
                if (template == null) MissingRecordNotice(close)
                else RecurringEditor(model, data, template, scope, busy, close)
            }
            route == "recurringGroup" -> RecurringGroupEditor(model, busy, close)
            route.startsWith("toggleRecurring:") || route.startsWith("deleteRecurring:") -> {
                val template = data.templates.find { it.id == id }
                if (template == null) MissingRecordNotice(close)
                else
                    AlertDialog(
                        onDismissRequest = close,
                        title = {
                            Text(
                                if (route.startsWith("delete")) "Delete ${template.name}?"
                                else if (template.active) "Pause ${template.name}?"
                                else "Resume ${template.name}?"
                            )
                        },
                        text = {
                            Text(
                                if (route.startsWith("delete"))
                                    "Unpaid dates are removed. Paid history stays in Activity."
                                else
                                    "Paused payments are excluded from your plan. Resuming restores unpaid dates, including overdue payments."
                            )
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    model.act(close) {
                                        if (route.startsWith("delete"))
                                            model.repo.deleteRecurring(id)
                                        else model.repo.setRecurringActive(id, !template.active)
                                    }
                                },
                            ) {
                                Text("Confirm")
                            }
                        },
                        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
                    )
            }
            route == "commitment" ->
                ReservationEditor(model, data, null, scope, busy, close = close)
            route == "split" -> data.ledger.profile?.let { BudgetForm(model, it, busy, close) }
            route == "payday" ->
                data.ledger.profile?.let { NewPeriodEditor(model, it, busy, close) }
            route == "limit" -> LimitEditor(model, data, null, scope, busy, close)
            route.startsWith("editLimit:") ->
                data.limits
                    .find { it.id == id }
                    ?.let { LimitEditor(model, data, it, scope, busy, close) }
            route.startsWith("editTx:") -> {
                val t = data.ledger.transactions.firstOrNull { it.id == id }
                if (t == null) MissingRecordNotice(close)
                else RecordEditor(model, data, t, busy, close) { setForm("delete:${t.id}") }
            }
            route.startsWith("editAccount:") -> {
                val row = data.ledger.accounts.firstOrNull { it.account.id == id }
                if (row == null) MissingRecordNotice(close)
                else
                    AccountEditor(model, row, busy, close, setForm, data) {
                        setForm("deleteAccount:$id")
                    }
            }
            // The terms an account's type carries, each opened from that account.
            route.startsWith("creditTerms:") -> {
                val row = data.ledger.accounts.firstOrNull { it.account.id == id }
                if (row == null) MissingRecordNotice(close)
                else
                    CreditTermsEditor(
                        model,
                        row,
                        data.accountTypes.credit(id),
                        busy,
                        close,
                    )
            }
            route.startsWith("loanTerms:") -> {
                val row = data.ledger.accounts.firstOrNull { it.account.id == id }
                if (row == null) MissingRecordNotice(close)
                else LoanTermsEditor(model, row, data.accountTypes.loan(id), busy, close)
            }
            route.startsWith("pardnaPlan:") -> {
                val row = data.ledger.accounts.firstOrNull { it.account.id == id }
                if (row == null) MissingRecordNotice(close)
                else PardnaPlanEditor(model, row, data.accountTypes.pardna(id), busy, close)
            }
            route.startsWith("holding:") -> {
                if (data.ledger.accounts.none { it.account.id == id }) MissingRecordNotice(close)
                else HoldingEditor(model, id, null, busy, close)
            }
            route.startsWith("editHolding:") -> {
                val holding = data.accountTypes.holdings.firstOrNull { it.id == id }
                if (holding == null) MissingRecordNotice(close)
                else
                    HoldingEditor(model, holding.accountId, holding, busy, close) {
                        setForm("deleteHolding:$id")
                    }
            }
            route.startsWith("deleteHolding:") -> {
                val holding = data.accountTypes.holdings.firstOrNull { it.id == id }
                if (holding == null) MissingRecordNotice(close)
                else
                    RemoveDialog(
                        "Remove ${holding.name}?",
                        "The money you transferred into this account stays where it is. Record a withdrawal if it came back out.",
                        busy,
                        close,
                    ) {
                        model.act(close, "Holding removed") { model.repo.deleteHolding(id) }
                    }
            }
            route.startsWith("revalue:") -> {
                val holding = data.accountTypes.holdings.firstOrNull { it.id == id }
                if (holding == null) MissingRecordNotice(close)
                else RevalueHoldingSheet(model, holding, busy, close)
            }
            route.startsWith("policy:") -> {
                if (data.ledger.accounts.none { it.account.id == id }) MissingRecordNotice(close)
                else PolicyEditor(model, id, null, busy, close)
            }
            route.startsWith("editPolicy:") -> {
                val policy = data.accountTypes.policies.firstOrNull { it.id == id }
                if (policy == null) MissingRecordNotice(close)
                else
                    PolicyEditor(model, policy.accountId, policy, busy, close) {
                        setForm("deletePolicy:$id")
                    }
            }
            route.startsWith("deletePolicy:") -> {
                val policy = data.accountTypes.policies.firstOrNull { it.id == id }
                if (policy == null) MissingRecordNotice(close)
                else
                    RemoveDialog(
                        "Remove this policy?",
                        "Premiums already recorded stay in your activity. This only removes the policy's details.",
                        busy,
                        close,
                    ) {
                        model.act(close, "Policy removed") { model.repo.deletePolicy(id) }
                    }
            }
            route.startsWith("deleteAccount:") -> {
                val account = data.ledger.accounts.firstOrNull { it.account.id == id }?.account
                if (account == null) MissingRecordNotice(close)
                else DeleteAccountDialog(model, account.name, account.id, busy, close)
            }
            route == "profile" -> data.ledger.profile?.let { ProfileEditor(model, it, busy, close) }
            route.startsWith("editCommit:") ->
                data.ledger.commitments
                    .find { it.commitment.id == id }
                    ?.let { ReservationEditor(model, data, it, scope, busy, close = close) }
            route.startsWith("delete:") ->
                AlertDialog(
                    onDismissRequest = close,
                    title = { Text("Delete transaction?") },
                    text = {
                        Text(
                            "This removes the account movement, linked receipt prices and payments against bills or goals. Your balances will update."
                        )
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !busy,
                            onClick = { model.act(close) { model.repo.deleteTransaction(id) } },
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text("Delete")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = close, shape = MaterialTheme.shapes.small) {
                            Text("Keep")
                        }
                    },
                )
            route.startsWith("receipt:") ->
                data.receipt.receipts
                    .find { it.id == id }
                    ?.let { ReceiptDetails(model, it, busy, close) }
            // key() makes this when an expression, so it must be exhaustive.
            else -> Unit
        }
    }
}

/** A plain confirmation before something is taken away. */
@Composable
internal fun RemoveDialog(
    title: String,
    detail: String,
    busy: Boolean,
    close: () -> Unit,
    remove: () -> Unit,
) =
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { Text(detail) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = remove, shape = MaterialTheme.shapes.small) {
                Text("Remove")
            }
        },
        dismissButton = {
            TextButton(onClick = close, shape = MaterialTheme.shapes.small) { Text("Keep") }
        },
    )

@Composable
internal fun MissingRecordNotice(close: () -> Unit) {
    // A record saved a moment ago, such as a new account going on to its terms, can take a
    // frame or two to reach the snapshot, so wait briefly before calling it missing.
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1500)
        waited = true
    }
    if (!waited) return
    // Saved routes can outlive a record removed by another writer or a restored backup.
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Record unavailable") },
        text = { Text("This record is no longer available.") },
        confirmButton = { TextButton(onClick = close) { Text("OK") } },
    )
}

package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import jm.yardmoney.core.Money
import jm.yardmoney.core.RepeatExpense

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickAddContent(
    line: String,
    draft: QuickAddDraft,
    accounts: List<IdentityOption>,
    categories: List<IdentityOption>,
    repeats: List<RepeatExpense>,
    issues: List<String>,
    busy: Boolean,
    canSave: Boolean,
    onLine: (String) -> Unit,
    onDraft: (QuickAddDraft) -> Unit,
    onRepeat: (RepeatExpense, Boolean) -> Unit,
    onSave: () -> Unit,
    onAction: (QuickAddAction) -> Unit,
    showSaveAction: Boolean = true,
) {
    var optionalFields by rememberSaveable { mutableStateOf(false) }
    MoneyEntrySection("Expense") {
        Row {
            Box(Modifier.weight(1f)) { Field("What did you spend?", line, onLine) }
            InfoNote(
                "Try taxi 600 cash yesterday. The line fills the fields below. Nothing is saved until you confirm.",
                title = "Smart line",
            )
        }
        if (issues.isNotEmpty())
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Check your entry", style = MaterialTheme.typography.titleSmall)
                    Text(issues.distinct().joinToString("\n"))
                }
            }
        MoneyField("Amount (J$)", draft.amount, change = { onDraft(draft.copy(amount = it)) })
        IdentityPicker("Account", draft.accountId, accounts) { onDraft(draft.copy(accountId = it)) }
        IdentityPicker("Category", draft.category, categories, allowCustom = true) {
            onDraft(draft.copy(category = it))
        }
        TextButton(onClick = { optionalFields = !optionalFields }, enabled = !busy) {
            Icon(if (optionalFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            Spacer(Modifier.width(8.dp))
            Text(if (optionalFields) "Hide optional fields" else "Optional fields")
        }
        if (optionalFields) {
            Field("Description", draft.description) { onDraft(draft.copy(description = it)) }
            Choice("Budget group", draft.bucket, listOf("NEEDS", "WANTS", "SAVINGS")) {
                onDraft(draft.copy(bucket = it))
            }
            Field("Date (YYYY-MM-DD)", draft.date) { onDraft(draft.copy(date = it)) }
        }
        if (showSaveAction)
            Button(
                onClick = onSave,
                enabled = canSave && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save expense")
            }
    }
    if (repeats.isNotEmpty())
        MoneyEntrySection("Repeat expense") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeats.forEach { repeat ->
                    AssistChip(
                        onClick = { onRepeat(repeat, false) },
                        enabled = !busy,
                        label = {
                            Text(
                                repeat.description.ifBlank { repeat.category } +
                                    " · " +
                                    Money.format(repeat.amountMinor)
                            )
                        },
                    )
                }
            }
        }
    MoneyEntrySection("Other records") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                    Triple(QuickAddAction.PASTE, "Paste alert text", Icons.Default.ContentPaste),
                    Triple(QuickAddAction.INCOME, "Income", Icons.Default.SouthWest),
                    Triple(QuickAddAction.TRANSFER, "Transfer", Icons.Default.SwapHoriz),
                    Triple(QuickAddAction.SCAN, "Scan receipt", Icons.AutoMirrored.Filled.ReceiptLong),
                )
                .forEach { (route, label, icon) ->
                    OutlinedButton(onClick = { onAction(route) }, enabled = !busy) {
                        Icon(
                            icon,
                            null,
                            Modifier.size(18.dp).testTag("Quick Add " + route.name + " icon"),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label)
                    }
                }
        }
    }
}

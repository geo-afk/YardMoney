package jm.yardmoney.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import jm.yardmoney.AppModel
import jm.yardmoney.core.Money
import jm.yardmoney.data.FinanceSnapshot

/*
 * A cash account's own sheets: how money is added to it, and its monthly statement. Cash has no
 * bank to send a statement, so the app makes one from the records, with a CSV to keep.
 */

/** The two ways cash arrives: drawn from a bank account, or handed over by someone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddCashSheet(close: () -> Unit, open: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Add cash",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = PlanDisplayFont,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Where did this cash come from?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AddCashChoice(
                "From my bank account",
                "A transfer from your main account into cash",
                Icons.Default.SwapHoriz,
            ) {
                close()
                open("addCash:bank")
            }
            AddCashChoice(
                "Cash I was given",
                "Money someone handed you, recorded as a top-up",
                Icons.Default.VolunteerActivism,
            ) {
                close()
                open("addCash:given")
            }
        }
    }
}

@Composable
private fun AddCashChoice(label: String, detail: String, icon: ImageVector, click: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = click),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp).heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val statementMonth = DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH)

/** One month of an account: opening balance, each record with the balance after it, closing balance. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountStatementSheet(
    model: AppModel,
    data: FinanceSnapshot,
    accountId: String,
    close: () -> Unit,
) {
    val row = data.ledger.accounts.find { it.account.id == accountId }
    if (row == null) {
        MissingRecordNotice(close)
        return
    }
    val today = model.repo.today
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    val month = YearMonth.parse(monthText)
    val statement = remember(data, row, month) { accountStatement(data, row, month) }
    val file =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null)
                model.act(successMessage = "Statement saved") {
                    model.app.contentResolver
                        .openOutputStream(uri, "w")
                        ?.bufferedWriter(Charsets.UTF_8)
                        ?.use { it.write(statementCsv(row.account.name, statement)) }
                        ?: error("Could not write the CSV.")
                }
        }
    ModalBottomSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Statement",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = PlanDisplayFont,
                fontWeight = FontWeight.Bold,
            )
            Text(
                row.account.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { monthText = month.minusMonths(1).toString() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Month before")
                }
                Text(
                    month.format(statementMonth),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                IconButton(
                    onClick = { monthText = month.plusMonths(1).toString() },
                    enabled = month < YearMonth.from(today),
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Month after")
                }
            }
            StatementFigure("Opening balance", statement.openingMinor)
            StatementFigure("Money in", statement.inMinor)
            StatementFigure("Money out", statement.outMinor)
            StatementFigure("Closing balance", statement.closingMinor, bold = true)
            HorizontalDivider()
            if (statement.lines.isEmpty())
                Text(
                    "No records this month.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            statement.lines.forEach { line ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            line.tx.description.ifBlank { line.tx.category },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            "${readableDate(line.tx.date)} · balance ${Money.format(line.balanceMinor)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        (if (line.signedMinor >= 0) "+" else "−") +
                            Money.format(kotlin.math.abs(line.signedMinor)),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            OutlinedButton(
                onClick = { file.launch("YardMoney-${row.account.name}-statement-$month.csv") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Default.Download, null)
                Spacer(Modifier.width(8.dp))
                Text("Export as CSV")
            }
            Text(
                "The CSV is unencrypted. Save it somewhere private.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatementFigure(label: String, amount: Long, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(
            Money.format(amount),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

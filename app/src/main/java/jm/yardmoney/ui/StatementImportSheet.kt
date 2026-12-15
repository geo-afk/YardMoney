package jm.yardmoney.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.receipts.StatementReader
import jm.yardmoney.data.mapping
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@Composable
internal fun StatementImportSheet(model: AppModel, data: jm.yardmoney.data.FinanceSnapshot,
    initialUri: String?, busy: Boolean,
    /** True when [initialUri] is a PDF or photo to scan rather than a CSV file to read. */
    initialIsScan: Boolean = false,
    /** The account the person is on; records go there unless they choose another. */
    initialAccount: String? = null,
    /** Opens straight into the camera, for "Scan statement" buttons. */
    startCamera: Boolean = false,
    close: () -> Unit) {
    val state: StatementImportViewModel = viewModel(key = "statement-import")
    val scope = rememberCoroutineScope()
    val defaultAccount = initialAccount?.takeIf { id ->
        data.ledger.accounts.any { it.account.id == id && accountSupports(it.account.kind, AccountFeature.STATEMENTS) }
    }.orEmpty()
    // A fresh start keeps the account the sheet was opened for, so it never has to be picked again.
    fun restart() { state.clear(); state.account = defaultAccount }
    fun savedMapping() { data.imports.mappings.find { it.accountId == state.account }?.let { state.mapping = it.mapping() } }
    var shooting by rememberSaveable { mutableStateOf(false) }
    fun discardPages() {
        state.pages.forEach { jm.yardmoney.receipts.ReceiptImages.deleteTemporaryCapture(model.app, Uri.parse(it)) }
        state.pages = emptyList()
    }
    fun read(uri: Uri) {
        discardPages(); restart(); state.sourceUri = uri.toString(); state.loading = true
        scope.launch {
            try {
                val document = withContext(Dispatchers.IO) {
                    model.app.contentResolver.openInputStream(uri)?.use { StatementCsv.read(it) }
                        ?: error("Choose a readable CSV file.")
                }
                state.document = document
                state.mapping = StatementCsv.mapping(document)
                if (state.account.isNotBlank()) savedMapping()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.notice = jm.yardmoney.userMessage(e) }
            catch (e: OutOfMemoryError) { state.notice = jm.yardmoney.userMessage(e) }
            finally { state.loading = false }
        }
    }
    // A statement that arrived as a page rather than a file: a PDF or a photograph of one. The
    // text goes through the scanner and comes back as the same document a CSV produces, so
    // everything after this point is the path that already exists.
    fun scan(uri: Uri?) {
        val pages = state.pages.map(Uri::parse)
        val dayFirst = state.dayFirst
        restart(); state.dayFirst = dayFirst
        state.sourceUri = uri?.toString() ?: pages.joinToString("|"); state.loading = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val reader = StatementReader(model.app)
                    try {
                        if (uri != null) reader.read(uri, dayFirst, model.repo.today.year) { state.notice = it }
                        else reader.readPages(pages, dayFirst, model.repo.today.year) { state.notice = it }
                    } finally {
                        // Photographed pages are read once and never kept.
                        pages.forEach { jm.yardmoney.receipts.ReceiptImages.deleteTemporaryCapture(model.app, it) }
                    }
                }
                state.document = result.document
                state.mapping = StatementTextParser.mapping()
                state.balance = result.balance
                state.scanNotes = result.notes
                state.notice = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { state.notice = jm.yardmoney.userMessage(e) }
            catch (e: OutOfMemoryError) { state.notice = jm.yardmoney.userMessage(e) }
            finally { state.loading = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) read(uri) }
    val scanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scan(uri) }
    LaunchedEffect(initialUri) {
        if (initialUri != null && state.sourceUri != initialUri) {
            if (initialIsScan) scan(Uri.parse(initialUri)) else read(Uri.parse(initialUri))
        } else if (initialUri == null && state.document == null && !state.loading && state.account.isBlank()) {
            state.account = defaultAccount
        }
    }
    LaunchedEffect(Unit) { if (startCamera && state.document == null && state.pages.isEmpty()) shooting = true }
    fun finish() { discardPages(); state.clear(); close() }
    if (shooting)
        ReceiptCamera(
            onDismiss = { shooting = false },
            title = if (state.pages.isEmpty()) "Photograph the statement" else "Page ${state.pages.size + 1}",
            advice = "One page at a time, flat and in good light. Keep every column, and the balance, in frame.",
            guide = "Tap the text to focus. After each page you can add the next one or start reading.",
        ) { uri ->
            shooting = false
            state.pages = state.pages + uri.toString()
        }
    val doc = state.document
    StagedEditSheet("Import or scan a statement", state.stage, busy || state.loading,
        doc != null && state.stage != "done", ::finish, scrollContent = state.stage != "preview",
        actions = {
            if (state.stage == "preview") Button(
                enabled = !busy && state.selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp),
                onClick = {
                    val rows = state.rows.filter { it.index in state.selected }
                    val mapping = state.mapping
                    val account = state.account
                    var batch = ""
                    var imported = 0
                    model.act(done = { state.imported = imported; state.batch = batch; state.stage = "done" }, successMessage = "Statement imported") {
                        batch = StatementCsv.batchId(account, mapping, requireNotNull(doc))
                        imported = model.repo.importStatement(
                            batch,
                            account,
                            mapping,
                            rows,
                            state.allowDuplicates,
                            // A scan brings its own columns; only a CSV's mapping is worth keeping.
                            rememberMapping = state.balance == null,
                        ) { current, total ->
                            state.progress = current to total
                        }
                    }
                }) { Text(if (busy) "Importing ${state.progress.first} / ${state.progress.second}" else "Import ${state.selected.size} selected rows") }
        }) {
        if (state.loading) {
            LoadingBudget()
            Text(state.notice ?: "Reading statement…")
        }
        else if (state.stage == "preview") StatementPreviewContent(state.rows, state.selected, state.allowDuplicates, busy,
            state.notice, onToggle = { index -> state.selected = if (index in state.selected) state.selected - index else state.selected + index },
            onDuplicates = { allow ->
                state.allowDuplicates = allow
                if (!allow) state.selected = state.selected - state.rows.filter { it.duplicate }.map { it.index }.toSet()
            }, onBack = { state.stage = "mapping" })
        else if (state.stage == "done") {
            Text("${state.imported} records imported", style = MaterialTheme.typography.headlineSmall)
            Text("A repeated import of the same file and mapping adds no records. Your original statement was not saved.")
            state.batch?.let { batch -> OutlinedButton(enabled = !busy, onClick = {
                model.act(done = { state.batch = null; state.notice = "Import undone." }, successMessage = "Import undone") { model.repo.undoStatementImport(batch) }
            }) { Text("Undo import") } }
            state.notice?.let { Text(it) }
            Button(onClick = ::finish) { Text("Done") }
        } else {
            Text("Bring a bank or card statement in as records. Nothing is added until you have reviewed every row.")
            state.account.takeIf { it.isNotBlank() }?.let { id ->
                data.ledger.accounts.find { it.account.id == id }?.let { row ->
                    Text("Records go into ${row.account.name}. You can change this after reading the statement.",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (state.pages.isEmpty()) {
                Button(
                    enabled = !busy,
                    onClick = { shooting = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("Photograph pages") }
            } else MoneyEntrySection(if (state.pages.size == 1) "1 page photographed" else "${state.pages.size} pages photographed") {
                Text("Photograph every page, in order, so the running balance can be followed from one to the next.")
                Button(
                    enabled = !busy,
                    onClick = { scan(null) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(if (state.pages.size == 1) "Read this page" else "Read ${state.pages.size} pages") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = { shooting = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Add a page") }
                    TextButton(enabled = !busy, onClick = ::discardPages, modifier = Modifier.heightIn(min = 48.dp)) { Text("Start again") }
                }
            }
            OutlinedButton(
                enabled = !busy,
                onClick = { scanPicker.launch(arrayOf("application/pdf", "image/jpeg", "image/png", "image/*")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Choose a PDF or photo") }
            OutlinedButton(enabled = !busy, onClick = { picker.launch(arrayOf("text/csv", "text/plain", "application/csv", "application/vnd.ms-excel")) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Choose a CSV file") }
            Tick("Dates are day first, such as 01/12 for 1 December", state.dayFirst) {
                if (!busy) state.dayFirst = it
            }
            Text(
                "Scanned pages are read on this phone. Each row's running balance is used to work out " +
                    "which way the amount went and to check the rows against the page. The pages are not kept.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.notice?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.balance?.let { balance ->
                MoneyEntrySection(
                    if (balance.reconciles) "This page adds up" else "Check this page"
                ) {
                    Text(
                        "${balance.rowsRead} rows read" +
                            (balance.openingMinor?.let {
                                " · opens at ${Money.format(it)}"
                            } ?: "") +
                            (balance.closingMinor?.let { " · closes at ${Money.format(it)}" }
                                ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (balance.reconciles)
                        Text(
                            "Every row's balance moved by the amount printed beside it, and the " +
                                "last row leaves the balance the page closes on.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    state.scanNotes.forEach {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (doc != null) {
                val accounts = data.ledger.accounts.map { IdentityOption(it.account.id, it.account.name, identity = accountIdentity(it.account)) }
                IdentityPicker("Target account", state.account, accounts) { account ->
                    state.account = account
                    data.imports.mappings.find { it.accountId == account }?.let { state.mapping = it.mapping() }
                }
                StatementMappingContent(doc, state.mapping, !busy, { state.mapping = it })
                Button(enabled = !busy && state.account.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), onClick = {
                    scope.launch {
                        state.loading = true
                        try {
                            val account = state.account
                            val mapping = state.mapping
                            val transactions = data.ledger.transactions.associateBy { it.id }
                            val existing = data.accountEntries.mapNotNull { entry ->
                                transactions[entry.transactionId]?.takeIf { it.kind in listOf("EXPENSE", "INCOME") }?.let {
                                    StatementExisting(entry.accountId, java.time.LocalDate.parse(it.date), entry.signedMinor, it.description)
                                }
                            }
                            val rows = withContext(Dispatchers.Default) { StatementCsv.preview(doc, mapping, account, existing, model.repo.today) }
                            state.rows = rows
                            state.selected = rows.filter { it.issues.isEmpty() && !it.duplicate }.map { it.index }.toSet()
                            state.notice = null; state.stage = "preview"
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { state.notice = jm.yardmoney.userMessage(e) }
                        finally { state.loading = false }
                    }
                }) { Text("Preview rows") }
            }
            if (data.imports.batches.isNotEmpty()) MoneyEntrySection("Previous imports") {
                data.imports.batches.take(10).forEach { batch ->
                    MoneyCard {
                        Text("${data.ledger.accounts.find { it.account.id == batch.accountId }?.account?.name ?: "Not specified"} · ${batch.rowCount} reviewed rows")
                        Text(java.time.Instant.ofEpochMilli(batch.createdAt).atZone(java.time.ZoneId.of("America/Jamaica")).toLocalDate().toString())
                        TextButton(enabled = !busy, onClick = {
                            model.act(successMessage = "Import undone") { model.repo.undoStatementImport(batch.id) }
                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Undo import") }
                    }
                }
            }
        }
    }
}

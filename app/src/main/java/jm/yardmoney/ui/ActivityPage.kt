package jm.yardmoney.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import jm.yardmoney.core.Money
import jm.yardmoney.data.*
import jm.yardmoney.ui.charts.ChartMath

@Composable
internal fun ActivityPage(
    data: FinanceSnapshot,
    today: LocalDate,
    open: (String) -> Unit,
    draft: (String) -> Unit,
    /** The account in view, or null for all accounts. */
    scope: String? = null,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val start = LocalDate.parse(requireNotNull(data.ledger.profile).periodStart)
    // The tabs this account shows; the page opens on the first. A tab saved for another account,
    // or by an older version, falls back to it.
    val tabs = remember(data, scope) { activityTabs(data, scope) }
    var savedKind by rememberSaveable(scope) { mutableStateOf(tabs.first().key) }
    val kind = savedKind.takeIf { saved -> tabs.any { it.key == saved } } ?: tabs.first().key
    val currentTab = tabs.first { it.key == kind }
    var savedRange by rememberSaveable { mutableStateOf("PERIOD") }
    // A range saved by an older version (such as "SIX_MONTHS") falls back to the pay period.
    val range = savedRange.takeIf { it in activityRanges } ?: "PERIOD"
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var customFrom by rememberSaveable { mutableStateOf("") }
    var customTo by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedDate by
        rememberSaveable(kind, range, offset, customFrom, customTo) { mutableStateOf("ALL") }
    var shown by rememberSaveable(kind, range, offset, query, selectedDate) { mutableIntStateOf(3) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pickingDates by rememberSaveable { mutableStateOf(false) }
    var receiptsOpen by rememberSaveable { mutableStateOf(false) }
    val earliest =
        remember(data, kind, scope) {
            activityTabRecords(data, kind, LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31), scope)
                .minOfOrNull { it.date }
                ?.let(LocalDate::parse)
        }
    val window =
        remember(range, offset, start, today, earliest, customFrom, customTo) {
            activityWindow(
                range,
                offset,
                start,
                today,
                earliest,
                customFrom.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                customTo.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
            )
        }
    fun matches(tx: MoneyTransaction) =
        (tx.description + " " + tx.category + " " + tx.date).contains(query.trim(), true)
    val records =
        remember(data, kind, window, query) {
            activityTabRecords(data, kind, window.from, window.seen, scope).filter(::matches)
        }
    val bins =
        remember(records, window) {
            ChartMath.periodBins(
                window.from,
                window.to,
                records.map { LocalDate.parse(it.date) to it.amountMinor },
            )
        }
    // The span just before this one gives the "typical" dashed line (binned the same way) and the
    // comparison sentence (the same days, so a half-finished week is not set against a whole one).
    // "All" has nothing before it, so neither shows; nor do they before any history exists.
    val (typical, previousTotal) =
        remember<Pair<Long?, Long?>>(data, kind, window, query) {
            val prior = window.previous ?: return@remember null to null
            val wholeFrom = prior.first
            val wholeTo = window.from.minusDays(1)
            val rows =
                activityTabRecords(data, kind, wholeFrom, wholeTo, scope).filter(::matches)
            if (rows.isEmpty()) null to null
            else {
                val wholeBins =
                    ChartMath.periodBins(
                        wholeFrom,
                        wholeTo,
                        rows.map { LocalDate.parse(it.date) to it.amountMinor },
                    )
                val same = rows.filter {
                    it.date >= prior.first.toString() && it.date <= prior.second.toString()
                }
                ChartMath.average(wholeBins.map { it.amount }) to
                    Money.sum(same.map { it.amountMinor })
            }
        }
    val selectedIndex = bins.indexOfFirst { it.start.toString() == selectedDate }.takeIf { it >= 0 }
    val selected = selectedIndex?.let { bins[it] }
    val visible =
        if (selected == null) records
        else
            records.filter {
                it.date >= selected.start.toString() && it.date <= selected.end.toString()
            }
    val label = currentTab.label
    val model =
        ActivityChartModel(
            label,
            range,
            offset,
            window,
            records,
            bins,
            typical,
            previousTotal,
            canGoBack = earliest != null && earliest < window.from,
        )
    val select: (Int?) -> Unit = { index ->
        selectedDate = index?.let { bins[it].start.toString() } ?: "ALL"
    }
    val chooseRange: (String) -> Unit = { id ->
        keyboard?.hide()
        if (id == "CUSTOM") pickingDates = true
        else {
            savedRange = id
            offset = 0
        }
        Unit
    }
    val step: (Int) -> Unit = { by -> offset = (offset + by).coerceAtLeast(0) }
    if (pickingDates)
        ActivityDatesDialog(
            customFrom.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
            customTo.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
            today,
            earliest,
            done = { from, to ->
                customFrom = from.toString()
                customTo = to.toString()
                savedRange = "CUSTOM"
                offset = 0
                pickingDates = false
            },
            dismiss = { pickingDates = false },
        )
    if (expanded)
        ActivityChartDialog(
            model,
            selectedIndex,
            select,
            chooseRange,
            step,
            { pickingDates = true },
            { expanded = false },
        )
    Page {
        StatementPrompt(data, today, open)
        // Swiping sideways moves between record types, and asks the tabs to change the selection
        // so the bar and the list can never disagree about which is showing.
        SectionSwipe(
            tabs.map { it.key },
            kind,
            {
                keyboard?.hide()
                savedKind = it
            },
        ) {
            ActivityTypeTabs(kind, tabs.map { it.key to it.label }) {
                keyboard?.hide()
                savedKind = it
            }
            // A pardna's throws are its rounds: each one in order, thrown, due or missed.
            val pardnaInView =
                scope?.takeIf { id ->
                    data.ledger.accounts.any { it.account.id == id && it.account.kind == "PARDNA" }
                }
            if (pardnaInView != null && kind == ActivityTabKeys.DEPOSIT)
                PardnaRoundsList(data, pardnaInView, today)
            HomePanel {
                ActivityChartBody(
                    model,
                    selectedIndex,
                    select,
                    chooseRange,
                    step,
                    { pickingDates = true },
                    chartHeight = 220.dp,
                    expand = { expanded = true },
                )
            }
            OutlinedTextField(
                query,
                { query = it },
                modifier =
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = "Search transactions"
                    },
                placeholder = { Text("Search transactions") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(24.dp),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
            )
            if (selected != null)
                Row(
                    Modifier.fillMaxWidth().testTag("Activity date filters"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Showing " +
                            if (selected.start == selected.end) designDate(selected.start)
                            else "${designDate(selected.start)} to ${designDate(selected.end)}",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    DesignChip("All dates", false, { selectedDate = "ALL" })
                }
            HomeSectionTitle(
                // The everyday kinds keep their record headings; an account's own tabs use theirs.
                if (label != recordKinds[kind]) label
                else
                    when (kind) {
                        "EXPENSE" -> "Expense records"
                        "TRANSFER" -> "Transfer records"
                        "REFUND" -> "Refund records"
                        "ADJUSTMENT" -> "Adjustment records"
                        else -> "Income records"
                    },
                "${visible.size} records · ${Money.format(Money.sum(visible.map { it.amountMinor }))}",
            )
            HomePanel {
                if (visible.isEmpty())
                    Text(
                        "No matching records. Choose another date or clear your search.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                val accountMap =
                    remember(data.accountEntries, data.ledger.accounts) {
                        transactionAccounts(data.accountEntries, data.ledger.accounts)
                    }
                visible.take(shown).forEach { tx ->
                    val accounts = accountMap[tx.id].orEmpty().joinToString { it.account.name }
                    HomeRecord(
                        tx.description.ifBlank { tx.category },
                        listOf(tx.category, accounts)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        activityRowSign(currentTab, tx, scope, data.accountEntries) +
                            Money.format(tx.amountMinor),
                        categoryIdentity(tx.category).icon,
                        when {
                            tx.category.contains("grocer", true) ->
                                androidx.compose.ui.graphics.Color(0xFFFF805C)
                            tx.category.contains("utilit", true) -> HomePurple
                            else -> HomeBlue
                        },
                        // The date on its own line, rather than third in a run of separators.
                        secondary = designDate(LocalDate.parse(tx.date), year = true),
                        click = { open("editTx:${tx.id}") },
                    )
                }
                if (visible.size > shown)
                    OutlinedButton(
                        onClick = { shown += 3 },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(28.dp),
                    ) {
                        Text(
                            "Show ${minOf(3, visible.size - shown)} more",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
            }
            TextButton(
                onClick = { receiptsOpen = !receiptsOpen },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (receiptsOpen) "Hide receipts & drafts"
                    else
                        "Receipts & drafts (${data.receipt.receipts.size + data.receipt.drafts.size})"
                )
            }
            if (receiptsOpen)
                HomePanel {
                    OutlinedButton(onClick = { open("scan") }) { Text("Scan receipt") }
                    data.receipt.drafts.forEach { d ->
                        Record("Review receipt", readableDate(d.createdDate), "Draft") {
                            draft(d.id)
                        }
                    }
                    data.receipt.receipts.take(30).forEach { r ->
                        Record(
                            r.merchant,
                            readableDate(r.date) + " · " + r.branch,
                            Money.format(r.totalMinor),
                        ) {
                            open("receipt:${r.id}")
                        }
                    }
                }
        }
    }
}

@Composable
internal fun DesignChip(
    label: String,
    selected: Boolean,
    click: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected,
        click,
        label = {
            Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
        },
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(28.dp),
        colors =
            FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            ),
    )
}

internal fun designDate(date: LocalDate, year: Boolean = false): String =
    date.format(DateTimeFormatter.ofPattern(if (year) "MMM d, uuuu" else "MMM d", Locale.ENGLISH))

/** Drag to reveal choices without changing the current filter; tap to select. */
@Composable
internal fun ActivityTypeTabs(
    selected: String,
    tabs: List<Pair<String, String>> = recordKinds.map { it.key to it.value },
    select: (String) -> Unit,
) {
    val state = rememberLazyListState()
    val options = tabs.map { (key, value) -> TabOption(key, value) }
    LaunchedEffect(selected) {
        val index = options.indexOfFirst { it.key == selected }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index })
            state.animateScrollToItem(index)
    }
    LazyRow(
        state = state,
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(50.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .testTag("Activity type filters")
                .selectableGroup(),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(options, key = { it.key }) { entry ->
            val active = entry.key == selected
            Box(
                Modifier.clip(RoundedCornerShape(50.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary
                        else androidx.compose.ui.graphics.Color.Transparent
                    )
                    .selectable(active, role = Role.Tab, onClick = { select(entry.key) })
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    entry.value,
                    fontWeight = FontWeight.SemiBold,
                    color =
                        if (active) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The statement scanner's way in from Activity. When the account in view has gone a week without a
 * record it says so and offers a scan; otherwise it is one quiet button.
 */
@Composable
private fun StatementPrompt(data: FinanceSnapshot, today: LocalDate, open: (String) -> Unit) {
    // The Record sheet offers what this account can record, so it sits above every list.
    if (data.ledger.accounts.none { accountSupports(it.account.kind, AccountFeature.STATEMENTS) }) {
        RecordButton(open)
        return
    }
    val last = data.ledger.transactions.maxOfOrNull { it.date }?.let(LocalDate::parse)
    val quiet = last?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }
    if (quiet != null && quiet >= 7)
        HomePanel {
            Text(
                "Catch up from a statement",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "The last record here was $quiet days ago. Scan the bank statement to fill the gap; " +
                    "you review every row before anything is added.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { open("statementScan") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Scan statement")
            }
        }
    if (quiet != null && quiet >= 7) RecordButton(open)
    else
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecordButton(open)
            TextButton(
                onClick = { open("statementImport") },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Default.Description, null)
                Spacer(Modifier.width(8.dp))
                Text("Scan or import a statement")
            }
        }
}

@Composable
private fun RecordButton(open: (String) -> Unit) {
    FilledTonalButton(
        onClick = { open("record") },
        modifier = Modifier.heightIn(min = 48.dp).testTag("Record something"),
    ) {
        Icon(Icons.Default.Add, null)
        Spacer(Modifier.width(8.dp))
        Text("Record")
    }
}

private data class TabOption(val key: String, val value: String)

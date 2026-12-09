package jm.yardmoney.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import jm.yardmoney.core.Money
import jm.yardmoney.data.*

@Composable
internal fun ActivityPage(
    data: FinanceSnapshot,
    today: LocalDate,
    open: (String) -> Unit,
    draft: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val start = LocalDate.parse(requireNotNull(data.ledger.profile).periodStart)
    var kind by rememberSaveable { mutableStateOf("EXPENSE") }
    var range by rememberSaveable { mutableStateOf("PERIOD") }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedDate by rememberSaveable(kind, range) { mutableStateOf("LATEST") }
    var shown by rememberSaveable(kind, range, query, selectedDate) { mutableIntStateOf(3) }
    var datesOpen by rememberSaveable { mutableStateOf(false) }
    var receiptsOpen by rememberSaveable { mutableStateOf(false) }
    val typed =
        remember(data.ledger.transactions, kind, range, start, today) {
            activityRecords(data.ledger.transactions, kind, range, start, today)
        }
    val records =
        remember(typed, query) {
            typed.filter {
                (it.description + " " + it.category + " " + it.date).contains(query.trim(), true)
            }
        }
    val firstDate =
        when (range) {
            "PERIOD" -> start
            "SIX_MONTHS" -> today.withDayOfMonth(1).minusMonths(5)
            else -> typed.minOfOrNull { LocalDate.parse(it.date) } ?: today
        }
    val bins = remember(records, firstDate, today) { activityBins(records, firstDate, today) }
    val selected =
        when (selectedDate) {
            "ALL" -> null
            "LATEST" -> bins.lastOrNull { it.count > 0 } ?: bins.lastOrNull()
            else -> bins.firstOrNull { it.start.toString() == selectedDate }
        }
    val visible =
        if (selected == null) records
        else
            records.filter {
                it.date >= selected.start.toString() && it.date <= selected.end.toString()
            }
    val label = recordKinds.getValue(kind)
    Page {
        ActivityTypeTabs(kind) {
            keyboard?.hide()
            kind = it
        }
        HomePanel {
            Box {
                TextButton(onClick = { datesOpen = true }, contentPadding = PaddingValues(0.dp)) {
                    Text(
                        "$label · ${activityRanges.getValue(range)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        Icons.Default.ExpandMore,
                        "Change date range",
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(datesOpen, { datesOpen = false }) {
                    activityRanges.forEach { (id, title) ->
                        DropdownMenuItem(
                            text = { Text(title) },
                            onClick = {
                                range = id
                                datesOpen = false
                            },
                        )
                    }
                }
            }
            Text(
                Money.format(Money.sum(records.map { it.amountMinor })),
                fontSize = 44.sp,
                lineHeight = 50.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                "${records.size} records · ${designDate(firstDate)} to ${designDate(today, year = true)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (records.isEmpty())
                Text(
                    "No ${label.lowercase()} in this date range.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            else DesignActivityChart(bins)
        }
        OutlinedTextField(
            query,
            { query = it },
            modifier =
                Modifier.fillMaxWidth().semantics { contentDescription = "Search transactions" },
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
        LazyRow(
            modifier = Modifier.testTag("Activity date filters"),
            state =
                rememberLazyListState(
                    initialFirstVisibleItemIndex = selected?.let { bins.indexOf(it) + 1 } ?: 0
                ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { DesignChip("All dates", selected == null, { selectedDate = "ALL" }) }
            items(bins, key = { it.start.toString() }) { bin ->
                DesignChip(
                    if (bin.start == bin.end) designDate(bin.start)
                    else
                        "${designDate(bin.start)} to ${if (bin.start.month == bin.end.month) bin.end.dayOfMonth else designDate(bin.end)}",
                    selected?.start == bin.start,
                    { selectedDate = bin.start.toString() },
                    Modifier.semantics {
                        contentDescription =
                            "${designDate(bin.start)} to ${designDate(bin.end)}: ${Money.format(bin.amount)}, ${bin.count} records"
                    },
                )
            }
        }
        HomeSectionTitle(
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
                    listOf(tx.category, accounts, designDate(LocalDate.parse(tx.date)))
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    (when (kind) {
                        "EXPENSE" -> "−"
                        "INCOME",
                        "REFUND" -> "+"
                        else -> ""
                    }) + Money.format(tx.amountMinor),
                    categoryIdentity(tx.category).icon,
                    when {
                        tx.category.contains("grocer", true) ->
                            androidx.compose.ui.graphics.Color(0xFFFF805C)
                        tx.category.contains("utilit", true) -> HomePurple
                        else -> HomeBlue
                    },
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
        TextButton(onClick = { receiptsOpen = !receiptsOpen }, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (receiptsOpen) "Hide receipts & drafts"
                else "Receipts & drafts (${data.receipt.receipts.size + data.receipt.drafts.size})"
            )
        }
        if (receiptsOpen)
            HomePanel {
                OutlinedButton(onClick = { open("scan") }) { Text("Scan receipt") }
                data.receipt.drafts.forEach { d ->
                    Record("Review receipt", readableDate(d.createdDate), "Draft") { draft(d.id) }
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

@Composable
private fun DesignActivityChart(bins: List<ActivityBin>) {
    if (bins.isEmpty()) return
    val high = bins.maxOf { it.amount }.coerceAtLeast(0)
    val low = bins.minOf { it.amount }.coerceAtMost(0)
    val color = MaterialTheme.colorScheme.primary
    val span = (high.toDouble() - low.toDouble()).coerceAtLeast(1.0)
    Canvas(
        Modifier.fillMaxWidth().height(130.dp).testTag("Activity line graph").semantics {
            contentDescription =
                "Activity line graph. " +
                    bins.joinToString(". ") {
                        "${designDate(it.start)} to ${designDate(it.end)}: ${Money.format(it.amount)}, ${it.count} records"
                    }
        }
    ) {
        val pad = 8.dp.toPx()
        val height = size.height - 2 * pad
        val zero = pad + (high.toDouble() / span).toFloat() * height
        val points = bins.mapIndexed { i, bin ->
            Offset(
                if (bins.size == 1) size.width / 2
                else pad + (size.width - 2 * pad) * i / (bins.size - 1),
                pad + ((high.toDouble() - bin.amount.toDouble()) / span).toFloat() * height,
            )
        }
        val area =
            Path().apply {
                moveTo(points.first().x, zero)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, zero)
                close()
            }
        drawPath(area, color.copy(alpha = .13f))
        points.zipWithNext().forEach { (a, b) ->
            drawLine(color, a, b, 3.dp.toPx(), StrokeCap.Round)
        }
        if (low < 0)
            drawLine(
                color.copy(alpha = .3f),
                Offset(pad, zero),
                Offset(size.width - pad, zero),
                1.dp.toPx(),
            )
        drawCircle(color, 6.dp.toPx(), points.last())
    }
    val labels: @Composable () -> Unit = {
        Text(
            Money.format(low),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Scale up to ${Money.format(high)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (LocalDensity.current.fontScale > 1.4f)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            labels()
        }
    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { labels() }
}

/** Drag to reveal choices without changing the current filter; tap to select. */
@Composable
internal fun ActivityTypeTabs(selected: String, select: (String) -> Unit) {
    val state = rememberLazyListState()
    val options = recordKinds.entries.toList()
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

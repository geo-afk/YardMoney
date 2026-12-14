package jm.yardmoney.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import jm.yardmoney.core.Money
import jm.yardmoney.data.MoneyTransaction
import jm.yardmoney.ui.charts.BinUnit
import jm.yardmoney.ui.charts.ChartMath
import jm.yardmoney.ui.charts.ChartNote
import jm.yardmoney.ui.charts.PeriodBin
import jm.yardmoney.ui.charts.RankedBars

/** Everything one Activity chart shows, worked out once and drawn inline or full screen. */
internal class ActivityChartModel(
    val label: String,
    val range: String,
    val offset: Int,
    val window: ActivityWindow,
    val records: List<MoneyTransaction>,
    val bins: List<PeriodBin>,
    val typicalMinor: Long?,
    val previousMinor: Long?,
    val canGoBack: Boolean,
) {
    val totalMinor = Money.sum(records.map { it.amountMinor })
    val monthly = bins.size > 1 && ChartMath.binUnit(window.from, window.to) == BinUnit.MONTH
}

/** The date ranges to choose from, and the arrows that step through weeks, months or years. */
@Composable
private fun ActivityRangeControls(
    model: ActivityChartModel,
    chooseRange: (String) -> Unit,
    step: (Int) -> Unit,
    editDates: () -> Unit,
    expand: (() -> Unit)? = null,
    styleMenu: Boolean = true,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).testTag("Activity range filters"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        activityRanges.forEach { (id, title) ->
            DesignChip(title, model.range == id, { chooseRange(id) })
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (model.window.steps)
            IconButton(onClick = { step(1) }, enabled = model.canGoBack) {
                Icon(Icons.Default.ChevronLeft, "Earlier ${stepNoun(model.range)}")
            }
        Text(
            model.window.title,
            Modifier.weight(1f),
            fontWeight = FontWeight.SemiBold,
            textAlign = if (model.window.steps) TextAlign.Center else TextAlign.Start,
        )
        if (model.window.steps)
            IconButton(onClick = { step(-1) }, enabled = model.offset > 0) {
                Icon(Icons.Default.ChevronRight, "Later ${stepNoun(model.range)}")
            }
        if (model.range == "CUSTOM")
            IconButton(onClick = editDates) { Icon(Icons.Default.DateRange, "Change dates") }
        if (styleMenu) ChartStyleMenu("activity", "this chart")
        if (expand != null)
            IconButton(onClick = expand) { Icon(Icons.Default.OpenInFull, "Expand chart") }
    }
}

/** The one figure the whole view is about, with what it covers and how it compares. */
@Composable
private fun ActivityHeadline(model: ActivityChartModel, large: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(if (large) 8.dp else 4.dp)) {
        // Only full screen, where the tabs that name the record type are in a different card.
        // Inline they sit directly above this, and naming it again just said it twice.
        if (large)
            Text(
                model.label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        Text(
            Money.format(model.totalMinor),
            fontSize = if (large) 52.sp else 44.sp,
            lineHeight = if (large) 60.sp else 50.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            "${model.records.size} records · " +
                "${designDate(model.window.from)} to ${designDate(model.window.to, year = true)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        model.window.compareLabel
            ?.let { ChartMath.comparison(model.totalMinor, model.previousMinor, it) }
            ?.let { ChartNote(it) }
    }
}

/**
 * The chart card's content: the period chips, arrows to step through weeks, months or years, the
 * total, and the bars with amounts and dates on their axes.
 */
@Composable
internal fun ActivityChartBody(
    model: ActivityChartModel,
    selected: Int?,
    select: (Int?) -> Unit,
    chooseRange: (String) -> Unit,
    step: (Int) -> Unit,
    editDates: () -> Unit,
    chartHeight: Dp,
    expand: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ActivityRangeControls(model, chooseRange, step, editDates, expand)
        ActivityHeadline(model)
        if (model.records.isEmpty())
            Text(
                "No ${model.label.lowercase()} in this date range.",
                style = MaterialTheme.typography.bodyMedium,
            )
        else
            PeriodChart(
                rememberChartStyle("activity"),
                model.bins,
                MaterialTheme.colorScheme.primary,
                typicalMinor = model.typicalMinor,
                selected = selected,
                select = select,
                height = chartHeight,
                noun = model.label.lowercase(),
                monthly = model.monthly,
                axes = true,
            )
    }
}

private fun stepNoun(range: String) =
    when (range) {
        "WEEK" -> "week"
        "MONTH" -> "month"
        else -> "year"
    }

/**
 * The same chart, full screen. One figure leads, and everything else is grouped behind it rather
 * than stacked flat: the dates this covers, the chart itself, where the money went, and — folded
 * away until it is wanted — each bar's exact amount. Each group is a card, so the eye can find the
 * one it needs instead of reading everything.
 */
@Composable
internal fun ActivityChartDialog(
    model: ActivityChartModel,
    selected: Int?,
    select: (Int?) -> Unit,
    chooseRange: (String) -> Unit,
    step: (Int) -> Unit,
    editDates: () -> Unit,
    close: () -> Unit,
) {
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize().testTag("Expanded activity chart")) {
            val tall = (LocalConfiguration.current.screenHeightDp * .42f).dp.coerceAtLeast(220.dp)
            val bin = selected?.let { model.bins.getOrNull(it) }
            val rows =
                if (bin == null) model.records
                else
                    model.records.filter {
                        it.date >= bin.start.toString() && it.date <= bin.end.toString()
                    }
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        model.window.title,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(onClick = close) { Icon(Icons.Default.Close, "Close chart") }
                }
                Column(
                    Modifier.weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(YardSpace.lg),
                ) {
                    // One figure, on its own, so it is the first thing read.
                    MoneyCard { ActivityHeadline(model, large = true) }
                    MoneyCard {
                        SectionHeading(
                            "Dates",
                            subtitle = "What this figure covers.",
                            action = { ChartStyleMenu("activity", "this chart") },
                        )
                        ActivityRangeControls(
                            model,
                            chooseRange,
                            step,
                            editDates,
                            styleMenu = false,
                        )
                    }
                    MoneyCard {
                        if (model.records.isEmpty())
                            Text(
                                "No ${model.label.lowercase()} in this date range.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        else
                            PeriodChart(
                                rememberChartStyle("activity"),
                                model.bins,
                                MaterialTheme.colorScheme.primary,
                                typicalMinor = model.typicalMinor,
                                selected = selected,
                                select = select,
                                height = tall,
                                noun = model.label.lowercase(),
                                monthly = model.monthly,
                                axes = true,
                            )
                    }
                    MoneyCard {
                        SectionHeading(
                            "Where it went",
                            subtitle =
                                if (bin == null) "Across the whole range."
                                else if (model.monthly) bin.start.format(monthName)
                                else if (bin.start == bin.end) designDate(bin.start)
                                else "${designDate(bin.start)} to ${designDate(bin.end)}",
                        )
                        RankedBars(
                            rows
                                .groupBy { it.category.ifBlank { "Uncategorised" } }
                                .map { (name, list) ->
                                    name to Money.sum(list.map { it.amountMinor })
                                },
                            MaterialTheme.colorScheme.primary,
                            empty = "Nothing recorded on these dates.",
                        )
                    }
                    // Exact amounts matter sometimes, not always, so they are folded away.
                    if (model.bins.any { it.amount > 0 }) {
                        var amountsOpen by rememberSaveable { mutableStateOf(false) }
                        MoneyCard {
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .selectable(amountsOpen, role = Role.Button) {
                                        amountsOpen = !amountsOpen
                                    }
                                    .semantics {
                                        stateDescription =
                                            if (amountsOpen) "Expanded" else "Collapsed"
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Each date's amount",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        "Read and compare the exact figures.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    if (amountsOpen) Icons.Default.ExpandLess
                                    else Icons.Default.ExpandMore,
                                    null,
                                )
                            }
                            if (amountsOpen) ActivityBinList(model, selected, select)
                        }
                    }
                }
            }
        }
    }
}

/** Every bar with money in it as a line of text, so exact amounts can be read and compared. */
@Composable
private fun ActivityBinList(model: ActivityChartModel, selected: Int?, select: (Int?) -> Unit) {
    if (model.bins.none { it.amount > 0 }) return
    Column(Modifier.testTag("Activity bar amounts")) {
        model.bins.forEachIndexed { index, bin ->
            if (bin.amount <= 0) return@forEachIndexed
            val chosen = selected == index
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (chosen) MaterialTheme.colorScheme.secondaryContainer
                        else androidx.compose.ui.graphics.Color.Transparent
                    )
                    .selectable(chosen, role = Role.Button) { select(if (chosen) null else index) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when {
                        model.monthly -> bin.start.format(monthName)
                        bin.start == bin.end -> designDate(bin.start)
                        else -> "${designDate(bin.start)} to ${designDate(bin.end)}"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "${bin.count} · ${Money.format(bin.amount)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private val monthName =
    java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu", java.util.Locale.ENGLISH)

/** The Material date range picker, limited to today and earlier. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityDatesDialog(
    from: LocalDate?,
    to: LocalDate?,
    today: LocalDate,
    earliest: LocalDate?,
    done: (LocalDate, LocalDate) -> Unit,
    dismiss: () -> Unit,
) {
    fun millis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    val last = millis(today)
    val state =
        rememberDateRangePickerState(
            initialSelectedStartDateMillis = from?.let(::millis),
            initialSelectedEndDateMillis = to?.let(::millis),
            yearRange = minOf(earliest?.year ?: today.year, today.year - 5)..today.year,
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= last

                    override fun isSelectableYear(year: Int) = year <= today.year
                },
        )
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val start = state.selectedStartDateMillis ?: return@TextButton
                    done(date(start), date(state.selectedEndDateMillis ?: start))
                },
                enabled = state.selectedStartDateMillis != null,
            ) {
                Text("Show")
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    ) {
        DateRangePicker(
            state,
            Modifier.weight(1f),
            title = {
                Text("Choose dates", Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp))
            },
            showModeToggle = true,
        )
    }
}

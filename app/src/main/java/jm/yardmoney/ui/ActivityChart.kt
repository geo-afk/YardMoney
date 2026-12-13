package jm.yardmoney.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import jm.yardmoney.ui.charts.PeriodBars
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
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            ChartStyleMenu("activity", "this chart")
            if (expand != null)
                IconButton(onClick = expand) { Icon(Icons.Default.OpenInFull, "Expand chart") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                Money.format(model.totalMinor),
                fontSize = 44.sp,
                lineHeight = 50.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                "${model.records.size} records · " +
                    "${designDate(model.window.from)} to ${designDate(model.window.to, year = true)}",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            model.window.compareLabel
                ?.let { ChartMath.comparison(model.totalMinor, model.previousMinor, it) }
                ?.let { ChartNote(it) }
        }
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
 * The same chart, full screen: a much taller plot, and the categories behind the chosen bar (or
 * the whole range when none is chosen).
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
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().testTag("Expanded activity chart")) {
            val tall = (LocalConfiguration.current.screenHeightDp * .45f).dp.coerceAtLeast(240.dp)
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        model.label,
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    IconButton(onClick = close) { Icon(Icons.Default.Close, "Close chart") }
                }
                ActivityChartBody(model, selected, select, chooseRange, step, editDates, tall)
                ActivityBinList(model, selected, select)
                val bin = selected?.let { model.bins.getOrNull(it) }
                val rows =
                    if (bin == null) model.records
                    else
                        model.records.filter {
                            it.date >= bin.start.toString() && it.date <= bin.end.toString()
                        }
                Text(
                    if (bin == null) "By category"
                    else if (model.monthly) "By category · ${bin.start.format(monthName)}"
                    else if (bin.start == bin.end) "By category · ${designDate(bin.start)}"
                    else "By category · ${designDate(bin.start)} to ${designDate(bin.end)}",
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                RankedBars(
                    rows.groupBy { it.category.ifBlank { "Uncategorised" } }
                        .map { (name, list) -> name to Money.sum(list.map { it.amountMinor }) },
                    MaterialTheme.colorScheme.primary,
                    empty = "Nothing recorded on these dates.",
                )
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

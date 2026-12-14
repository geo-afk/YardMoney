package jm.yardmoney.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import jm.yardmoney.Prefs
import jm.yardmoney.appearancePrefs
import jm.yardmoney.ui.charts.PeriodBars
import jm.yardmoney.ui.charts.PeriodBin
import jm.yardmoney.ui.charts.PeriodLine
import jm.yardmoney.ui.charts.RankedBars

/*
 * How a chart is drawn, chosen per section. The choice belongs to the section it is made in: two
 * sections showing the same figures can be drawn differently, and changing one changes nothing
 * else. Every style draws the same numbers; none of them changes what is counted.
 */

internal enum class ChartStyle(val label: String, val detail: String) {
    BARS("Bars", "One bar for each date"),
    LINE("Line", "A line through the same totals"),
    AREA("Area", "The line, filled underneath"),
    RANKED("Totals", "Each date as a row, longest first"),
}

/**
 * A saved style name as a style. Nothing saved, or a name this version no longer draws, falls back
 * to bars rather than to no chart at all.
 */
internal fun chartStyleFor(saved: String?): ChartStyle =
    ChartStyle.entries.firstOrNull { it.name == saved } ?: ChartStyle.BARS

/** The style saved for [section], or bars when nothing has been chosen. */
internal fun chartStyle(prefs: SharedPreferences, section: String): ChartStyle =
    chartStyleFor(prefs.getString(Prefs.chartStyle(section), null))

/**
 * The style this section is drawn in, following the saved choice. Reads back when the setting
 * changes, so choosing one in a dialog updates the chart behind it.
 */
@Composable
internal fun rememberChartStyle(section: String): ChartStyle {
    val prefs = LocalContext.current.appearancePrefs()
    var style by remember(prefs, section) { mutableStateOf(chartStyle(prefs, section)) }
    DisposableEffect(prefs, section) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.chartStyle(section)) style = chartStyle(prefs, section)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return style
}

@Composable
internal fun saveChartStyle(section: String): (ChartStyle) -> Unit {
    val prefs = LocalContext.current.appearancePrefs()
    return { style -> prefs.edit().putString(Prefs.chartStyle(section), style.name).apply() }
}

/**
 * The menu one section uses to change how its own chart is drawn. It sits with that chart, so it is
 * clear which chart it changes.
 */
@Composable
internal fun ChartStyleMenu(section: String, sectionName: String, modifier: Modifier = Modifier) {
    val style = rememberChartStyle(section)
    val save = saveChartStyle(section)
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { open = true },
            modifier =
                Modifier.testTag("Chart style $section").semantics {
                    contentDescription = "Change how $sectionName is drawn"
                    stateDescription = style.label
                },
        ) {
            Icon(
                when (style) {
                    ChartStyle.BARS -> Icons.Default.BarChart
                    ChartStyle.LINE -> Icons.Default.ShowChart
                    ChartStyle.AREA -> Icons.Default.AreaChart
                    ChartStyle.RANKED -> Icons.Default.FormatListNumbered
                },
                null,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                "How $sectionName is drawn",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ChartStyle.entries.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.label)
                            Text(
                                option.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        save(option)
                        open = false
                    },
                    leadingIcon = {
                        if (option == style)
                            Icon(
                                Icons.Default.Check,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                    },
                )
            }
        }
    }
}

/**
 * One period chart, drawn the way its section is set to draw it. Every style gets the same bins,
 * the same scale and the same selection, so switching between them changes how the figures look and
 * nothing about what they are.
 */
@Composable
internal fun PeriodChart(
    style: ChartStyle,
    bins: List<PeriodBin>,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    typicalMinor: Long? = null,
    selected: Int? = null,
    select: ((Int?) -> Unit)? = null,
    height: androidx.compose.ui.unit.Dp = 140.dp,
    noun: String = "spent",
    monthly: Boolean = false,
    axes: Boolean = false,
) {
    when (style) {
        ChartStyle.BARS ->
            PeriodBars(
                bins,
                color,
                modifier,
                typicalMinor,
                selected,
                select,
                height,
                noun,
                monthly,
                axes,
            )
        ChartStyle.LINE,
        ChartStyle.AREA ->
            PeriodLine(
                bins,
                color,
                modifier,
                typicalMinor,
                selected,
                select,
                height,
                noun,
                monthly,
                axes,
                filled = style == ChartStyle.AREA,
            )
        ChartStyle.RANKED ->
            RankedBars(
                bins.map { bin ->
                    (if (monthly) bin.start.format(monthName)
                    else if (bin.start == bin.end) designDate(bin.start)
                    else "${designDate(bin.start)} to ${designDate(bin.end)}") to bin.amount
                },
                color,
                modifier,
                empty = "Nothing recorded in this date range.",
            )
    }
}

private val monthName =
    java.time.format.DateTimeFormatter.ofPattern("MMMM uuuu", java.util.Locale.ENGLISH)

package jm.yardmoney.ui.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import jm.yardmoney.core.Money
import jm.yardmoney.ui.LocalMotion
import jm.yardmoney.ui.designDate
import jm.yardmoney.ui.floatSpec

/*
 * The shared chart kit. Every chart in the app is built from these five parts so that the
 * same data looks the same everywhere: thin marks, rounded ends, values in text colours (never
 * the series colour), a headline sentence above, and a spoken summary for screen readers.
 */

private val Mark = 10.dp
private const val LargeText = 1.4f

/** Grows from 0 to 1 once when first shown; instant when motion is off. */
@Composable
private fun rememberGrowth(key: Any?): Float {
    val motion = LocalMotion.current
    val progress = remember(key) { Animatable(0f) }
    // Keyed on the motion setting too, so switching motion off mid-animation snaps to the end.
    LaunchedEffect(key, motion) { progress.animateTo(1f, motion.floatSpec()) }
    return progress.value
}

/** One plain sentence that answers the chart's question, shown above it. */
@Composable
internal fun ChartHeadline(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )

/** Secondary text under or beside a chart. */
@Composable
internal fun ChartNote(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

private fun DrawScope.hatch(color: Color, left: Float, width: Float) {
    if (width <= 0f) return
    clipRect(left = left, right = left + width) {
        drawRect(color.copy(alpha = .28f), Offset(left, 0f), Size(width, size.height))
        val step = 6.dp.toPx()
        var x = left - size.height
        while (x < left + width) {
            drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), 2.dp.toPx())
            x += step
        }
    }
}

/**
 * A budget meter: the group's colour for spent, the same colour hatched for committed, an empty
 * track for what is free, and an optional tick where spending would be at an even pace today. Over
 * budget, the bar fills and a warning label with an icon says by how much.
 */
@Composable
internal fun MeterBar(
    label: String,
    totalMinor: Long,
    spentMinor: Long,
    color: Color,
    modifier: Modifier = Modifier,
    committedMinor: Long = 0,
    pace: Float? = null,
    detail: String? = null,
    /** How the filled amount is spoken, such as "spent" or "saved". */
    usedWord: String = "spent",
    /** What the remainder is called, such as "left" or "to go". */
    leftWord: String = "left",
) {
    val parts = ChartMath.meter(totalMinor, spentMinor, committedMinor)
    val grow = rememberGrowth(Triple(totalMinor, spentMinor, committedMinor))
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val tick = MaterialTheme.colorScheme.onSurface
    val over = parts.overMinor > 0
    val status =
        when {
            totalMinor <= 0 && over -> "${Money.format(parts.overMinor)} with no budget"
            over -> "${Money.format(parts.overMinor)} over"
            else -> "${Money.format(parts.leftMinor)} $leftWord"
        }
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = buildString {
                append("$label: $usedWord ${Money.format(spentMinor)}")
                if (committedMinor > 0) append(", committed ${Money.format(committedMinor)}")
                append(" of ${Money.format(totalMinor)}. $status.")
                if (pace != null)
                    append(" ${(pace * 100).toInt()} percent of the period has passed.")
                if (detail != null) append(" $detail")
            }
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // At large text sizes the amount moves under the name, so the name is never cut off.
        val stacked = LocalDensity.current.fontScale > 1.3f
        val statusText: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (over)
                    Icon(
                        Icons.Default.Warning,
                        null,
                        Modifier.size(16.dp).padding(end = 2.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                Text(
                    status,
                    style = MaterialTheme.typography.titleSmall,
                    color =
                        if (over) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(10.dp)) { drawCircle(color) }
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                maxLines = if (stacked) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!stacked) statusText()
        }
        if (stacked) statusText()
        Canvas(Modifier.fillMaxWidth().height(Mark).clip(CircleShape).testTag("Meter $label")) {
            drawRect(track)
            val spentWidth = size.width * parts.spentFraction * grow
            drawRect(color, size = Size(spentWidth, size.height))
            hatch(color, spentWidth, size.width * parts.committedFraction * grow)
            if (pace != null && pace in 0f..1f) {
                val x = (size.width * pace).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
                drawLine(tick, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            }
        }
        if (detail != null) ChartNote(detail)
    }
}

/**
 * Evenly spaced vertical bars over time, with an optional dashed "typical" line. Tapping or
 * dragging across selects a bar; [select] receives its index, or null when the same bar is tapped
 * again. The selected bar keeps the colour and the rest turn grey.
 */
@Composable
internal fun PeriodBars(
    bins: List<PeriodBin>,
    color: Color,
    modifier: Modifier = Modifier,
    typicalMinor: Long? = null,
    selected: Int? = null,
    select: ((Int?) -> Unit)? = null,
    height: Dp = 140.dp,
    noun: String = "spent",
    /** Name bars and axis ends by month ("October 2026", "Oct") instead of by date. */
    monthly: Boolean = false,
    /**
     * Amounts down the side (top, half, zero) and dates under the bars, for a chart big enough to
     * be read on its own. Without it only the first and last dates show.
     */
    axes: Boolean = false,
) {
    if (bins.isEmpty()) return
    val grow = rememberGrowth(bins)
    val scaleMax = ChartMath.niceMax(maxOf(bins.maxOf { it.amount }, typicalMinor ?: 0))
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f)
    val reference = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val latestSelect by rememberUpdatedState(select)
    // The selection a gesture last asked for, so quick repeat taps toggle correctly even before
    // the caller's new state comes back.
    val pendingState = remember { mutableStateOf(selected) }
    var pending by pendingState
    // Each new selection from the caller wins over what a gesture asked for earlier.
    SideEffect { pendingState.value = selected }
    fun choose(index: Int?) {
        if (index == pending) return
        pending = index
        latestSelect?.invoke(index)
    }
    fun label(bin: PeriodBin) =
        if (monthly) bin.start.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH))
        else if (bin.start == bin.end) designDate(bin.start)
        else "${designDate(bin.start)} to ${designDate(bin.end)}"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val focus = selected?.let { bins.getOrNull(it) }
        Text(
            if (focus != null)
                "${label(focus)} · ${Money.format(focus.amount)} · ${focus.count} " +
                    if (focus.count == 1) "record" else "records"
            else if (axes)
                typicalMinor?.let { "Dashed line is typical, ${Money.format(it)}" }
                    ?: "Tap or drag across the bars to see each total"
            else
                "Scale to ${Money.format(scaleMax)} at the top line" +
                    (typicalMinor?.let { " · dashed line is typical, ${Money.format(it)}" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth()) {
            if (axes) {
                AxisAmounts(scaleMax, height)
                Spacer(Modifier.width(6.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(
                    Modifier.fillMaxWidth()
                        .height(height)
                        .testTag("Period bars")
                        .pointerInput(bins.size) {
                            detectTapGestures { offset ->
                                val index =
                                    (offset.x / size.width * bins.size)
                                        .toInt()
                                        .coerceIn(0, bins.size - 1)
                                choose(if (index == pending) null else index)
                            }
                        }
                        .pointerInput(bins.size) {
                            fun at(x: Float) =
                                (x / size.width * bins.size).toInt().coerceIn(0, bins.size - 1)
                            detectHorizontalDragGestures(
                                onDragStart = { choose(at(it.x)) },
                                onHorizontalDrag = { change, _ -> choose(at(change.position.x)) },
                            )
                        }
                        .clearAndSetSemantics {
                            contentDescription =
                                "Bar chart, ${bins.size} bars, scale to ${Money.format(scaleMax)}. " +
                                    (typicalMinor?.let { "Typical ${Money.format(it)}. " } ?: "") +
                                    bins.joinToString(". ") {
                                        "${label(it)}: ${Money.format(it.amount)} $noun"
                                    }
                            if (select != null)
                                customActions =
                                    bins.mapIndexed { i, bin ->
                                        CustomAccessibilityAction("Show ${label(bin)}") {
                                            select(i)
                                            true
                                        }
                                    } +
                                        listOfNotNull(
                                            selected?.let {
                                                CustomAccessibilityAction("Clear selection") {
                                                    select(null)
                                                    true
                                                }
                                            }
                                        )
                        }
                ) {
                    val slot = size.width / bins.size
                    val barWidth = (slot * .68f).coerceAtMost(28.dp.toPx())
                    val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    drawLine(
                        grid,
                        Offset(0f, size.height),
                        Offset(size.width, size.height),
                        1.dp.toPx(),
                    )
                    // A faint top line marks the scale value named in the header.
                    drawLine(
                        grid.copy(alpha = grid.alpha * .5f),
                        Offset(0f, 0f),
                        Offset(size.width, 0f),
                        1.dp.toPx(),
                    )
                    if (axes)
                        drawLine(
                            grid.copy(alpha = grid.alpha * .5f),
                            Offset(0f, size.height / 2),
                            Offset(size.width, size.height / 2),
                            1.dp.toPx(),
                        )
                    // Bars round only at the top: their rounded bottoms are drawn below the
                    // baseline
                    // and clipped away, so each bar sits square on the axis.
                    clipRect(bottom = size.height) {
                        bins.forEachIndexed { i, bin ->
                            if (bin.amount <= 0) return@forEachIndexed
                            val barHeight =
                                (size.height * ChartMath.fraction(bin.amount, scaleMax) * grow)
                                    .coerceAtLeast(2.dp.toPx())
                            val fill = if (selected == null || selected == i) color else muted
                            drawRoundRect(
                                fill,
                                topLeft =
                                    Offset(
                                        slot * i + (slot - barWidth) / 2,
                                        size.height - barHeight,
                                    ),
                                size = Size(barWidth, barHeight + radius.y),
                                cornerRadius = radius,
                            )
                        }
                    }
                    typicalMinor
                        ?.takeIf { it > 0 }
                        ?.let {
                            val y = size.height * (1f - ChartMath.fraction(it, scaleMax))
                            drawLine(
                                reference,
                                Offset(0f, y),
                                Offset(size.width, y),
                                1.5.dp.toPx(),
                                pathEffect =
                                    PathEffect.dashPathEffect(
                                        floatArrayOf(6.dp.toPx(), 4.dp.toPx())
                                    ),
                            )
                        }
                }
                if (axes) AxisDates(bins, monthly)
            }
        }
        if (!axes)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val month = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
                ChartNote(
                    if (monthly) bins.first().start.format(month)
                    else designDate(bins.first().start)
                )
                if (bins.size > 1)
                    ChartNote(
                        if (monthly) bins.last().start.format(month)
                        else designDate(bins.last().end)
                    )
            }
    }
}

/** Top, half and zero amounts beside a bar chart, level with its gridlines. */
@Composable
private fun AxisAmounts(scaleMax: Long, height: Dp) {
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.height(height).clearAndSetSemantics {}) {
        listOf(
                Alignment.TopEnd to scaleMax,
                Alignment.CenterEnd to scaleMax / 2,
                Alignment.BottomEnd to 0L,
            )
            .forEach { (align, amount) ->
                Text(
                    ChartMath.compact(amount),
                    Modifier.align(align),
                    style = style,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                )
            }
    }
}

/**
 * Dates under the bars, as many as fit without touching: every day of a week by name, every few
 * days of a month by number, and months or years by short name.
 */
@Composable
private fun AxisDates(bins: List<PeriodBin>, monthly: Boolean) {
    val first = bins.first()
    val pattern =
        when {
            monthly -> "MMM"
            first.start == first.end && bins.size <= 7 -> "EEE"
            first.start == first.end -> "d"
            ChronoUnit.DAYS.between(first.start, first.end) > 31 -> "uuuu"
            else -> "MMM d"
        }
    val format = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        val tick = 44.dp
        if (maxWidth < tick) return@BoxWithConstraints
        val fits = (maxWidth / tick).toInt().coerceAtLeast(1)
        val step = (bins.size + fits - 1) / fits
        val slot = maxWidth / bins.size
        for (i in bins.indices step step) {
            val x = (slot * i + slot / 2 - tick / 2).coerceIn(0.dp, maxWidth - tick)
            Text(
                bins[i].start.format(format),
                Modifier.offset(x = x).width(tick),
                style = style,
                color = color,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * The same totals over time as a line, optionally filled underneath. Every rule the bars keep is
 * kept here: the same scale, the same dashed "typical" line, the same tap or drag to pick a point,
 * the same amounts in text colours, and the same spoken summary. Only the mark changes.
 */
@Composable
internal fun PeriodLine(
    bins: List<PeriodBin>,
    color: Color,
    modifier: Modifier = Modifier,
    typicalMinor: Long? = null,
    selected: Int? = null,
    select: ((Int?) -> Unit)? = null,
    height: Dp = 140.dp,
    noun: String = "spent",
    monthly: Boolean = false,
    axes: Boolean = false,
    /** Fills the area under the line, for a shape that reads as a quantity rather than a path. */
    filled: Boolean = false,
) {
    if (bins.isEmpty()) return
    val grow = rememberGrowth(bins)
    val scaleMax = ChartMath.niceMax(maxOf(bins.maxOf { it.amount }, typicalMinor ?: 0))
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .35f)
    val reference = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val latestSelect by rememberUpdatedState(select)
    val pendingState = remember { mutableStateOf(selected) }
    var pending by pendingState
    SideEffect { pendingState.value = selected }
    fun choose(index: Int?) {
        if (index == pending) return
        pending = index
        latestSelect?.invoke(index)
    }
    fun label(bin: PeriodBin) =
        if (monthly) bin.start.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH))
        else if (bin.start == bin.end) designDate(bin.start)
        else "${designDate(bin.start)} to ${designDate(bin.end)}"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val focus = selected?.let { bins.getOrNull(it) }
        Text(
            if (focus != null)
                "${label(focus)} · ${Money.format(focus.amount)} · ${focus.count} " +
                    if (focus.count == 1) "record" else "records"
            else if (axes)
                typicalMinor?.let { "Dashed line is typical, ${Money.format(it)}" }
                    ?: "Tap or drag across the line to see each total"
            else
                "Scale to ${Money.format(scaleMax)} at the top line" +
                    (typicalMinor?.let { " · dashed line is typical, ${Money.format(it)}" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth()) {
            if (axes) {
                AxisAmounts(scaleMax, height)
                Spacer(Modifier.width(6.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(
                    Modifier.fillMaxWidth()
                        .height(height)
                        .testTag("Period line")
                        .pointerInput(bins.size) {
                            detectTapGestures { offset ->
                                val index =
                                    (offset.x / size.width * bins.size)
                                        .toInt()
                                        .coerceIn(0, bins.size - 1)
                                choose(if (index == pending) null else index)
                            }
                        }
                        .pointerInput(bins.size) {
                            fun at(x: Float) =
                                (x / size.width * bins.size).toInt().coerceIn(0, bins.size - 1)
                            detectHorizontalDragGestures(
                                onDragStart = { choose(at(it.x)) },
                                onHorizontalDrag = { change, _ -> choose(at(change.position.x)) },
                            )
                        }
                        .clearAndSetSemantics {
                            contentDescription =
                                "Line chart, ${bins.size} points, scale to ${Money.format(scaleMax)}. " +
                                    (typicalMinor?.let { "Typical ${Money.format(it)}. " } ?: "") +
                                    bins.joinToString(". ") {
                                        "${label(it)}: ${Money.format(it.amount)} $noun"
                                    }
                            if (select != null)
                                customActions =
                                    bins.mapIndexed { i, bin ->
                                        CustomAccessibilityAction("Show ${label(bin)}") {
                                            select(i)
                                            true
                                        }
                                    } +
                                        listOfNotNull(
                                            selected?.let {
                                                CustomAccessibilityAction("Clear selection") {
                                                    select(null)
                                                    true
                                                }
                                            }
                                        )
                        }
                ) {
                    val slot = size.width / bins.size
                    drawLine(
                        grid,
                        Offset(0f, size.height),
                        Offset(size.width, size.height),
                        1.dp.toPx(),
                    )
                    drawLine(
                        grid.copy(alpha = grid.alpha * .5f),
                        Offset(0f, 0f),
                        Offset(size.width, 0f),
                        1.dp.toPx(),
                    )
                    if (axes)
                        drawLine(
                            grid.copy(alpha = grid.alpha * .5f),
                            Offset(0f, size.height / 2),
                            Offset(size.width, size.height / 2),
                            1.dp.toPx(),
                        )
                    // A point sits in the middle of the slot its date owns, so it lines up with
                    // where the same date's bar would be.
                    val points = bins.mapIndexed { i, bin ->
                        Offset(
                            slot * i + slot / 2,
                            size.height * (1f - ChartMath.fraction(bin.amount, scaleMax) * grow),
                        )
                    }
                    if (filled && points.size > 1) {
                        val area = Path()
                        area.moveTo(points.first().x, size.height)
                        points.forEach { area.lineTo(it.x, it.y) }
                        area.lineTo(points.last().x, size.height)
                        area.close()
                        drawPath(area, color.copy(alpha = .22f))
                    }
                    points.zipWithNext().forEach { (a, b) ->
                        drawLine(color, a, b, 2.5.dp.toPx(), cap = StrokeCap.Round)
                    }
                    points.forEachIndexed { i, point ->
                        val chosen = selected == null || selected == i
                        drawCircle(
                            if (chosen) color else muted,
                            if (selected == i) 5.dp.toPx() else 3.dp.toPx(),
                            point,
                        )
                    }
                    typicalMinor
                        ?.takeIf { it > 0 }
                        ?.let {
                            val y = size.height * (1f - ChartMath.fraction(it, scaleMax))
                            drawLine(
                                reference,
                                Offset(0f, y),
                                Offset(size.width, y),
                                1.5.dp.toPx(),
                                pathEffect =
                                    PathEffect.dashPathEffect(
                                        floatArrayOf(6.dp.toPx(), 4.dp.toPx())
                                    ),
                            )
                        }
                }
                if (axes) AxisDates(bins, monthly)
            }
        }
        if (!axes)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val month = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
                ChartNote(
                    if (monthly) bins.first().start.format(month)
                    else designDate(bins.first().start)
                )
                if (bins.size > 1)
                    ChartNote(
                        if (monthly) bins.last().start.format(month)
                        else designDate(bins.last().end)
                    )
            }
    }
}

/**
 * Largest first, one colour, each bar as long as its share of the whole. Past five rows the tail
 * folds into "Other" until "Show all" is chosen.
 */
@Composable
internal fun RankedBars(
    values: List<Pair<String, Long>>,
    color: Color,
    modifier: Modifier = Modifier,
    top: Int = 5,
    empty: String = "Nothing recorded yet.",
) {
    var all by rememberSaveable { mutableStateOf(false) }
    val sorted = values.filter { it.second > 0 }.sortedByDescending { it.second }
    if (sorted.isEmpty()) {
        ChartNote(empty, modifier)
        return
    }
    val keep = top.coerceAtLeast(1)
    val folded = !all && sorted.size > keep
    val rows = if (all) sorted else ChartMath.ranked(sorted, keep)
    val total = Money.sum(sorted.map { it.second })
    val grow = rememberGrowth(sorted)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val stacked = LocalDensity.current.fontScale > LargeText
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEachIndexed { index, (name, amount) ->
            val isFold = folded && index == rows.lastIndex
            val share = (ChartMath.fraction(amount, total) * 100).toInt()
            Column(
                Modifier.clearAndSetSemantics {
                    contentDescription = "$name: ${Money.format(amount)}, $share percent"
                },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val text: @Composable (Modifier) -> Unit = { m ->
                    Text(
                        name,
                        m,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${Money.format(amount)} · $share%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (stacked) Column { text(Modifier) }
                else
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        text(Modifier.weight(1f))
                    }
                Canvas(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)) {
                    drawRect(track)
                    drawRect(
                        if (isFold) color.copy(alpha = .5f) else color,
                        // Each bar is its share of the whole, matching the percentage beside it.
                        size =
                            Size(
                                size.width * ChartMath.fraction(amount, total) * grow,
                                size.height,
                            ),
                    )
                }
            }
        }
        if (sorted.size > keep)
            TextButton(onClick = { all = !all }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (all) "Show top $keep" else "Show all ${sorted.size}")
            }
    }
}

/** A headline figure with a comparison line and an optional small trend line. */
@Composable
internal fun StatTile(
    label: String,
    valueMinor: Long,
    modifier: Modifier = Modifier,
    comparison: String? = null,
    trend: List<Long> = emptyList(),
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Column(
        modifier.semantics(mergeDescendants = true) {
            if (trend.size >= 2) {
                val change = trend.last() - trend.first()
                stateDescription =
                    "Trend over ${trend.size} points: " +
                        when {
                            change > 0 -> "up ${Money.format(change)}"
                            change < 0 -> "down ${Money.format(-change)}"
                            else -> "flat"
                        }
            }
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // The trend sits under the figure so the amount never has to wrap to make room for it.
        Text(
            Money.format(valueMinor),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
        if (trend.size >= 2) Sparkline(trend, color, Modifier.width(72.dp).height(24.dp))
        if (comparison != null) ChartNote(comparison)
    }
}

@Composable
private fun Sparkline(values: List<Long>, color: Color, modifier: Modifier) {
    val high = values.max()
    val low = values.min()
    val span = (high - low).toFloat()
    Canvas(modifier.clearAndSetSemantics {}) {
        val step = size.width / (values.size - 1)
        val inset = 3.dp.toPx()
        val usable = size.height - 2 * inset
        // A flat series sits in the middle rather than on the clipped bottom edge.
        val points = values.mapIndexed { i, v ->
            val y = if (span == 0f) size.height / 2 else inset + usable * (1f - (v - low) / span)
            Offset(step * i, y)
        }
        points.zipWithNext().forEach { (a, b) -> drawLine(color, a, b, 2.dp.toPx()) }
        drawCircle(color, 3.dp.toPx(), points.last())
    }
}

/** One part of a [SegmentedBar]. */
internal data class Segment(val label: String, val amountMinor: Long, val color: Color)

/**
 * One whole split into a few parts, read at a glance: blocks separated by small gaps, and a legend
 * of names and amounts below.
 */
@Composable
internal fun SegmentedBar(segments: List<Segment>, modifier: Modifier = Modifier) {
    val parts = segments.filter { it.amountMinor > 0 }
    val total = Money.sum(parts.map { it.amountMinor })
    val grow = rememberGrowth(segments)
    val gap = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription =
                parts.joinToString(", ") {
                    "${it.label} ${Money.format(it.amountMinor)}, ${(ChartMath.fraction(it.amountMinor, total) * 100).toInt()} percent"
                }
        },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape)) {
            var x = 0f
            parts.forEach {
                val w = size.width * ChartMath.fraction(it.amountMinor, total) * grow
                drawRect(it.color, Offset(x, 0f), Size(w, size.height))
                x += w
                drawRect(gap, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            }
        }
        parts.forEach {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(10.dp)) { drawCircle(it.color) }
                Spacer(Modifier.width(8.dp))
                Text(it.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(
                    Money.format(it.amountMinor),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

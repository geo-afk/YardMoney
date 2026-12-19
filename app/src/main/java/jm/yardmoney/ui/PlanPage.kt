package jm.yardmoney.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import jm.yardmoney.appearancePrefs
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import jm.yardmoney.ui.charts.ChartMath
import jm.yardmoney.ui.charts.MeterBar

internal val PlanBodyFont =
    androidx.compose.ui.text.font.FontFamily(
        androidx.compose.ui.text.font.Font(jm.yardmoney.R.font.dm_sans)
    )
internal val PlanDisplayFont =
    androidx.compose.ui.text.font.FontFamily(
        androidx.compose.ui.text.font.Font(jm.yardmoney.R.font.bricolage_grotesque)
    )

@Composable
internal fun PlanDesignTheme(content: @Composable () -> Unit) {
    HomeDesignTheme {
        CompositionLocalProvider(LocalEditHeaderHeight provides 60.dp, content = content)
    }
}

@Composable
internal fun PlanPage(
    data: FinanceSnapshot,
    today: LocalDate,
    scope: String?,
    open: (String) -> Unit,
    initialTab: String = "Overview",
    saveIncome: (Long, String, Long?) -> Unit = { _, _, _ -> },
) {
    PlanDesignTheme { PlanContent(data, today, scope, open, initialTab, saveIncome) }
}

@Composable
private fun PlanContent(
    data: FinanceSnapshot,
    today: LocalDate,
    scope: String?,
    open: (String) -> Unit,
    initialTab: String = "Overview",
    saveIncome: (Long, String, Long?) -> Unit = { _, _, _ -> },
) {
    var chosenTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val cashRecurring =
        remember { context.appearancePrefs().getBoolean(jm.yardmoney.Prefs.CASH_RECURRING, false) }
    val tabs = remember(data, scope, cashRecurring) { planTabs(data, scope, cashRecurring) }
    // A tab this account doesn't show, such as Recurring on cash, falls back to Overview.
    val tab = chosenTab.takeIf { it in tabs } ?: tabs.first()
    fun select(label: String) {
        chosenTab = label
    }
    Page {
        // The same sideways swipe as Activity, moving through Plan's own sections.
        SectionSwipe(tabs, tab, ::select) {
            Row(
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(4.dp)
            ) {
                tabs.forEach { label ->
                    Surface(
                        onClick = { select(label) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small,
                        color =
                            if (tab == label) MaterialTheme.colorScheme.primary
                            else Color.Transparent,
                        contentColor =
                            if (tab == label) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Box(
                            Modifier.heightIn(min = 48.dp).semantics {
                                selected = tab == label
                                role = Role.Tab
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            when (tab) {
                "Income" -> PlanIncome(data.ledger.profile!!, today, saveIncome)
                "Recurring" -> PlanRecurring(data, today, open)
                else ->
                    PlanOverview(
                        data,
                        today,
                        scope,
                        open,
                        { select("Recurring") }.takeIf { "Recurring" in tabs },
                    )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun PlanChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
) {
    FilterChip(
        selected,
        onClick,
        label,
        modifier = Modifier.heightIn(min = 48.dp),
        shape = shape,
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = Color.Transparent,
                labelColor = MaterialTheme.colorScheme.onSurface,
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            ),
    )
}

@Composable
internal fun PlanMuted(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )

@Composable
internal fun PlanTitle(text: String) =
    Text(
        text,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        fontFamily = PlanDisplayFont,
    )

@Composable
internal fun PlanAction(text: String, primary: Boolean = false, onClick: () -> Unit) {
    if (primary)
        Button(
            onClick,
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
    else
        OutlinedButton(
            onClick,
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = CircleShape,
        ) {
            Text(text, color = MaterialTheme.colorScheme.onSurface)
        }
}

@Composable
private fun PlanOverview(
    data: FinanceSnapshot,
    today: LocalDate,
    scope: String?,
    open: (String) -> Unit,
    /** Opens the Recurring tab; null when this account's Plan doesn't show one. */
    recurring: (() -> Unit)?,
) {
    val p = data.ledger.profile!!
    val totals = planTotals(data, today)
    val estimate =
        p.grossMinor?.let {
            IncomeEstimate.calculate(it, p.incomeFrequency, LocalDate.parse(p.nextPayday))
        }
    val viewCount =
        when (p.spendingPeriod) {
            "DAILY" -> 365
            "WEEKLY" -> 52
            "YEARLY" -> 1
            else -> 12
        }
    val viewLabel =
        when (p.spendingPeriod) {
            "DAILY" -> "day"
            "WEEKLY" -> "week"
            "YEARLY" -> "year"
            else -> "month"
        }
    val month = IncomeEstimate.scale(planNetAnnual(data, today), 1, viewCount)
    TextButton(onClick = { open("settings") }, contentPadding = PaddingValues(0.dp)) {
        PlanMuted(
            "${p.spendingPeriod.lowercase().replaceFirstChar { it.uppercase() }} view · from your Settings"
        )
    }
    if (scope != null)
        PlanMuted(
            "Income and savings target are shared. Spending and recurring payments are filtered to this account."
        )
    HomePanel {
        PlanMuted("Take-home pay a $viewLabel")
        Text(
            Money.format(month),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = PlanDisplayFont,
        )
        PlanMuted(
            if (p.actualNetMinor != null)
                "Your actual pay. Our estimate was ${Money.format(estimate?.net?.let { IncomeEstimate.scale(it, 1, viewCount) } ?: month)}."
            else if (estimate != null)
                "Estimated from Income. Add actual pay if your payslip differs."
            else "From your saved income. Configure gross pay in Income for a tax estimate."
        )
        FlowRow(
            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 3,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                    "Gross" to estimate?.gross?.let { IncomeEstimate.scale(it, 1, viewCount) },
                    "Deductions" to
                        estimate?.deductions?.let { -IncomeEstimate.scale(it, 1, viewCount) },
                    "Daily net" to
                        IncomeEstimate.scale(estimate?.net ?: planNetAnnual(data, today), 1, 365),
                )
                .forEach { (name, value) ->
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                name,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                value?.let {
                                    val rounded = IncomeEstimate.scale(it, 1, 100) * 100
                                    if (rounded < 0) "−${Money.format(-rounded)}"
                                    else Money.format(rounded)
                                } ?: "—",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
        }
    }
    HomePanel {
        PlanTitle("Where your pay goes")
        PlanMuted("This pay period · ${homeDate(p.periodStart)} to ${homeDate(p.nextPayday)}")
        val shares = listOf(p.needsBp, p.wantsBp, p.savingsBp)
        val groupColors = chartColors()
        val pace =
            ChartMath.paceFraction(
                LocalDate.parse(p.periodStart),
                LocalDate.parse(p.nextPayday).minusDays(1),
                today,
            )
        listOf("Needs", "Wants", "Savings").forEachIndexed { i, label ->
            val free = totals.allocation[i] - totals.spent[i] - totals.committed[i]
            val color = groupColors[i]
            // Amber warns and red alarms; everything else stays in text colours.
            val statusColor =
                when {
                    free < 0 -> MaterialTheme.colorScheme.error
                    i != 2 && free < totals.allocation[i] / 5 -> yardColors().warning
                    else -> MaterialTheme.colorScheme.onSurface
                }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(color, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$label · ${InputFormat.percent(shares[i])}",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        if (free < 0) "${Money.format(-free)} over"
                        else "${Money.format(free)} ${if(i == 2) "not moved" else "free"}",
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
                PlanBudgetBar(
                    totals.allocation[i],
                    totals.spent[i],
                    totals.committed[i],
                    color,
                    pace.takeIf { totals.allocation[i] > 0 },
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 1 else 3,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                            "Budget" to totals.allocation[i],
                            "Committed" to totals.committed[i],
                            if (i == 2) "Saved" to totals.spent[i] else "Spent" to totals.spent[i],
                        )
                        .forEach { (name, amount) ->
                            Column(Modifier.weight(1f)) {
                                PlanMuted(name)
                                PlanMuted(Money.format(amount))
                            }
                        }
                }
                Text(
                    when {
                        free < 0 -> "Over budget. Review your spending and recurring payments."
                        i == 2 -> "${Money.format(free)} still to set aside."
                        free < totals.allocation[i] / 5 ->
                            "Tight. Recurring bills already take most of it."
                        else -> "On track."
                    },
                    color =
                        if (statusColor == MaterialTheme.colorScheme.onSurface)
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else statusColor,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        PlanMuted("▰ Spent    ▧ Committed    Free")
        PlanAction("Edit split · ${p.needsBp / 100} / ${p.wantsBp / 100} / ${p.savingsBp / 100}") {
            open("split")
        }
    }
    HomePanel {
        PlanTitle("Coming up")
        PlanMuted("Before payday ${homeDate(p.nextPayday)}")
        val due = plannedDue(data).sortedBy { it.commitment.dueDate }.take(3)
        if (due.isEmpty()) PlanMuted("No payments due before payday.")
        due.forEach { row ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable { open("pay:${row.commitment.id}") }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(row.commitment.name, fontWeight = FontWeight.Bold)
                    PlanMuted(
                        "${templateFor(data, row.commitment)?.category ?: "Bills"} · ${row.commitment.dueDate?.let(::homeDate) ?: "No date"}"
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(Money.format(row.remainingMinor), fontWeight = FontWeight.Bold)
                    DueBadge(row.commitment.dueDate, today)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        recurring?.let { PlanAction("See all recurring", onClick = it) }
        if (LocalDate.parse(p.nextPayday) <= today)
            PlanAction("Start a new pay period", true) { open("payday") }
    }
    PlanBudgetCoverage(data, open)
    PlanLimits(data, today, open)
    HomePanel {
        PlanTitle("Savings")
        Text(
            "${Money.format(totals.spent[2] + totals.committed[2])} of ${Money.format(totals.allocation[2])}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        PlanMuted(
            "${Money.format(totals.spent[2])} saved plus ${Money.format(totals.committed[2])} committed by payday."
        )
        val remaining =
            (totals.allocation[2] - totals.spent[2] - totals.committed[2]).coerceAtLeast(0)
        PlanAction(
            if (remaining > 0) "Move ${Money.format(remaining)} to savings" else "View savings",
            true,
        ) {
            open(if (remaining > 0) "saveToSavings:$remaining" else "accounts")
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Goals", Modifier.semantics { heading() }, fontWeight = FontWeight.Bold)
        if (data.ledger.goals.isEmpty())
            PlanMuted("No goals yet. A goal shows how close you are to a target.")
        data.ledger.goals.forEach { goal ->
            // Worked out per goal rather than per redraw: it reads every contribution's date.
            val outlook = remember(data, today, goal.goal.id) { goalOutlook(data, goal, today) }
            GoalProgressCard(outlook, open = open)
        }
    }
    HomePanel {
        // Stacked rather than side by side, so the amount never wraps mid-word at large text sizes.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Safe to spend feeds Home", fontWeight = FontWeight.Bold)
            PlanMuted("${Money.format(safe(data, today).dailyMinor ?: 0)} a day to payday")
            OutlinedButton(onClick = { open("safeExplanation") }) { Text("See how") }
        }
    }
    HomePanel {
        PlanTitle("Payday and goals")
        val payday = LocalDate.parse(p.nextPayday)
        val days = ChronoUnit.DAYS.between(today, payday)
        // The payday flow starts a new period from today, so the detail says so.
        PlanLink(
            Icons.Default.Event,
            "Payday · ${payday.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d", java.util.Locale.ENGLISH))}",
            when {
                days < 0 ->
                    "Passed ${-days} ${if (days == -1L) "day" else "days"} ago · start a new pay period"
                days == 0L -> "Today · start a new pay period"
                days == 1L -> "Tomorrow · or start a new pay period now"
                else -> "In $days days · or start a new pay period now"
            },
        ) {
            open("payday")
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        PlanLink(
            Icons.Default.Savings,
            "Create a savings goal",
            "An amount to reach, or specific things to buy",
        ) {
            open("goal")
        }
    }
}

/** One settings-style row: an icon, what it opens, a line of detail, and an arrow. */
@Composable
private fun PlanLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            PlanMuted(detail)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Each category limit as a meter of what this pay period has spent against it. Tapping one opens it
 * for editing.
 */
@Composable
private fun PlanLimits(data: FinanceSnapshot, today: LocalDate, open: (String) -> Unit) {
    val usage = remember(data, today) { categoryLimitUsage(data, today) }
    HomePanel {
        PlanTitle("Category limits")
        PlanMuted(
            if (data.limits.isEmpty())
                "Cap a category, such as eating out, and see how close this pay period gets."
            else "This pay period · tap a limit to change it"
        )
        data.limits
            // Unclamped, so the furthest over its limit comes first.
            .sortedByDescending {
                if (it.limitMinor <= 0) Double.MAX_VALUE
                else (usage[it.id] ?: 0).toDouble() / it.limitMinor
            }
            .forEach { limit ->
                Surface(
                    onClick = { open("editLimit:${limit.id}") },
                    color = Color.Transparent,
                    shape = MaterialTheme.shapes.small,
                ) {
                    MeterBar(
                        "${limit.category} · ${Money.format(limit.limitMinor)}",
                        limit.limitMinor,
                        usage[limit.id] ?: 0,
                        budgetGroupColor(limit.bucket),
                        Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        PlanAction("Set category limit") { open("limit") }
    }
}

/** Spent in the group colour, committed hatched in the same colour, a tick at today's pace. */
@Composable
private fun PlanBudgetBar(total: Long, spent: Long, committed: Long, color: Color, pace: Float?) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val tick = MaterialTheme.colorScheme.onSurface
    val parts = ChartMath.meter(total, spent, committed)
    Canvas(
        Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).semantics {
            contentDescription =
                "Spent ${Money.format(spent)}, committed ${Money.format(committed)}, budget ${Money.format(total)}" +
                    (pace?.let { ". ${(it * 100).toInt()} percent of the period has passed" } ?: "")
        }
    ) {
        drawRect(track)
        val usedWidth = size.width * parts.spentFraction
        val committedWidth = size.width * parts.committedFraction
        drawRect(color, size = Size(usedWidth, size.height))
        clipRect(left = usedWidth, right = usedWidth + committedWidth) {
            drawRect(
                color.copy(alpha = .28f),
                topLeft = Offset(usedWidth, 0f),
                size = Size(committedWidth, size.height),
            )
            var x = usedWidth - size.height
            while (x < usedWidth + committedWidth) {
                drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), 2.dp.toPx())
                x += 6.dp.toPx()
            }
        }
        if (pace != null) {
            val x = (size.width * pace).coerceIn(1.dp.toPx(), size.width - 1.dp.toPx())
            drawLine(tick, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
    }
}

@Composable
internal fun DueBadge(date: String?, today: LocalDate) {
    val days = date?.let { ChronoUnit.DAYS.between(today, LocalDate.parse(it)) } ?: return
    val label =
        when {
            days < 0 -> "${-days} days overdue"
            days == 0L -> "Today"
            days == 1L -> "Tomorrow"
            else -> return
        }
    val color = if (days < 0) yardColors().overdue else yardColors().warning
    Surface(color = color.copy(alpha = .13f), shape = CircleShape) {
        Text(
            label,
            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun PlanIncome(p: Profile, today: LocalDate, save: (Long, String, Long?) -> Unit) {
    var frequency by rememberSaveable(p.id) { mutableStateOf(p.incomeFrequency) }
    var gross by
        rememberSaveable(p.id) {
            mutableStateOf(p.grossMinor?.let { Money.format(it).removePrefix("J$") } ?: "")
        }
    var actual by
        rememberSaveable(p.id) {
            mutableStateOf(p.actualNetMinor?.let { Money.format(it).removePrefix("J$") } ?: "")
        }
    var override by rememberSaveable(p.id) { mutableStateOf(p.actualNetMinor != null) }
    val parsed = runCatching { Money.parse(gross) }.getOrNull()
    val result = parsed?.let {
        runCatching { IncomeEstimate.calculate(it, frequency, LocalDate.parse(p.nextPayday)) }
            .getOrNull()
    }
    val divisor =
        when (frequency) {
            "YEARLY" -> 1
            "FORTNIGHTLY" -> 26
            "WEEKLY" -> 52
            "DAILY" -> 365
            else -> 12
        }
    fun period(value: Long) = IncomeEstimate.scale(value, 1, divisor)
    PlanMuted("I am paid")
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
                "YEARLY" to "Annual",
                "MONTHLY" to "Monthly",
                "FORTNIGHTLY" to "Fortnightly",
                "WEEKLY" to "Weekly",
                "DAILY" to "Daily",
            )
            .forEach { (key, label) ->
                PlanChip(
                    frequency == key,
                    { frequency = key },
                    { Text(label) },
                    shape = CircleShape,
                )
            }
    }
    PlanMoneyField("Gross salary · ${frequency.lowercase()}", gross) { gross = it }
    if (result != null) {
        listOf(listOf("Annual" to 1, "Monthly" to 12), listOf("Fortnightly" to 26, "Weekly" to 52))
            .forEach { values ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    values.forEach { (label, count) ->
                        HomePanel(Modifier.weight(1f)) {
                            Column {
                                PlanMuted(label)
                                Text(
                                    Money.format(IncomeEstimate.scale(result.gross, 1, count)),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
            }
        HomePanel {
            PlanTitle("Deductions")
            PlanMuted("Tap a line to see how it is worked out.")
            val config = result.config
            listOf(
                    Triple(
                        "NIS",
                        result.nis,
                        "3% of gross, up to ${Money.format(config.nisCeiling)} a year",
                    ),
                    Triple("NHT", result.nht, "2% of gross, no ceiling"),
                    Triple("Education Tax", result.education, "2.25% of gross less NIS"),
                    Triple(
                        "PAYE income tax",
                        result.paye,
                        "25% above the tax-free amount; 30% above J$6M a year",
                    ),
                )
                .forEach { (label, amount, detail) ->
                    var expanded by rememberSaveable(label) { mutableStateOf(false) }
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.Button) { expanded = !expanded }
                            .semantics {
                                stateDescription = if (expanded) "Expanded" else "Collapsed"
                            }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label, fontWeight = FontWeight.Bold)
                                PlanMuted(detail)
                            }
                            Text(
                                if (amount == 0L) Money.format(0)
                                else "−${Money.format(period(amount))}",
                                fontWeight = FontWeight.Bold,
                            )
                            Icon(
                                if (expanded) Icons.Default.ExpandLess
                                else Icons.Default.ExpandMore,
                                null,
                            )
                        }
                        if (expanded)
                            PlanMuted(
                                if (label == "PAYE income tax")
                                    "${Money.format(period(result.gross - result.nis))} after NIS; tax-free allowance ${Money.format(period(config.threshold))} for this frequency. Effective ${config.effective}."
                                else
                                    "$detail. ${Money.format(amount)} annualised, or ${Money.format(period(amount))} for your entry frequency."
                            )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Estimated take-home", fontWeight = FontWeight.Bold)
                Text(
                    Money.format(period(result.net)),
                    color = yardColors().moneyIn,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        HomePanel {
            PlanTitle("Net income")
            listOf(
                    "Net annual" to 1,
                    "Net monthly" to 12,
                    "Net weekly" to 52,
                    "Net daily · over 365 days" to 365,
                )
                .forEach { (label, count) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(
                            Money.format(IncomeEstimate.scale(result.net, 1, count)),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
        }
    }
    HomePanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PlanTitle("Use my actual pay")
                PlanMuted("If your payslip differs from our estimate")
            }
            Switch(
                override,
                { override = it },
                Modifier.semantics { contentDescription = "Use my actual pay" },
            )
        }
        if (override) {
            PlanMoneyField("Actual take-home · ${frequency.lowercase()}", actual) { actual = it }
            val entered = runCatching { Money.parse(actual) }.getOrNull()
            if (entered != null && result != null)
                PlanMuted(
                    "${Money.format(kotlin.math.abs(entered - period(result.net)))} ${if(entered < period(result.net)) "less" else "more"} than the estimate. Budgets use ${Money.format(entered)}."
                )
        }
    }
    Button(
        onClick = {
            save(requireNotNull(parsed), frequency, if (override) Money.parse(actual) else null)
        },
        enabled = result != null && (!override || runCatching { Money.parse(actual) }.isSuccess),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.medium,
    ) {
        Text("Save income", fontWeight = FontWeight.Bold)
    }
    PlanMuted(
        "Estimate only. Rates selected by payday ${homeDate(p.nextPayday)}. Tax-free amount from Tax Administration Jamaica, effective 1 Apr 2026. Excludes pensions, age exemptions, bonuses and other jobs."
    )
}

@Composable
internal fun PlanMoneyField(label: String, value: String, change: (String) -> Unit) {
    TextField(
        value,
        change,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        prefix = { if (!label.contains("in J$")) Text("J$") },
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        keyboardOptions =
            androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
            ),
        shape = MaterialTheme.shapes.medium,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
    )
}

@Composable
private fun PlanRecurring(data: FinanceSnapshot, today: LocalDate, open: (String) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    val active = data.templates.filter { it.active }
    val annual =
        Money.sum(active.map { IncomeEstimate.annual(it.amountMinor, it.frequency, it.customDays) })
    val month = IncomeEstimate.scale(annual, 1, 12)
    val net = planNetAnnual(data, today)
    fun next(template: BillTemplate) =
        data.ledger.commitments
            .filter {
                it.commitment.occurrenceKey.startsWith("${template.id}@") && it.remainingMinor > 0
            }
            .minByOrNull { it.commitment.dueDate ?: "9999" }
    val overdue = active.count {
        next(it)?.commitment?.dueDate?.let { date -> date < today.toString() } == true
    }
    HomePanel {
        PlanMuted("Recurring a month")
        Text(
            Money.format(month),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = PlanDisplayFont,
        )
        PlanMuted(
            "${if(net > 0) "%.1f".format(annual.toDouble() / net * 100) else "0"}% of your take-home. Set aside about ${Money.format(IncomeEstimate.scale(annual, 1, 52))} a week."
        )
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("All", "Overdue", "Upcoming", "Paused").forEach { label ->
            PlanChip(
                filter == label,
                { filter = label },
                { Text(if (label == "Overdue") "$label · $overdue" else label) },
                shape = CircleShape,
            )
        }
    }
    val visible =
        data.templates.filter { template ->
            val date = next(template)?.commitment?.dueDate
            when (filter) {
                "Paused" -> !template.active
                "Overdue" -> template.active && date != null && date < today.toString()
                "Upcoming" -> template.active && date != null && date >= today.toString()
                else -> true
            }
        }
    if (visible.isEmpty())
        HomePanel {
            PlanTitle("No ${if(filter == "All") "recurring" else filter.lowercase()} payments")
            PlanMuted("Add the payments you want to plan for.")
        }
    visible
        .groupBy { it.groupName }
        .forEach { (group, templates) ->
            var expanded by rememberSaveable(group) { mutableStateOf(group == "Transportation") }
            val groupAnnual =
                Money.sum(
                    templates
                        .filter { it.active }
                        .map { IncomeEstimate.annual(it.amountMinor, it.frequency, it.customDays) }
                )
            HomePanel {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlanTitle(group)
                            val late = templates.count {
                                it.active &&
                                    next(it)?.commitment?.dueDate?.let { date ->
                                        date < today.toString()
                                    } == true
                            }
                            if (late > 0)
                                Surface(
                                    color = yardColors().overdue.copy(alpha = .13f),
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        "$late overdue",
                                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        color = yardColors().overdue,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                        }
                        PlanMuted(
                            "${Money.format(IncomeEstimate.scale(groupAnnual, 1, 12))} a month · ${Money.format(groupAnnual)} a year"
                        )
                    }
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
                if (expanded) {
                    PlanMuted(
                        "Set aside ${Money.format(IncomeEstimate.scale(groupAnnual, 1, 52))} a week to cover this group."
                    )
                    templates.forEach { template ->
                        var selected by rememberSaveable(template.id) { mutableStateOf(false) }
                        val row = next(template)
                        Column(Modifier.fillMaxWidth().clickable { selected = !selected }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(template.name, fontWeight = FontWeight.Bold)
                                    PlanMuted(
                                        "${template.frequency.lowercase().replaceFirstChar { it.uppercase() }} · ${row?.commitment?.dueDate?.let(::homeDate) ?: "No unpaid dates"} · ${template.bucket.lowercase().replaceFirstChar { it.uppercase() }}"
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        Money.format(template.amountMinor),
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (template.active) DueBadge(row?.commitment?.dueDate, today)
                                    else PlanMuted("Paused")
                                }
                            }
                            if (selected)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (template.active && row != null)
                                        Button(onClick = { open("pay:${row.commitment.id}") }) {
                                            Text("Mark paid")
                                        }
                                    OutlinedButton(
                                        onClick = { open("toggleRecurring:${template.id}") }
                                    ) {
                                        Text(if (template.active) "Pause" else "Resume")
                                    }
                                    OutlinedButton(
                                        onClick = { open("editRecurring:${template.id}") }
                                    ) {
                                        Text("Edit")
                                    }
                                    OutlinedButton(
                                        onClick = { open("deleteRecurring:${template.id}") }
                                    ) {
                                        Text("Delete", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    if (filter == "All")
        data.recurringGroups
            .filter { group -> data.templates.none { it.groupName == group.name } }
            .forEach { group ->
                HomePanel {
                    PlanTitle(group.name)
                    PlanMuted("No payments yet. Choose this group when adding a recurring payment.")
                }
            }
    val paid =
        data.ledger.commitments.filter {
            it.fulfilledMinor > 0 && templateFor(data, it.commitment) != null
        }
    if (paid.isNotEmpty())
        HomePanel {
            Text("${paid.first().commitment.name} payment matched", fontWeight = FontWeight.Bold)
            PlanMuted(
                "${Money.format(paid.first().fulfilledMinor)} from Activity counted once, not twice."
            )
        }
    PlanAction("Add recurring payment", true) { open("recurring") }
    PlanAction("New group") { open("recurringGroup") }
    // The reservation editor: a one-off bill or deposit by default, and it can repeat too.
    // Without this, Plan could list one-off bills but never start one.
    PlanAction("Add a bill or reservation") { open("commitment") }
    val oneOff = data.ledger.commitments.filter { !it.commitment.occurrenceKey.contains('@') }
    if (oneOff.isNotEmpty())
        HomePanel {
            PlanTitle("Other bills and reservations")
            ReservationList(
                oneOff,
                pay = { open("pay:${it.id}") },
                edit = { open("editCommit:${it.id}") },
            )
        }
}

/**
 * Which accounts the 50/30/20 budget covers, and what every other account does for it. Only
 * everyday accounts fund the budget; tapping one opens its settings, where the split is switched.
 */
@Composable
private fun PlanBudgetCoverage(data: FinanceSnapshot, open: (String) -> Unit) {
    val accounts = data.ledger.accounts
    if (accounts.isEmpty()) return
    val (funding, others) = accounts.partition { canFundBudget(it.account.kind) }
    HomePanel {
        PlanTitle("Your budget covers")
        PlanMuted(
            "Income into accounts using Needs, Wants and Savings is split 50/30/20. Balances that count toward safe to spend make it up."
        )
        val splitting = budgetAccountIds(data)
        funding.forEach { row ->
            val split = row.account.id in splitting
            BudgetCoverageRow(
                row.account.kind,
                row.account.name,
                when {
                    split && row.account.included -> "Split and safe to spend"
                    split -> "Income split only"
                    row.account.included -> "Safe to spend only"
                    else -> "Left out of the budget"
                },
                if (split) Icons.Default.CheckCircle else Icons.Default.RemoveCircleOutline,
            ) {
                open("editAccount:${row.account.id}")
            }
        }
        if (others.isNotEmpty()) {
            Text(
                "Other accounts",
                Modifier.padding(top = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            others.forEach { row ->
                BudgetCoverageRow(
                    row.account.kind,
                    row.account.name,
                    accountExperience(row.account.kind).budgetRole.summary.replaceFirstChar {
                        it.uppercase()
                    },
                    null,
                ) {
                    open("accounts")
                }
            }
        }
    }
}

@Composable
private fun BudgetCoverageRow(
    kind: String,
    name: String,
    role: String,
    mark: androidx.compose.ui.graphics.vector.ImageVector?,
    click: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClick = click)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(accountKindIcon(kind), null, tint = accountColor(kind))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        mark?.let { Icon(it, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(
            role,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

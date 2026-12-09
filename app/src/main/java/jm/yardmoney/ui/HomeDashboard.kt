package jm.yardmoney.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import jm.yardmoney.core.ColorContrast
import jm.yardmoney.core.Money
import jm.yardmoney.data.*

internal val HomeGreen = Color(0xFF31D998)
internal val HomeBlue = Color(0xFF6AA7FF)
internal val HomePurple = Color(0xFFB58CFF)
internal val HomeAmber = Color(0xFFF6BC35)
internal val HomeInk = Color(0xFF06291D)

/** Reference palette in dark mode; light mode and user-selected accents remain supported. */
@Composable
internal fun HomeDesignTheme(enabled: Boolean = true, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    val dark = c.surface.red + c.surface.green + c.surface.blue < 1.5f
    val colors =
        if (enabled && dark && LocalReferencePalette.current)
            c.copy(
                primary = HomeGreen,
                onPrimary = HomeInk,
                background = Color(0xFF0C1411),
                surface = Color(0xFF0C1411),
                onBackground = Color(0xFFEAF3EE),
                onSurface = Color(0xFFEAF3EE),
                onSurfaceVariant = Color(0xFF9DB2A9),
                surfaceContainerLow = Color(0xFF151F1A),
                surfaceContainer = Color(0xFF1C2B24),
                surfaceContainerHigh = Color(0xFF1C2B24),
                surfaceContainerHighest = Color(0xFF26382F),
                outlineVariant = Color(0xFF2B4035),
            )
        else c
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
internal fun HomeHeader(
    accounts: List<AccountBalance>,
    scope: String?,
    busy: Boolean,
    select: (String?) -> Unit,
    showAccounts: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Home",
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val label = accounts.firstOrNull { it.account.id == scope }?.account?.name ?: "All accounts"
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        val narrow = maxWidth / LocalDensity.current.fontScale < 320.dp
        val titleContent: @Composable () -> Unit = {
            Column {
                if (title == "Home")
                    Text(
                        "Wah gwaan",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                Text(
                    if (title == "Home") "YardMoney" else title,
                    fontSize = if (title == "Home") 24.sp else 28.sp,
                    fontFamily =
                        if (title == "Plan") PlanDisplayFont
                        else androidx.compose.ui.text.font.FontFamily.Default,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        val wallet: @Composable () -> Unit = {
            FilledIconButton(
                onClick = showAccounts,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(48.dp),
                colors =
                    IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.AccountBalanceWallet, "Account details")
            }
        }
        val picker: @Composable () -> Unit = {
            Box {
                OutlinedButton(
                    onClick = { choosing = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(32.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Default.CreditCard, null, Modifier.size(18.dp))
                    Text(
                        label,
                        Modifier.weight(1f).padding(horizontal = 6.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        Icons.Default.ExpandMore,
                        null,
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    DropdownMenuItem(
                        text = { Text("All accounts") },
                        onClick = {
                            select(null)
                            choosing = false
                        },
                    )
                    accounts.forEach { row ->
                        DropdownMenuItem(
                            text = { Text(row.account.name) },
                            onClick = {
                                select(row.account.id)
                                choosing = false
                            },
                        )
                    }
                }
            }
        }
        if (narrow)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                titleContent()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) { picker() }
                    wallet()
                }
            }
        else
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(if (title == "Home") 1f else .85f)) { titleContent() }
                Box(Modifier.weight(if (title == "Home") 1f else 1.2f)) { picker() }
                wallet()
            }
    }
}

@Composable
internal fun DashboardPage(
    data: FinanceSnapshot,
    today: LocalDate,
    scope: String?,
    open: (String) -> Unit,
) {
    val profile = requireNotNull(data.ledger.profile)
    val safe = remember(data, today) { safe(data, today) }
    val usage = remember(data, today) { budgetUsage(data, today) }
    val todays =
        remember(data.ledger.transactions, today) {
            data.ledger.transactions.filter { it.date == today.toString() }
        }
    val recentExpenses =
        remember(data.ledger.transactions) {
            data.ledger.transactions
                .filter { it.kind == "EXPENSE" }
                .sortedByDescending { it.date }
                .distinctBy { it.category }
                .take(6)
        }
    val upcoming =
        remember(data.ledger.commitments, data.templates) {
            reservationGroups(
                    data.ledger.commitments.filter {
                        templateFor(data, it.commitment)?.active != false
                    }
                )
                .map { it.primary }
                .filter { it.remainingMinor > 0 }
                .take(3)
        }
    Page {
        Card(
            Modifier.fillMaxWidth().clickable(onClickLabel = "How safe to spend is worked out") {
                open("safeExplanation")
            },
            shape = RoundedCornerShape(32.dp),
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Safe to spend today", style = MaterialTheme.typography.titleMedium)
                Text(
                    Money.format(safe.dailyMinor ?: 0),
                    fontSize = 52.sp,
                    lineHeight = 60.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    when {
                        safe.days <= 0 -> "Payday has arrived. Start a new pay period in Plan."
                        safe.safeMinor < 0 ->
                            "Your commitments exceed available money. Review your plan."
                        else ->
                            "${Money.format(safe.safeMinor)} available ÷ ${safe.days} days. Today's spending is already included."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        homeDate(profile.periodStart),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        "Payday · ${homeDate(profile.nextPayday)}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                val periodDays =
                    ChronoUnit.DAYS.between(
                        LocalDate.parse(profile.periodStart),
                        LocalDate.parse(profile.nextPayday),
                    )
                val elapsed = ChronoUnit.DAYS.between(LocalDate.parse(profile.periodStart), today)
                LinearProgressIndicator(
                    progress = {
                        if (periodDays > 0) (elapsed.toFloat() / periodDays).coerceIn(0f, 1f)
                        else 1f
                    },
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .24f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Text(
                    if (safe.days > 0) "${safe.days} days to go" else "Ready for a new period",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            HomeAction(
                "Expense",
                Icons.Default.Add,
                MaterialTheme.colorScheme.primary,
                Modifier.weight(1f),
            ) {
                open("transaction")
            }
            HomeAction("Cash out", Icons.Outlined.Payments, HomeAmber, Modifier.weight(1f)) {
                open("cashOut")
            }
            HomeAction(
                "Receipt",
                Icons.AutoMirrored.Filled.ReceiptLong,
                HomeBlue,
                Modifier.weight(1f),
            ) {
                open("scan")
            }
            HomeAction("Transfer", Icons.Default.SwapHoriz, HomePurple, Modifier.weight(1f)) {
                open("transfer")
            }
        }
        if (recentExpenses.isNotEmpty())
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(recentExpenses, key = { it.id }) { tx ->
                    OutlinedButton(
                        onClick = { open("repeat:${tx.id}") },
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            "${tx.category} · ${Money.format(tx.amountMinor)}",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        if (scope != null)
            Text(
                "This account only. Unassigned bills are in All accounts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        HomePanel {
            HomeSectionTitle("Where it stands", "Used ${Money.format(Money.sum(usage.used))}")
            val colors = listOf(HomeGreen, HomeBlue, HomePurple)
            val labels = listOf("Needs", "Wants", "Savings")
            val largeText = LocalDensity.current.fontScale > 1.4f
            if (largeText) {
                labels.forEachIndexed { i, label ->
                    HomeBucket(
                        label,
                        usage.allocation[i],
                        usage.used[i],
                        colors[i],
                        Modifier.fillMaxWidth(),
                    )
                }
            } else
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labels.forEachIndexed { i, label ->
                        HomeBucket(
                            label,
                            usage.allocation[i],
                            usage.used[i],
                            colors[i],
                            Modifier.weight(1f),
                        )
                    }
                }
            val over = usage.allocation.indices.filter { usage.used[it] > usage.allocation[it] }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Text(
                    when {
                        usage.income <= 0 -> "Record received income to fund your budget targets."
                        over.isNotEmpty() ->
                            "Over target in ${over.joinToString { labels[it] }}. Review your plan."
                        else -> "On track. Every bucket is under its share of the pay period."
                    },
                    Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        HomePanel {
            HomeSectionTitle("Coming up", "Already spoken for")
            if (upcoming.isEmpty()) {
                Text("No upcoming bills", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { open("commitment") }) { Text("Add your first bill") }
            }
            upcoming.forEach { row ->
                val c = row.commitment
                val days = c.dueDate?.let { ChronoUnit.DAYS.between(today, LocalDate.parse(it)) }
                val detail =
                    if (row.fulfilledMinor > 0)
                        "${Money.format(row.fulfilledMinor)} paid · ${Money.format(row.remainingMinor)} left"
                    else
                        when {
                            days == null -> "No due date"
                            days < 0 -> "Overdue by ${-days} days"
                            days == 0L -> "Due today"
                            else -> "Due in $days days"
                        }
                HomeRecord(
                    c.name,
                    detail,
                    if (row.fulfilledMinor > 0) "Part paid" else Money.format(row.remainingMinor),
                    homeBillIcon(c.name),
                    if (c.name.contains("water", true)) HomeBlue else HomePurple,
                    amountColor =
                        if (row.fulfilledMinor > 0) HomeAmber
                        else MaterialTheme.colorScheme.onSurface,
                    click = { open("pay:${c.id}") },
                )
            }
        }
        val partner =
            data.ledger.commitments.firstOrNull { it.commitment.name.contains("partner", true) }
        val goal = data.ledger.goals.firstOrNull()
        val tiles: @Composable (Modifier) -> Unit = { tileModifier ->
            HomeProgressTile(
                "Partner",
                partner?.commitment?.name ?: "Plan a hand",
                partner?.let {
                    "${Money.format(it.fulfilledMinor)} of ${Money.format(it.commitment.amountMinor)} paid"
                } ?: "Add a scheduled payment",
                partner?.let { homeFraction(it.fulfilledMinor, it.commitment.amountMinor) } ?: 0f,
                HomeAmber,
                tileModifier,
                click = { open(partner?.let { "editCommit:${it.commitment.id}" } ?: "commitment") },
            )
            HomeProgressTile(
                "Savings goal",
                goal?.goal?.name ?: "Set a goal",
                goal?.let {
                    "${Money.format(it.savedMinor)} of ${Money.format(it.goal.targetMinor)}"
                } ?: "Save for what matters",
                goal?.let { homeFraction(it.savedMinor, it.goal.targetMinor) } ?: 0f,
                HomePurple,
                tileModifier,
                click = { open(if (goal != null) "plan" else "goal") },
            )
        }
        if (LocalDensity.current.fontScale > 1.4f)
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                tiles(Modifier.fillMaxWidth())
            }
        else
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                tiles(Modifier.weight(1f).fillMaxHeight())
            }
        HomePanel {
            val spent = Money.sum(todays.filter { it.kind == "EXPENSE" }.map { it.amountMinor })
            HomeSectionTitle("Today", "${todays.size} records · ${Money.format(spent)} spent")
            if (todays.isEmpty())
                Text(
                    "No records today. Add an expense to get started.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            val accounts =
                remember(data.accountEntries, data.ledger.accounts) {
                    transactionAccounts(data.accountEntries, data.ledger.accounts)
                }
            todays.take(3).forEach { tx ->
                val accountNames = accounts[tx.id].orEmpty().joinToString { it.account.name }
                val type =
                    when (tx.kind) {
                        "INCOME" -> "Income"
                        "REFUND" -> "Refund"
                        "TRANSFER" -> "Transfer"
                        "ADJUSTMENT" -> "Adjustment"
                        else -> tx.category
                    }
                val sign =
                    when (tx.kind) {
                        "EXPENSE" -> "−"
                        "INCOME",
                        "REFUND" -> "+"
                        else -> ""
                    }
                HomeRecord(
                    tx.description.ifBlank { tx.category },
                    listOf(type, accountNames).filter { it.isNotBlank() }.joinToString(" · "),
                    sign + Money.format(tx.amountMinor),
                    categoryIdentity(tx.category).icon,
                    if (tx.category.contains("grocer", true)) Color(0xFFFF805C) else HomeBlue,
                    click = { open("editTx:${tx.id}") },
                )
            }
            OutlinedButton(
                onClick = { open("activity") },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(28.dp),
            ) {
                Text("See all activity", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

internal fun homeFraction(value: Long, total: Long): Float =
    if (total > 0) (value.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f

internal fun homeDate(date: String) =
    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH))

private fun homeBillIcon(name: String): ImageVector =
    when {
        name.contains("water", true) -> Icons.Outlined.WaterDrop
        name.contains("phone", true) -> Icons.Outlined.PhoneAndroid
        else -> Icons.Outlined.Bolt
    }

@Composable
private fun HomeAction(
    label: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    click: () -> Unit,
) {
    Column(
        modifier
            .clickable(enabled = !LocalSaving.current, role = Role.Button, onClick = click)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = color)
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun HomePanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
internal fun HomeSectionTitle(title: String, detail: String) {
    val titleContent: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            title,
            modifier.semantics { heading() },
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
        )
    }
    if (LocalDensity.current.fontScale > 1.4f)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            titleContent(Modifier)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    else
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            titleContent(Modifier.weight(1f))
            Text(
                detail,
                Modifier.widthIn(max = 210.dp),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
}

@Composable
private fun HomeBucket(
    label: String,
    allocated: Long,
    used: Long,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val remaining = allocated - used
    val fraction = homeFraction(remaining, allocated)
    Column(
        modifier.semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(80.dp).clearAndSetSemantics {
                contentDescription =
                    if (allocated > 0) "${(fraction * 100).toInt()} percent remaining"
                    else "No funded target"
            },
            contentAlignment = Alignment.Center,
        ) {
            val track = MaterialTheme.colorScheme.surfaceContainerHighest
            Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                drawArc(
                    track,
                    -90f,
                    360f,
                    false,
                    style = Stroke(8.dp.toPx(), cap = StrokeCap.Round),
                )
                if (fraction > 0)
                    drawArc(
                        color,
                        -90f,
                        360 * fraction,
                        false,
                        style = Stroke(8.dp.toPx(), cap = StrokeCap.Round),
                    )
            }
            Text(
                if (allocated > 0) "${(fraction * 100).toInt()}%" else "—",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(
            if (remaining < 0) "${Money.format(-remaining)} over"
            else "${Money.format(remaining)} left",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun HomeRecord(
    title: String,
    detail: String,
    amount: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
    click: () -> Unit,
) {
    val largeText = LocalDensity.current.fontScale > 1.4f
    val readableAmount =
        Color(
            ColorContrast.readable(
                amountColor.toArgb(),
                MaterialTheme.colorScheme.surfaceContainerLow.toArgb(),
                4.5,
            )
        )
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = click),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = color)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (largeText) Text(amount, color = readableAmount, fontWeight = FontWeight.Bold)
        }
        if (!largeText)
            Text(
                amount,
                Modifier.widthIn(max = 125.dp),
                textAlign = TextAlign.End,
                color = readableAmount,
                style = MaterialTheme.typography.titleMedium,
            )
    }
}

@Composable
private fun HomeProgressTile(
    label: String,
    title: String,
    detail: String,
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    click: () -> Unit,
) {
    Surface(
        onClick = click,
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(title, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

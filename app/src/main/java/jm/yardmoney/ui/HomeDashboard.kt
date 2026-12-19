package jm.yardmoney.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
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
import jm.yardmoney.ui.charts.ChartMath
import jm.yardmoney.ui.charts.ChartNote
import jm.yardmoney.ui.charts.MeterBar

/**
 * The app's shell theme. It used to swap in a fixed green palette on dark mode; now it only adds
 * the app's type faces, so every screen shows exactly the colours Settings produced. The green
 * look lives on as the "YardMoney Classic" appearance.
 */
@Composable
internal fun HomeDesignTheme(enabled: Boolean = true, content: @Composable () -> Unit) {
    if (enabled) AppTypeTheme(content) else content()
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
    /** Whether to offer the account picker; the account-details button stays either way. */
    showPicker: Boolean = true,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val chosen = accounts.firstOrNull { it.account.id == scope }?.account
    val label = chosen?.name ?: "All accounts"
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
                    style = MaterialTheme.typography.headlineSmall,
                    // Every tab title, the app name included, uses the display face.
                    fontFamily = PlanDisplayFont,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        val wallet: @Composable () -> Unit = {
            FilledIconButton(
                onClick = showAccounts,
                shape = MaterialTheme.shapes.medium,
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
                    shape = MaterialTheme.shapes.extraLarge,
                    // The chosen account's colour marks which account the whole app is about.
                    border =
                        BorderStroke(
                            if (chosen == null) 1.dp else 2.dp,
                            chosen?.let { accountColor(it.kind) }
                                ?: MaterialTheme.colorScheme.outlineVariant,
                        ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        chosen?.let { accountKindIcon(it.kind) } ?: Icons.Default.Wallet,
                        null,
                        Modifier.size(18.dp),
                        tint = chosen?.let { accountColor(it.kind) } ?: LocalContentColor.current,
                    )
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
                    // Grouped as the Accounts page groups them, so a loan is never read as money
                    // held.
                    AccountGroup.entries.forEach { group ->
                        val rows = accounts.filter { accountGroup(it.account.kind) == group }
                        if (rows.isEmpty()) return@forEach
                        HorizontalDivider()
                        Text(
                            group.title,
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics {
                                heading()
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        rows.forEach { row ->
                            DropdownMenuItem(
                                text = { Text(row.account.name) },
                                leadingIcon = {
                                    Icon(
                                        accountKindIcon(row.account.kind),
                                        null,
                                        tint = accountColor(row.account.kind),
                                    )
                                },
                                trailingIcon = {
                                    Text(
                                        Money.format(
                                            accountDisplayMinor(row.account.kind, row.balanceMinor)
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                onClick = {
                                    select(row.account.id)
                                    choosing = false
                                },
                            )
                        }
                    }
                }
            }
        }
        if (!showPicker)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) { titleContent() }
                wallet()
            }
        else if (narrow)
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
    val tokens = yardColors()
    val safe = remember(data, today) { safe(data, today) }
    val usage = remember(data, today) { budgetUsage(data, today) }
    val todays =
        remember(data.ledger.transactions, today) {
            data.ledger.transactions.filter { it.date == today.toString() }
        }
    val latest =
        remember(data.ledger.transactions) {
            data.ledger.transactions.sortedByDescending { it.date }.take(3)
        }
    val recentExpenses =
        remember(data.ledger.transactions) {
            data.ledger.transactions
                .filter { it.kind == "EXPENSE" }
                .sortedByDescending { it.date }
                .distinctBy { it.category }
                .take(6)
        }
    val openBills =
        remember(data.ledger.commitments, data.templates) {
            reservationGroups(
                    data.ledger.commitments.filter {
                        templateFor(data, it.commitment)?.active != false
                    }
                )
                .map { it.primary }
                .filter { it.remainingMinor > 0 }
                .sortedBy { it.commitment.dueDate ?: "9999" }
        }
    val upcoming = openBills.take(2)
    val dueThisWeek =
        openBills.count { row ->
            row.commitment.dueDate
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?.let { !it.isAfter(today.plusDays(7)) } == true
        }
    val spentToday = Money.sum(todays.filter { it.kind == "EXPENSE" }.map { it.amountMinor })
    Page {
        // 1. The one number first.
        Card(
            Modifier.fillMaxWidth().clickable(onClickLabel = "How safe to spend is worked out") {
                open("safeExplanation")
            },
            shape = MaterialTheme.shapes.extraLarge,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Safe to spend today", style = MaterialTheme.typography.titleMedium)
                Text(
                    Money.format(safe.dailyMinor ?: 0),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    when {
                        safe.days <= 0 -> "Payday has arrived. Start a new pay period in Plan."
                        safe.safeMinor < 0 ->
                            "Your commitments exceed available money. Review your plan."
                        else ->
                            "${Money.format(safe.safeMinor)} free until payday · tap for how"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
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
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .16f),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        homeDate(profile.periodStart),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        "Payday · ${homeDate(profile.nextPayday)}",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
        // 2. Three facts at a glance, each a tap from its detail.
        val days = ChronoUnit.DAYS.between(today, LocalDate.parse(profile.nextPayday))
        val facts: List<@Composable (Modifier) -> Unit> =
            listOf(
                { m ->
                    HomeStat("Spent today", Money.format(spentToday), m) { open("activity") }
                },
                { m ->
                    HomeStat(
                        "Payday",
                        when {
                            days <= 0 -> "Today"
                            days == 1L -> "Tomorrow"
                            else -> "In $days days"
                        },
                        m,
                    ) {
                        open("plan")
                    }
                },
                { m ->
                    HomeStat(
                        "Bills due",
                        if (dueThisWeek == 0) "None this week" else "$dueThisWeek this week",
                        m,
                        valueColor = if (dueThisWeek > 0) tokens.warning else null,
                    ) {
                        open("tab:Plan")
                    }
                },
            )
        if (LocalDensity.current.fontScale > 1.4f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                facts.forEach { it(Modifier.fillMaxWidth()) }
            }
        else
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                facts.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
            }
        // Ways to record, kept to one row.
        val actions: List<@Composable (Modifier) -> Unit> =
            listOf<@Composable (Modifier) -> Unit>(
                { m ->
                    HomeAction(
                        "Quick add",
                        Icons.Default.Bolt,
                        MaterialTheme.colorScheme.primary,
                        m,
                    ) {
                        open("quickAdd")
                    }
                },
                { m ->
                    HomeAction("Expense", Icons.Default.NorthEast, tokens.recordType("EXPENSE"), m) {
                        open("transaction")
                    }
                },
                { m ->
                    HomeAction("Cash out", Icons.Outlined.LocalAtm, tokens.account("CASH"), m) {
                        open("cashOut")
                    }
                },
                { m ->
                    HomeAction(
                        "Receipt",
                        Icons.AutoMirrored.Filled.ReceiptLong,
                        tokens.hue(YardHue.MOVE),
                        m,
                    ) {
                        open("scan")
                    }
                },
                { m ->
                    HomeAction("Transfer", Icons.Default.SwapHoriz, tokens.recordType("TRANSFER"), m) {
                        open("transfer")
                    }
                },
            ) +
                // Only where a bank or card statement exists for the account in view.
                if (
                    data.ledger.accounts.any {
                        accountSupports(it.account.kind, AccountFeature.STATEMENTS)
                    }
                )
                    listOf<@Composable (Modifier) -> Unit>({ m ->
                        HomeAction("Statement", Icons.Default.Description, tokens.hue(YardHue.MOVE), m) {
                            open("statementImport")
                        }
                    })
                else emptyList()
        // One row of five; a sixth (statements) or large text makes two even rows of three.
        val perRow = if (LocalDensity.current.fontScale > 1.3f || actions.size > 5) 3 else actions.size
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(perRow).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    row.forEach { it(Modifier.weight(1f)) }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (scope != null)
            Text(
                "This account only. Unassigned bills are in All accounts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        // 3. Budget: one stacked bar and what is left in each group.
        HomePanel {
            val allocated = Money.sum(usage.allocation)
            val used = Money.sum(usage.used)
            HomeSectionTitle(
                "Budget",
                if (allocated > 0) "${(used * 100 / allocated).coerceAtLeast(0)}% of pay used"
                else "Used ${Money.format(used)}",
            )
            val labels = listOf("Needs", "Wants", "Savings")
            BudgetStack(usage.allocation, usage.used, tokens.groups)
            labels.forEachIndexed { i, label ->
                val left = usage.allocation[i] - usage.used[i]
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.size(10.dp).background(tokens.groups[i], CircleShape))
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (left >= 0)
                            "${Money.format(left)} ${if (i == 2) "to go" else "left"}"
                        else "${Money.format(-left)} over",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (left < 0) tokens.overdue else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            val over = usage.allocation.indices.filter { usage.used[it] > usage.allocation[it] }
            Text(
                when {
                    usage.income <= 0 -> "Record received income to fund your budget targets."
                    over.isNotEmpty() ->
                        "Over target in ${over.joinToString { labels[it] }}. Review your plan."
                    else -> "On track. Every bucket is under its share of the pay period."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 4. Coming up: the next two, and what is already set aside.
        HomePanel {
            HomeSectionTitle(
                "Coming up",
                Money.sum(openBills.map { it.remainingMinor }).takeIf { it > 0 }?.let {
                    "${Money.format(it)} set aside"
                } ?: "Already spoken for",
            )
            if (upcoming.isEmpty()) {
                Text("No upcoming bills", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { open("commitment") }) { Text("Add your first bill") }
            }
            upcoming.forEach { row ->
                val c = row.commitment
                val due = c.dueDate?.let { ChronoUnit.DAYS.between(today, LocalDate.parse(it)) }
                val detail =
                    if (row.fulfilledMinor > 0)
                        "${Money.format(row.fulfilledMinor)} paid · ${Money.format(row.remainingMinor)} left"
                    else
                        when {
                            due == null -> "No due date"
                            due < 0 -> "Overdue by ${-due} days"
                            due == 0L -> "Due today"
                            else -> "Due in $due days"
                        }
                HomeRecord(
                    c.name,
                    detail,
                    if (row.fulfilledMinor > 0) "Part paid" else Money.format(row.remainingMinor),
                    homeBillIcon(c.name),
                    if (due != null && due < 0) tokens.overdue else tokens.warning,
                    amountColor =
                        if (row.fulfilledMinor > 0) tokens.warning
                        else MaterialTheme.colorScheme.onSurface,
                    click = { open("pay:${c.id}") },
                )
            }
            if (openBills.size > upcoming.size)
                TextButton(onClick = { open("tab:Plan") }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("See all ${openBills.size} in Plan")
                }
        }
        // 5. Latest: the last few records, whatever day they were on.
        HomePanel {
            HomeSectionTitle(
                "Latest",
                "${todays.size} today · ${Money.format(spentToday)} spent",
            )
            if (latest.isEmpty())
                Text(
                    "No records yet. Add an expense to get started.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            val accounts =
                remember(data.accountEntries, data.ledger.accounts) {
                    transactionAccounts(data.accountEntries, data.ledger.accounts)
                }
            latest.forEach { tx ->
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
                    tokens.recordType(tx.kind),
                    amountColor =
                        if (sign == "+") tokens.moneyIn else MaterialTheme.colorScheme.onSurface,
                    click = { open("editTx:${tx.id}") },
                )
            }
            OutlinedButton(
                onClick = { open("activity") },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
            ) {
                Text("See all activity", color = MaterialTheme.colorScheme.onSurface)
            }
        }
        // The rest sits below the digest: spend again, and the progress you are tracking.
        if (recentExpenses.isNotEmpty()) {
            HomeSectionTitle("Spend again", "One tap repeats it")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(recentExpenses, key = { it.id }) { tx ->
                    OutlinedButton(
                        onClick = { open("repeat:${tx.id}") },
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            "${tx.category} · ${Money.format(tx.amountMinor)}",
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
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
                tokens.account("PARDNA"),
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
                tokens.savings,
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
    }
}

/** One fact in Home's strip: a short label over its value, a tap away from its detail. */
@Composable
private fun HomeStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    click: () -> Unit,
) {
    Surface(
        onClick = click,
        modifier = modifier.testTag("Home stat $label"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = valueColor ?: MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Needs, Wants and Savings side by side, each as wide as its share and filled as far as used. */
@Composable
private fun BudgetStack(allocation: List<Long>, used: List<Long>, colors: List<Color>) {
    val total = allocation.sum()
    Row(
        Modifier.fillMaxWidth()
            .height(14.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .semantics {
                contentDescription =
                    listOf("Needs", "Wants", "Savings")
                        .mapIndexed { i, name ->
                            "$name ${Money.format(used[i])} of ${Money.format(allocation[i])}"
                        }
                        .joinToString()
            },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        allocation.forEachIndexed { i, share ->
            val weight = if (total > 0) share.toFloat().coerceAtLeast(1f) else 1f
            val filled = if (share > 0) (used[i].toFloat() / share).coerceIn(0f, 1f) else 0f
            Box(Modifier.weight(weight).fillMaxHeight().background(colors[i].copy(alpha = .25f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(filled).background(colors[i]))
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
        // Light, rent, groceries and so on: the same icon the bill's category has everywhere else.
        else -> categoryIdentity(name).icon
    }

@Composable
internal fun HomeAction(
    label: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    click: () -> Unit,
) {
    Column(
        modifier
            .clickable(enabled = !LocalSaving.current, role = Role.Button, onClick = click)
            .testTag("Home action $label")
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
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
        shape = MaterialTheme.shapes.large,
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
            style = MaterialTheme.typography.titleLarge,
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
internal fun HomeRecord(
    title: String,
    detail: String,
    amount: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
    /** A second, quieter line, for a row that would otherwise cram everything onto one. */
    secondary: String? = null,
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
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = click)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = color)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (secondary != null)
                Text(
                    secondary,
                    style = MaterialTheme.typography.labelSmall,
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
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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

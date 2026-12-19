package jm.yardmoney.ui

import android.content.SharedPreferences
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import jm.yardmoney.Prefs
import jm.yardmoney.navigationPrefs
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val moneyDestinations =
    listOf(
        MoneyDestination("Home", Icons.Default.Home, Icons.Outlined.Home),
        MoneyDestination(
            "Activity",
            Icons.AutoMirrored.Filled.List,
            Icons.AutoMirrored.Outlined.List,
        ),
        MoneyDestination("Plan", Icons.Default.DonutSmall, Icons.Outlined.DonutSmall),
        MoneyDestination("Shop", Icons.Default.ShoppingCart, Icons.Outlined.ShoppingCart),
        MoneyDestination("More", Icons.Default.MoreHoriz, Icons.Outlined.MoreHoriz),
        MoneyDestination("Insights", Icons.Default.Insights, Icons.Outlined.Insights),
        MoneyDestination("Search", Icons.Default.Search, Icons.Outlined.Search),
        MoneyDestination(
            "Accounts",
            Icons.Default.AccountBalanceWallet,
            Icons.Outlined.AccountBalanceWallet,
        ),
    )

internal val allMoneyDestinations
    get() = moneyDestinations

/**
 * Pages that only an account's own experience puts in the bar, such as a loan's Payoff. They are
 * not offered in the customisable bar, since they mean nothing without an account chosen.
 */
internal val accountToolDestinations =
    listOf(
        MoneyDestination("Goals", Icons.Default.Flag, Icons.Outlined.Flag),
        MoneyDestination("SavingFor", Icons.Default.ShoppingBag, Icons.Outlined.ShoppingBag),
        MoneyDestination("Target", Icons.Default.TrackChanges, Icons.Outlined.TrackChanges),
        MoneyDestination(
            "Payoff",
            Icons.AutoMirrored.Filled.TrendingDown,
            Icons.AutoMirrored.Outlined.TrendingDown,
        ),
        MoneyDestination("Hands", Icons.Default.Groups, Icons.Outlined.Groups),
        MoneyDestination("Holdings", Icons.Default.PieChart, Icons.Outlined.PieChart),
        MoneyDestination("Policies", Icons.Default.Shield, Icons.Outlined.Shield),
        MoneyDestination(
            "Renewals",
            Icons.Default.NotificationsActive,
            Icons.Outlined.NotificationsActive,
        ),
    )

/** Every page a bar can hold, the customisable ones and the account tools. */
internal fun navigationDestination(name: String) =
    allMoneyDestinations.find { it.label == name }
        ?: accountToolDestinations.find { it.label == name }
/** Five equal columns still give each tab a 64dp target on a 320dp phone. */
internal const val TabsPerPage = 5

/** The bar holds two pages: the first five tabs, and the rest behind a firm sideways swipe. */
internal const val MaxNavigationTabs = TabsPerPage * 2

internal val defaultNavigationTabs = listOf("Home", "Activity", "Plan", "Shop", "More")

internal fun navigationTabs(saved: String?): List<String> {
    if (saved == null) return defaultNavigationTabs
    val requested =
        saved.split('|').distinct().filter { name ->
            allMoneyDestinations.any { it.label == name }
        }
    // Five tabs show at once; any more sit on a second page. More is always one of them.
    val withMore = if ("More" in requested) requested else requested + "More"
    if (withMore.size <= MaxNavigationTabs) return withMore
    val kept = withMore.take(MaxNavigationTabs)
    return if ("More" in kept) kept else kept.dropLast(1) + "More"
}

internal fun moveNavigationTab(tabs: List<String>, name: String, direction: Int): List<String> {
    val from = tabs.indexOf(name)
    val to = from + direction
    if (from !in tabs.indices || to !in tabs.indices || direction !in listOf(-1, 1)) return tabs
    return tabs.toMutableList().apply {
        val other = this[to]
        this[to] = this[from]
        this[from] = other
    }
}

@Composable
internal fun rememberNavigationTabs(): List<String> {
    val prefs = LocalContext.current.navigationPrefs()
    var tabs by
        remember(prefs) { mutableStateOf(navigationTabs(prefs.getString(Prefs.NAV_TABS, null))) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == Prefs.NAV_TABS) tabs = navigationTabs(prefs.getString(Prefs.NAV_TABS, null))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return tabs
}

@Composable
internal fun NavigationPreferences() {
    val prefs = LocalContext.current.navigationPrefs()
    val selected = rememberNavigationTabs()
    Text(
        "Pick the tabs for your bar. The first $TabsPerPage show at once. Any more go on a " +
            "second page: swipe the bar firmly sideways, or tap its arrow, to see them. " +
            "More is always there."
    )
    val choices =
        selected.mapNotNull { name -> allMoneyDestinations.find { it.label == name } } +
            allMoneyDestinations.filter { it.label !in selected }
    choices.forEach { destination ->
        val checked = destination.label in selected
        if (checked && selected.indexOf(destination.label) == TabsPerPage)
            Text(
                "Second page",
                Modifier.padding(top = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        key(destination.label) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Tick(
                        destination.label,
                        checked,
                        enabled =
                            destination.label != "More" &&
                                (checked || selected.size < MaxNavigationTabs),
                    ) { chosen ->
                        // Edit the stored list, not the one captured at the last redraw, so quick
                        // taps build on each other instead of overwriting.
                        val latest = navigationTabs(prefs.getString(Prefs.NAV_TABS, null))
                        val next =
                            if (chosen) (latest + destination.label).distinct()
                            else latest - destination.label
                        prefs.edit().putString(Prefs.NAV_TABS, next.joinToString("|")).apply()
                    }
                }
                if (checked) {
                    val index = selected.indexOf(destination.label)
                    IconButton(
                        onClick = {
                            prefs
                                .edit()
                                .putString(
                                    Prefs.NAV_TABS,
                                    moveNavigationTab(
                                            navigationTabs(prefs.getString(Prefs.NAV_TABS, null)),
                                            destination.label,
                                            -1,
                                        )
                                        .joinToString("|"),
                                )
                                .apply()
                        },
                        enabled = index > 0,
                    ) {
                        Icon(Icons.Default.ArrowUpward, "Move " + destination.label + " earlier")
                    }
                    IconButton(
                        onClick = {
                            prefs
                                .edit()
                                .putString(
                                    Prefs.NAV_TABS,
                                    moveNavigationTab(
                                            navigationTabs(prefs.getString(Prefs.NAV_TABS, null)),
                                            destination.label,
                                            1,
                                        )
                                        .joinToString("|"),
                                )
                                .apply()
                        },
                        enabled = index < selected.lastIndex,
                    ) {
                        Icon(Icons.Default.ArrowDownward, "Move " + destination.label + " later")
                    }
                }
            }
        }
    }
    TextButton(onClick = { prefs.edit().remove(Prefs.NAV_TABS).apply() }) {
        Text("Reset navigation")
    }
}

/** How far the bar moves for each pixel the finger moves. Below 1, so the bar feels heavy. */
internal const val NavigationSwipeResistance = 0.6f

/** Share of a page the bar must travel (after resistance) before it flips when let go. */
internal const val NavigationFlipThreshold = 0.3f

/** A flick at least this fast (finger speed per second) flips after a shorter drag. */
private val NavigationFlickSpeed = 1200.dp

/** Even a fast flick has to move the bar this far, so a brush of the thumb does nothing. */
private const val NavigationFlickMinimum = 0.1f

/** The arrow that flips pages with one tap, for anyone who can't or won't swipe. */
private val NavigationArrowWidth = 48.dp

@Composable
internal fun MoneyNavigation(
    selected: String,
    select: (String) -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<String> = defaultNavigationTabs,
    /** On-screen names that differ from the page names, such as Activity shown as "Payments". */
    titles: Map<String, String> = emptyMap(),
) {
    Surface(
        modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            NavigationWithoutTapEffects {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val items = tabs.mapNotNull { name ->
                        navigationDestination(name)?.let { destination ->
                            titles[name]?.let { destination.copy(title = it) } ?: destination
                        }
                    }
                    // Five a page, but never under 48dp a tab: a very narrow window (split
                    // screen) gets fewer tabs a page, and more pages behind the arrow.
                    val fitting =
                        ((maxWidth - NavigationArrowWidth) / 48.dp).toInt().coerceIn(1, TabsPerPage)
                    val pages =
                        if (
                            items.size <= TabsPerPage &&
                                maxWidth / items.size.coerceAtLeast(1) >= 48.dp
                        )
                            listOf(items)
                        else items.chunked(fitting)
                    if (pages.size <= 1) NavigationPage(items, maxWidth, selected, select, true)
                    else PagedNavigation(pages, maxWidth, selected, select)
                }
            }
        }
    }
}

/**
 * Five tabs at a time. The next page only comes into view after a deliberate sideways drag: the bar
 * moves at 60% of the finger's speed and springs back unless it is pulled past
 * [NavigationFlipThreshold] of a page (or flicked hard), with a tick when that point is crossed.
 * The arrow at the end does the same with a single tap, and is what TalkBack and keyboards use.
 */
@Composable
private fun PagedNavigation(
    pages: List<List<MoneyDestination>>,
    width: Dp,
    selected: String,
    select: (String) -> Unit,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val pageWidth = width - NavigationArrowWidth
    val pageWidthPx = with(density) { pageWidth.toPx() }.coerceAtLeast(1f)
    val flickPx = with(density) { NavigationFlickSpeed.toPx() }
    val last = pages.lastIndex
    val selectedPage = pages.indexOfFirst { page -> page.any { it.label == selected } }
    // 0 shows the first page and 1 the second; values in between are mid-swipe.
    var position by remember { mutableFloatStateOf(selectedPage.coerceAtLeast(0).toFloat()) }
    var settling by remember { mutableStateOf<Job?>(null) }
    // Where the bar was when the finger went down, even if it was still animating.
    var dragStart by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableStateOf(false) }

    fun settle(target: Int, velocity: Float = 0f) {
        settling?.cancel()
        settling = scope.launch {
            animate(
                position,
                target.coerceIn(0, last).toFloat(),
                velocity,
                spring(dampingRatio = .85f, stiffness = 500f),
            ) { value, _ ->
                position = value
            }
        }
    }

    // Opening a tab from elsewhere (More's shortcuts, the header) shows the page that holds it.
    LaunchedEffect(selectedPage, last) {
        if (selectedPage >= 0) settle(selectedPage) else if (position > last) settle(last)
    }

    val dragState = rememberDraggableState { delta ->
        position =
            (position - delta * NavigationSwipeResistance / pageWidthPx).coerceIn(
                0f,
                last.toFloat(),
            )
        val crossed = abs(position - dragStart) >= NavigationFlipThreshold
        if (crossed != armed) {
            armed = crossed
            // A light tick says "let go now and it will flip".
            if (crossed) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(
            Modifier.width(pageWidth)
                .clipToBounds()
                .testTag("Navigation pages")
                .draggable(
                    dragState,
                    Orientation.Horizontal,
                    reverseDirection = rtl,
                    onDragStarted = {
                        settling?.cancel()
                        dragStart = position
                        armed = false
                    },
                    onDragStopped = { velocity ->
                        val moved = position - dragStart
                        // In pages per second, in the direction position moves.
                        val pageVelocity = -velocity * NavigationSwipeResistance / pageWidthPx
                        val flicked =
                            abs(velocity) >= flickPx &&
                                abs(moved) >= NavigationFlickMinimum &&
                                (pageVelocity > 0) == (moved > 0)
                        // Past the threshold, go on to the next page in the drag's direction;
                        // otherwise return to the page the bar was on or heading to.
                        val target =
                            if (abs(moved) >= NavigationFlipThreshold || flicked)
                                if (moved > 0) ceil(position).toInt() else floor(position).toInt()
                            else dragStart.roundToInt()
                        armed = false
                        settle(target, pageVelocity)
                    },
                )
        ) {
            Row(
                Modifier.wrapContentWidth(Alignment.Start, unbounded = true).offset {
                    IntOffset((-position * pageWidthPx).roundToInt(), 0)
                }
            ) {
                pages.forEachIndexed { index, page ->
                    NavigationPage(
                        page,
                        pageWidth,
                        selected,
                        select,
                        interactive = abs(position - index) < .5f,
                    )
                }
            }
        }
        val onPage = position.roundToInt()
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        Column(
            Modifier.width(NavigationArrowWidth)
                .fillMaxHeight()
                .heightIn(min = 64.dp)
                .border(
                    2.dp,
                    if (focused) colors.primary else Color.Transparent,
                    MaterialTheme.shapes.small,
                )
                .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                    settle(if (onPage >= last) 0 else onPage + 1)
                }
                .semantics {
                    contentDescription = if (onPage >= last) "Show first tabs" else "Show more tabs"
                    stateDescription = "Page ${onPage + 1} of ${pages.size}"
                }
                .testTag("Navigation page arrow"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                Modifier.size(24.dp).graphicsLayer { rotationZ = 180f * position / last },
                tint = colors.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pages.indices.forEach { index ->
                    Box(
                        Modifier.size(6.dp)
                            .background(
                                if (index == onPage) colors.primary else colors.outlineVariant,
                                CircleShape,
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationPage(
    destinations: List<MoneyDestination>,
    width: Dp,
    selected: String,
    select: (String) -> Unit,
    interactive: Boolean,
) {
    // Equal columns, so every tab on a page fits. With the page arrow a column is narrower
    // (about 54dp of a 320dp bar instead of 64dp), still above the 48dp touch minimum. Labels grow
    // with the text size only as far as a
    // column allows (a 64dp column holds a label at 1x), so they stay whole and readable.
    val count = destinations.size.coerceAtLeast(1)
    val itemWidth = width / count
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val labelScale = minOf(fontScale, (itemWidth / 64.dp).coerceAtLeast(1f)) / fontScale
    Row(
        Modifier.width(width)
            .padding(vertical = 4.dp)
            .height(IntrinsicSize.Min)
            // A page that is off screen is invisible to TalkBack and keyboards too.
            .then(if (interactive) Modifier.selectableGroup() else Modifier.clearAndSetSemantics {})
    ) {
        destinations.forEach { destination ->
            key(destination.label) {
                MoneyNavigationTab(
                    destination,
                    selected == destination.label,
                    { select(destination.label) },
                    Modifier.width(itemWidth).fillMaxHeight(),
                    labelScale = labelScale,
                    interactive = interactive,
                )
            }
        }
    }
}

@Composable
private fun MoneyNavigationTab(
    destination: MoneyDestination,
    selected: Boolean,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Shrinks the label below the user's text size when a column cannot hold it. */
    labelScale: Float = 1f,
    /** False while the tab's page is off screen, so it can't be tapped or focused. */
    interactive: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val contentColor =
        (if (selected) colors.primary else colors.onSurfaceVariant).copy(
            alpha = if (enabled) 1f else .38f
        )
    Column(
        modifier
            .heightIn(min = 64.dp)
            .border(
                2.dp,
                if (focused) colors.primary else Color.Transparent,
                MaterialTheme.shapes.small,
            )
            .selectable(
                selected,
                enabled = enabled && interactive,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = click,
            )
            .semantics { contentDescription = destination.title }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            if (selected) destination.filled else destination.outlined,
            null,
            Modifier.size(24.dp).testTag("Navigation ${destination.label} icon"),
            tint = contentColor,
        )
        Text(
            destination.title,
            color = contentColor,
            style =
                MaterialTheme.typography.labelSmall.let {
                    it.copy(fontSize = it.fontSize * labelScale)
                },
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

package jm.yardmoney.ui

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jm.yardmoney.Prefs
import jm.yardmoney.navigationPrefs

internal val moneyDestinations =
    listOf(
        MoneyDestination("Home", Icons.Default.Home, Icons.Outlined.Home),
        MoneyDestination(
            "Activity",
            Icons.AutoMirrored.Filled.List,
            Icons.AutoMirrored.Outlined.List,
        ),
        MoneyDestination("Plan", Icons.Default.Event, Icons.Outlined.Event),
        MoneyDestination("Shop", Icons.Default.ShoppingCart, Icons.Outlined.ShoppingCart),
        MoneyDestination("More", Icons.Default.MoreHoriz, Icons.Outlined.MoreHoriz),
        MoneyDestination("Insights", Icons.Default.Insights, Icons.Outlined.Insights),
        MoneyDestination("Search", Icons.Default.Search, Icons.Outlined.Search),
    )

internal val allMoneyDestinations
    get() = moneyDestinations + quickAddDestination
internal val defaultNavigationTabs = listOf("Home", "Activity", "Quick Add", "Plan", "More")

internal fun navigationTabs(saved: String?): List<String> {
    if (saved == null) return defaultNavigationTabs
    val requested =
        saved.split('|').distinct().filter { name ->
            allMoneyDestinations.any { it.label == name }
        }
    val ordered = requested
    return if ("More" in ordered) ordered else ordered + "More"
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
    Text("Choose your shortcuts · swipe the bar to see more")
    val choices =
        selected.mapNotNull { name -> allMoneyDestinations.find { it.label == name } } +
            allMoneyDestinations.filter { it.label !in selected }
    choices.forEach { destination ->
        val checked = destination.label in selected
        key(destination.label) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Tick(
                        destination.label,
                        checked,
                        enabled = destination.label != "More",
                    ) { chosen ->
                        val next =
                            if (chosen) selected + destination.label
                            else selected - destination.label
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
                                    moveNavigationTab(selected, destination.label, -1)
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
                                    moveNavigationTab(selected, destination.label, 1)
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

@Composable
internal fun MoneyNavigation(
    selected: String,
    select: (String) -> Unit,
    add: () -> Unit,
    modifier: Modifier = Modifier,
    addEnabled: Boolean = true,
    tabs: List<String> = defaultNavigationTabs,
) {
    Surface(
        modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
            NavigationWithoutTapEffects {
                // Equal columns keep the action aligned with every destination, including small
                // phones.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val itemWidth =
                        (maxWidth / tabs.size.coerceAtLeast(1)).coerceAtLeast(
                            64.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                        )
                    Row(
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                            .height(IntrinsicSize.Min)
                            .selectableGroup()
                    ) {
                        val items = tabs.mapNotNull { name ->
                            allMoneyDestinations.find { it.label == name }
                        }
                        items.forEach { destination ->
                            key(destination.label) {
                                val quick = destination == quickAddDestination
                                MoneyNavigationTab(
                                    destination,
                                    selected == destination.label,
                                    {
                                        if (quick) add() else select(destination.label)
                                    },
                                    Modifier.width(itemWidth).fillMaxHeight(),
                                    enabled = !quick || addEnabled,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val quickAddDestination =
    MoneyDestination(
        "Quick Add",
        Icons.Default.AddCircle,
        Icons.Outlined.AddCircle,
    )

@Composable
private fun MoneyNavigationTab(
    destination: MoneyDestination,
    selected: Boolean,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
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
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = click,
            )
            .semantics { contentDescription = destination.label }
            .padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (destination == quickAddDestination)
            Box(
                Modifier.size(56.dp).background(colors.primary, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Add,
                    null,
                    Modifier.size(30.dp).testTag("Navigation Quick Add icon"),
                    tint = colors.onPrimary,
                )
            }
        else
            Icon(
                if (selected) destination.filled else destination.outlined,
                null,
                Modifier.size(24.dp).testTag("Navigation ${destination.label} icon"),
                tint = contentColor,
            )
        if (destination != quickAddDestination)
            Text(
                destination.label,
                color = contentColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
    }
}

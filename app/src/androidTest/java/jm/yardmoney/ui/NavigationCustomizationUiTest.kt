package jm.yardmoney.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import jm.yardmoney.Prefs
import jm.yardmoney.navigationPrefs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NavigationCustomizationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun pinnedDestinationsAreCappedAtFiveAndAllFitOnScreen() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.navigationPrefs()
        val original = prefs.getString(Prefs.NAV_TABS, null)
        prefs
            .edit()
            .putString(Prefs.NAV_TABS, allMoneyDestinations.joinToString("|") { it.label })
            .commit()
        var selected = ""
        try {
            compose.setContent {
                YardTheme {
                    Box(Modifier.width(320.dp)) {
                        MoneyNavigation(
                            "Home",
                            { selected = it },
                            {},
                            tabs = rememberNavigationTabs(),
                        )
                    }
                }
            }
            assertEquals(
                listOf("Home", "Activity", "Plan", "Shop", "More"),
                navigationTabs(prefs.getString(Prefs.NAV_TABS, null)),
            )
            // The bar draws exactly those five tabs, never the full list.
            compose
                .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .assertCountEquals(5)
            // No scrolling: every pinned tab is already on screen.
            compose.onNodeWithContentDescription("Shop").assertIsDisplayed().performClick()
            assertEquals("Shop", selected)
            compose.onNodeWithContentDescription("Home").assertIsDisplayed().performClick()
            assertEquals("Home", selected)
        } finally {
            prefs
                .edit()
                .apply {
                    if (original == null) remove(Prefs.NAV_TABS)
                    else putString(Prefs.NAV_TABS, original)
                }
                .commit()
        }
    }

    @Test
    fun activityTabsDragToPreviewAndTapToSelect() {
        compose.setContent {
            YardTheme {
                var selected by remember { mutableStateOf("EXPENSE") }
                Box(Modifier.width(320.dp)) { ActivityTypeTabs(selected) { selected = it } }
            }
        }
        compose.onNodeWithText("Expenses").assertIsSelected()
        compose.onNodeWithTag("Activity type filters").performTouchInput { swipeLeft() }
        compose
            .onNodeWithText("Adjustments")
            .performScrollTo()
            .assertIsNotSelected()
            .performClick()
            .assertIsSelected()
        compose.onNodeWithTag("Activity type filters").performTouchInput { swipeRight() }
        compose
            .onNodeWithText("Expenses")
            .performScrollTo()
            .assertIsNotSelected()
            .performClick()
            .assertIsSelected()
    }

    @Test
    fun chosenTabsPersistAndUnpinnedFeaturesRemainReachable() {
        val prefs = InstrumentationRegistry.getInstrumentation().targetContext.navigationPrefs()
        val original = prefs.getString(Prefs.NAV_TABS, null)
        prefs.edit().remove(Prefs.NAV_TABS).commit()
        var selected = ""
        try {
            compose.setContent {
                YardTheme {
                    var preview by remember { mutableStateOf(false) }
                    val tabs = rememberNavigationTabs()
                    Surface {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            if (!preview) {
                                NavigationPreferences()
                                Button(onClick = { preview = true }) { Text("Preview navigation") }
                            } else
                                MoneyNavigation(
                                    "Home",
                                    { selected = it },
                                    {},
                                    tabs = tabs,
                                )
                        }
                    }
                }
            }
            compose.onNode(hasText("Quick Add") and isToggleable()).performScrollTo().performClick()
            compose
                .onNode(hasText("Insights") and isToggleable())
                .performScrollTo()
                .performClick()
                .assertIsOn()
            compose.onNode(hasText("More") and isToggleable()).assertIsNotEnabled()
            compose.onNode(hasText("Plan") and isToggleable()).performScrollTo().performClick()
            compose
                .onNode(hasText("Search") and isToggleable())
                .performScrollTo()
                .performClick()
                .assertIsOn()
            compose.onNodeWithContentDescription("Move More later").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Move More later").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(
                    listOf("Home", "Activity", "Insights", "Search", "More"),
                    navigationTabs(prefs.getString(Prefs.NAV_TABS, null)),
                )
            }
            compose.onNodeWithText("Preview navigation").performScrollTo().performClick()
            compose.onNodeWithContentDescription("Insights").performClick()
            assertEquals("Insights", selected)
            compose.onNodeWithContentDescription("Search").performClick()
            assertEquals("Search", selected)
            compose.onNodeWithContentDescription("All tabs").assertDoesNotExist()
            compose.onNodeWithContentDescription("More").performClick()
            assertEquals("More", selected)
        } finally {
            prefs
                .edit()
                .apply {
                    if (original == null) remove(Prefs.NAV_TABS)
                    else putString(Prefs.NAV_TABS, original)
                }
                .commit()
        }
    }

    @Test
    fun informationRemainsAvailableBehindAnIcon() {
        compose.setContent {
            YardTheme { Surface { InfoNote("Transfers are excluded.", title = "Budget") } }
        }
        compose.onNodeWithText("Transfers are excluded.").assertDoesNotExist()
        compose.onNodeWithContentDescription("Information: Transfers are excluded.").performClick()
        compose.onNodeWithText("Transfers are excluded.").assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithText("Transfers are excluded.").assertDoesNotExist()
    }
}

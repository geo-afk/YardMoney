package jm.yardmoney.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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
    fun extraTabsWaitOnASecondPageBehindAFirmSwipeOrTheArrow() {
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
                    Box(Modifier.width(400.dp)) {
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
                allMoneyDestinations.map { it.label },
                navigationTabs(prefs.getString(Prefs.NAV_TABS, null)),
            )
            fun firstPageShows() {
                compose
                    .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                    .assertCountEquals(5)
                compose.onNodeWithContentDescription("Home").assertIsDisplayed()
                // The second page is hidden from TalkBack as well as from sight.
                compose.onNodeWithContentDescription("Insights").assertDoesNotExist()
            }
            fun secondPageShows() {
                compose.onNodeWithContentDescription("Insights").assertIsDisplayed()
                compose.onNodeWithContentDescription("Home").assertDoesNotExist()
            }
            firstPageShows()
            compose.onNodeWithContentDescription("Shop").performClick()
            assertEquals("Shop", selected)

            // A short, slow drag (a third of the bar) springs back.
            compose.onNodeWithTag("Navigation pages").performTouchInput {
                val start = centerRight - Offset(8f, 0f)
                swipe(start, start - Offset(width / 3f, 0f), durationMillis = 900)
            }
            compose.waitForIdle()
            firstPageShows()

            // A full, deliberate swipe flips to the second page, and back.
            compose.onNodeWithTag("Navigation pages").performTouchInput {
                swipeLeft(durationMillis = 400)
            }
            compose.waitForIdle()
            secondPageShows()
            compose.onNodeWithContentDescription("Search").performClick()
            assertEquals("Search", selected)
            compose.onNodeWithTag("Navigation pages").performTouchInput {
                swipeRight(durationMillis = 400)
            }
            compose.waitForIdle()
            firstPageShows()

            // One tap on the arrow does the same, for anyone who can't swipe.
            compose
                .onNodeWithContentDescription("Show more tabs")
                .assertHeightIsAtLeast(48.dp)
                .assertWidthIsAtLeast(48.dp)
                .performClick()
            compose.waitForIdle()
            secondPageShows()
            compose.onNodeWithContentDescription("Accounts").performClick()
            assertEquals("Accounts", selected)
            compose.onNodeWithContentDescription("Show first tabs").performClick()
            compose.waitForIdle()
            firstPageShows()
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
    fun barOpensOnThePageThatHoldsTheCurrentTab() {
        val tabs = listOf("Home", "Activity", "Plan", "Shop", "More", "Insights", "Search")
        compose.setContent {
            YardTheme {
                Box(Modifier.width(360.dp)) { MoneyNavigation("Search", {}, {}, tabs = tabs) }
            }
        }
        compose.onNodeWithContentDescription("Search").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithContentDescription("Home").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show first tabs").assertIsDisplayed()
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

package jm.yardmoney.ui

import org.junit.Assert.*
import org.junit.Test

class NavigationAndDateTest {
    @Test
    fun readableDatesKeepStorageSeparateFromPresentation() {
        assertEquals("Jan 20, 2020", readableDate("2020-01-20"))
        assertEquals("Feb 29, 2024", readableDate("2024-02-29"))
        assertEquals("Unknown", readableDate("Unknown"))
    }

    @Test
    fun navigationRestoresDefaultsAndSanitizesSavedChoices() {
        assertEquals(defaultNavigationTabs, navigationTabs(null))
        assertEquals(listOf("More"), navigationTabs(""))
        assertEquals(
            listOf("Search", "Insights", "More"),
            navigationTabs("Search|unknown|Search|Insights"),
        )
        // Capped at five, keeping More even when it was saved last.
        assertEquals(
            listOf("Home", "Activity", "Plan", "More", "Search"),
            navigationTabs("Home|Activity|Plan|More|Search|Insights"),
        )
        assertEquals(
            listOf("Home", "Activity", "Plan", "Shop", "More"),
            navigationTabs("Home|Activity|Plan|Shop|Insights|Search"),
        )
    }

    @Test
    fun everyTabCanMoveAndItsSavedOrderIsRestored() {
        val moved = moveNavigationTab(defaultNavigationTabs, "More", -1)
        assertEquals(listOf("Home", "Activity", "Quick Add", "More", "Plan"), moved)
        assertEquals(moved, navigationTabs(moved.joinToString("|")))
        assertEquals(defaultNavigationTabs, moveNavigationTab(defaultNavigationTabs, "Home", -1))
        assertEquals(defaultNavigationTabs, moveNavigationTab(defaultNavigationTabs, "More", 1))
        assertEquals(defaultNavigationTabs, moveNavigationTab(defaultNavigationTabs, "unknown", 1))
        assertEquals(defaultNavigationTabs, moveNavigationTab(moved, "More", 1))
        assertEquals(listOf("More", "Search", "Home"), navigationTabs("More|Search|Home"))
    }
}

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
        // More than five are kept for the bar's second page, and More is still added.
        assertEquals(
            listOf("Home", "Activity", "Plan", "More", "Search", "Insights"),
            navigationTabs("Home|Activity|Plan|More|Search|Insights"),
        )
        assertEquals(
            listOf("Home", "Activity", "Plan", "Shop", "Insights", "Search", "More"),
            navigationTabs("Home|Activity|Plan|Shop|Insights|Search"),
        )
        // Every destination fits in the bar's two pages.
        val everything = allMoneyDestinations.map { it.label }
        assertTrue(everything.size <= MaxNavigationTabs)
        assertEquals(everything, navigationTabs(everything.joinToString("|")))
        // The bar holds destinations only, so a bar saved with quick add in it simply drops it.
        assertFalse("Quick Add" in everything)
        assertEquals(
            listOf("Home", "Activity", "Plan", "More"),
            navigationTabs("Home|Activity|Quick Add|Plan|More"),
        )
    }

    @Test
    fun everyTabCanMoveAndItsSavedOrderIsRestored() {
        val moved = moveNavigationTab(defaultNavigationTabs, "More", -1)
        assertEquals(listOf("Home", "Activity", "Plan", "More", "Shop"), moved)
        assertEquals(moved, navigationTabs(moved.joinToString("|")))
        assertEquals(defaultNavigationTabs, moveNavigationTab(defaultNavigationTabs, "Home", -1))
        assertEquals(defaultNavigationTabs, moveNavigationTab(defaultNavigationTabs, "More", 1))
        assertEquals(defaultNavigationTabs, moveNavigationTab(defaultNavigationTabs, "unknown", 1))
        assertEquals(defaultNavigationTabs, moveNavigationTab(moved, "More", 1))
        assertEquals(listOf("More", "Search", "Home"), navigationTabs("More|Search|Home"))
    }
}

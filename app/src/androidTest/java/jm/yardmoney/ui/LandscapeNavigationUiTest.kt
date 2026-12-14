package jm.yardmoney.ui

import android.content.pm.ActivityInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import jm.yardmoney.MainActivity
import jm.yardmoney.Prefs
import jm.yardmoney.YardMoneyApplication
import jm.yardmoney.appearancePrefs
import jm.yardmoney.data.Profile
import jm.yardmoney.navigationPrefs
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

class LandscapeNavigationUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun landscapeRailSearchAndQuickAddRemainReachable() =
        runBlocking<Unit> {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            check(context.packageName == "jm.yardmoney.testhost")
            val app = context.applicationContext as YardMoneyApplication
            val appearance = context.appearancePrefs()
            val lock = appearance.getBoolean(Prefs.LOCK, false)
            val nav = context.navigationPrefs()
            val tabs = nav.getString(Prefs.NAV_TABS, null)
            appearance.edit().putBoolean(Prefs.LOCK, false).commit()
            nav.edit().putString(Prefs.NAV_TABS, "Home|Search|Insights|More").commit()
            if (app.repository.dao.getProfile() == null) {
                val today = app.repository.today
                app.repository.onboard(
                    Profile(
                        name = "Landscape test",
                        typicalNetMinor = 0,
                        frequency = "MONTHLY",
                        nextPayday = today.plusDays(14).toString(),
                        anchorDay = 20,
                        secondDay = 28,
                        needsBp = 5000,
                        wantsBp = 3000,
                        savingsBp = 2000,
                        periodStart = today.toString(),
                        budgetIncomeMinor = 0,
                    ),
                    1000000,
                )
            }
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity {
                        it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    }
                    compose.waitUntil(10000) {
                        compose.onAllNodesWithText("Search").fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithContentDescription("Add transaction").assertDoesNotExist()
                    compose.onNodeWithContentDescription("All tabs").assertDoesNotExist()
                    compose.onNodeWithText("Search").performScrollTo().performClick()
                    compose
                        .onNodeWithText("Merchant, category, product or description")
                        .assertIsDisplayed()
                    // The rail holds destinations only; quick add reaches it from Home.
                    compose.onNodeWithText("Insights").performScrollTo().performClick()
                    compose.onNodeWithText("This pay period").assertIsDisplayed()
                    compose.onNodeWithText("Home").performScrollTo().performClick()
                    compose.onNodeWithTag("Home action Quick add").performScrollTo().performClick()
                    compose
                        .onNodeWithText("What did you spend?")
                        .performScrollTo()
                        .performTextInput("taxi 600 cash yesterday")
                    compose.onNodeWithText("Save expense").assertIsDisplayed()
                    compose.onNodeWithText("More details").assertDoesNotExist()
                    scenario.onActivity {
                        it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                }
            } finally {
                appearance.edit().putBoolean(Prefs.LOCK, lock).commit()
                nav.edit()
                    .apply {
                        if (tabs == null) remove(Prefs.NAV_TABS)
                        else putString(Prefs.NAV_TABS, tabs)
                    }
                    .commit()
            }
        }
}

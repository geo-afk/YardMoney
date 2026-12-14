package jm.yardmoney.ui

import android.os.Build
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import jm.yardmoney.MainActivity
import jm.yardmoney.Prefs
import jm.yardmoney.YardMoneyApplication
import jm.yardmoney.appearancePrefs
import jm.yardmoney.data.Profile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class QuickAddNavigationUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun closeKeyboardAndWait() {
        Espresso.closeSoftKeyboard()
        // Back dismisses the keyboard before the dialog. Wait for actual inset state,
        // since Compose idleness alone does not wait for the platform IME transition.
        if (Build.VERSION.SDK_INT >= 30) {
            compose.waitUntil(5000) {
                var visible = false
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    visible =
                        WindowInspector.getGlobalWindowViews().any {
                            it.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
                        }
                }
                !visible
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun previewHelpStaysInQuickAddAndOnlyDetailsOpensExpenseForm() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "jm.yardmoney.testhost") {
            "Use the isolated test installation."
        }
        val app = context.applicationContext as YardMoneyApplication
        val prefs = app.appearancePrefs()
        val locked = prefs.getBoolean(Prefs.LOCK, false)
        prefs.edit().putBoolean(Prefs.LOCK, false).commit()
        if (app.repository.dao.getProfile() == null) {
            val today = app.repository.today
            app.repository.onboard(
                Profile(
                    name = "Navigation test",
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
        val account = app.repository.dao.readAccounts().first().account
        val before = app.repository.dao.readTransactions().size
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                // Quick add lives on Home's actions now, not in the navigation bar.
                compose.waitUntil(10000) {
                    compose.onAllNodesWithTag("Home action Quick add").fetchSemanticsNodes().size ==
                        1
                }
                for ((label, route) in
                    listOf(
                        "Income" to "INCOME",
                        "Transfer" to "TRANSFER",
                        "Scan receipt" to "SCAN",
                        "Paste alert text" to "PASTE",
                    )) {
                    for (icon in listOf(false, true)) {
                        compose.onNodeWithTag("Home action Quick add").performClick()
                        // Home also has a Scan receipt action; target the Quick Add dialog.
                        val option = compose.onNode(hasText(label) and hasAnyAncestor(isDialog()))
                        option.performScrollTo()
                        if (icon)
                            compose
                                .onNodeWithTag("Quick Add $route icon", useUnmergedTree = true)
                                .performTouchInput { click() }
                        else option.performTouchInput { click() }
                        when (route) {
                            "SCAN" -> {
                                compose.onNodeWithText("Capture a receipt").assertIsDisplayed()
                                compose.onNodeWithText("Record money").assertDoesNotExist()
                                Espresso.pressBack()
                            }
                            "PASTE" -> {
                                compose.onNodeWithText("Review alert text").assertIsDisplayed()
                                compose.onNodeWithText("Record money").assertDoesNotExist()
                                compose.onNodeWithContentDescription("Close editor").performClick()
                            }
                            else -> {
                                compose.onNodeWithText("Record money").assertIsDisplayed()
                                // Home has Expense and Transfer actions too; check the editor's type choices.
                                compose
                                    .onNode(
                                        hasText(label) and
                                            SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
                                    )
                                    .assertIsSelected()
                                compose
                                    .onNode(
                                        hasText("Expense") and
                                            SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
                                    )
                                    .assertIsNotSelected()
                                compose.onNodeWithContentDescription("Close editor").performClick()
                            }
                        }
                        compose.waitForIdle()
                        if (
                            compose.onAllNodesWithText("Discard").fetchSemanticsNodes().isNotEmpty()
                        )
                            compose.onNodeWithText("Discard").performClick()
                        compose.onNodeWithTag("Home action Quick add").assertIsDisplayed()
                        assertEquals(before, app.repository.dao.readTransactions().size)
                    }
                }
                compose.onNodeWithTag("Home action Quick add").performClick()
                compose
                    .onNodeWithText("What did you spend?")
                    .performTextInput("taxi 600 ${account.name} yesterday")
                compose.onNodeWithText("Amount").assertTextContains("600.00")
                compose.onNodeWithText("More details").assertDoesNotExist()
                compose.onNodeWithText("Record money").assertDoesNotExist()
                assertEquals(before, app.repository.dao.readTransactions().size)
            }
        } finally {
            prefs.edit().putBoolean(Prefs.LOCK, locked).commit()
        }
    }
}

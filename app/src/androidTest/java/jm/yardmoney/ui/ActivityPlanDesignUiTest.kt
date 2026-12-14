package jm.yardmoney.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class ActivityPlanDesignUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 10, 16)
    private val fixture = activityPlanFixture()

    private fun show(page: String, large: Boolean = false, open: (String) -> Unit = {}) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, if (large) 2f else 1f)
            ) {
                YardTheme {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        HomeDesignTheme {
                            Scaffold(
                                modifier = Modifier.width(if (large) 320.dp else 390.dp),
                                topBar = {
                                    HomeHeader(
                                        fixture.ledger.accounts,
                                        null,
                                        false,
                                        {},
                                        {},
                                        title = page,
                                    )
                                },
                                bottomBar = {
                                    MoneyNavigation(page, {}, tabs = defaultNavigationTabs)
                                },
                            ) { inset ->
                                Box(Modifier.padding(inset)) {
                                    if (page == "Activity") ActivityPage(fixture, today, open, {})
                                    else PlanPage(fixture, today, null, open)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun shot(name: String, tag: String? = null) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        // A dialog (the expanded chart) adds a second root, so it is captured by its tag.
        val node = if (tag == null) compose.onRoot() else compose.onNodeWithTag(tag)
        val image = node.captureToImage().asAndroidBitmap()
        val dir =
            File(
                    InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                        ?: InstrumentationRegistry.getInstrumentation()
                            .targetContext
                            .getExternalFilesDir(null)!!
                            .absolutePath,
                    "home-review",
                )
                .apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun activityFiltersSearchDatesAndMoreRecords() {
        var route = ""
        show("Activity", open = { route = it })
        compose.onNodeWithTag("Period bars").assertIsDisplayed()
        shot("activity-top")
        compose.onNodeWithText("Show 3 more").performScrollTo().performClick()
        compose.onNodeWithText("Bus fare").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Partial phone payment").performScrollTo().performClick()
        assertEquals("editTx:phone-tx", route)
        shot("activity-records")
        compose.onNodeWithText("11 records · J$21,370").performScrollTo().assertIsDisplayed()
        // Choosing a bar filters the list to its dates; "All dates" clears it again.
        compose
            .onNodeWithTag("Period bars")
            .performScrollTo()
            .performCustomAccessibilityActionWithLabel("Show Oct 15")
        compose.onNodeWithText("Showing Oct 15").performScrollTo().assertIsDisplayed()
        // The list itself narrows, not just the label.
        compose.onNodeWithText("11 records · J$21,370").assertDoesNotExist()
        compose.onNodeWithText("All dates").performClick()
        compose.onNodeWithText("Showing Oct 15").assertDoesNotExist()
        compose.onNodeWithText("11 records · J$21,370").performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithText("Search transactions")
            .performScrollTo()
            .performTextInput("Groceries")
        compose.onNode(hasSetTextAction()).performImeAction()
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.waitForIdle()
        compose
            .onNode(hasText("Groceries") and hasClickAction() and !hasSetTextAction())
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Partial phone payment").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithTag("Activity type filters").performScrollTo()
        compose.onNodeWithText("Income").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Income records").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Salary").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Receipts & drafts (0)").performScrollTo().performClick()
        compose.onNodeWithText("Scan receipt").performScrollTo().performClick()
        assertEquals("scan", route)
    }

    @Test
    fun activityChartPeriodsStepAndExpand() {
        show("Activity")
        compose.onNodeWithText("Pay period").assertIsSelected()
        compose.onNodeWithText("Week").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("This week").assertIsDisplayed()
        compose.onNodeWithContentDescription("Later week").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Earlier week").performClick()
        compose.onNodeWithText("Last week").assertIsDisplayed()
        compose.onNodeWithContentDescription("Later week").performClick()
        compose.onNodeWithText("This week").assertIsDisplayed()
        compose.onNodeWithText("Year").performScrollTo().performClick()
        compose.onNodeWithText("This year").assertIsDisplayed()
        compose
            .onNodeWithTag("Period bars")
            .assert(hasContentDescription("October 2026", substring = true))
        compose.onNodeWithContentDescription("Expand chart").performClick()
        compose.onNodeWithTag("Expanded activity chart").assertIsDisplayed()
        // The full-screen view groups what it shows, with the breakdown out and the exact
        // per-date amounts folded away until they are wanted.
        compose.onNodeWithText("Where it went").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("Activity bar amounts").assertDoesNotExist()
        compose.onNodeWithText("Each date's amount").performScrollTo().performClick()
        compose.onNodeWithTag("Activity bar amounts").performScrollTo().assertIsDisplayed()
        shot("activity-expanded", tag = "Expanded activity chart")
        compose.onNodeWithContentDescription("Close chart").performClick()
        compose.onNodeWithTag("Expanded activity chart").assertDoesNotExist()
    }

    @Test
    fun planBucketsLimitsAndSummaryActions() {
        var route = ""
        show("Plan", open = { route = it })
        compose.onNodeWithText("All accounts").assertIsDisplayed()
        compose.onNodeWithContentDescription("Account details").assertIsDisplayed()
        shot("plan-top")
        compose.onNodeWithText("Edit split · 50 / 30 / 20").performScrollTo().performClick()
        assertEquals("split", route)
        compose.onNodeWithText("Payday ·", substring = true).performScrollTo().performClick()
        assertEquals("payday", route)
        compose.onNodeWithText("Set category limit").performScrollTo().performClick()
        assertEquals("limit", route)
        compose.onNodeWithText("Create a savings goal").performScrollTo().performClick()
        assertEquals("goal", route)
        compose.onNodeWithText("See all recurring").performScrollTo().performClick()
        compose.onNodeWithText("Add recurring payment").performScrollTo().performClick()
        assertEquals("recurring", route)

    }

    @Test
    fun activityAtDoubleTextSize() {
        show("Activity", large = true)
        compose.onNodeWithText("Pay period").assertIsSelected()
        compose.onNodeWithTag("Period bars").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Search transactions").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Expense records").performScrollTo().assertIsDisplayed()
        shot("activity-large-text")
        compose.onNodeWithText("Show 3 more").performScrollTo().performClick()
        compose.onNodeWithText("Bus fare").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun planAtDoubleTextSize() {
        show("Plan", large = true)
        compose.onNodeWithText("Where your pay goes").performScrollTo().assertIsDisplayed()
        shot("plan-large-text-budget")
        compose.onNodeWithText("Savings · 20%").performScrollTo().performClick()
        compose.onNodeWithText("Create a savings goal").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("See how").performScrollTo().assertIsDisplayed()
        shot("plan-large-text-summary")
    }
}

private fun activityPlanFixture(): FinanceSnapshot {
    val base = homeFixture()
    val earlier =
        listOf(
            MoneyTransaction(
                "bus",
                "bus",
                "EXPENSE",
                50000,
                "2026-10-15",
                "Bus fare",
                "Transport",
                "NEEDS",
            ),
            MoneyTransaction(
                "lunch",
                "lunch",
                "EXPENSE",
                120000,
                "2026-10-15",
                "Lunch earlier",
                "Dining",
                "WANTS",
            ),
            MoneyTransaction(
                "coffee",
                "coffee",
                "EXPENSE",
                40000,
                "2026-10-15",
                "Coffee stop",
                "Coffee",
                "WANTS",
            ),
            MoneyTransaction(
                "old-1",
                "old-1",
                "EXPENSE",
                400000,
                "2026-10-03",
                "Weekly shop",
                "Groceries",
                "NEEDS",
            ),
            MoneyTransaction(
                "old-2",
                "old-2",
                "EXPENSE",
                330000,
                "2026-10-06",
                "Electricity",
                "Utilities",
                "NEEDS",
            ),
            MoneyTransaction(
                "old-3",
                "old-3",
                "EXPENSE",
                280000,
                "2026-10-08",
                "Household",
                "Household",
                "NEEDS",
            ),
            MoneyTransaction(
                "old-4",
                "old-4",
                "EXPENSE",
                650000,
                "2026-10-11",
                "Food shop",
                "Groceries",
                "NEEDS",
            ),
            MoneyTransaction(
                "old-5",
                "old-5",
                "EXPENSE",
                100000,
                "2026-10-14",
                "Fuel",
                "Transport",
                "NEEDS",
            ),
        )
    return base.copy(
        ledger =
            base.ledger.copy(
                transactions = base.ledger.transactions + earlier,
                accounts =
                    base.ledger.accounts +
                        AccountBalance(
                            Account("savings", "Savings account", "SAVINGS", 8000000, false),
                            8000000,
                        ),
            ),
        splits =
            base.splits +
                earlier.map {
                    TransactionSplit(it.id, it.id, it.category, it.bucket, it.amountMinor)
                },
        accountEntries =
            base.accountEntries +
                earlier.map { AccountEntry(it.id, it.id, "bank", -it.amountMinor) },
        limits =
            listOf(
                CategoryLimit("utilities", "Utilities", "NEEDS", 1000000),
                CategoryLimit("groceries", "Groceries", "NEEDS", 2000000),
                CategoryLimit("dining-limit", "Dining", "WANTS", 500000),
            ),
    )
}

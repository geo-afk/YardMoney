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

/** Fixed fictional ledger: verifies the actual home components without opening a database. */
class HomeDashboardUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 10, 16)
    private val fixture = homeFixture()

    private fun show(fontScale: Float = 1f, width: Int = 390, open: (String) -> Unit = {}) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                YardTheme {
                    MaterialTheme(colorScheme = darkColorScheme()) {
                        HomeDesignTheme {
                            Scaffold(
                                modifier = Modifier.width(width.dp),
                                topBar = {
                                    HomeHeader(fixture.ledger.accounts, null, false, {}, {})
                                },
                                bottomBar = {
                                    MoneyNavigation("Home", {}, tabs = defaultNavigationTabs)
                                },
                            ) { inset ->
                                Box(Modifier.padding(inset)) {
                                    DashboardPage(fixture, today, null, open)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun screenshot(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir =
            File(
                    InstrumentationRegistry.getInstrumentation()
                        .targetContext
                        .getExternalFilesDir(null),
                    "home-review",
                )
                .apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun referenceLayoutAndActions() {
        var route = ""
        show { route = it }
        compose.onNodeWithText("Wah gwaan").assertIsDisplayed()
        compose.onNodeWithText("Safe to spend today").assertIsDisplayed()
        // The strip under the hero: three facts, each a tap from its detail.
        compose.onNodeWithTag("Home stat Spent today").assertIsDisplayed().performClick()
        assertEquals("activity", route)
        compose.onNodeWithTag("Home stat Payday").assertIsDisplayed().performClick()
        assertEquals("plan", route)
        compose.onNodeWithTag("Home stat Bills due").assertIsDisplayed()
        screenshot("home-top")
        listOf(
                "Expense" to "transaction",
                "Cash out" to "cashOut",
                "Receipt" to "scan",
                "Transfer" to "transfer",
            )
            .forEach { (label, expected) ->
                compose.onNodeWithText(label).performClick()
                assertEquals(expected, route)
            }
        // Spend-again chips sit below the digest now, in a row of their own.
        compose.onNodeWithText("Spend again").performScrollTo()
        compose
            .onNodeWithText("Dining · J$220")
            .performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals("repeat:dining", route)
        compose.onNodeWithText("Budget").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Coming up").performScrollTo().assertIsDisplayed()
        screenshot("home-budget-bills")
        // Coming up shows the next two; the rest are one tap away in Plan.
        compose.onNodeWithText("Light bill").performScrollTo().performClick()
        assertEquals("pay:light", route)
        compose.onNodeWithText("See all 3 in Plan").performScrollTo().performClick()
        assertEquals("tab:Plan", route)
        compose.onNodeWithText("Savings goal").performScrollTo().performClick()
        assertEquals("plan", route)
        compose.onNodeWithText("See all activity").performScrollTo().assertIsDisplayed()
        screenshot("home-goals-today")
        compose.onNodeWithText("See all activity").performClick()
        assertEquals("activity", route)
    }

    @Test
    fun smallPhoneAtDoubleTextSizeKeepsSectionsAndActionsReachable() {
        show(fontScale = 2f, width = 320)
        compose.onNodeWithText("Transfer").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Budget").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Savings", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        screenshot("home-large-text-budget")
        compose.onNodeWithText("Coming up").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("See all activity").performScrollTo().assertIsDisplayed()
        screenshot("home-large-text-today")
    }

    @Test
    fun unfundedEmptyHomeDoesNotClaimToBeOnTrack() {
        compose.setContent {
            YardTheme {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    HomeDesignTheme {
                        Surface {
                            DashboardPage(
                                fixture.copy(
                                    ledger =
                                        fixture.ledger.copy(
                                            transactions = emptyList(),
                                            commitments = emptyList(),
                                            goals = emptyList(),
                                        ),
                                    splits = emptyList(),
                                ),
                                today,
                                null,
                                {},
                            )
                        }
                    }
                }
            }
        }
        compose
            .onNodeWithText("Record received income to fund your budget targets.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Add your first bill").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Set a goal").performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithText("No records yet. Add an expense to get started.")
            .performScrollTo()
            .assertIsDisplayed()
    }
}

internal fun homeFixture(): FinanceSnapshot {
    val date = "2026-10-16"
    val profile =
        Profile(
            name = "Home review",
            typicalNetMinor = 12000000,
            frequency = "MONTHLY",
            nextPayday = "2026-10-30",
            anchorDay = 30,
            secondDay = 15,
            needsBp = 5000,
            wantsBp = 3000,
            savingsBp = 2000,
            periodStart = "2026-10-03",
            budgetIncomeMinor = 0,
        )
    val accounts =
        listOf(
            AccountBalance(Account("bank", "Current account", "CURRENT", 0, true), 8000000),
            AccountBalance(Account("wallet", "Mobile wallet", "WALLET", 0, true), 300000),
            AccountBalance(Account("cash", "Cash", "CASH", 0, true), 250000),
        )
    val records =
        listOf(
            MoneyTransaction(
                "phone-tx",
                "phone-tx",
                "EXPENSE",
                100000,
                date,
                "Partial phone payment",
                "Utilities",
                "NEEDS",
            ),
            MoneyTransaction(
                "dining",
                "dining",
                "EXPENSE",
                22000,
                date,
                "Dining",
                "Dining",
                "WANTS",
            ),
            MoneyTransaction(
                "groceries",
                "groceries",
                "EXPENSE",
                45000,
                date,
                "Groceries",
                "Groceries",
                "NEEDS",
            ),
            MoneyTransaction(
                "salary",
                "salary",
                "INCOME",
                12000000,
                "2026-10-03",
                "Salary",
                "Salary",
                "NEEDS",
            ),
        )
    val bills =
        listOf(
            CommitmentBalance(
                Commitment("light", "light", "Light bill", "BILL", 800000, "2026-10-19"),
                0,
            ),
            CommitmentBalance(
                Commitment("water", "water", "Water bill", "BILL", 350000, "2026-10-21"),
                0,
            ),
            CommitmentBalance(
                Commitment("phone", "phone", "Phone payment", "BILL", 250000, "2026-10-24"),
                100000,
            ),
        )
    return FinanceSnapshot(
        LedgerState(
            profile,
            accounts,
            records,
            bills,
            listOf(GoalBalance(Goal("goal", "Emergency fund", 15000000, 5000000), 0)),
        ),
        ReceiptState(emptyList(), emptyList(), emptyList()),
        ShoppingState(emptyList(), emptyList()),
        records
            .filter { it.kind == "EXPENSE" }
            .map { TransactionSplit(it.id, it.id, it.category, it.bucket, it.amountMinor) },
        emptyList(),
        accountEntries =
            records.map {
                AccountEntry(
                    it.id,
                    it.id,
                    if (it.id == "dining") "wallet"
                    else if (it.id == "groceries") "cash" else "bank",
                    -it.amountMinor,
                )
            },
    )
}

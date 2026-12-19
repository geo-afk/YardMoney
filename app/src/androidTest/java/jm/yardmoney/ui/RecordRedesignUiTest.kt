package jm.yardmoney.ui

import android.content.Context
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
import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.*
import org.junit.Assert.*

/**
 * The redesigned Record sheet and record forms, drawn in the test host only. Appearance
 * preferences are saved and restored; the ledger is never opened.
 */
class RecordRedesignUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 10, 16)
    private val prefs
        get() =
            InstrumentationRegistry.getInstrumentation()
                .targetContext
                .getSharedPreferences("appearance", Context.MODE_PRIVATE)

    private var original: Map<String, *> = emptyMap<String, Any>()

    @Before
    fun savePreferences() {
        original = prefs.all
    }

    @After
    fun restorePreferences() {
        val edit = prefs.edit().clear()
        original.forEach { (key, value) ->
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
            }
        }
        edit.commit()
    }

    private fun fixture(): FinanceSnapshot {
        val base = homeFixture()
        val card = AccountBalance(Account("card", "Scotia Visa", "CREDIT_CARD", 0, false), -3_820_000)
        val pardna =
            AccountBalance(Account("pardna", "Church pardna", "PARDNA", 0, false), 3_850_000)
        return base.copy(
            ledger = base.ledger.copy(accounts = base.ledger.accounts + card + pardna),
            accountTypes =
                AccountTypeState(
                    credit = listOf(CreditAccount("card", "Scotia", 15_000_000, 28, 20, 2400, 500, 100_000)),
                    pardnas =
                        listOf(
                            PardnaAccount(
                                "pardna",
                                "Miss Pearl",
                                550_000,
                                "WEEKLY",
                                1,
                                "2026-09-05",
                                12,
                                1,
                                "9",
                                false,
                                "",
                            )
                        ),
                ),
        )
    }

    private fun theme(mode: String) {
        prefs.edit().putString("theme", mode).putBoolean("dynamic", false).commit()
    }

    private fun shell(command: String) =
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
        }

    /**
     * Saves the screen where it outlives the test app: Gradle removes the test host (and its own
     * files) after the run, so the capture goes to the shell's folder for `adb pull`.
     */
    private fun screenshot(name: String) {
        compose.waitForIdle()
        shell("mkdir -p /data/local/tmp/yardmoney-ui-redesign")
        shell("screencap -p /data/local/tmp/yardmoney-ui-redesign/$name.png")
    }

    private fun showSheet(scope: String?, opened: (String) -> Unit = {}, switched: (String?) -> Unit = {}) {
        compose.setContent {
            YardTheme {
                HomeDesignTheme {
                    Surface(Modifier.fillMaxSize()) {
                        var current by remember { mutableStateOf(scope) }
                        RecordSheet(
                            fixture(),
                            current,
                            today,
                            close = {},
                            switchAccount = {
                                current = it
                                switched(it)
                            },
                            open = opened,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun bankAccountSheetShowsTheAccountAndOffersAnExpenseFirst() {
        theme("Light")
        var route = ""
        showSheet("bank", { route = it })
        compose.onNodeWithTag("record-account-card").assertIsDisplayed()
        compose.onNodeWithText("Current account").assertIsDisplayed()
        compose.onNodeWithText("Balance").assertIsDisplayed()
        screenshot("record-bank-Light")
        // The same sheet follows a change of Appearance at once.
        compose.runOnIdle { theme("Dark") }
        compose.waitForIdle()
        screenshot("record-bank-Dark")
        compose.onNodeWithTag("record-suggested").assertIsDisplayed()
        compose.onNodeWithTag("record-choice Income").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Money in and moving").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("record-suggested").performScrollTo().performClick()
        assertEquals("record:EXPENSE", route)
    }

    @Test
    fun cardSheetSaysWhatIsOwedAndOffersToPayIt() {
        theme("Dark")
        var route = ""
        showSheet("card", { route = it })
        compose.onNodeWithText("You owe").assertIsDisplayed()
        compose.onNodeWithText("24% a year").assertIsDisplayed()
        compose.onNodeWithText("Pay the card").assertIsDisplayed()
        screenshot("record-card-Dark")
        compose.onNodeWithTag("record-suggested").performClick()
        assertEquals("payLiability:card", route)
        compose.onNodeWithText("On the card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun pardnaSheetShowsTheRoundsAndTheThrow() {
        theme("Dark")
        showSheet("pardna")
        compose.onNodeWithText("Thrown so far").assertIsDisplayed()
        compose.onNode(hasText("your draw is round 9", substring = true)).assertIsDisplayed()
        compose.onNode(hasText("Throw J$", substring = true)).assertIsDisplayed()
        screenshot("record-pardna-Dark")
    }

    @Test
    fun switchingAccountFromTheSheetChangesWhatItShows() {
        theme("Light")
        var switched: String? = "unset"
        showSheet(null, switched = { switched = it })
        compose.onNodeWithText("All accounts").assertIsDisplayed()
        compose.onNodeWithText("Switch account").performClick()
        compose.onNodeWithText("Scotia Visa").performClick()
        compose.runOnIdle { assertEquals("card", switched) }
        compose.onNodeWithText("You owe").assertIsDisplayed()
    }

    @Test
    fun expenseFormPiecesReadAsOneRecord() {
        run {
            theme("Light")
            var amount by mutableStateOf("")
            var date by mutableStateOf(today.toString())
            var bucket by mutableStateOf("NEEDS")
            compose.setContent {
                YardTheme {
                    HomeDesignTheme {
                        Surface(Modifier.fillMaxSize()) {
                            Column(
                                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                RecordAmountHeader(
                                    "EXPENSE",
                                    "Expense",
                                    "NCB Chequing",
                                    "CURRENT",
                                    amount,
                                    "J$4,850 safe to spend today",
                                ) {
                                    amount = it
                                }
                                BudgetGroupButtons(bucket) { bucket = it }
                                DateDropdown("Date (YYYY-MM-DD)", date) { date = it }
                                afterThisLine(fixture(), today, "EXPENSE", amount, "bank", "", bucket)
                                    ?.let { Text(it) }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("How much did you spend?").assertIsDisplayed()
            compose.onNode(hasSetTextAction() and hasContentDescription("Amount")).performTextInput("1650")
            compose.onNodeWithTag("bucket WANTS").performClick()
            compose.runOnIdle { assertEquals("WANTS", bucket) }
            compose.onNodeWithText("Yesterday").performScrollTo().performClick()
            // The chips count from the real day, as the form does.
            val now = jamaicaToday()
            compose.runOnIdle { assertEquals(now.minusDays(1).toString(), date) }
            compose.onNodeWithText("Today").performClick()
            compose.runOnIdle { assertEquals(now.toString(), date) }
            compose.onNode(hasText("Current account J$", substring = true)).assertExists()
            screenshot("expense-form-Light")
            compose.runOnIdle { theme("Dark") }
            compose.waitForIdle()
            screenshot("expense-form-Dark")
        }
    }

    @Test
    fun homeDigestInLightAndDark() {
        theme("Light")
        compose.setContent {
            YardTheme {
                HomeDesignTheme {
                    Scaffold(
                        topBar = { HomeHeader(fixture().ledger.accounts, null, false, {}, {}) },
                        bottomBar = { MoneyNavigation("Home", {}, tabs = defaultNavigationTabs) },
                    ) { inset ->
                        Box(Modifier.padding(inset)) { DashboardPage(fixture(), today, null) {} }
                    }
                }
            }
        }
        compose.onNodeWithText("Safe to spend today").assertIsDisplayed()
        compose.onNodeWithTag("Home stat Bills due").assertIsDisplayed()
        screenshot("home-Light")
        compose.runOnIdle { theme("Dark") }
        compose.waitForIdle()
        screenshot("home-Dark")
        compose.onNodeWithText("Budget").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Latest").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun appearancePreviewFollowsTheChosenTheme() {
        theme("Light")
        compose.setContent { YardTheme { Surface { Column { AppearancePreview() } } } }
        compose.onNodeWithTag("appearance-preview").assertIsDisplayed()
        for (mode in listOf("Dark", "YardMoney Classic", "Nord")) {
            compose.runOnIdle { theme(mode) }
            compose.waitForIdle()
            compose.onNodeWithTag("appearance-preview").assertIsDisplayed()
        }
    }
}


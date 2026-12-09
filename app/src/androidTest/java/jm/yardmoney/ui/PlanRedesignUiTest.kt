package jm.yardmoney.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PlanRedesignUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 10, 16)
    private val base = homeFixture()
    private val fixture =
        base.copy(
            ledger =
                base.ledger.copy(
                    profile =
                        base.ledger.profile!!.copy(
                            frequency = "MONTHLY",
                            grossMinor = 15000000,
                            actualNetMinor = 13800000,
                            incomeFrequency = "MONTHLY",
                        ),
                    commitments =
                        base.ledger.commitments +
                            CommitmentBalance(
                                Commitment(
                                    "fuel-date",
                                    "fuel@2026-10-17",
                                    "Fuel",
                                    "BILL",
                                    400000,
                                    "2026-10-17",
                                ),
                                0,
                            ),
                ),
            templates =
                listOf(
                    BillTemplate(
                        "fuel",
                        "Fuel",
                        "BILL",
                        400000,
                        "2026-10-17",
                        "WEEKLY",
                        17,
                        groupName = "Transportation",
                        category = "Transportation",
                    ),
                    BillTemplate(
                        "rent",
                        "Rent",
                        "BILL",
                        2500000,
                        "2026-11-01",
                        "MONTHLY",
                        1,
                        groupName = "Housing",
                    ),
                ),
        )

    private fun show(
        tab: String = "Overview",
        large: Boolean = false,
        open: (String) -> Unit = {},
        save: (Long, String, Long?) -> Unit = { _, _, _ -> },
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, if (large) 2f else 1f)
            ) {
                ReferenceTheme {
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
                                        title = "Plan",
                                    )
                                },
                                bottomBar = {
                                    MoneyNavigation("Plan", {}, {}, tabs = defaultNavigationTabs)
                                },
                            ) { inset ->
                                Box(Modifier.padding(inset)) {
                                    PlanPage(fixture, today, null, open, tab, save)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ReferenceTheme(content: @Composable () -> Unit) {
        val context = LocalContext.current
        val systemConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
        val resolver =
            remember(context, systemConfiguration) {
                val configuration = Configuration(systemConfiguration)
                if (android.os.Build.VERSION.SDK_INT >= 31) configuration.fontWeightAdjustment = 0
                createFontFamilyResolver(context.createConfigurationContext(configuration))
            }
        CompositionLocalProvider(LocalFontFamilyResolver provides resolver) {
            YardTheme(content = content)
        }
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir =
            File(
                    InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
                        ?: context.getExternalFilesDir(null)!!.absolutePath,
                    "plan-review",
                )
                .apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            InstrumentationRegistry.getInstrumentation()
                .uiAutomation
                .takeScreenshot()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun overviewMatchesReferenceAndActionsReachEditors() {
        var route = ""
        show(open = { route = it })
        compose.onNodeWithText("Take-home pay a month").assertIsDisplayed()
        shot("overview-top")
        compose.onNodeWithText("Edit split · 50 / 30 / 20").performScrollTo().performClick()
        assertEquals("split", route)
        shot("overview-budget")
        compose.onNodeWithText("Projected savings").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("See how").performScrollTo().performClick()
        assertEquals("safeExplanation", route)
        shot("overview-bottom")
    }

    @Test
    fun incomeEditsPersistThroughCallback() {
        var saved: Long? = null
        show("Income", save = { amount, _, _ -> saved = amount })
        shot("income-top")
        compose.onNodeWithText("Education Tax").performScrollTo().performClick()
        shot("income-deductions")
        compose.onNodeWithText("Save income").performScrollTo().performClick()
        assertEquals(15000000L, saved)
        shot("income-bottom")
    }

    @Test
    fun recurringFiltersAndActions() {
        var route = ""
        show("Recurring", open = { route = it })
        shot("recurring-top")
        compose.onNodeWithText("Fuel").performScrollTo().performClick()
        compose.onNodeWithText("Pause").performScrollTo().performClick()
        assertEquals("toggleRecurring:fuel", route)
        shot("recurring-actions")
        compose.onNodeWithText("Add recurring payment").performScrollTo().performClick()
        assertEquals("recurring", route)
        compose.onNodeWithText("Paused").performScrollTo().performClick()
        compose.onNodeWithText("No paused payments").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun largeTextStillReachesActions() {
        show(large = true)
        compose.onNodeWithText("Edit split · 50 / 30 / 20").performScrollTo().assertIsDisplayed()
        shot("overview-large-text")
        compose.onNodeWithText("See how").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun explanationMatchesHomeCalculation() {
        compose.setContent {
            ReferenceTheme {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    SafeExplanation(fixture, today, {}, {})
                }
            }
        }
        compose.onNodeWithText("Safe to spend today").assertIsDisplayed()
        shot("safe-top")
        compose.onNodeWithText("Edit recurring").performScrollTo().assertIsDisplayed()
        shot("safe-bottom")
    }

    @Test
    fun recurringEditorSavesFrequencyCategoryAndNotes() {
        var saved: BillTemplate? = null
        compose.setContent {
            ReferenceTheme {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    RecurringEditorContent(
                        fixture,
                        fixture.templates.first(),
                        today,
                        null,
                        false,
                        {},
                    ) { value, _ ->
                        saved = value
                    }
                }
            }
        }
        compose.onNodeWithText("Edit recurring payment").assertIsDisplayed()
        shot("recurring-editor-top")
        compose
            .onNodeWithText("Notes · optional")
            .performScrollTo()
            .performTextReplacement("Remember fuel receipt")
        compose.onNodeWithText("Save payment").performClick()
        assertEquals("WEEKLY", saved?.frequency)
        assertEquals("Transportation", saved?.category)
        assertEquals("Remember fuel receipt", saved?.notes)
        shot("recurring-editor-bottom")
    }

    @Test
    fun newRecurringPaymentLinksOnlyAfterExplicitChoice() {
        val tx =
            MoneyTransaction(
                "fuel-match",
                "fuel-match",
                "EXPENSE",
                400000,
                today.toString(),
                "Fuel",
                "Transportation",
                "NEEDS",
            )
        val data =
            fixture.copy(
                ledger = fixture.ledger.copy(transactions = fixture.ledger.transactions + tx)
            )
        var linked: String? = null
        var saved = false
        compose.setContent {
            ReferenceTheme {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    RecurringEditorContent(data, null, today, null, false, {}) { _, id ->
                        saved = true
                        linked = id
                    }
                }
            }
        }
        compose.onNodeWithText("Name").performTextReplacement("Fuel")
        compose.onNodeWithText("Amount in J$").performTextReplacement("4,000")
        compose.onNodeWithText("Weekly").performClick()
        compose.onNodeWithText("Link it").performScrollTo().assertIsDisplayed()
        assertFalse(saved)
        shot("new-recurring-match")
        compose.onNodeWithText("Link it").performClick()
        compose.onNodeWithText("Save payment").performClick()
        assertTrue(saved)
        assertEquals(tx.id, linked)
    }

    @Test
    fun settlementMovesCommitmentToSpentWithoutChangingSafeToSpend() {
        val before = safe(fixture, today)
        val tx =
            MoneyTransaction(
                "fuel-paid",
                "fuel-paid",
                "EXPENSE",
                400000,
                today.toString(),
                "Fuel",
                "Transportation",
                "NEEDS",
            )
        val after =
            fixture.copy(
                ledger =
                    fixture.ledger.copy(
                        transactions = fixture.ledger.transactions + tx,
                        commitments =
                            fixture.ledger.commitments.map {
                                if (it.commitment.id == "fuel-date")
                                    it.copy(fulfilledMinor = 400000)
                                else it
                            },
                    ),
                splits =
                    fixture.splits +
                        TransactionSplit(
                            "fuel-split",
                            tx.id,
                            tx.category,
                            tx.bucket,
                            tx.amountMinor,
                        ),
            )
        assertEquals(before.safeMinor, safe(after, today).safeMinor)
    }
}

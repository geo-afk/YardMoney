package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import jm.yardmoney.core.Money
import jm.yardmoney.core.RepeatExpense
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class QuickAddInteractionTest {
    @get:Rule val compose = createComposeRule()
    private var edits = 0
    private var saves = 0
    private val actions = mutableListOf<QuickAddAction>()
    private val repeated = mutableListOf<Boolean>()
    private var busy by mutableStateOf(false)
    private var draft by mutableStateOf(QuickAddDraft())
    private val repeat =
        RepeatExpense("Bus", 60000, "Transport", "NEEDS", "cash", LocalDate.of(2026, 10, 6))

    private fun render() {
        compose.setContent {
            YardTheme {
                Surface {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        QuickAddContent(
                            "",
                            draft,
                            listOf(IdentityOption("cash", "Cash")),
                            listOf(IdentityOption("Transport", "Transport")),
                            listOf(repeat),
                            emptyList(),
                            busy,
                            true,
                            {},
                            { draft = it },
                            { _, editing -> repeated += editing },
                            { saves++ },
                            { actions += it },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun smartLineHelpOpensWithoutDuplicatingFields() {
        render()
        compose
            .onNodeWithContentDescription(
                "Information: Try taxi 600 cash yesterday. The line fills the fields below. Nothing is saved until you confirm."
            )
            .performClick()
        compose.onNodeWithText("Smart line").assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithText("More details").assertDoesNotExist()
    }

    @Test
    fun everyActionIconAndLabelDispatchesExactlyItsOwnAction() {
        render()
        for ((label, expected) in
            listOf(
                "Income" to QuickAddAction.INCOME,
                "Transfer" to QuickAddAction.TRANSFER,
                "Scan receipt" to QuickAddAction.SCAN,
                "Paste alert text" to QuickAddAction.PASTE,
            )) {
            compose.onNodeWithText(label).performScrollTo().performTouchInput { click() }
            assertEquals(listOf(expected), actions)
            actions.clear()
            compose
                .onNodeWithTag("Quick Add ${expected.name} icon", useUnmergedTree = true)
                .performTouchInput { click() }
            assertEquals(listOf(expected), actions)
            actions.clear()
            assertEquals(0, edits)
            assertEquals(0, saves)
        }
        compose.onNodeWithText("More details").assertDoesNotExist()
        compose.onNodeWithText("Save expense").performScrollTo().performClick()
        assertEquals(1, saves)
        assertEquals(0, edits)
    }

    @Test
    fun repeatTapPrefillsWithoutOpeningAnotherEditor() {
        render()
        compose.onNodeWithText("Bus · " + Money.format(60000)).performScrollTo().performClick()
        assertEquals(listOf(false), repeated)
        assertEquals(0, saves)
        assertTrue(actions.isEmpty())
    }

    @Test
    fun editingFieldsDoesNotNavigateAndBusyDisablesActions() {
        draft = QuickAddDraft(date = "2026-10-06")
        render()
        compose.onNodeWithText("Amount").performScrollTo().performTextInput("42.50")
        compose.onNodeWithText("Optional fields").performScrollTo().performClick()
        compose.onNodeWithText("Description").performScrollTo().performTextInput("Lunch")
        compose.onNodeWithContentDescription("Open date selector").performScrollTo().performClick()
        compose.onNodeWithText("Use this date").performClick()
        assertEquals("2026-10-06", draft.date)
        compose.onNodeWithText("Account").performScrollTo().performClick()
        compose.onNodeWithText("Cash").performClick()
        compose.onNodeWithText("Category").performScrollTo().performClick()
        compose.onNodeWithText("Transport").performClick()
        compose.onNodeWithText("Budget group").performScrollTo().performClick()
        compose.onNodeWithText("Wants").performClick()
        assertEquals("cash", draft.accountId)
        assertEquals("Transport", draft.category)
        assertEquals("WANTS", draft.bucket)
        assertEquals("42.50", draft.amount)
        assertEquals("Lunch", draft.description)
        assertEquals(0, edits)
        assertTrue(actions.isEmpty())
        compose.runOnIdle { busy = true }
        for (label in
            listOf(
                "Income",
                "Transfer",
                "Scan receipt",
                "Paste alert text",
                "Save expense",
            )) {
            compose.onNodeWithText(label).performScrollTo().assertIsNotEnabled()
        }
    }
}

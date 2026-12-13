package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MoneyNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun allDestinationsRemainReachableAndSelectionIsAccessible() {
        var selected by mutableStateOf("Home")
        compose.setContent {
            YardTheme {
                Box(Modifier.width(360.dp)) {
                    MoneyNavigation(
                        selected,
                        { selected = it },
                        tabs = listOf("Home", "Activity", "Plan", "Shop", "More"),
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Home").assertIsSelected()
        listOf("Activity", "Plan", "Shop", "More", "Home").forEach {
            compose
                .onNodeWithContentDescription(it)
                .assertIsDisplayed() // the bar never scrolls
                .performClick()
                .assertIsSelected()
            assertEquals(it, selected)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theBarHoldsOnlyDestinationsAndEveryTabHasAnEqualTarget() {
        lateinit var inputMode: InputModeManager
        var selected by mutableStateOf("Home")
        compose.setContent {
            inputMode = LocalInputModeManager.current
            YardTheme {
                Box(Modifier.width(360.dp)) {
                    MoneyNavigation(selected, { selected = it }, tabs = defaultNavigationTabs)
                }
            }
        }
        // Quick add is on Home's actions, not in the bar, so the bar is destinations only.
        compose.onNodeWithContentDescription("Quick Add").assertDoesNotExist()
        compose.onNodeWithTag("Navigation Quick Add icon", useUnmergedTree = true)
            .assertDoesNotExist()
        // Every tab is the same size, so none is easier to hit than another.
        val plan = compose.onNodeWithContentDescription("Plan").getUnclippedBoundsInRoot()
        defaultNavigationTabs.forEach { label ->
            val node = compose.onNodeWithContentDescription(label)
            node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            val bounds = node.getUnclippedBoundsInRoot()
            assertEquals((plan.right - plan.left).value, (bounds.right - bounds.left).value, .1f)
            assertEquals((plan.bottom - plan.top).value, (bounds.bottom - bounds.top).value, .1f)
        }
        compose.onNodeWithContentDescription("Shop").performClick()
        compose.runOnIdle { assertEquals("Shop", selected) }
        // Tabs accept keyboard focus in keyboard mode, matching a connected keyboard.
        compose.runOnIdle { assertTrue(inputMode.requestInputMode(InputMode.Keyboard)) }
        try {
            val home = compose.onNodeWithContentDescription("Home")
            home.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
            home.assertIsFocused()
            home.performKeyInput { pressKey(Key.Enter) }
            compose.runOnIdle { assertEquals("Home", selected) }
        } finally {
            compose.runOnIdle { inputMode.requestInputMode(InputMode.Touch) }
        }
    }

    @Test
    fun smallPhoneAtDoubleFontScaleKeepsEveryTargetVisible() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                YardTheme { Box(Modifier.width(320.dp)) { MoneyNavigation("Plan", {}) } }
            }
        }
        defaultNavigationTabs.forEach {
            compose
                .onNodeWithContentDescription(it)
                .assertIsDisplayed() // the bar never scrolls
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
            compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun quickAddRoutesIncomeExpenseTransferAndReceiptSeparately() {
        var visible by mutableStateOf(true)
        var action = ""
        compose.setContent {
            YardTheme {
                if (visible)
                    StagedEditSheet("Quick Add", "", false, false, { visible = false }) {
                        QuickAddContent(
                            "",
                            QuickAddDraft(),
                            emptyList(),
                            emptyList(),
                            emptyList(),
                            emptyList(),
                            false,
                            false,
                            onLine = {},
                            onDraft = {},
                            onRepeat = { _, _ -> },
                            onSave = {},
                            onAction = {
                                action = it.name
                                visible = false
                            },
                        )
                    }
            }
        }
        listOf(
                "Income" to "INCOME",
                "Transfer" to "TRANSFER",
                "Scan receipt" to "SCAN",
                "Paste alert text" to "PASTE",
            )
            .forEach { (label, route) ->
                compose.runOnIdle { visible = true }
                compose.onNodeWithText(label).performScrollTo().performClick()
                compose.runOnIdle { assertEquals(route, action) }
            }
    }
}

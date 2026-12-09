package jm.yardmoney.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RecurringPaymentControlsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun dueTimeCanBeChangedAndCancelPreservesSelection() {
        var selected = "09:00"
        compose.setContent {
            var time by remember { mutableStateOf(selected) }
            YardTheme {
                Column {
                    DueTimePicker(time) {
                        time = it
                        selected = it
                    }
                }
            }
        }
        compose.onNodeWithText("Due time · 09:00").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("15")
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("45")
        compose.onNodeWithText("Set time").performClick()
        compose.onNodeWithText("Due time · 15:45").assertIsDisplayed()
        compose.runOnIdle { assertEquals("15:45", selected) }
        compose.onNodeWithText("Due time · 15:45").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("18")
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals("15:45", selected) }
    }
}

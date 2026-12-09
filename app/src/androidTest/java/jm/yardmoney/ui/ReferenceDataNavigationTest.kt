package jm.yardmoney.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import jm.yardmoney.AppModel
import jm.yardmoney.core.SafeToSpend
import jm.yardmoney.data.*
import org.junit.Rule
import org.junit.Test

class ReferenceDataNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shopGuideLoadsThroughTheRealViewModelAndAddsToTheDraft() {
        val data =
            FinanceSnapshot(
                LedgerState(null, emptyList(), emptyList(), emptyList(), emptyList()),
                ReceiptState(emptyList(), emptyList(), emptyList()),
                ShoppingState(emptyList(), emptyList()),
                emptyList(),
                emptyList(),
            )
        compose.setContent {
            val model: AppModel = viewModel()
            YardTheme {
                Surface {
                    ShoppingPage(
                        model,
                        data,
                        SafeToSpend(100000, 0, 100000, 14, 7142),
                        false,
                        remember { SnackbarHostState() },
                    )
                }
            }
        }
        compose.onNodeWithText("Price guide & barcode lookup").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose
                .onAllNodesWithText("30 observations · 0 imported")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose
            .onNodeWithText("Search product, brand, store or area")
            .performScrollTo()
            .performTextInput("WATA")
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Compare store prices"))
        compose.onNodeWithText("Compare store prices").performClick()
        compose
            .onAllNodesWithText("Start list with this estimate")[0]
            .performScrollTo()
            .performClick()
        compose.onNodeWithText("Save shopping list").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Browse price guide & barcodes").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Back to shopping").performClick()
        compose.onNodeWithText("Save shopping list").performScrollTo().assertIsEnabled()
    }
}

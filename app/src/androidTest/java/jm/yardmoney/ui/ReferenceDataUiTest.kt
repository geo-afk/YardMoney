package jm.yardmoney.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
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
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReferenceDataUiTest {
    @get:Rule val compose = createComposeRule()
    private val price =
        ReferencePrice(
            "Tuna",
            "Brand",
            "142g",
            "Store A",
            "Liguanea",
            "2026-09-03",
            19652,
            "CAC",
            "https://cac.gov.jm/survey",
        )
    private var added: ShoppingItem? = null
    private var imported = false
    private var manual = false
    private var requested = false
    private var scanRequested = false
    private var manualBarcode = mutableStateOf(false)
    private var barcode = mutableStateOf("")

    private fun show(
        state: ReferenceDataState = ReferenceDataState(library = PriceLibrary(listOf(price), 0)),
        large: Boolean = false,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, if (large) 2f else 1f)
            ) {
                Box(Modifier.width(if (large) 320.dp else 390.dp)) {
                    YardTheme {
                        Surface(Modifier.fillMaxSize()) {
                            ReferenceDataContent(
                                state,
                                barcode.value,
                                { barcode.value = it },
                                { requested = true },
                                {},
                                { added = it },
                                { manual = true },
                                false,
                                {},
                                {},
                                { imported = true },
                                {},
                                {},
                                {},
                                LocalDate.of(2026, 10, 17),
                                showManualBarcode = manualBarcode.value,
                                enterBarcode = { manualBarcode.value = true },
                                scan = { scanRequested = true },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun storeComparisonPreservesDateSourceAndChosenEstimate() {
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Compare store prices"))
        compose.onNodeWithText("Compare store prices").performClick()
        compose
            .onNodeWithText("CAC · observed Sep 3, 2026 · over 30 days old")
            .performScrollTo()
            .assertIsDisplayed()
        shot("store-comparison")
        compose.onNodeWithText("Start list with this estimate").performScrollTo().performClick()
        assertEquals(19652L, added!!.manualPriceMinor)
        assertTrue(added!!.note.contains("Store A"))
    }

    @Test
    fun barcodeRequiresExplicitLookupAndManualEntryRemainsAvailable() {
        show()
        compose.onNodeWithText("Barcode").performClick()
        compose.onNodeWithText("Product barcode").assertDoesNotExist()
        compose.onNodeWithText("Scan barcode").performScrollTo().performClick()
        assertTrue(scanRequested)
        compose.onNodeWithText("Enter barcode instead").performScrollTo().performClick()
        compose
            .onNodeWithText("Product barcode")
            .performScrollTo()
            .performTextInput("3017620422003")
        assertFalse(requested)
        compose.onNodeWithText("Look up barcode").performScrollTo().performClick()
        assertTrue(requested)
        compose.onNodeWithText("Enter item manually").performScrollTo().performClick()
        assertTrue(manual)
    }

    @Test
    fun productWithoutPriceCanBeAddedAndHasCacheProvenance() {
        show(
            ReferenceDataState(
                library = PriceLibrary(emptyList(), 0),
                lookup =
                    ProductLookup(
                        BarcodeProduct(
                            "3017620422003",
                            "Spread",
                            "Brand",
                            "400g",
                            "2026-10-17T12:00:00Z",
                        ),
                        true,
                    ),
            )
        )
        compose.onNodeWithText("Barcode").performClick()
        compose
            .onNodeWithText("Saved on this device · Oct 17, 2026")
            .performScrollTo()
            .assertIsDisplayed()
        shot("barcode-result")
        compose.onNodeWithText("Start list with this product").performScrollTo().performClick()
        assertNull(added!!.manualPriceMinor)
        assertTrue(added!!.name.contains("400g"))
    }

    @Test
    fun importPreviewNeedsConfirmation() {
        show(ReferenceDataState(library = PriceLibrary(emptyList(), 0), preview = listOf(price)))
        compose.onNodeWithText("Import these prices?").assertIsDisplayed()
        assertFalse(imported)
        compose.onNodeWithText("Import prices").performClick()
        assertTrue(imported)
    }

    @Test
    fun importConfirmationRemainsReachableWithLargeText() {
        show(
            ReferenceDataState(library = PriceLibrary(emptyList(), 0), preview = listOf(price)),
            large = true,
        )
        compose.onNodeWithText("Import prices").assertIsDisplayed().performClick()
        assertTrue(imported)
    }

    @Test
    fun guideSupportsNarrowScreensAndLargeText() {
        show(large = true)
        compose.onNodeWithText("Save CSV template").performScrollTo().assertIsDisplayed()
        shot("price-guide-large-text")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Compare store prices"))
        compose.onNodeWithText("Compare store prices").performClick()
        compose
            .onNodeWithText("Start list with this estimate")
            .performScrollTo()
            .assertIsDisplayed()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val directory =
            File(
                    InstrumentationRegistry.getInstrumentation()
                        .targetContext
                        .getExternalFilesDir(null),
                    "reference-review",
                )
                .apply { mkdirs() }
        File(directory, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

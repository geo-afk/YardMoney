package jm.yardmoney.data

import jm.yardmoney.core.ReferencePrice
import jm.yardmoney.ui.barcodeShoppingItem
import jm.yardmoney.ui.referenceShoppingItem
import org.junit.Assert.*
import org.junit.Test

class BarcodeProductTest {
    private val barcode = "3017620422003"
    private val date = "2026-10-17T12:00:00Z"

    @Test
    fun missingProductNameDoesNotInventAnItem() {
        assertNull(
            parseBarcodeProduct(
                """{"status":"failure","result":{"id":"product_not_found"}}""",
                barcode,
                date,
            )
        )
        assertNull(
            parseBarcodeProduct(
                """{"product":{"code":"$barcode","brands":"Brand"}}""",
                barcode,
                date,
            )
        )
    }

    @Test
    fun productFieldsProduceAnUnpricedItemWithSourceAndPackage() {
        val product =
            parseBarcodeProduct(
                """{"product":{"code":"$barcode","product_name":"Spread","brands":"Brand","quantity":"400g"}}""",
                barcode,
                date,
            )!!
        val item = barcodeShoppingItem(product)
        assertEquals("Brand · Spread · 400g", item.name)
        assertNull(item.manualPriceMinor)
        assertNull(item.productKey)
        assertTrue(item.note.contains("Open Food Facts"))
        assertTrue(item.note.contains(barcode))
        assertTrue(item.note.contains("2026-10-17"))
    }

    @Test
    fun mismatchedBarcodesAreRejectedButNormalizedUpcIsAccepted() {
        assertThrows(IllegalArgumentException::class.java) {
            parseBarcodeProduct(
                """{"product":{"code":"96385074","product_name":"Other"}}""",
                barcode,
                date,
            )
        }
        assertNotNull(
            parseBarcodeProduct(
                """{"product":{"code":"0012345678905","product_name":"Milk"}}""",
                "012345678905",
                date,
            )
        )
    }

    @Test
    fun surveySelectionCopiesPriceAndProvenanceWithoutClaimingAReceipt() {
        val item =
            referenceShoppingItem(
                ReferencePrice(
                    "Tuna",
                    "Brand",
                    "142g",
                    "Store",
                    "Area",
                    "2026-09-03",
                    19652,
                    "CAC",
                    "https://cac.gov.jm/survey",
                )
            )
        assertEquals(19652L, item.manualPriceMinor)
        assertFalse(item.checked)
        assertNull(item.productKey)
        assertTrue(item.note.contains("Estimate"))
        assertTrue(item.note.contains("2026-09-03"))
        assertTrue(item.note.contains("142g"))
    }
}

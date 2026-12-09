package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ReferencePricesTest {
    private val today = LocalDate.of(2026, 10, 17)
    private val price =
        ReferencePrice(
            "Tuna, flaked",
            "BRUNSWICK",
            "142g",
            "Store A",
            "Liguanea",
            "2026-09-03",
            19652,
            "CAC",
            "https://cac.gov.jm/survey",
        )

    @Test
    fun csvRoundTripPreservesExactCentsAndQuotedFields() {
        assertEquals(
            listOf(price),
            ReferencePrices.read(ReferencePrices.write(listOf(price)).reader(), today),
        )
    }

    @Test
    fun differentBrandsPacksVariantsAndBranchesDoNotCollapse() {
        val rows =
            listOf(
                price,
                price.copy(brand = "Other"),
                price.copy(packSize = "400g"),
                price.copy(product = "Tuna in water"),
                price.copy(area = "Portmore"),
            )
        assertEquals(5, ReferencePrices.merge(emptyList(), rows).size)
        assertEquals(4, rows.map { it.productKey }.distinct().size)
        assertNotEquals(
            price.copy(product = "Fish|Brand", brand = "A").productKey,
            price.copy(product = "Fish", brand = "Brand|A").productKey,
        )
    }

    @Test
    fun reimportReplacesOnlyTheSameObservationAndKeepsDatedHistory() {
        val newPrice = price.copy(priceMinor = 21000)
        val newerDate = price.copy(observedDate = "2026-10-01")
        val merged = ReferencePrices.merge(listOf(price), listOf(newPrice, newerDate))
        assertEquals(listOf(newPrice, newerDate), merged)
    }

    @Test
    fun oldObservationsAreExplicitAfterThirtyDays() {
        assertTrue(price.isOld(today))
        assertFalse(price.copy(observedDate = today.minusDays(30).toString()).isOld(today))
        assertTrue(price.copy(observedDate = today.minusDays(31).toString()).isOld(today))
    }

    @Test
    fun invalidDatesAmountsCurrencyAndUnsafeSourcesAreRejectedBeforeImport() {
        val valid = ReferencePrices.write(listOf(price))
        listOf(
                valid.replace("2026-09-03", "2026-10-18"),
                valid.replace("2026-09-03", "2026-02-30"),
                valid.replace("196.52", "196.525"),
                valid.replace("196.52", "-196.52"),
                valid.replace("\"JMD\"", "\"USD\""),
                valid.replace("https://cac.gov.jm/survey", "javascript:alert(1)"),
                valid.replace(
                    "https://cac.gov.jm/survey",
                    "https://user:password@cac.gov.jm/survey",
                ),
                valid.replace("pack_size", "unknown_column"),
                ReferencePrices.write(listOf(price, price)),
            )
            .forEach { text ->
                assertThrows(IllegalArgumentException::class.java) {
                    ReferencePrices.read(text.reader(), today)
                }
            }
    }

    @Test
    fun validBarcodesKeepLeadingZerosAndIncorrectCheckDigitsAreRejected() {
        listOf("3017620422003", "012345678905", "96385074", "03017620422003").forEach {
            assertEquals(it, validatedBarcode(it))
        }
        listOf("3017620422004", "123", "01234567890X", "https://evil.example").forEach {
            assertThrows(IllegalArgumentException::class.java) { validatedBarcode(it) }
        }
    }

    @Test
    fun oversizedInputsAndEmptyTemplatesCannotBeImported() {
        assertThrows(IllegalArgumentException::class.java) {
            ReferencePrices.read("x".repeat(ReferencePrices.MAX_BYTES + 1).reader(), today)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReferencePrices.read(ReferencePrices.write(emptyList()).reader(), today)
        }
    }
}

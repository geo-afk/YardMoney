package jm.yardmoney.core

import org.junit.Assert.*
import org.junit.Test

/**
 * Layouts beyond the plain name-then-price receipt: voided lines, per-item discounts, goods sold by
 * weight, prices in a column that is not the last one, and the wordings different tills use for the
 * same figure. Every case here is one a reviewer still has to confirm; none of it posts anything.
 */
class ReceiptLayoutsTest {
    @Test
    fun aVoidedLineTakesAwayThePurchaseAboveIt() {
        val r =
            ReceiptParser.parse("SUPERMARKET\nRICE 250.00\nSOAP 100.00\nVOID SOAP\nTOTAL 250.00")
        assertEquals(1, r.lines.size)
        assertEquals("RICE", r.lines.single().name)
        assertEquals(25000L, r.totalMinor)
        // The reviewer is told, because a void is the kind of thing worth checking against the
        // photo.
        assertTrue(r.warnings.any { it.contains("voided", true) })
    }

    @Test
    fun aCancelledLineIsTreatedTheSameWay() {
        val r = ReceiptParser.parse("SHOP\nBREAD 300.00\nCANCELLED\nTOTAL 0.00")
        assertTrue(r.lines.isEmpty())
    }

    @Test
    fun aNegativeDiscountUnderAnItemComesOffThatItem() {
        val r = ReceiptParser.parse("PHARMACY\nSHAMPOO 500.00\nDISCOUNT -50.00\nTOTAL 450.00")
        assertEquals(1, r.lines.size)
        assertEquals(45000L, r.lines.single().totalMinor)
        // It belonged to the item, so it is not also a discount on the whole receipt.
        assertNull(r.discountMinor)
        assertTrue(
            ReceiptParser.reconciles(
                r.lines.mapNotNull { it.totalMinor },
                r.adjustmentMinor,
                r.totalMinor!!,
            )
        )
    }

    @Test
    fun aDiscountWrittenAsAPositiveStaysTheWholeReceiptsDiscount() {
        val r =
            ReceiptParser.parse(
                "WHOLESALE\nFLOUR 1000.00\nSUBTOTAL 1000.00\nDISCOUNT 100.00\nTOTAL 900.00"
            )
        assertEquals(100_000L, r.lines.single().totalMinor)
        assertEquals(100_00L, r.discountMinor)
    }

    @Test
    fun goodsSoldByWeightKeepTheirQuantityAndUnitPrice() {
        val r =
            ReceiptParser.parse("MARKET\nCHICKEN BACK\n0.750 kg @ 450.00/kg 337.50\nTOTAL 337.50")
        assertEquals(1, r.lines.size)
        val line = r.lines.single()
        assertEquals("CHICKEN BACK", line.name)
        assertEquals("0.750", line.quantity)
        assertTrue(line.quantitySpecified)
        assertEquals(45000L, line.unitPriceMinor)
        assertEquals(33750L, line.totalMinor)
    }

    @Test
    fun aWeightPrintedUnderAPricedItemDescribesThatItem() {
        val r = ReceiptParser.parse("MARKET\nSALT FISH 1200.00\n1.5 kg @ 800.00\nTOTAL 1200.00")
        assertEquals(1, r.lines.size)
        assertEquals("1.5", r.lines.single().quantity)
        assertEquals(120000L, r.lines.single().totalMinor)
    }

    @Test
    fun aPriceInANonFinalColumnIsReadFromItsColumn() {
        // The line's text ends with a quantity, so nothing at the end of it is a price. The row's
        // own cells still hold one.
        val raw =
            "SUPERMARKET\nRICE 2KG  480.00  1\nTOTAL 480.00\n\n" +
                "${ReceiptParser.COLUMNS}\nRICE 2KG\t480.00\t1"
        val r = ReceiptParser.parse(raw)
        assertEquals(1, r.lines.size)
        assertEquals(48000L, r.lines.single().totalMinor)
        assertTrue(r.lines.single().name.contains("RICE"))
        assertEquals(48000L, r.totalMinor)
    }

    @Test
    fun theColumnSectionNeverShowsUpAsItemsOfItsOwn() {
        val plain = ReceiptParser.parse("SHOP\nSOAP 100.00\nTOTAL 100.00")
        val withColumns =
            ReceiptParser.parse(
                "SHOP\nSOAP 100.00\nTOTAL 100.00\n\n${ReceiptParser.COLUMNS}\nSOAP\t100.00"
            )
        assertEquals(plain.lines.size, withColumns.lines.size)
        assertEquals(plain.totalMinor, withColumns.totalMinor)
    }

    @Test
    fun theWordingsDifferentTillsUseForTheTotalAllRead() {
        listOf(
                "AMT DUE 500.00",
                "AMOUNT DUE 500.00",
                "TOTAL PAYABLE 500.00",
                "TOTAL TO PAY 500.00",
                "NET TOTAL 500.00",
                "INVOICE TOTAL 500.00",
                "GRAND TOTAL 500.00",
                "BALANCE DUE 500.00",
            )
            .forEach { line ->
                val r = ReceiptParser.parse("SHOP\nSOAP 500.00\n$line")
                assertEquals("read $line", 50000L, r.totalMinor)
            }
    }

    @Test
    fun theWordingsDifferentTillsUseForTaxAllRead() {
        listOf("GCT 75.00", "G.C.T 75.00", "GENERAL CONSUMPTION TAX 75.00", "VAT 75.00").forEach {
            line ->
            val r = ReceiptParser.parse("SHOP\nSOAP 500.00\n$line\nTOTAL 575.00")
            assertEquals("read $line", 7500L, r.taxMinor)
        }
    }

    @Test
    fun aServiceChargeHoweverItIsAbbreviatedCountsAsTax() {
        listOf("SERVICE CHARGE 45.00", "SVC CHARGE 45.00", "S/CHARGE 45.00", "GRATUITY 45.00")
            .forEach { line ->
                val r = ReceiptParser.parse("RESTAURANT\nLUNCH 450.00\n$line\nTOTAL DUE 495.00")
                assertEquals("read $line", 4500L, r.taxMinor)
                assertEquals(49500L, r.totalMinor)
            }
    }

    @Test
    fun datesWrittenWithDotsOrAMonthNameFirstAreRead() {
        assertEquals(
            "2026-12-13",
            ReceiptParser.parse("SHOP\n13.12.2026\nSOAP 100.00\nTOTAL 100.00").date.toString(),
        )
        assertEquals(
            "2026-12-13",
            ReceiptParser.parse("SHOP\nDec 13, 2026\nSOAP 100.00\nTOTAL 100.00").date.toString(),
        )
        assertEquals(
            "2026-12-13",
            ReceiptParser.parse("SHOP\n13 December 2026\nSOAP 100.00\nTOTAL 100.00")
                .date
                .toString(),
        )
        // A year-first date is unambiguous and still reads the same way.
        assertEquals(
            "2026-12-13",
            ReceiptParser.parse("SHOP\n2026/12/13\nSOAP 100.00\nTOTAL 100.00").date.toString(),
        )
    }

    @Test
    fun theShopsNameComesFromTheHeaderNotFromABanner() {
        val r =
            ReceiptParser.parse(
                "RECEIPT\nHI LO FOOD STORES\n12 Hope Road\nTel 876-555-0100\nRICE 250.00\nTOTAL 250.00"
            )
        assertEquals("HI LO FOOD STORES", r.merchant)
        // An address line is location, never the name.
        assertTrue(r.location.contains("Hope Road"))
    }

    @Test
    fun anItemIsNeverMistakenForTheShopsName() {
        val r =
            ReceiptParser.parse("SHOP\nA VERY LONG PRODUCT DESCRIPTION HERE 250.00\nTOTAL 250.00")
        assertEquals("SHOP", r.merchant)
    }

    @Test
    fun cashTenderedAndChangeAreNeverItems() {
        val r =
            ReceiptParser.parse(
                "SHOP\nSOAP 100.00\nTOTAL 100.00\nCASH TENDERED 500.00\nCHANGE 400.00"
            )
        assertEquals(1, r.lines.size)
        assertEquals(10000L, r.totalMinor)
    }

    @Test
    fun everyParseCarriesTheReminderToCheckItAgainstThePhoto() {
        val r = ReceiptParser.parse("SHOP\nSOAP 100.00\nTOTAL 100.00")
        assertTrue(r.warnings.any { it.contains("Check every suggestion against the photo") })
    }
}

package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/**
 * Reading a statement off a page. The running balance is the check: a row whose balance does not
 * move by the amount printed beside it is put to the reviewer rather than imported.
 */
class StatementTextTest {
    private val plain =
        """
        STATEMENT OF ACCOUNT
        Account Number 123456789
        Date Description Debit Credit Balance
        Balance brought forward 50,000.00
        01/12/2026 SUPERMARKET KINGSTON 4,500.00 45,500.00
        03/12/2026 SALARY 120,000.00 165,500.00
        05/12/2026 LIGHT BILL 8,200.00 157,300.00
        Closing balance 157,300.00
        """
            .trimIndent()

    private fun scan(text: String = plain, dayFirst: Boolean = true) =
        StatementTextParser.read(text, dayFirst, 2026)

    private fun rows(scan: StatementScan) = scan.document.records.drop(1)

    @Test
    fun theScanComesBackAsTheSameDocumentACsvWouldHave() {
        val result = scan()
        assertTrue(result.document.likelyHeader)
        assertEquals(StatementTextParser.header, result.document.records.first())
        // The mapping the scan writes is the one the existing import path reads.
        StatementCsv.validateMapping(StatementTextParser.mapping())
        assertEquals(StatementTextParser.header.size, result.document.records.first().size)
    }

    @Test
    fun directionComesFromTheBalanceMovingNotFromTheWords() {
        val result = scan()
        val read = rows(result)
        assertEquals(3, read.size)
        // The balance fell, so it is money out: the debit column, not the credit one.
        assertEquals(
            listOf("2026-12-01", "SUPERMARKET KINGSTON", "4500.00", "", "45500.00"),
            read[0],
        )
        // The balance rose, so it is money in.
        assertEquals(listOf("2026-12-03", "SALARY", "", "120000.00", "165500.00"), read[1])
        assertEquals(listOf("2026-12-05", "LIGHT BILL", "8200.00", "", "157300.00"), read[2])
    }

    @Test
    fun aPageThatAddsUpReportsThatItDoes() {
        val result = scan()
        assertTrue(result.balance.reconciles)
        assertEquals(5_000_000L, result.balance.openingMinor)
        assertEquals(15_730_000L, result.balance.closingMinor)
        assertEquals(3, result.balance.rowsRead)
        assertTrue(result.balance.mismatchedRows.isEmpty())
    }

    @Test
    fun aRowWhoseBalanceDoesNotMoveByItsAmountIsFlagged() {
        // The middle amount was misread: 1,200 printed where the balance moved by 12,000.
        val result =
            scan(
                """
                Balance brought forward 50,000.00
                01/12/2026 SHOP 4,500.00 45,500.00
                02/12/2026 RENT 1,200.00 33,500.00
                Closing balance 33,500.00
                """
                    .trimIndent()
            )
        assertEquals(listOf(2), result.balance.mismatchedRows)
        assertFalse(result.balance.reconciles)
        assertTrue(result.notes.any { it.contains("does not move") })
        // The row is still read, with the balance's own figure, so the reviewer sees both.
        assertEquals("12000.00", rows(result)[1][2])
    }

    @Test
    fun aMissingRowShowsUpAsTheClosingBalanceNotBeingReached() {
        val result =
            scan(
                """
                Balance brought forward 50,000.00
                01/12/2026 SHOP 4,500.00 45,500.00
                Closing balance 30,000.00
                """
                    .trimIndent()
            )
        assertTrue(result.notes.any { it.contains("probably missing") })
        assertFalse(result.balance.reconciles)
    }

    @Test
    fun aDescriptionThatWrappedBelongsToTheRowAboveIt() {
        val result =
            scan(
                """
                Balance brought forward 50,000.00
                01/12/2026 POS PURCHASE 4,500.00 45,500.00
                HI LO FOOD STORES HALF WAY TREE
                02/12/2026 ATM 2,000.00 43,500.00
                """
                    .trimIndent()
            )
        // Two rows, not three: the wrapped line is not a row of its own with no amount.
        assertEquals(2, rows(result).size)
        assertEquals("POS PURCHASE HI LO FOOD STORES HALF WAY TREE", rows(result)[0][1])
    }

    @Test
    fun bracketsAndATrailingMinusBothMeanMoneyOut() {
        assertEquals(-450_000L, StatementTextParser.amount("(4,500.00)"))
        assertEquals(-450_000L, StatementTextParser.amount("4,500.00-"))
        assertEquals(-450_000L, StatementTextParser.amount("-4,500.00"))
        assertEquals(450_000L, StatementTextParser.amount("4,500.00"))
        assertEquals(450_000L, StatementTextParser.amount("J$4,500.00"))
        assertNull(StatementTextParser.amount("SHOP"))
        assertNull(StatementTextParser.amount(""))
    }

    @Test
    fun anAmbiguousNumericDateFollowsTheOrderItIsToldToUse() {
        assertEquals(
            LocalDate.of(2026, 12, 1),
            StatementTextParser.rowDate("01/12/2026 SHOP", dayFirst = true, year = 2026),
        )
        assertEquals(
            LocalDate.of(2026, 1, 12),
            StatementTextParser.rowDate("01/12/2026 SHOP", dayFirst = false, year = 2026),
        )
        // A year-first date is unambiguous and ignores the preference.
        assertEquals(
            LocalDate.of(2026, 12, 1),
            StatementTextParser.rowDate("2026-12-01 SHOP", dayFirst = false, year = 2026),
        )
    }

    @Test
    fun aRowPrintingOnlyADayAndMonthTakesTheYearItIsGiven() {
        assertEquals(
            LocalDate.of(2026, 12, 13),
            StatementTextParser.rowDate("13 DEC SHOP", dayFirst = true, year = 2026),
        )
        assertEquals(
            LocalDate.of(2025, 12, 13),
            StatementTextParser.rowDate("13 DEC SHOP", dayFirst = true, year = 2025),
        )
        // A year printed on the row wins over the one it was given.
        assertEquals(
            LocalDate.of(2024, 12, 13),
            StatementTextParser.rowDate("13 Dec 2024 SHOP", dayFirst = true, year = 2026),
        )
    }

    @Test
    fun headingsAndPageFurnitureAreNotRows() {
        val result = scan()
        // "Statement of account", the account number and the column headings are all left out.
        assertTrue(rows(result).none { it[1].contains("Account Number") })
        assertTrue(rows(result).none { it[1].contains("Debit") })
        assertEquals(3, rows(result).size)
    }

    @Test
    fun aPageWithNoBalanceSaysSoRatherThanGuessingDirections() {
        val result =
            scan(
                """
                01/12/2026 SHOP 4,500.00
                02/12/2026 RENT 30,000.00
                """
                    .trimIndent()
            )
        assertTrue(result.notes.any { it.contains("cannot be checked against one") })
        assertTrue(result.notes.any { it.contains("No opening balance") })
        assertFalse(result.balance.reconciles)
    }

    @Test
    fun aPageWithNothingOnItSaysSo() {
        val result = scan("A PAGE OF NOTHING IN PARTICULAR")
        assertTrue(result.notes.any { it.contains("No statement rows were read") })
        assertTrue(rows(result).isEmpty())
    }

    @Test
    fun theColumnSectionTheRecognizerAppendsIsNotReadAsRows() {
        val withColumns =
            plain + "\n\n" + ReceiptParser.COLUMNS + "\n01/12/2026\tSUPERMARKET\t4,500.00"
        assertEquals(rows(scan(plain)).size, rows(scan(withColumns)).size)
    }
}

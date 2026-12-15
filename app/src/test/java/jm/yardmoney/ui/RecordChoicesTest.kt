package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

class RecordChoicesTest {
    private val today = LocalDate.of(2026, 12, 15)

    private fun snapshot(vararg accounts: AccountBalance) =
        FinanceSnapshot(
            LedgerState(null, accounts.toList(), emptyList(), emptyList(), emptyList()),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
            emptyList(),
        )

    private fun routes(kind: String, balance: Long = 0): List<String> {
        val data =
            snapshot(
                AccountBalance(Account("bank", "Bank", "CURRENT", 0, true), 50000),
                AccountBalance(Account("this", "This", kind, 0, false), balance),
            )
        return recordChoices(data, "this", today).map { it.route }
    }

    @Test
    fun everydayOffersTheFullSetIncludingStatementsAndFixUps() {
        val data = snapshot(AccountBalance(Account("bank", "Bank", "CURRENT", 0, true), 1))
        val all = recordChoices(data, null, today).map { it.route }
        assertEquals(
            listOf(
                "record:EXPENSE",
                "record:INCOME",
                "record:TRANSFER",
                "cashOut",
                "scan",
                "statementImport",
                "record:REFUND",
                "record:ADJUSTMENT",
            ),
            all,
        )
        assertEquals(all, recordChoices(data, "bank", today).map { it.route })
    }

    @Test
    fun aLoanOffersARepaymentAndNeverIncome() {
        val loan = routes("LOAN", -100000)
        assertEquals("payLiability:this", loan.first())
        assertFalse("record:INCOME" in loan)
        assertFalse("statementImport" in loan)
    }

    @Test
    fun aCardOffersPaymentOnlyWhenSomethingIsOwed() {
        assertTrue("payLiability:this" in routes("CREDIT_CARD", -5000))
        assertFalse("payLiability:this" in routes("CREDIT_CARD", 0))
        assertEquals("record:EXPENSE", routes("CREDIT_CARD").first())
    }

    @Test
    fun savingsTypesStartWithPuttingMoneyIn() {
        for (kind in listOf("SAVINGS", "EMERGENCY", "INVESTMENT")) assertEquals(
            kind,
            "record:DEPOSIT",
            routes(kind).first(),
        )
        assertFalse("record:EXPENSE" in routes("SAVINGS"))
    }

    @Test
    fun aPardnaWithNoPlanOffersAThrowButNoDraw() {
        val pardna = routes("PARDNA")
        assertEquals("record:DEPOSIT", pardna.first())
        assertFalse(pardna.any { it.startsWith("pardnaDraw:") })
    }

    @Test
    fun recordTitlesUseTheAccountsOwnWords() {
        assertEquals("Card purchase", recordTitle("EXPENSE", "CREDIT_CARD"))
        assertEquals("Coupon received", recordTitle("INCOME", "BOND"))
        assertEquals("Interest earned", recordTitle("INCOME", "EMERGENCY"))
        assertEquals("Expense", recordTitle("EXPENSE", null))
        assertEquals("Fix balance", recordTitle("ADJUSTMENT", "CASH"))
    }

    @Test
    fun newAccountsAskInTheirOwnWordsAndStoreOwedAmountsAsNegative() {
        assertEquals("Still owed (J$)", openingLabel("LOAN"))
        assertEquals("Saved so far (J$)", openingLabel("SAVINGS"))
        assertEquals("Balance today (J$)", openingLabel("CURRENT"))
        assertEquals(-45000L, openingMinorFor("LOAN", 45000))
        assertEquals(-45000L, openingMinorFor("CREDIT_CARD", -45000))
        assertEquals(45000L, openingMinorFor("SAVINGS", 45000))
    }
}

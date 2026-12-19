package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

/** The line pinned above Save on every record form, and the forms' shared helpers. */
class RecordFormPartsTest {
    private val today = LocalDate.of(2026, 10, 10)
    private val bank = Account("bank", "NCB", "CURRENT", 0, true)
    private val card = Account("card", "Visa", "CREDIT_CARD", 0, false)
    private val savings = Account("save", "Christmas savings", "SAVINGS", 0, false)

    private fun snapshot(transactions: List<MoneyTransaction> = emptyList()) =
        FinanceSnapshot(
            LedgerState(
                null,
                listOf(
                    AccountBalance(bank, 12_843_000),
                    AccountBalance(card, -3_820_000),
                    AccountBalance(savings, 4_100_000),
                ),
                transactions,
                emptyList(),
                emptyList(),
            ),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
        )

    @Test
    fun anExpenseSaysTheNewBalance() {
        assertEquals(
            "NCB J$128,265",
            afterThisLine(snapshot(), today, "EXPENSE", "165", "bank", "", "WANTS"),
        )
    }

    @Test
    fun spendingOnACardSaysWhatWillBeOwed() {
        assertEquals(
            "Visa J$38,300 owed",
            afterThisLine(snapshot(), today, "EXPENSE", "100", "card", "", "WANTS"),
        )
    }

    @Test
    fun aMoveSaysBothBalances() {
        assertEquals(
            "NCB J$118,430 · Christmas savings J$51,000",
            afterThisLine(snapshot(), today, "TRANSFER", "10000", "bank", "save", "SAVINGS"),
        )
        assertEquals(
            "J$128,430 → J$118,430",
            beforeAfter(AccountBalance(bank, 12_843_000), -1_000_000),
        )
        assertEquals("J$38,200 → J$28,200 owed", beforeAfter(AccountBalance(card, -3_820_000), 1_000_000))
    }

    @Test
    fun nothingIsSaidUntilThereIsAnAmount() {
        assertNull(afterThisLine(snapshot(), today, "EXPENSE", "", "bank", "", "WANTS"))
        assertNull(afterThisLine(snapshot(), today, "EXPENSE", "abc", "bank", "", "WANTS"))
    }

    @Test
    fun likelyCategoriesStartWithTheChosenOneThenTheMostUsed() {
        fun tx(id: String, category: String) =
            MoneyTransaction(id, id, "EXPENSE", 100, "2026-10-01", id, category, "NEEDS")
        val data =
            snapshot(listOf(tx("a", "Eating out"), tx("b", "Eating out"), tx("c", "Phone")))
        assertEquals(
            listOf("Groceries", "Eating out", "Phone", "Transport"),
            likelyCategories(data, "Groceries"),
        )
    }

    @Test
    fun eachRecordAsksItsOwnQuestion() {
        assertEquals("How much did you spend?", amountQuestion("EXPENSE"))
        assertEquals("How much came in?", amountQuestion("INCOME"))
        assertEquals("How much are you moving?", amountQuestion("TRANSFER"))
        assertEquals("How much are you paying?", amountQuestion("REPAYMENT"))
    }
}

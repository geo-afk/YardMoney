package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

/** The Record sheet's live account card and its suggested first record. */
class RecordSummaryTest {
    private val today = LocalDate.of(2026, 10, 10)

    private fun snapshot(
        accounts: List<AccountBalance>,
        transactions: List<MoneyTransaction> = emptyList(),
        entries: List<AccountEntry> = emptyList(),
        types: AccountTypeState = AccountTypeState(),
        commitments: List<CommitmentBalance> = emptyList(),
        incomeAccount: String? = null,
    ) =
        FinanceSnapshot(
            LedgerState(
                Profile(
                    name = "Test",
                    typicalNetMinor = 0,
                    frequency = "MONTHLY",
                    nextPayday = "2026-10-30",
                    anchorDay = 30,
                    secondDay = 15,
                    needsBp = 5000,
                    wantsBp = 3000,
                    savingsBp = 2000,
                    periodStart = "2026-10-01",
                    budgetIncomeMinor = 0,
                    incomeAccountId = incomeAccount,
                ),
                accounts,
                transactions,
                commitments,
                emptyList(),
            ),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
            entries,
            accountTypes = types,
        )

    private val bank = Account("bank", "NCB Chequing", "CURRENT", 0, true)
    private val card = Account("card", "Visa", "CREDIT_CARD", 0, false)
    private val loan = Account("loan", "Car loan", "LOAN", 0, false)
    private val pardna = Account("pardna", "Church pardna", "PARDNA", 0, false)

    @Test
    fun aBankAccountShowsItsBalanceWherePayLandsAndOffersAnExpenseFirst() {
        val lunch = MoneyTransaction("lunch", "lunch", "EXPENSE", 4500, "2026-10-09", "KFC lunch", "Eating out", "WANTS")
        val data =
            snapshot(
                listOf(AccountBalance(bank, 12_843_000)),
                transactions = listOf(lunch),
                entries = listOf(AccountEntry("e1", "lunch", "bank", -4500)),
                incomeAccount = "bank",
            )
        val summary = recordSummary(data, "bank", today)
        assertEquals("NCB Chequing", summary.name)
        assertEquals("Balance", summary.figureLabel)
        assertEquals("CURRENT", summary.kind)
        assertTrue(summary.facts.any { it.text == "Pay lands here" && it.tone == FactTone.GOOD })
        assertEquals("record:EXPENSE", summary.suggested?.route)
        assertTrue(summary.suggestedDetail, summary.suggestedDetail.contains("KFC lunch"))
        // The suggested record is not offered twice, and nothing else goes missing.
        assertFalse(summary.others.any { it.route == "record:EXPENSE" })
        assertEquals(
            recordChoices(data, "bank", today).size,
            summary.others.size + 1,
        )
        // Everyday choices are grouped the way money moves.
        assertEquals(
            listOf("Money in and moving", "Money out", "From paper"),
            summary.others.map { it.group }.distinct(),
        )
    }

    @Test
    fun aCardSaysWhatIsOwedHowMuchIsLeftAndOffersToPayIt() {
        val terms = CreditAccount("card", "Scotia", 15_000_000, 28, 20, 2400, 500, 100_000)
        val data =
            snapshot(
                listOf(AccountBalance(bank, 100), AccountBalance(card, -3_820_000)),
                types = AccountTypeState(credit = listOf(terms)),
            )
        val summary = recordSummary(data, "card", today)
        assertEquals("You owe", summary.figureLabel)
        assertTrue(summary.figure.contains("38,200"))
        assertEquals(.2547f, summary.meter!!, .001f)
        assertTrue(summary.meterLabel!!.contains("111,800"))
        assertTrue(summary.facts.any { it.text == "24% a year" })
        assertTrue(summary.facts.any { it.text.startsWith("Payment due") && it.tone == FactTone.WARN })
        assertEquals("payLiability:card", summary.suggested?.route)
    }

    @Test
    fun aCardWithNothingOwedOffersAPurchaseFirst() {
        val data = snapshot(listOf(AccountBalance(bank, 100), AccountBalance(card, 0)))
        assertEquals("record:EXPENSE", recordSummary(data, "card", today).suggested?.route)
    }

    @Test
    fun aLoanOffersTheRepaymentFirst() {
        val data = snapshot(listOf(AccountBalance(bank, 100), AccountBalance(loan, -64_210_000)))
        val summary = recordSummary(data, "loan", today)
        assertEquals("You owe", summary.figureLabel)
        assertEquals("payLiability:loan", summary.suggested?.route)
    }

    @Test
    fun aPardnaShowsItsRoundsAndOffersTheThrowWithItsAmount() {
        val plan = PardnaAccount("pardna", "Miss Pearl", 550_000, "WEEKLY", 1, "2026-09-05", 12, 1, "9", false, "")
        val data =
            snapshot(
                listOf(AccountBalance(bank, 100), AccountBalance(pardna, 3_850_000)),
                types = AccountTypeState(pardnas = listOf(plan)),
            )
        val summary = recordSummary(data, "pardna", today)
        assertEquals("Thrown so far", summary.figureLabel)
        val dots = summary.rounds!!
        assertEquals(12, dots.rounds)
        assertEquals(listOf(9), dots.yours)
        assertTrue(dots.label, dots.label.contains("your draw is round 9"))
        assertTrue(summary.suggested!!.label, summary.suggested!!.label.startsWith("Throw J$"))
        assertTrue(summary.facts.any { it.text.startsWith("Your hand: round 9") })
    }

    @Test
    fun withNoAccountChosenTheSheetSpeaksForAllAccounts() {
        val data = snapshot(listOf(AccountBalance(bank, 100)))
        val summary = recordSummary(data, null, today)
        assertEquals("All accounts", summary.name)
        assertNull(summary.kind)
        assertEquals("record:EXPENSE", summary.suggested?.route)
        assertTrue(summary.facts.any { it.text == "Payday in 20 days" })
    }

    @Test
    fun datesNearbyReadAsWords() {
        assertEquals("today", whenText(today, today))
        assertEquals("tomorrow", whenText(today.plusDays(1), today))
        assertEquals("in 3 days", whenText(today.plusDays(3), today))
    }
}

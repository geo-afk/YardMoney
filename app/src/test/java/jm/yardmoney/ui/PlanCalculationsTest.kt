package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

class PlanCalculationsTest {
    private val today = LocalDate.of(2026, 10, 16)

    private fun fixture(): FinanceSnapshot {
        val p =
            Profile(
                name = "Test",
                typicalNetMinor = 13800000,
                frequency = "MONTHLY",
                nextPayday = "2026-10-30",
                anchorDay = 30,
                secondDay = 15,
                needsBp = 5000,
                wantsBp = 3000,
                savingsBp = 2000,
                periodStart = "2026-10-01",
                budgetIncomeMinor = 0,
                grossMinor = 15000000,
                actualNetMinor = 13800000,
            )
        val transactions =
            listOf(
                MoneyTransaction(
                    "needs",
                    "needs",
                    "EXPENSE",
                    1669800,
                    today.toString(),
                    "Needs",
                    "Other",
                    "NEEDS",
                ),
                MoneyTransaction(
                    "wants",
                    "wants",
                    "EXPENSE",
                    686000,
                    today.toString(),
                    "Wants",
                    "Other",
                    "WANTS",
                ),
            )
        val templates =
            listOf(
                BillTemplate("n", "Needs", "BILL", 4400000, today.toString(), "MONTHLY", 16),
                BillTemplate(
                    "w",
                    "Wants",
                    "BILL",
                    350000,
                    today.toString(),
                    "MONTHLY",
                    16,
                    bucket = "WANTS",
                ),
                BillTemplate(
                    "s",
                    "Savings",
                    "SAVINGS",
                    550000,
                    today.toString(),
                    "MONTHLY",
                    16,
                    bucket = "SAVINGS",
                ),
            )
        val commitments = templates.map {
            CommitmentBalance(
                Commitment(
                    it.id,
                    "${it.id}@$today",
                    it.name,
                    it.kind,
                    it.amountMinor,
                    today.toString(),
                ),
                0,
            )
        }
        return FinanceSnapshot(
            LedgerState(p, emptyList(), transactions, commitments, emptyList()),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            transactions.map {
                TransactionSplit(it.id, it.id, it.category, it.bucket, it.amountMinor)
            },
            emptyList(),
            templates = templates,
        )
    }

    @Test
    fun referenceBreakdownUsesIncomeAndReservesSavingsOnce() {
        val f = fixture()
        val s = safe(f, today)
        assertEquals(3934200L, s.safeMinor)
        assertEquals(14L, s.days)
        assertEquals(281014L, s.dailyMinor)
        assertEquals(listOf(6900000L, 4140000L, 2760000L), planTotals(f, today).allocation)
    }

    @Test
    fun paymentMovesFromDueToSpentWithoutReducingSafeAgain() {
        val f = fixture()
        val paid =
            MoneyTransaction(
                "paid",
                "paid",
                "EXPENSE",
                350000,
                today.toString(),
                "Wants",
                "Other",
                "WANTS",
            )
        val updated =
            f.copy(
                ledger =
                    f.ledger.copy(
                        transactions = f.ledger.transactions + paid,
                        commitments =
                            f.ledger.commitments.map {
                                if (it.commitment.id == "w") it.copy(fulfilledMinor = 350000)
                                else it
                            },
                    ),
                splits = f.splits + TransactionSplit("paid", "paid", "Other", "WANTS", 350000),
            )
        assertEquals(safe(f, today).safeMinor, safe(updated, today).safeMinor)
    }

    @Test
    fun pausedAndAfterPaydayCommitmentsAreExcluded() {
        val f = fixture()
        val paused =
            f.copy(
                templates = f.templates.map { if (it.id == "w") it.copy(active = false) else it }
            )
        assertEquals(safe(f, today).safeMinor + 350000, safe(paused, today).safeMinor)
        val future =
            f.copy(
                ledger =
                    f.ledger.copy(
                        commitments =
                            f.ledger.commitments.map {
                                if (it.commitment.id == "w")
                                    it.copy(commitment = it.commitment.copy(dueDate = "2026-11-01"))
                                else it
                            }
                    )
            )
        assertEquals(safe(paused, today).safeMinor, safe(future, today).safeMinor)
    }

    @Test
    fun paydayDoesNotDivideByZeroAndOverrideSurvivesFrequencyConversion() {
        val f = fixture()
        assertNull(safe(f, LocalDate.of(2026, 10, 30)).dailyMinor)
        val twice =
            f.copy(
                ledger =
                    f.ledger.copy(profile = f.ledger.profile!!.copy(frequency = "TWICE_MONTHLY"))
            )
        assertEquals(6900000L, planTotals(twice, today).income)
    }
}

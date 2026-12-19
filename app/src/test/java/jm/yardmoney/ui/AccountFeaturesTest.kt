package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.data.*
import jm.yardmoney.reminders.SavingsReminder
import org.junit.Assert.*
import org.junit.Test

class AccountFeaturesTest {
    private val today = LocalDate.of(2026, 10, 10)

    private fun tx(id: String, kind: String, amount: Long, date: String = "2026-10-05", bucket: String = "NEEDS") =
        MoneyTransaction(id, id, kind, amount, date, id, "Other", bucket)

    private fun snapshot(
        accounts: List<AccountBalance>,
        transactions: List<MoneyTransaction> = emptyList(),
        entries: List<AccountEntry> = emptyList(),
        types: AccountTypeState = AccountTypeState(),
        commitments: List<CommitmentBalance> = emptyList(),
        savingsBp: Int = 2000,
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
                    wantsBp = 5000 - savingsBp,
                    savingsBp = savingsBp,
                    periodStart = "2026-10-01",
                    budgetIncomeMinor = 0,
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

    private val bank = Account("bank", "Bank", "CURRENT", 0, true, budgetSplit = true)
    private val saving = Account("saving", "Savings", "SAVINGS", 0, false)
    private val emergency = Account("emergency", "Rainy day", "EMERGENCY", 0, false)
    private val pardna = Account("pardna", "Pardna", "PARDNA", 0, false)

    @Test
    fun totalSavingsCountsSavingsAccountsAndUnmovedSharesButNotTheFundOrPardna() {
        val data =
            snapshot(
                listOf(
                    AccountBalance(bank, 100_000),
                    AccountBalance(saving, 60_000),
                    AccountBalance(emergency, 500_000),
                    AccountBalance(pardna, 40_000),
                ),
                listOf(tx("pay", "INCOME", 100_000)),
                listOf(AccountEntry("1", "pay", "bank", 100_000)),
            )
        val breakdown = savingsBreakdown(data, today)
        // 600.00 in savings, and 20% of the 1,000.00 paid into the bank still waiting there.
        assertEquals(listOf(60_000L, 20_000L), breakdown.places.map { it.amountMinor })
        assertEquals(listOf(false, true), breakdown.places.map { it.waiting })
        assertEquals(80_000, breakdown.totalMinor)
        assertEquals(listOf(75, 25), breakdown.percents())
        assertEquals(setOf("emergency", "pardna"), breakdown.separate.map { it.account.id }.toSet())
    }

    @Test
    fun sharesAlwaysAddUpToAHundred() {
        val three =
            SavingsBreakdown(
                listOf(
                    SavingsPlace("a", 1, "a", false),
                    SavingsPlace("b", 1, "b", false),
                    SavingsPlace("c", 1, "c", false),
                ),
                emptyList(),
            )
        assertEquals(100, three.percents().sum())
        assertEquals(listOf(0, 0), SavingsBreakdown(listOf(SavingsPlace("a", 0, "a", false), SavingsPlace("b", 0, "b", false)), emptyList()).percents())
    }

    @Test
    fun whatFeedsSavingsListsTheShareEachSplitAndThePayday() {
        val wallet = Account("wallet", "Wallet", "WALLET", 0, true)
        val data = snapshot(listOf(AccountBalance(bank, 0), AccountBalance(wallet, 0), AccountBalance(saving, 0)))
        val settings = savingsSettings(data, "saving")
        assertEquals("20%", settings.first().value)
        assertEquals("split", settings.first().route)
        assertEquals("On", settings.first { it.label == "Bank splits its pay" }.value)
        assertEquals("Off", settings.first { it.label == "Wallet splits its pay" }.value)
        assertTrue(settings.any { it.label == "Next payday" })
    }

    @Test
    fun savingsDatesStartWithPaydayThenGoalsSoonestFirst() {
        val far = GoalBalance(Goal("far", "House", 100, 0, "GENERAL", "2027-12-01", "saving"), 0)
        val near = GoalBalance(Goal("near", "Laptop", 100, 0, "GENERAL", "2027-01-15", "saving"), 0)
        val base = snapshot(listOf(AccountBalance(saving, 0)))
        val data = base.copy(ledger = base.ledger.copy(goals = listOf(far, near)))
        assertEquals(
            listOf("2026-10-30", "2027-01-15", "2027-12-01"),
            savingsDates(data, "saving", today).map { it.date.toString() },
        )
    }

    @Test
    fun interestEarnedAndExpected() {
        val data =
            snapshot(
                listOf(AccountBalance(saving, 0)),
                listOf(tx("old", "INCOME", 500, "2025-12-31"), tx("new", "INCOME", 700, "2026-03-01")),
                listOf(AccountEntry("1", "old", "saving", 500), AccountEntry("2", "new", "saving", 700)),
            )
        assertEquals(700, interestThisYear(data, "saving", today))
        // 3,650.00 at 10% for the 82 days left in 2026: 82.00.
        assertEquals(8_200, expectedInterestRestOfYear(365_000, 1_000, today))
        assertEquals(0, expectedInterestRestOfYear(0, 1_000, today))
    }

    @Test
    fun anEmergencyFundIsMeasuredAgainstEssentials() {
        // 300.00 of Needs and 900.00 of Wants each month for six months.
        val rows =
            (1..6).flatMap { m ->
                val date = today.minusMonths(m.toLong()).withDayOfMonth(5).toString()
                listOf(tx("n$m", "EXPENSE", 30_000, date, "NEEDS"), tx("w$m", "EXPENSE", 90_000, date, "WANTS"))
            }
        val data = snapshot(listOf(AccountBalance(emergency, 0)), rows)
        val essentials = essentialMonthlySpend(data, today)
        assertEquals(30_000L, essentials)
        assertEquals(20, monthsCoveredTenths(60_000, essentials))
        // Six months of essentials, not of everything.
        val sixMonths = AccountBalance(emergency.copy(targetMonths = 6, targetMinor = 1), 0)
        assertEquals(180_000L, emergencyTarget(sixMonths, essentials))
        // A fixed amount stays fixed; with no essentials yet, months can't become an amount.
        assertEquals(50_000L, emergencyTarget(AccountBalance(emergency.copy(targetMinor = 50_000), 0), essentials))
        assertNull(emergencyTarget(AccountBalance(emergency.copy(targetMonths = 3), 0), null))
        assertNull(essentialMonthlySpend(snapshot(listOf(AccountBalance(emergency, 0))), today))
    }

    @Test
    fun aWithdrawalBelowTargetShowsHowTheFundRefills() {
        val rows = listOf(tx("used", "TRANSFER", 40_000, "2026-10-01"), tx("top", "TRANSFER", 6_000, "2026-09-01"))
        val entries =
            listOf(
                AccountEntry("1", "used", "emergency", -40_000),
                AccountEntry("2", "used", "bank", 40_000),
                AccountEntry("3", "top", "bank", -6_000),
                AccountEntry("4", "top", "emergency", 6_000),
            )
        val row = AccountBalance(emergency, 70_000)
        val data = snapshot(listOf(AccountBalance(bank, 0), row), rows, entries)
        val refill = emergencyRefill(data, row, 100_000, today)!!
        assertEquals(40_000, refill.takenMinor)
        assertEquals(30_000, refill.gapMinor)
        // 60.00 went in over three months: 20.00 a month, so 15 months to put back 300.00.
        assertEquals(2_000, refill.monthlyMinor)
        assertEquals(today.plusMonths(15), refill.fullBy)
        // At or above the target, or never drawn on, there is nothing to refill.
        assertNull(emergencyRefill(data, AccountBalance(emergency, 100_000), 100_000, today))
        assertNull(emergencyRefill(snapshot(listOf(row)), row, 100_000, today))
    }

    @Test
    fun withNothingGoingInTheRefillTakesSixMonths() {
        val rows = listOf(tx("used", "TRANSFER", 60_000, "2026-10-01"))
        val entries = listOf(AccountEntry("1", "used", "emergency", -60_000), AccountEntry("2", "used", "bank", 60_000))
        val row = AccountBalance(emergency, 40_000)
        val refill = emergencyRefill(snapshot(listOf(AccountBalance(bank, 0), row), rows, entries), row, 100_000, today)!!
        assertEquals(10_000, refill.monthlyMinor)
        assertEquals(today.plusMonths(6), refill.fullBy)
    }

    @Test
    fun eachPardnaRoundIsThrownDueOrMissed() {
        val plan = PardnaAccount("pardna", "Miss Joy", 100_000, "WEEKLY", 1, "2026-09-26", 4, 1, "4", false, "")
        // Rounds on 26 Sep, 3 Oct, 10 Oct and 17 Oct; the first was thrown, the second was not.
        fun round(date: String, paid: Long) =
            CommitmentBalance(Commitment(date, "pardna:pardna@$date", "Pardna", "SAVINGS", 100_000, date), paid)
        val data =
            snapshot(
                listOf(AccountBalance(pardna, 100_000)),
                types = AccountTypeState(pardnas = listOf(plan)),
                commitments =
                    listOf(round("2026-09-26", 100_000), round("2026-10-03", 0), round("2026-10-10", 0)),
            )
        val rounds = pardnaRounds(data, "pardna", today)
        assertEquals(listOf(1, 2, 3, 4), rounds.map { it.number })
        assertEquals(
            listOf(RoundStatus.THROWN, RoundStatus.MISSED, RoundStatus.DUE, RoundStatus.DUE),
            rounds.map { it.status },
        )
        assertTrue(rounds.all { it.amountMinor == 100_000L })
        // A pardna with no plan has no rounds.
        assertTrue(pardnaRounds(snapshot(listOf(AccountBalance(pardna, 0))), "pardna", today).isEmpty())
    }

    @Test
    fun claimsMoveFromFiledToPaidOrDeniedAndOpenOnesListFirst() {
        assertEquals(listOf("APPROVED", "DENIED", "PAID"), ClaimStatus.next("FILED"))
        assertEquals(listOf("PAID", "DENIED"), ClaimStatus.next("APPROVED"))
        assertTrue(ClaimStatus.next("PAID").isEmpty())
        assertTrue(ClaimStatus.next("DENIED").isEmpty())
        val policy = Account("policy", "Cover", "INSURANCE", 0, false)
        val claims =
            listOf(
                InsuranceClaim("paid", "policy", null, "2026-09-01", 50_000, "PAID", "payout"),
                InsuranceClaim("open", "policy", null, "2026-08-01", 20_000, "FILED"),
                InsuranceClaim("other", "elsewhere", null, "2026-10-01", 20_000, "FILED"),
            )
        val data =
            snapshot(
                listOf(AccountBalance(policy, 0)),
                listOf(tx("payout", "INCOME", 45_000)),
                listOf(AccountEntry("1", "payout", "bank", 45_000)),
                types = AccountTypeState(claims = claims),
            )
        val rows = claimRows(data, "policy")
        assertEquals(listOf("open", "paid"), rows.map { it.claim.id })
        assertEquals(45_000L, rows.last().paidMinor)
        // The payout lands in the bank, and shows on the policy's Claims tab too.
        assertTrue("payout" in policyPayments(data, "policy"))
    }

    @Test
    fun bankerPhonesAreLoose() {
        assertTrue(validPhone(""))
        assertTrue(validPhone("876-555-0199"))
        assertTrue(validPhone("+1 (876) 555 0199"))
        assertFalse(validPhone("call me"))
        assertFalse(validPhone("12"))
        assertFalse(validPhone("1".repeat(25)))
    }

    @Test
    fun theSavingsReminderComesOnPaydayAndForTwoDaysAfter() {
        val payday = LocalDate.of(2026, 10, 30)
        assertFalse(SavingsReminder.shouldRemind(payday, payday.minusDays(1)))
        assertTrue(SavingsReminder.shouldRemind(payday, payday))
        assertTrue(SavingsReminder.shouldRemind(payday, payday.plusDays(2)))
        assertFalse(SavingsReminder.shouldRemind(payday, payday.plusDays(3)))
    }
}

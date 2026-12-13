package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.core.Money
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

/** What a goal's panel says, from contributions actually recorded. */
class GoalOutlookTest {
    private val today = LocalDate.of(2026, 12, 13)

    private val profile =
        Profile(
            name = "Test",
            typicalNetMinor = 100000,
            frequency = "MONTHLY",
            nextPayday = "2026-12-31",
            anchorDay = 30,
            secondDay = 15,
            needsBp = 5000,
            wantsBp = 3000,
            savingsBp = 2000,
            periodStart = "2026-12-01",
            budgetIncomeMinor = 0,
        )

    private fun transfer(id: String, date: String) =
        MoneyTransaction(id, id, "TRANSFER", 500_000, date, "Save", "Savings", "SAVINGS")

    private fun snapshot(
        goal: Goal,
        contributed: List<Pair<String, Long>> = emptyList(),
        items: List<GoalItem> = emptyList(),
    ): FinanceSnapshot {
        val transactions = contributed.map { transfer(it.first, it.first) }
        return FinanceSnapshot(
            LedgerState(
                profile,
                emptyList(),
                transactions,
                emptyList(),
                listOf(GoalBalance(goal, Money.sum(contributed.map { it.second }))),
            ),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
            contributions =
                contributed.mapIndexed { index, (date, amount) ->
                    GoalContribution("c$index", goal.id, date, amount)
                },
            accountTypes = AccountTypeState(goalItems = items),
        )
    }

    private fun goal(
        target: Long = 10_000_000,
        saved: Long = 0,
        kind: String = "GENERAL",
        targetDate: String? = null,
    ) = Goal("g", "New fridge", target, saved, kind, targetDate, null)

    @Test
    fun withNoHistoryNoRateAndNoDateAreClaimed() {
        val outlook = goalOutlook(snapshot(goal()), snapshot(goal()).ledger.goals.single(), today)
        assertNull(outlook.monthlyRateMinor)
        assertNull(outlook.projection.projectedDate)
        assertEquals(10_000_000L, outlook.projection.remainingMinor)
        assertFalse(outlook.behind)
    }

    @Test
    fun theRateComesFromTheTransfersActuallyRecorded() {
        // J$5,000 a month for three months, read on the third.
        val data =
            snapshot(
                goal(),
                listOf(
                    "2026-10-13" to 500_000L,
                    "2026-11-13" to 500_000L,
                    "2026-12-13" to 500_000L,
                ),
            )
        val outlook = goalOutlook(data, data.ledger.goals.single(), today)
        assertEquals(500_000L, outlook.monthlyRateMinor)
        assertEquals(1_500_000L, outlook.goal.savedMinor)
        assertEquals(8_500_000L, outlook.projection.remainingMinor)
        // J$85,000 to go at J$5,000 a month is seventeen more months.
        assertEquals(17, outlook.projection.periodsToGo)
        assertEquals(LocalDate.of(2028, 5, 13), outlook.projection.projectedDate)
    }

    @Test
    fun aWantedByDateSaysWhatEachMonthHasToCarry() {
        val data =
            snapshot(
                goal(target = 1_200_000, targetDate = "2027-06-13"),
                listOf("2026-11-13" to 100_000L, "2026-12-13" to 100_000L),
            )
        val outlook = goalOutlook(data, data.ledger.goals.single(), today)
        // J$10,000 still to find over the six months to the date.
        assertEquals(1_000_000L, outlook.projection.remainingMinor)
        assertEquals(166_667L, outlook.requiredMonthlyMinor)
        // J$1,000 a month lately is short of that.
        assertEquals(100_000L, outlook.monthlyRateMinor)
        assertTrue(outlook.behind)
    }

    @Test
    fun keepingUpWithADateIsNotBehind() {
        val data =
            snapshot(
                goal(target = 1_200_000, targetDate = "2027-06-13"),
                listOf("2026-11-13" to 500_000L, "2026-12-13" to 500_000L),
            )
        val outlook = goalOutlook(data, data.ledger.goals.single(), today)
        assertFalse(outlook.behind)
    }

    @Test
    fun areachedTargetNeedsNothingMore() {
        val data =
            snapshot(
                goal(target = 1_000_000, targetDate = "2027-06-13"),
                listOf("2026-11-13" to 500_000L, "2026-12-13" to 600_000L),
            )
        val outlook = goalOutlook(data, data.ledger.goals.single(), today)
        assertTrue(outlook.projection.reached)
        assertEquals(0L, outlook.projection.remainingMinor)
        assertEquals(0L, outlook.requiredMonthlyMinor)
        assertFalse(outlook.behind)
    }

    @Test
    fun aWithdrawalReducesWhatIsSavedWithoutCountingAsARate() {
        val data =
            snapshot(
                goal(),
                listOf(
                    "2026-10-13" to 500_000L,
                    "2026-11-13" to -200_000L,
                    "2026-12-13" to 500_000L,
                ),
            )
        val outlook = goalOutlook(data, data.ledger.goals.single(), today)
        assertEquals(800_000L, outlook.goal.savedMinor)
        // The rate is what goes in, so the withdrawal is not averaged into it. Two payments of
        // J$5,000 across three months reads as the J$3,333 a month that actually went in.
        assertEquals(333_333L, outlook.monthlyRateMinor)
    }

    @Test
    fun aPurchaseGoalAddsUpWhatItIsBuying() {
        val items =
            listOf(
                GoalItem("i1", "g", "Fridge", "1", 8_000_000),
                GoalItem("i2", "g", "Stand", "1", 1_200_000, purchased = true),
            )
        val data = snapshot(goal(kind = "PURCHASE"), items = items)
        val outlook = goalOutlook(data, data.ledger.goals.single(), today)
        assertEquals(2, outlook.items.size)
        assertEquals(9_200_000L, outlook.itemTotalMinor)
    }

    @Test
    fun contributionHistoryTakesItsDatesFromTheTransfersThatMadeIt() {
        val data = snapshot(goal(), listOf("2026-11-13" to 500_000L, "2026-12-13" to 500_000L))
        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 13) to 500_000L,
                LocalDate.of(2026, 12, 13) to 500_000L,
            ),
            goalContributionHistory(data, "g"),
        )
        // A contribution whose transfer is gone cannot be dated, so it is left out.
        assertTrue(goalContributionHistory(data, "other").isEmpty())
    }
}

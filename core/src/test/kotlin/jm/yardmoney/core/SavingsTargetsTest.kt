package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SavingsTargetsTest {
    private val start = LocalDate.of(2026, 1, 5)

    @Test
    fun aTargetArrivesOnTheRoundThatFinallyCoversIt() {
        val projection = SavingsTargets.project(0, 100_000, 25_000, "WEEKLY", start)
        assertEquals(100_000L, projection.remainingMinor)
        assertEquals(4, projection.periodsToGo)
        assertEquals(LocalDate.of(2026, 2, 2), projection.projectedDate)
        assertFalse(projection.reached)
        assertEquals(0f, projection.fraction, .001f)
    }

    @Test
    fun aPartFilledTargetOnlyHasToCoverWhatIsLeft() {
        val projection = SavingsTargets.project(75_000, 100_000, 25_000, "WEEKLY", start)
        assertEquals(25_000L, projection.remainingMinor)
        assertEquals(1, projection.periodsToGo)
        assertEquals(LocalDate.of(2026, 1, 12), projection.projectedDate)
        assertEquals(.75f, projection.fraction, .001f)
    }

    @Test
    fun aPartPeriodStillCountsAsAWholeRoundBecauseMoneyArrivesInRounds() {
        // J$600 to go at J$250 a week is three weeks, not two and a half.
        val projection = SavingsTargets.project(0, 60_000, 25_000, "WEEKLY", start)
        assertEquals(3, projection.periodsToGo)
        assertEquals(LocalDate.of(2026, 1, 26), projection.projectedDate)
    }

    @Test
    fun aTargetAlreadyReachedNeedsNoMoreRounds() {
        val projection = SavingsTargets.project(120_000, 100_000, 25_000, "WEEKLY", start)
        assertTrue(projection.reached)
        assertEquals(0L, projection.remainingMinor)
        assertEquals(0, projection.periodsToGo)
        assertEquals(start, projection.projectedDate)
        assertEquals(1f, projection.fraction, .001f)
    }

    @Test
    fun withNothingGoingInNoDateIsInvented() {
        val projection = SavingsTargets.project(10_000, 100_000, 0, "WEEKLY", start)
        assertNull(projection.projectedDate)
        assertNull(projection.periodsToGo)
        assertEquals(90_000L, projection.remainingMinor)
    }

    @Test
    fun aTargetTooFarOutToReachReportsNoDate() {
        // One cent a week against J$1m is further out than any date worth showing.
        val projection = SavingsTargets.project(0, 100_000_000, 1, "WEEKLY", start)
        assertNull(projection.projectedDate)
        assertNull(projection.periodsToGo)
    }

    @Test
    fun aDatedTargetSaysWhatHasToGoInEachRound() {
        assertEquals(
            200_000L,
            SavingsTargets.requiredPerPeriodMinor(
                0,
                1_200_000,
                "MONTHLY",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 7, 1),
            ),
        )
        // Already saved money reduces what each round has to carry.
        assertEquals(
            100_000L,
            SavingsTargets.requiredPerPeriodMinor(
                600_000,
                1_200_000,
                "MONTHLY",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 7, 1),
            ),
        )
        assertEquals(
            0L,
            SavingsTargets.requiredPerPeriodMinor(
                1_200_000,
                1_200_000,
                "MONTHLY",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 7, 1),
            ),
        )
    }

    @Test
    fun aDateAlreadyPassedOrTooCloseHasNoRoundLeftToCarryIt() {
        assertNull(
            SavingsTargets.requiredPerPeriodMinor(
                0,
                1_200_000,
                "MONTHLY",
                LocalDate.of(2026, 7, 1),
                LocalDate.of(2026, 6, 1),
            )
        )
        // A fortnight short of the next monthly round leaves nowhere for the money to come from.
        assertNull(
            SavingsTargets.requiredPerPeriodMinor(
                0,
                1_200_000,
                "MONTHLY",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 14),
            )
        )
    }

    @Test
    fun wholeRoundsBetweenTwoDatesAreCounted() {
        assertEquals(
            6,
            SavingsTargets.periodsBetween(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 7, 1),
                "MONTHLY",
            ),
        )
        assertEquals(
            0,
            SavingsTargets.periodsBetween(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 1),
                "MONTHLY",
            ),
        )
        assertEquals(
            4,
            SavingsTargets.periodsBetween(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31),
                "WEEKLY",
            ),
        )
    }

    @Test
    fun theRateIsWhatHasActuallyBeenGoingInNotAnAssumedAmount() {
        // Three months running, J$1,000 each: J$1,000 a month.
        val contributions =
            listOf(
                LocalDate.of(2026, 1, 15) to 100_000L,
                LocalDate.of(2026, 2, 15) to 100_000L,
                LocalDate.of(2026, 3, 15) to 100_000L,
            )
        assertEquals(100_000L, SavingsTargets.observedRateMinor(contributions, "MONTHLY"))
        // One contribution is not yet a rate; neither is none.
        assertNull(SavingsTargets.observedRateMinor(contributions.take(1), "MONTHLY"))
        assertNull(SavingsTargets.observedRateMinor(emptyList(), "MONTHLY"))
    }

    @Test
    fun aSkippedPeriodLowersTheRateBecauseLessWentIn() {
        // The same J$2,000, but spread over three months instead of two.
        val steady =
            listOf(
                LocalDate.of(2026, 1, 15) to 100_000L,
                LocalDate.of(2026, 2, 15) to 100_000L,
            )
        val gapped =
            listOf(
                LocalDate.of(2026, 1, 15) to 100_000L,
                LocalDate.of(2026, 3, 15) to 100_000L,
            )
        assertEquals(100_000L, SavingsTargets.observedRateMinor(steady, "MONTHLY"))
        assertEquals(66_667L, SavingsTargets.observedRateMinor(gapped, "MONTHLY"))
    }

    @Test
    fun withdrawalsDoNotCountTowardTheRateMoneyIsGoingInAt() {
        val mixed =
            listOf(
                LocalDate.of(2026, 1, 15) to 100_000L,
                LocalDate.of(2026, 2, 15) to -50_000L,
                LocalDate.of(2026, 3, 15) to 100_000L,
            )
        // Two payments of J$1,000 across three months: the withdrawal between them is not a
        // payment in, so the rate is what went in over that stretch.
        assertEquals(66_667L, SavingsTargets.observedRateMinor(mixed, "MONTHLY"))
    }

    @Test
    fun anEmergencyFundIsMeasuredInMonthsOfActualSpending() {
        // J$600,000 against J$200,000 a month is three months of cover.
        assertEquals(30, SavingsTargets.monthsCoveredTenths(60_000_000, 20_000_000))
        // Two and a half months reads as 25 tenths, not as three.
        assertEquals(25, SavingsTargets.monthsCoveredTenths(50_000_000, 20_000_000))
        assertEquals(0, SavingsTargets.monthsCoveredTenths(0, 20_000_000))
        // A negative balance covers nothing rather than a negative number of months.
        assertEquals(0, SavingsTargets.monthsCoveredTenths(-5_000_000, 20_000_000))
        // With no spending recorded there is nothing to measure cover against.
        assertNull(SavingsTargets.monthsCoveredTenths(60_000_000, 0))
    }

    @Test
    fun averageSpendingCoversWholeMonthsBeforeTodayNotTheRunningOne() {
        val today = LocalDate.of(2026, 12, 13)
        val spending =
            listOf(
                // Inside the six whole months before December.
                LocalDate.of(2026, 7, 10) to 12_000_000L,
                LocalDate.of(2026, 9, 10) to 12_000_000L,
                LocalDate.of(2026, 11, 10) to 12_000_000L,
                // This month is still running, so it is left out.
                LocalDate.of(2026, 12, 1) to 99_000_000L,
                // Older than the window.
                LocalDate.of(2026, 1, 10) to 99_000_000L,
            )
        assertEquals(6_000_000L, SavingsTargets.averageMonthlySpendMinor(spending, today))
        assertEquals(0L, SavingsTargets.averageMonthlySpendMinor(emptyList(), today))
    }
}

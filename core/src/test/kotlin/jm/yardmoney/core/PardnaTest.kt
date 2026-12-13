package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PardnaTest {
    /** Ten members, J$5,000 a week each: the worked example a pardna is usually explained with. */
    private val weekly =
        PardnaPlan(
            handMinor = 500_000,
            frequency = "WEEKLY",
            startDate = LocalDate.of(2026, 1, 5),
            hands = 10,
            handsHeld = 1,
            drawPositions = listOf(4),
        )

    @Test
    fun oneHandThrowsItsWayToTheWholePool() {
        assertEquals(500_000L, PardnaMath.throwMinor(weekly))
        assertEquals(5_000_000L, PardnaMath.drawMinor(weekly))
        // A pardna pays back exactly what it takes in; that is the whole of its arithmetic.
        assertEquals(PardnaMath.totalThrownMinor(weekly), PardnaMath.totalDrawMinor(weekly))
        assertEquals(5_000_000L, PardnaMath.totalThrownMinor(weekly))
    }

    @Test
    fun twoHandsDoubleBothTheThrowAndTheTake() {
        val two = weekly.copy(handsHeld = 2, drawPositions = listOf(4, 9))
        assertEquals(1_000_000L, PardnaMath.throwMinor(two))
        // The pool itself does not change; this member simply collects it twice.
        assertEquals(5_000_000L, PardnaMath.drawMinor(two))
        assertEquals(10_000_000L, PardnaMath.totalDrawMinor(two))
        assertEquals(PardnaMath.totalThrownMinor(two), PardnaMath.totalDrawMinor(two))
    }

    @Test
    fun theCycleRunsOneRoundForEachHandAndEndsWhenAllHaveDrawn() {
        val rounds = PardnaMath.roundDates(weekly)
        assertEquals(10, rounds.size)
        assertEquals(LocalDate.of(2026, 1, 5), rounds.first())
        assertEquals(LocalDate.of(2026, 3, 9), rounds.last())
        assertEquals(listOf(LocalDate.of(2026, 1, 26)), PardnaMath.drawDates(weekly))
    }

    @Test
    fun drawDatesComeBackInOrderWhateverOrderTheyWereEnteredIn() {
        val two = weekly.copy(handsHeld = 2, drawPositions = listOf(9, 2))
        assertEquals(
            listOf(LocalDate.of(2026, 1, 12), LocalDate.of(2026, 3, 2)),
            PardnaMath.drawDates(two),
        )
    }

    @Test
    fun progressCountsTheThrowsDueByTodayAndPointsAtTheNextOne() {
        val progress = PardnaMath.progress(weekly, LocalDate.of(2026, 1, 20))
        assertEquals(3, progress.roundsDue)
        assertEquals(10, progress.rounds)
        assertEquals(1_500_000L, progress.expectedThrownMinor)
        assertEquals(0, progress.drawsDue)
        assertEquals(0L, progress.expectedDrawnMinor)
        assertEquals(LocalDate.of(2026, 1, 26), progress.nextThrowDate)
        assertEquals(LocalDate.of(2026, 1, 26), progress.nextDrawDate)
        assertFalse(progress.complete)
        assertEquals(.3f, progress.fraction, .001f)
    }

    @Test
    fun aDrawnHandIsCountedFromItsOwnRound() {
        val progress = PardnaMath.progress(weekly, LocalDate.of(2026, 1, 26))
        assertEquals(1, progress.drawsDue)
        assertEquals(5_000_000L, progress.expectedDrawnMinor)
        assertNull(progress.nextDrawDate)
    }

    @Test
    fun aFinishedArrangementReportsItselfComplete() {
        val progress = PardnaMath.progress(weekly, LocalDate.of(2026, 4, 1))
        assertTrue(progress.complete)
        assertEquals(10, progress.roundsDue)
        assertEquals(5_000_000L, progress.expectedThrownMinor)
        assertNull(progress.nextThrowDate)
        assertEquals(1f, progress.fraction, .001f)
    }

    @Test
    fun beforeItStartsNothingIsThrownYet() {
        val progress = PardnaMath.progress(weekly, LocalDate.of(2025, 12, 31))
        assertEquals(0, progress.roundsDue)
        assertEquals(0L, progress.expectedThrownMinor)
        assertEquals(LocalDate.of(2026, 1, 5), progress.nextThrowDate)
    }

    @Test
    fun monthlyRoundsKeepTheirDayThroughShortMonths() {
        val monthly =
            weekly.copy(frequency = "MONTHLY", startDate = LocalDate.of(2026, 1, 31), hands = 4)
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30),
            ),
            PardnaMath.roundDates(monthly),
        )
    }

    @Test
    fun aPlanMustHoldTogetherBeforeItIsAccepted() {
        assertRejected { PardnaMath.validate(weekly.copy(hands = 1)) }
        assertRejected { PardnaMath.validate(weekly.copy(handMinor = 0)) }
        assertRejected { PardnaMath.validate(weekly.copy(frequency = "SOMETIMES")) }
        // More hands than the pardna holds.
        assertRejected { PardnaMath.validate(weekly.copy(handsHeld = 11)) }
        // A draw position outside the cycle, and one for a hand that is not held.
        assertRejected { PardnaMath.validate(weekly.copy(drawPositions = listOf(11))) }
        assertRejected { PardnaMath.validate(weekly.copy(drawPositions = listOf(1, 2))) }
        // The same round claimed by two hands.
        assertRejected {
            PardnaMath.validate(weekly.copy(handsHeld = 2, drawPositions = listOf(3, 3)))
        }
    }

    private fun assertRejected(block: () -> Unit) {
        assertThrows(IllegalArgumentException::class.java) { block() }
    }
}

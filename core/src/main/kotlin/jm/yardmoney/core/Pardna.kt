package jm.yardmoney.core

import java.time.LocalDate

/**
 * A pardna (Jamaican partner plan): a rotating savings arrangement run by a banker. Each round
 * every member *throws* [handMinor] for each hand they hold, and one member's *hand* comes round,
 * taking the whole pool for that round. The arrangement ends once every hand has been drawn.
 *
 * Terms follow ordinary Jamaican usage: a hand is the turn at the pool, throwing is paying in.
 *
 * @param handMinor one throw, for one hand, each round
 * @param hands how many hands the arrangement holds, which is also how many rounds it runs
 * @param handsHeld how many of those hands are this person's
 * @param drawPositions the rounds, counting from 1, on which this person's hands come round
 * @param bankerTakesHand whether the banker keeps one hand as payment for running it
 */
data class PardnaPlan(
    val handMinor: Long,
    val frequency: String,
    val startDate: LocalDate,
    val hands: Int,
    val handsHeld: Int = 1,
    val drawPositions: List<Int> = listOf(1),
    val customDays: Int = 1,
    val bankerTakesHand: Boolean = false,
)

/** Where one person stands in a pardna on a given day. */
data class PardnaProgress(
    /** Rounds whose throw date has arrived, today included. */
    val roundsDue: Int,
    val rounds: Int,
    /** What this person should have thrown by now, across every hand they hold. */
    val expectedThrownMinor: Long,
    /** Hands of theirs that have come round by now. */
    val drawsDue: Int,
    val expectedDrawnMinor: Long,
    val nextThrowDate: LocalDate?,
    val nextDrawDate: LocalDate?,
    val lastDate: LocalDate,
) {
    val complete
        get() = roundsDue >= rounds

    /** 0 to 1 through the arrangement, by rounds thrown. */
    val fraction
        get() = if (rounds <= 0) 0f else (roundsDue.toFloat() / rounds).coerceIn(0f, 1f)
}

/** Everything a pardna plan implies, worked out from its own terms alone. */
object PardnaMath {
    const val MAX_HANDS = 200

    fun validate(plan: PardnaPlan) {
        require(plan.handMinor in 1..Money.MAX_MINOR) { "Enter a hand amount above zero." }
        require(plan.frequency in Schedules.frequencies) { "Choose how often you throw." }
        require(plan.customDays in 1..3650) { "Choose a repeat of 1 to 3,650 days." }
        require(plan.hands in 2..MAX_HANDS) { "A pardna needs 2 to $MAX_HANDS hands." }
        require(plan.handsHeld in 1..plan.hands) {
            "You cannot hold more hands than the pardna has."
        }
        require(plan.drawPositions.size == plan.handsHeld) {
            "Choose a draw position for each hand you hold."
        }
        require(plan.drawPositions.distinct().size == plan.drawPositions.size) {
            "Each hand draws on a different round."
        }
        require(plan.drawPositions.all { it in 1..plan.hands }) {
            "Draw positions must be between 1 and ${plan.hands}."
        }
        // The whole cycle must stay inside the money range these amounts are stored in.
        Math.multiplyExact(plan.handMinor, plan.hands.toLong()).let {
            require(it <= Money.MAX_MINOR) { "This pardna's total is too large." }
        }
    }

    /** What this person throws each round, across every hand they hold. */
    fun throwMinor(plan: PardnaPlan): Long =
        Math.multiplyExact(plan.handMinor, plan.handsHeld.toLong())

    /** The pool one hand collects when it comes round. */
    fun drawMinor(plan: PardnaPlan): Long = Math.multiplyExact(plan.handMinor, plan.hands.toLong())

    /** What this person collects over the whole arrangement: one draw for each hand held. */
    fun totalDrawMinor(plan: PardnaPlan): Long =
        Math.multiplyExact(drawMinor(plan), plan.handsHeld.toLong())

    /** What this person throws over the whole arrangement. A pardna pays back what it takes in. */
    fun totalThrownMinor(plan: PardnaPlan): Long =
        Math.multiplyExact(throwMinor(plan), plan.hands.toLong())

    /** Every throw date, oldest first, one for each round. */
    fun roundDates(plan: PardnaPlan): List<LocalDate> {
        validate(plan)
        return Schedules.dates(plan.startDate, plan.frequency, plan.hands, plan.customDays)
    }

    /** The dates this person's hands come round, soonest first. */
    fun drawDates(plan: PardnaPlan): List<LocalDate> {
        val rounds = roundDates(plan)
        return plan.drawPositions.sorted().mapNotNull { rounds.getOrNull(it - 1) }
    }

    fun progress(plan: PardnaPlan, today: LocalDate): PardnaProgress {
        val rounds = roundDates(plan)
        val due = rounds.count { it <= today }
        val draws = drawDates(plan)
        val drawsDue = draws.count { it <= today }
        return PardnaProgress(
            roundsDue = due,
            rounds = rounds.size,
            expectedThrownMinor = Math.multiplyExact(throwMinor(plan), due.toLong()),
            drawsDue = drawsDue,
            expectedDrawnMinor = Math.multiplyExact(drawMinor(plan), drawsDue.toLong()),
            nextThrowDate = rounds.firstOrNull { it > today },
            nextDrawDate = draws.firstOrNull { it > today },
            lastDate = rounds.last(),
        )
    }
}

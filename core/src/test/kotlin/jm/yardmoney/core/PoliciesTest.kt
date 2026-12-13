package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PoliciesTest {
    private val life =
        PolicyTerms(
            premiumMinor = 450_000,
            frequency = "MONTHLY",
            nextDueDate = LocalDate.of(2026, 12, 20),
            renewalDate = LocalDate.of(2027, 6, 30),
            graceDays = 30,
        )

    private val motor =
        PolicyTerms(
            premiumMinor = 6_500_000,
            frequency = "YEARLY",
            nextDueDate = null,
            renewalDate = LocalDate.of(2026, 12, 31),
            graceDays = 0,
        )

    @Test
    fun theAnnualPremiumComesFromTheFrequencyItIsPaidOn() {
        assertEquals(5_400_000L, PolicyMath.annualPremiumMinor(life))
        assertEquals(6_500_000L, PolicyMath.annualPremiumMinor(motor))
        assertEquals(
            1_800_000L,
            PolicyMath.annualPremiumMinor(life.copy(frequency = "QUARTERLY")),
        )
    }

    @Test
    fun graceDecidesHowLongCoverLastsPastTheDueDate() {
        assertEquals(LocalDate.of(2027, 1, 19), PolicyMath.lapseDate(life))
        // Motor cover has no grace at all, so a due date is the last day it holds.
        assertEquals(
            LocalDate.of(2026, 12, 31),
            PolicyMath.lapseDate(motor.copy(nextDueDate = LocalDate.of(2026, 12, 31))),
        )
        // Without a due date there is nothing to count grace from.
        assertNull(PolicyMath.lapseDate(motor))
    }

    @Test
    fun aPolicyMovesFromCurrentThroughGraceToLapsed() {
        assertEquals(PolicyStatus.CURRENT, PolicyMath.status(life, LocalDate.of(2026, 11, 1)))
        assertEquals(PolicyStatus.DUE, PolicyMath.status(life, LocalDate.of(2026, 12, 20)))
        assertEquals(PolicyStatus.IN_GRACE, PolicyMath.status(life, LocalDate.of(2027, 1, 5)))
        // The last day of grace still holds cover; the day after does not.
        assertEquals(PolicyStatus.IN_GRACE, PolicyMath.status(life, LocalDate.of(2027, 1, 19)))
        assertEquals(PolicyStatus.LAPSED, PolicyMath.status(life, LocalDate.of(2027, 1, 20)))
    }

    @Test
    fun aRenewalComingUpIsSaidBeforeTheNextPremiumIs() {
        assertEquals(
            PolicyStatus.RENEWAL_DUE,
            PolicyMath.status(motor, LocalDate.of(2026, 12, 13)),
        )
        // Further out, there is nothing to say yet.
        assertEquals(PolicyStatus.CURRENT, PolicyMath.status(motor, LocalDate.of(2026, 10, 1)))
        // Past the renewal with no premium due, cover has run out.
        assertEquals(PolicyStatus.LAPSED, PolicyMath.status(motor, LocalDate.of(2027, 1, 2)))
    }

    @Test
    fun aPolicyWithNoDatesSaysSoRatherThanGuessing() {
        val bare = PolicyTerms(450_000, "MONTHLY", null, null, 30)
        assertEquals(PolicyStatus.UNKNOWN, PolicyMath.status(bare, LocalDate.of(2026, 12, 13)))
        assertNull(PolicyMath.daysToRenewal(bare, LocalDate.of(2026, 12, 13)))
    }

    @Test
    fun daysToRenewalCountsForwardAndThenBackwards() {
        assertEquals(18L, PolicyMath.daysToRenewal(motor, LocalDate.of(2026, 12, 13)))
        assertEquals(-1L, PolicyMath.daysToRenewal(motor, LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun graceIsSuggestedByPolicyTypeBecauseItDiffersSharply() {
        // Life cover in Jamaica usually allows about a month.
        assertEquals(30, PolicyTypes.suggestedGraceDays(PolicyTypes.WHOLE_LIFE))
        assertEquals(30, PolicyTypes.suggestedGraceDays(PolicyTypes.CRITICAL_ILLNESS))
        // Motor cover ends on its expiry date.
        assertEquals(0, PolicyTypes.suggestedGraceDays(PolicyTypes.MOTOR))
        assertEquals(0, PolicyTypes.suggestedGraceDays(PolicyTypes.HOME))
    }

    @Test
    fun onlyPoliciesThatBuildAValueHoldOneInTheLedger() {
        assertTrue(PolicyTypes.buildsCashValue(PolicyTypes.WHOLE_LIFE))
        assertTrue(PolicyTypes.buildsCashValue(PolicyTypes.ENDOWMENT))
        assertFalse(PolicyTypes.buildsCashValue(PolicyTypes.TERM_LIFE))
        assertFalse(PolicyTypes.buildsCashValue(PolicyTypes.MOTOR))
    }

    @Test
    fun everyPolicyTypeHasAReadableName() {
        assertTrue(PolicyTypes.all.all { PolicyTypes.label(it).isNotBlank() })
        assertEquals("Critical illness", PolicyTypes.label(PolicyTypes.CRITICAL_ILLNESS))
        assertEquals("Other", PolicyTypes.label("SOMETHING_ELSE"))
    }

    @Test
    fun policyTermsAreCheckedBeforeTheyAreUsed() {
        assertThrows(IllegalArgumentException::class.java) {
            PolicyMath.validate(life.copy(graceDays = 366))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PolicyMath.validate(life.copy(frequency = "SOMETIMES"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PolicyMath.validate(life.copy(premiumMinor = -1))
        }
    }
}

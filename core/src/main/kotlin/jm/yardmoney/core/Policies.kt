package jm.yardmoney.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Insurance policies: what the premium costs, when it falls due, and how long cover lasts once a
 * premium is missed. Grace differs sharply by policy type in Jamaica — life cover usually allows
 * about a month, motor cover none at all — so grace is a figure the policy carries, never assumed.
 */

object PolicyTypes {
    const val WHOLE_LIFE = "WHOLE_LIFE"
    const val TERM_LIFE = "TERM_LIFE"
    const val ENDOWMENT = "ENDOWMENT"
    const val CRITICAL_ILLNESS = "CRITICAL_ILLNESS"
    const val HEALTH = "HEALTH"
    const val MOTOR = "MOTOR"
    const val HOME = "HOME"
    const val OTHER = "OTHER"

    val all = listOf(WHOLE_LIFE, TERM_LIFE, ENDOWMENT, CRITICAL_ILLNESS, HEALTH, MOTOR, HOME, OTHER)

    val labels =
        mapOf(
            WHOLE_LIFE to "Whole life",
            TERM_LIFE to "Term life",
            ENDOWMENT to "Endowment",
            CRITICAL_ILLNESS to "Critical illness",
            HEALTH to "Health",
            MOTOR to "Motor",
            HOME to "Home",
            OTHER to "Other",
        )

    fun label(type: String) = labels[type] ?: "Other"

    /**
     * The grace a policy of this type usually allows, as a starting figure the owner can change.
     */
    fun suggestedGraceDays(type: String) =
        when (type) {
            WHOLE_LIFE,
            TERM_LIFE,
            ENDOWMENT,
            CRITICAL_ILLNESS -> 30
            // General cover commonly ends on its expiry date with no grace at all.
            MOTOR,
            HOME -> 0
            else -> 0
        }

    /** Whether a policy of this type can build a surrender value the ledger would hold. */
    fun buildsCashValue(type: String) = type == WHOLE_LIFE || type == ENDOWMENT
}

data class PolicyTerms(
    val premiumMinor: Long,
    val frequency: String,
    val nextDueDate: LocalDate?,
    val renewalDate: LocalDate?,
    val graceDays: Int,
    val customDays: Int = 1,
)

/** Where a policy stands today. */
enum class PolicyStatus {
    /** Nothing due yet. */
    CURRENT,
    /** The premium falls due today. */
    DUE,
    /** The due date has passed but cover continues while the grace lasts. */
    IN_GRACE,
    /** Grace has run out; the policy would have lapsed. */
    LAPSED,
    /** Cover ends on or before this date unless it is renewed. */
    RENEWAL_DUE,
    /** No due or renewal date has been recorded. */
    UNKNOWN,
}

object PolicyMath {
    fun validate(terms: PolicyTerms) {
        require(terms.premiumMinor in 0..Money.MAX_MINOR) { "Enter a smaller premium." }
        require(terms.frequency in Schedules.frequencies) { "Choose how often the premium is due." }
        require(terms.customDays in 1..3650) { "Choose a repeat of 1 to 3,650 days." }
        require(terms.graceDays in 0..365) { "Grace must be between 0 and 365 days." }
    }

    /** The premium over a year, for comparing policies and for the plan. */
    fun annualPremiumMinor(terms: PolicyTerms): Long =
        IncomeEstimate.annual(terms.premiumMinor, terms.frequency, terms.customDays)

    /** The last day cover holds if the premium is not paid; null without a due date. */
    fun lapseDate(terms: PolicyTerms): LocalDate? =
        terms.nextDueDate?.plusDays(terms.graceDays.toLong())

    fun daysToRenewal(terms: PolicyTerms, today: LocalDate): Long? =
        terms.renewalDate?.let { ChronoUnit.DAYS.between(today, it) }

    fun status(terms: PolicyTerms, today: LocalDate): PolicyStatus {
        val due = terms.nextDueDate
        val renewal = terms.renewalDate
        if (due == null && renewal == null) return PolicyStatus.UNKNOWN
        if (due != null) {
            val lapse = due.plusDays(terms.graceDays.toLong())
            if (today > lapse) return PolicyStatus.LAPSED
            if (today > due) return PolicyStatus.IN_GRACE
            if (today == due) return PolicyStatus.DUE
        }
        // A renewal inside the next month is worth saying before the next premium is.
        if (
            renewal != null &&
                !today.isAfter(renewal) &&
                ChronoUnit.DAYS.between(today, renewal) <= 30
        )
            return PolicyStatus.RENEWAL_DUE
        if (renewal != null && today > renewal && due == null) return PolicyStatus.LAPSED
        return PolicyStatus.CURRENT
    }
}

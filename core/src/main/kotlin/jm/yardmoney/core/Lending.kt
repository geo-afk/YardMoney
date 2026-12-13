package jm.yardmoney.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * What is owed, and what it costs. A credit card and a loan are both accounts whose balance is
 * negative while money is owed, so everything here works from an amount owed rather than from a
 * balance, and the caller converts once with [owedMinor].
 */

/** The amount owed on an account whose balance runs negative; zero when nothing is owed. */
fun owedMinor(balanceMinor: Long): Long = (-balanceMinor).coerceAtLeast(0)

data class CreditTerms(
    val creditLimitMinor: Long,
    /** Day of the month the statement closes. */
    val statementDay: Int,
    /** Day of the month the payment is due. */
    val paymentDueDay: Int,
    /** Annual percentage rate, in basis points. */
    val aprBp: Int,
    /** Minimum payment as a share of what is owed, in basis points. */
    val minimumBp: Int,
    /** The smallest minimum payment the card charges. */
    val minimumFloorMinor: Long,
)

/** How long paying only the minimum would take, and what the interest would come to. */
data class CardPayoff(val months: Int, val interestMinor: Long)

object CreditCardMath {
    /** Past this a minimum-payment projection is reported as never clearing. */
    const val MAX_MONTHS = 600

    fun validate(terms: CreditTerms) {
        require(terms.creditLimitMinor in 0..Money.MAX_MINOR) { "Enter a smaller credit limit." }
        require(terms.statementDay in 1..31 && terms.paymentDueDay in 1..31) {
            "Statement and due days must be between 1 and 31."
        }
        require(terms.aprBp in 0..100_000) { "Enter an interest rate between 0% and 1,000%." }
        require(terms.minimumBp in 0..10_000) { "The minimum payment must be 0% to 100%." }
        require(terms.minimumFloorMinor in 0..Money.MAX_MINOR) {
            "Enter a smaller minimum payment."
        }
    }

    /** What is still available to spend on the card. */
    fun availableMinor(owed: Long, limitMinor: Long): Long =
        (limitMinor - owed.coerceAtLeast(0)).coerceAtLeast(0)

    /** Share of the limit in use, 0 to 1. Zero when there is no limit to measure against. */
    fun utilisation(owed: Long, limitMinor: Long): Float =
        if (limitMinor <= 0 || owed <= 0) 0f
        else (owed.toDouble() / limitMinor).toFloat().coerceIn(0f, 1f)

    /**
     * The minimum this cycle: the greater of the percentage and the floor, never above what is
     * owed.
     */
    fun minimumPaymentMinor(owed: Long, terms: CreditTerms): Long {
        if (owed <= 0) return 0
        val share = IncomeEstimate.scale(owed, terms.minimumBp, 10_000)
        return maxOf(share, terms.minimumFloorMinor).coerceAtMost(owed)
    }

    /** One month's interest on what is owed. */
    fun monthlyInterestMinor(owed: Long, aprBp: Int): Long =
        if (owed <= 0 || aprBp <= 0) 0 else IncomeEstimate.scale(owed, aprBp, 120_000)

    /**
     * The next time a day of the month comes round, on or after [from], clamped to short months.
     */
    fun onDayFrom(from: LocalDate, day: Int): LocalDate {
        require(day in 1..31) { "Choose a day between 1 and 31." }
        val month = YearMonth.from(from)
        val thisMonth = month.atDay(minOf(day, month.lengthOfMonth()))
        if (thisMonth >= from) return thisMonth
        val nextMonth = month.plusMonths(1)
        return nextMonth.atDay(minOf(day, nextMonth.lengthOfMonth()))
    }

    /**
     * Paying only the minimum, month after month, with nothing new charged. Null when the minimum
     * never covers the interest, so the balance would not clear.
     */
    fun minimumOnlyPayoff(owed: Long, terms: CreditTerms): CardPayoff? {
        if (owed <= 0) return CardPayoff(0, 0)
        var balance = owed
        var interest = 0L
        for (month in 1..MAX_MONTHS) {
            val charge = monthlyInterestMinor(balance, terms.aprBp)
            val payment = minimumPaymentMinor(Math.addExact(balance, charge), terms)
            if (payment <= charge) return null
            interest = Math.addExact(interest, charge)
            balance = Math.addExact(balance, charge) - payment
            if (balance <= 0) return CardPayoff(month, interest)
        }
        return null
    }
}

data class LoanTerms(
    /** What was borrowed. */
    val principalMinor: Long,
    /** Annual interest rate, in basis points. */
    val annualRateBp: Int,
    /** How often a payment falls due; one of [RecurringSchedule.frequencies]. */
    val frequency: String,
    /** How many payments the loan runs for. */
    val termPayments: Int,
    /** The agreed instalment; zero asks for it to be worked out from the other terms. */
    val instalmentMinor: Long,
    val firstPaymentDate: LocalDate,
)

/** How one payment divides between the cost of the loan and the debt itself. */
data class LoanSplit(
    val interestMinor: Long,
    val principalMinor: Long,
    /** Anything paid beyond what is owed, which belongs to no part of the loan. */
    val overpaymentMinor: Long,
)

data class LoanPeriod(
    val number: Int,
    val date: LocalDate,
    val paymentMinor: Long,
    val interestMinor: Long,
    val principalMinor: Long,
    /** What is still owed once this payment has been made. */
    val balanceMinor: Long,
)

data class LoanProjection(
    val periods: List<LoanPeriod>,
    val totalInterestMinor: Long,
    val payoffDate: LocalDate?,
) {
    val clears
        get() = payoffDate != null
}

object LoanMath {
    /** Past this a projection is reported as not clearing. */
    const val MAX_PERIODS = 1200

    fun validate(terms: LoanTerms) {
        require(terms.principalMinor in 1..Money.MAX_MINOR) { "Enter the amount borrowed." }
        require(terms.annualRateBp in 0..100_000) {
            "Enter an interest rate between 0% and 1,000%."
        }
        // Interest needs an exact number of periods a year, so a fixed-day repeat is not accepted.
        require(terms.frequency in RecurringSchedule.frequencies) {
            "Choose how often the payment falls due."
        }
        require(terms.termPayments in 1..MAX_PERIODS) {
            "A loan runs for 1 to $MAX_PERIODS payments."
        }
        require(terms.instalmentMinor in 0..Money.MAX_MINOR) { "Enter a smaller instalment." }
    }

    fun periodsPerYear(terms: LoanTerms): Int = Schedules.periodsPerYear(terms.frequency)

    /** One period's interest on what is still owed. */
    fun periodInterestMinor(outstanding: Long, annualRateBp: Int, periodsPerYear: Int): Long {
        require(periodsPerYear in 1..365) { "Choose a supported payment frequency." }
        if (outstanding <= 0 || annualRateBp <= 0) return 0
        return IncomeEstimate.scale(
            outstanding,
            annualRateBp,
            Math.multiplyExact(10_000, periodsPerYear),
        )
    }

    /**
     * How a payment divides. Interest comes first, as a lender applies it; whatever is left reduces
     * the debt, and anything beyond the debt is an overpayment that belongs nowhere on the loan.
     */
    fun split(
        outstanding: Long,
        paymentMinor: Long,
        annualRateBp: Int,
        periodsPerYear: Int,
    ): LoanSplit {
        require(paymentMinor >= 0) { "Enter a payment of zero or more." }
        val owed = outstanding.coerceAtLeast(0)
        val interest =
            periodInterestMinor(owed, annualRateBp, periodsPerYear).coerceAtMost(paymentMinor)
        val toward = paymentMinor - interest
        val principal = toward.coerceAtMost(owed)
        return LoanSplit(interest, principal, toward - principal)
    }

    /**
     * The level payment that clears [LoanTerms.principalMinor] over its term. Rounded up to the
     * cent, as a lender does: rounding down would leave a few cents owing after the last scheduled
     * payment, so the term would appear to need one more. The final payment takes up the slack.
     */
    fun instalmentMinor(terms: LoanTerms): Long {
        validate(terms)
        val periods = terms.termPayments
        val principal = BigDecimal.valueOf(terms.principalMinor)
        if (terms.annualRateBp == 0)
            return principal.divide(BigDecimal(periods), 0, RoundingMode.UP).longValueExact()
        val context = MathContext.DECIMAL64
        val rate =
            BigDecimal(terms.annualRateBp)
                .divide(BigDecimal(10_000L * periodsPerYear(terms)), context)
        val growth = BigDecimal.ONE.add(rate).pow(periods, context)
        return principal
            .multiply(rate, context)
            .multiply(growth, context)
            .divide(growth.subtract(BigDecimal.ONE), context)
            .setScale(0, RoundingMode.CEILING)
            .longValueExact()
    }

    /**
     * Every payment from here to the end, given what is still owed. [extraMinor] is added to each
     * payment. The projection stops early, with no payoff date, when a payment never covers the
     * interest.
     */
    fun project(
        outstanding: Long,
        terms: LoanTerms,
        today: LocalDate,
        extraMinor: Long = 0,
    ): LoanProjection {
        validate(terms)
        require(extraMinor in 0..Money.MAX_MINOR) { "Enter a smaller extra payment." }
        val owed = outstanding.coerceAtLeast(0)
        if (owed == 0L) return LoanProjection(emptyList(), 0, null)
        val instalment =
            Math.addExact(
                terms.instalmentMinor.takeIf { it > 0 } ?: instalmentMinor(terms),
                extraMinor,
            )
        val perYear = periodsPerYear(terms)
        var balance = owed
        var interestTotal = 0L
        var date =
            Schedules.upcoming(
                terms.firstPaymentDate,
                terms.frequency,
                today,
                today.plusYears(100),
            ) ?: terms.firstPaymentDate
        val periods = mutableListOf<LoanPeriod>()
        for (number in 1..MAX_PERIODS) {
            val split = split(balance, instalment, terms.annualRateBp, perYear)
            // A payment that does not cover the interest leaves the debt growing; say so instead of
            // drawing a schedule that never ends.
            if (split.principalMinor <= 0) return LoanProjection(periods, interestTotal, null)
            balance -= split.principalMinor
            interestTotal = Math.addExact(interestTotal, split.interestMinor)
            periods +=
                LoanPeriod(
                    number,
                    date,
                    split.interestMinor + split.principalMinor,
                    split.interestMinor,
                    split.principalMinor,
                    balance,
                )
            if (balance <= 0) return LoanProjection(periods, interestTotal, date)
            date = Schedules.next(date, terms.frequency, terms.firstPaymentDate)
        }
        return LoanProjection(periods, interestTotal, null)
    }
}

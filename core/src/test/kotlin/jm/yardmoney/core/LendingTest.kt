package jm.yardmoney.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class LendingTest {
    private val card =
        CreditTerms(
            creditLimitMinor = 15_000_000,
            statementDay = 25,
            paymentDueDay = 15,
            aprBp = 4_200,
            minimumBp = 500,
            minimumFloorMinor = 100_000,
        )

    @Test
    fun whatIsOwedComesFromTheNegativeSideOfTheBalance() {
        assertEquals(500_000L, owedMinor(-500_000))
        // A card in credit owes nothing, rather than owing a negative amount.
        assertEquals(0L, owedMinor(12_000))
        assertEquals(0L, owedMinor(0))
    }

    @Test
    fun utilisationAndHeadroomReadOffTheLimit() {
        assertEquals(.4f, CreditCardMath.utilisation(6_000_000, card.creditLimitMinor), .001f)
        assertEquals(9_000_000L, CreditCardMath.availableMinor(6_000_000, card.creditLimitMinor))
        // Over the limit shows as full, not as more than full, and leaves no headroom.
        assertEquals(1f, CreditCardMath.utilisation(20_000_000, card.creditLimitMinor), .001f)
        assertEquals(0L, CreditCardMath.availableMinor(20_000_000, card.creditLimitMinor))
        // A charge card with no preset limit has no utilisation to show.
        assertEquals(0f, CreditCardMath.utilisation(6_000_000, 0), .001f)
    }

    @Test
    fun theMinimumIsThePercentageOrTheFloorWhicheverIsLarger() {
        // 5% of J$60,000 is J$3,000, comfortably above the J$1,000 floor.
        assertEquals(300_000L, CreditCardMath.minimumPaymentMinor(6_000_000, card))
        // 5% of J$1,000 is J$50, so the floor applies instead.
        assertEquals(100_000L, CreditCardMath.minimumPaymentMinor(100_000, card))
        // Never more than the whole balance, whatever the floor says.
        assertEquals(40_000L, CreditCardMath.minimumPaymentMinor(40_000, card))
        assertEquals(0L, CreditCardMath.minimumPaymentMinor(0, card))
    }

    @Test
    fun monthlyInterestIsTheAnnualRateOverTwelve() {
        // 42% a year on J$100,000 is 3.5% a month, or J$3,500.
        assertEquals(350_000L, CreditCardMath.monthlyInterestMinor(10_000_000, 4_200))
        assertEquals(0L, CreditCardMath.monthlyInterestMinor(10_000_000, 0))
        assertEquals(0L, CreditCardMath.monthlyInterestMinor(0, 4_200))
    }

    @Test
    fun statementAndDueDaysClampToShortMonthsAndRollForward() {
        assertEquals(
            LocalDate.of(2026, 1, 25),
            CreditCardMath.onDayFrom(LocalDate.of(2026, 1, 10), 25),
        )
        // The day has passed, so the next one is next month.
        assertEquals(
            LocalDate.of(2026, 2, 15),
            CreditCardMath.onDayFrom(LocalDate.of(2026, 1, 20), 15),
        )
        // February has no 31st; the month's last day stands in.
        assertEquals(
            LocalDate.of(2026, 2, 28),
            CreditCardMath.onDayFrom(LocalDate.of(2026, 2, 1), 31),
        )
        // Today itself counts as the day coming round.
        assertEquals(
            LocalDate.of(2026, 1, 25),
            CreditCardMath.onDayFrom(LocalDate.of(2026, 1, 25), 25),
        )
    }

    @Test
    fun payingOnlyTheMinimumClearsSlowlyAndCostsInterest() {
        val payoff = requireNotNull(CreditCardMath.minimumOnlyPayoff(6_000_000, card))
        assertTrue("takes years at the minimum", payoff.months > 60)
        assertTrue("interest outweighs nothing", payoff.interestMinor > 0)
        assertEquals(CardPayoff(0, 0), CreditCardMath.minimumOnlyPayoff(0, card))
    }

    @Test
    fun aMinimumBelowTheInterestNeverClearsTheBalance() {
        // 1% a month against 42% a year: the balance grows however long it is paid.
        val hopeless = card.copy(minimumBp = 100, minimumFloorMinor = 0)
        assertNull(CreditCardMath.minimumOnlyPayoff(6_000_000, hopeless))
    }

    private val loan =
        LoanTerms(
            principalMinor = 60_000_000,
            annualRateBp = 1_200,
            frequency = "MONTHLY",
            termPayments = 24,
            instalmentMinor = 0,
            firstPaymentDate = LocalDate.of(2026, 2, 1),
        )

    @Test
    fun periodInterestDividesTheAnnualRateByThePeriodsInAYear() {
        // 12% a year on J$600,000, monthly, is 1% or J$6,000.
        assertEquals(600_000L, LoanMath.periodInterestMinor(60_000_000, 1_200, 12))
        // The same loan paid weekly costs a week's worth instead.
        assertEquals(138_462L, LoanMath.periodInterestMinor(60_000_000, 1_200, 52))
        assertEquals(0L, LoanMath.periodInterestMinor(60_000_000, 0, 12))
        assertEquals(0L, LoanMath.periodInterestMinor(0, 1_200, 12))
    }

    @Test
    fun interestComesOffAPaymentFirstAndTheRestReducesTheDebt() {
        val split = LoanMath.split(60_000_000, 2_825_000, 1_200, 12)
        assertEquals(600_000L, split.interestMinor)
        assertEquals(2_225_000L, split.principalMinor)
        assertEquals(0L, split.overpaymentMinor)
        assertEquals(2_825_000L, split.interestMinor + split.principalMinor)
    }

    @Test
    fun aPaymentBelowTheInterestPutsNothingTowardTheDebt() {
        val split = LoanMath.split(60_000_000, 400_000, 1_200, 12)
        assertEquals(400_000L, split.interestMinor)
        assertEquals(0L, split.principalMinor)
        assertEquals(0L, split.overpaymentMinor)
    }

    @Test
    fun payingMoreThanIsOwedLeavesAnOverpaymentThatBelongsNowhereOnTheLoan() {
        val split = LoanMath.split(1_000_000, 2_000_000, 1_200, 12)
        assertEquals(10_000L, split.interestMinor)
        assertEquals(1_000_000L, split.principalMinor)
        assertEquals(990_000L, split.overpaymentMinor)
    }

    @Test
    fun theInstalmentIsTheLevelPaymentThatClearsTheTerm() {
        // J$600,000 at 12% over 24 monthly payments is J$28,244.09, rounded up to the cent.
        assertEquals(2_824_409L, LoanMath.instalmentMinor(loan))
        // With no interest it is simply the principal spread over the term, rounded up so the
        // last payment never leaves a cent behind.
        assertEquals(2_500_000L, LoanMath.instalmentMinor(loan.copy(annualRateBp = 0)))
    }

    @Test
    fun theProjectionClearsTheLoanOnItsLastScheduledDate() {
        val projection = LoanMath.project(60_000_000, loan, LocalDate.of(2026, 1, 15))
        assertTrue(projection.clears)
        // Rounding the instalment up keeps the term at exactly its twenty-four payments.
        assertEquals(24, projection.periods.size)
        assertEquals(LocalDate.of(2026, 2, 1), projection.periods.first().date)
        assertEquals(LocalDate.of(2028, 1, 1), projection.payoffDate)
        assertEquals(0L, projection.periods.last().balanceMinor)
        // The last payment takes up the slack, so it is no larger than the rest.
        assertTrue(projection.periods.last().paymentMinor <= LoanMath.instalmentMinor(loan))
        // Every period's principal together repays exactly what was owed.
        assertEquals(
            60_000_000L,
            Money.sum(projection.periods.map { it.principalMinor }),
        )
        assertEquals(
            projection.totalInterestMinor,
            Money.sum(projection.periods.map { it.interestMinor }),
        )
        assertTrue(projection.totalInterestMinor > 0)
    }

    @Test
    fun earlyPeriodsAreMostlyInterestAndLaterOnesMostlyPrincipal() {
        val periods = LoanMath.project(60_000_000, loan, LocalDate.of(2026, 1, 15)).periods
        assertTrue(periods.first().interestMinor > periods.last().interestMinor)
        assertTrue(periods.first().principalMinor < periods.last().principalMinor)
    }

    @Test
    fun payingExtraShortensTheLoanAndCostsLessInterest() {
        val plain = LoanMath.project(60_000_000, loan, LocalDate.of(2026, 1, 15))
        val extra = LoanMath.project(60_000_000, loan, LocalDate.of(2026, 1, 15), 1_000_000)
        assertTrue(extra.periods.size < plain.periods.size)
        assertTrue(extra.totalInterestMinor < plain.totalInterestMinor)
        assertTrue(requireNotNull(extra.payoffDate) < requireNotNull(plain.payoffDate))
    }

    @Test
    fun aProjectionStartsFromTheNextPaymentDateNotTheFirstOneEverDue() {
        val projection = LoanMath.project(30_000_000, loan, LocalDate.of(2026, 8, 10))
        assertEquals(LocalDate.of(2026, 9, 1), projection.periods.first().date)
    }

    @Test
    fun anInstalmentThatNeverCoversTheInterestReportsNoPayoff() {
        val stuck = loan.copy(instalmentMinor = 100_000)
        val projection = LoanMath.project(60_000_000, stuck, LocalDate.of(2026, 1, 15))
        assertFalse(projection.clears)
        assertNull(projection.payoffDate)
    }

    @Test
    fun aClearedLoanHasNothingLeftToProject() {
        val projection = LoanMath.project(0, loan, LocalDate.of(2026, 1, 15))
        assertTrue(projection.periods.isEmpty())
        assertEquals(0L, projection.totalInterestMinor)
    }

    @Test
    fun loanTermsAreCheckedBeforeTheyAreUsed() {
        assertThrows(IllegalArgumentException::class.java) {
            LoanMath.validate(loan.copy(principalMinor = 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LoanMath.validate(loan.copy(termPayments = 0))
        }
        // A fixed-day repeat has no exact number of periods a year, so interest cannot be worked
        // out from it.
        assertThrows(IllegalArgumentException::class.java) {
            LoanMath.validate(loan.copy(frequency = "CUSTOM"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CreditCardMath.validate(card.copy(statementDay = 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CreditCardMath.validate(card.copy(minimumBp = 10_001))
        }
    }
}

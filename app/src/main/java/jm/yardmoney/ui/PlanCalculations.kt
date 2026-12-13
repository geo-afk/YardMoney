package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/** First payday after today, following the profile's schedule. */
internal fun nextPayday(p: Profile, today: LocalDate): LocalDate {
    var d = LocalDate.parse(p.nextPayday)
    if (p.frequency == "IRREGULAR") return today.plusDays(14)
    do {
        d =
            PaySchedule.nextAfter(d, PayFrequency.valueOf(p.frequency), p.anchorDay, p.secondDay)
                ?: today.plusDays(14)
    } while (d <= today)
    return d
}

internal fun planNetAnnual(data: FinanceSnapshot, today: LocalDate): Long {
    val p = requireNotNull(data.ledger.profile)
    return p.actualNetMinor?.let { IncomeEstimate.annual(it, p.incomeFrequency) }
        ?: p.grossMinor?.let {
            IncomeEstimate.calculate(it, p.incomeFrequency, LocalDate.parse(p.nextPayday)).net
        }
        ?: IncomeEstimate.annual(p.typicalNetMinor, p.frequency)
}

internal fun templateFor(data: FinanceSnapshot, c: Commitment): BillTemplate? =
    data.templates.firstOrNull { it.id == c.occurrenceKey.substringBefore('@') }

internal fun plannedDue(data: FinanceSnapshot): List<CommitmentBalance> =
    data.ledger.commitments.filter { row ->
        row.remainingMinor > 0 &&
            (templateFor(data, row.commitment)?.active != false) &&
            (row.commitment.dueDate == null ||
                row.commitment.dueDate <= requireNotNull(data.ledger.profile).nextPayday)
    }

/**
 * The account a payment against [c] moves money into: a pardna's throws pay into the pardna
 * account, and a loan or card payment pays down the account its series names. Null when the
 * payment simply leaves an account, as an ordinary bill does.
 */
internal fun paymentDestinationAccountId(data: FinanceSnapshot, c: Commitment): String? {
    val template = templateFor(data, c) ?: return null
    val destination =
        FinanceRepository.pardnaAccountId(template.id) ?: template.liabilityAccountId ?: return null
    return destination.takeIf { id -> data.ledger.accounts.any { it.account.id == id } }
}

internal fun commitmentBucket(data: FinanceSnapshot, c: Commitment): String =
    templateFor(data, c)?.bucket ?: if (c.kind == "SAVINGS") "SAVINGS" else "NEEDS"

internal data class PlanTotals(
    val income: Long,
    val allocation: List<Long>,
    val spent: List<Long>,
    val committed: List<Long>,
)

internal fun planTotals(data: FinanceSnapshot, today: LocalDate): PlanTotals {
    val p = requireNotNull(data.ledger.profile)
    val annual = planNetAnnual(data, today)
    // The stored pay schedule defines the money available in this pay period.
    val divisor =
        when (p.frequency) {
            "DAILY" -> 365
            "WEEKLY" -> 52
            "FORTNIGHTLY" -> 26
            "TWICE_MONTHLY" -> 24
            "YEARLY" -> 1
            else -> 12
        }
    val income = IncomeEstimate.scale(annual, 1, divisor)
    val committed =
        listOf("NEEDS", "WANTS", "SAVINGS").map { bucket ->
            Money.sum(
                plannedDue(data)
                    .filter { commitmentBucket(data, it.commitment) == bucket }
                    .map { it.remainingMinor }
            )
        }
    return PlanTotals(
        income,
        BudgetSplit(p.needsBp, p.wantsBp, p.savingsBp).allocate(income),
        budgetUsage(data, today).used,
        committed,
    )
}

internal fun safe(data: FinanceSnapshot, today: LocalDate): SafeToSpend {
    val p = requireNotNull(data.ledger.profile)
    // Preserve the cash-based plan for existing users until they configure Income.
    if (p.grossMinor == null && p.actualNetMinor == null)
        return BudgetEngine.safeToSpend(
            Money.sum(data.ledger.accounts.filter { it.account.included }.map { it.balanceMinor }),
            plannedDue(data).map {
                Reserve(
                    it.commitment.id,
                    it.remainingMinor,
                    it.commitment.dueDate?.let(LocalDate::parse),
                )
            },
            today,
            LocalDate.parse(p.nextPayday),
        )
    val totals = planTotals(data, today)
    val spent = Money.sum(totals.spent.take(2))
    val reserved = Money.sum(totals.committed.take(2)) + totals.allocation[2]
    val left = totals.income - spent - reserved
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, LocalDate.parse(p.nextPayday))
    return SafeToSpend(
        totals.income - spent,
        reserved,
        left,
        days,
        if (days > 0) left.coerceAtLeast(0) / days else null,
    )
}

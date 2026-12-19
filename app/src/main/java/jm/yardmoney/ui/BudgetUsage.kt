package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/** The accounts whose income the 50/30/20 split shares out. */
internal fun budgetAccountIds(data: FinanceSnapshot): Set<String> =
    data.budgetAccountIds
        ?: data.ledger.accounts.filter { it.account.budgetSplit }.map { it.account.id }.toSet()

/**
 * Income that the split shares out: income received on an account with Needs/Wants/Savings on.
 * Interest on savings, a bond's coupon or cash someone handed over stays out unless that account
 * has the split on. A record with no account entry at all, which only older test data has, counts.
 */
internal fun budgetIncome(data: FinanceSnapshot, income: List<MoneyTransaction>): List<MoneyTransaction> {
    val budget = budgetAccountIds(data)
    val ids = income.map { it.id }.toSet()
    val landed =
        data.accountEntries
            .filter { it.transactionId in ids }
            .groupBy({ it.transactionId }, { it.accountId })
    return income.filter { tx -> landed[tx.id]?.any { it in budget } ?: true }
}

internal fun budgetUsage(data: FinanceSnapshot, today: LocalDate): BudgetUsage {
    val p = requireNotNull(data.ledger.profile)
    val current =
        data.ledger.transactions.filter { it.date >= p.periodStart && it.date <= today.toString() }
    val income =
        Money.sum(budgetIncome(data, current.filter { it.kind == "INCOME" }).map { it.amountMinor })
    val allocated = BudgetSplit(p.needsBp, p.wantsBp, p.savingsBp).allocate(income)
    val used =
        listOf("NEEDS", "WANTS", "SAVINGS")
            .map { bucket ->
                Money.sum(bucketCategories(data.splits, current, bucket).map { it.second })
            }
            .toMutableList()
    val savingsAccounts =
        data.savingsAccountIds
            ?: data.ledger.accounts
                .filter { it.account.kind == "SAVINGS" }
                .map { it.account.id }
                .toSet()
    val transfers = current.filter { it.kind == "TRANSFER" }.map { it.id }.toSet()
    val saved =
        Money.sum(
            data.accountEntries
                .filter { it.transactionId in transfers && it.accountId in savingsAccounts }
                .map { it.signedMinor }
        )
    used[2] = Math.addExact(used[2], saved)
    return BudgetUsage(income, allocated, used)
}

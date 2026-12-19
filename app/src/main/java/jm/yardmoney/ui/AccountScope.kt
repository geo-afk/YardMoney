package jm.yardmoney.ui

import jm.yardmoney.core.Money
import jm.yardmoney.data.*

/**
 * Premiums paid on an insurance account's own schedule. They move money out of a bank account,
 * not the policy, so they are found through the bill they settled; this puts them on the policy's
 * Premiums tab as well as on the bank account that paid. Any other kind of account has none.
 */
internal fun policyPayments(data: FinanceSnapshot, accountId: String): Set<String> {
    val kind = data.ledger.accounts.find { it.account.id == accountId }?.account?.kind
    if (kind == null || accountFamily(kind) != AccountFamily.INSURANCE) return emptySet()
    val series =
        data.templates
            .filter { it.accountId == accountId || it.liabilityAccountId == accountId }
            .map { "${it.id}@" }
    val owed =
        data.ledger.commitments
            .filter { due ->
                due.commitment.accountId == accountId ||
                    series.any { due.commitment.occurrenceKey.startsWith(it) }
            }
            .map { it.commitment.id }
            .toSet()
    // Claim payouts land in a bank account too, and are linked from the claim they paid.
    val claims = data.accountTypes.claims(accountId).mapNotNull { it.paidTransactionId }
    return data.settlements.filter { it.commitmentId in owed }.map { it.transactionId }.toSet() + claims
}

// A single projection feeds every destination, so account filters cannot drift between charts and
// lists.
internal fun scopedFinance(data: FinanceSnapshot, accountId: String?): FinanceSnapshot {
    if (accountId == null || data.ledger.accounts.none { it.account.id == accountId }) return data
    val ids =
        data.accountEntries.filter { it.accountId == accountId }.map { it.transactionId }.toSet() +
            policyPayments(data, accountId)
    val receipts = data.receipt.receipts.filter { it.transactionId in ids }
    val receiptIds = receipts.map { it.id }.toSet()
    val items = data.receiptItems.filter { it.receiptId in receiptIds }
    val itemIds = items.map { it.id }.toSet()
    val contributions = data.contributions.filter { it.transactionId in ids }
    val goalIds = contributions.map { it.goalId }.toSet()
    return data.copy(
        ledger =
            data.ledger.copy(
                accounts = data.ledger.accounts.filter { it.account.id == accountId },
                transactions = data.ledger.transactions.filter { it.id in ids },
                // A pardna's throws are its own series even though no account pays them yet.
                commitments =
                    data.ledger.commitments.filter {
                        it.commitment.accountId == accountId ||
                            it.commitment.occurrenceKey.startsWith(
                                "${FinanceRepository.pardnaTemplateId(accountId)}@"
                            )
                    },
                goals =
                    data.ledger.goals
                        .filter { it.goal.id in goalIds }
                        .map { g ->
                            g.copy(
                                goal = g.goal.copy(initialSavedMinor = 0),
                                contributedMinor =
                                    Money.sum(
                                        contributions
                                            .filter { it.goalId == g.goal.id }
                                            .map { it.amountMinor }
                                    ),
                            )
                        },
            ),
        receipt =
            data.receipt.copy(
                receipts = receipts,
                prices = data.receipt.prices.filter { it.itemId in itemIds },
                drafts = emptyList(),
            ),
        splits = data.splits.filter { it.transactionId in ids },
        // Explicit account limits override shared guidelines for the same category and bucket.
        limits =
            data.limits
                .filter { it.accountId == null || it.accountId == accountId }
                .groupBy { it.bucket to it.category.lowercase() }
                .map { (_, rows) ->
                    rows.firstOrNull { it.accountId == accountId } ?: rows.first()
                },
        accountEntries = data.accountEntries.filter { it.transactionId in ids },
        templates = data.templates.filter { it.accountId == accountId },
        contributions = contributions,
        receiptItems = items,
        // A goal's items go wherever the goal goes, so a scoped view never lists items for a goal
        // it has filtered out.
        accountTypes =
            data.accountTypes.copy(
                goalItems = data.accountTypes.goalItems.filter { it.goalId in goalIds }
            ),
        budgetAccountIds = budgetAccountIds(data),
        savingsAccountIds =
            data.ledger.accounts
                .filter { it.account.kind == "SAVINGS" }
                .map { it.account.id }
                .toSet(),
    )
}

package jm.yardmoney.ui

import java.time.LocalDate
import java.time.YearMonth
import jm.yardmoney.core.BudgetSplit
import jm.yardmoney.core.Csv
import jm.yardmoney.core.Money
import jm.yardmoney.core.PardnaMath
import jm.yardmoney.data.AccountBalance
import jm.yardmoney.data.FinanceSnapshot
import jm.yardmoney.data.MoneyTransaction
import jm.yardmoney.data.plan
import jm.yardmoney.data.spreadsheetSafe

/*
 * Figures some account kinds need that the others don't: a cash account's statement, the hands
 * a pardna has paid out and still owes you, and the savings share waiting in each bank account
 * that splits its pay. They are worked out here, away from any screen, so they can be tested.
 */

/**
 * Plan's tabs for the account in view. A cash account plans from what it holds, so it shows only
 * Overview, with Income when pay lands in it and Recurring when [cashRecurring] is switched on in
 * Settings. Every other account, and "All accounts", keeps all three.
 */
internal fun planTabs(kind: String?, receivesPay: Boolean, cashRecurring: Boolean): List<String> =
    if (kind != null && accountFamily(kind) == AccountFamily.CASH)
        listOfNotNull(
            "Overview",
            "Income".takeIf { receivesPay },
            "Recurring".takeIf { cashRecurring },
        )
    else listOf("Overview", "Income", "Recurring")

/** Plan's tabs for what [data] shows; see [planTabs]. */
internal fun planTabs(data: FinanceSnapshot, scope: String?, cashRecurring: Boolean): List<String> {
    val one = scope?.let { id -> data.ledger.accounts.find { it.account.id == id }?.account }
    return planTabs(
        one?.kind,
        one != null && data.ledger.profile?.incomeAccountId == one.id,
        cashRecurring,
    )
}

/** One line of an account statement: the record, what it did to the balance, and the balance after. */
internal data class StatementLine(val tx: MoneyTransaction, val signedMinor: Long, val balanceMinor: Long)

/** One month of an account: what it opened with, every record in date order, and what it closed with. */
internal data class AccountStatement(
    val month: YearMonth,
    val openingMinor: Long,
    val lines: List<StatementLine>,
    val closingMinor: Long,
) {
    val inMinor
        get() = Money.sum(lines.filter { it.signedMinor > 0 }.map { it.signedMinor })

    val outMinor
        get() = Money.sum(lines.filter { it.signedMinor < 0 }.map { -it.signedMinor })
}

/**
 * The statement of [row] for [month]. The opening balance is the account's starting figure plus
 * everything before the month; each line adds its own entry, so the last balance is the closing one.
 */
internal fun accountStatement(
    data: FinanceSnapshot,
    row: AccountBalance,
    month: YearMonth,
): AccountStatement {
    val id = row.account.id
    val first = month.atDay(1).toString()
    val last = month.atEndOfMonth().toString()
    val signed =
        data.accountEntries
            .filter { it.accountId == id }
            .groupBy { it.transactionId }
            .mapValues { (_, entries) -> Money.sum(entries.map { it.signedMinor }) }
    val dated = data.ledger.transactions.filter { it.id in signed }
    val opening =
        Math.addExact(
            row.account.openingMinor,
            Money.sum(dated.filter { it.date < first }.map { signed.getValue(it.id) }),
        )
    var balance = opening
    val lines =
        dated
            .filter { it.date in first..last }
            .sortedWith(compareBy<MoneyTransaction> { it.date }.thenBy { it.id })
            .map { tx ->
                val amount = signed.getValue(tx.id)
                balance = Math.addExact(balance, amount)
                StatementLine(tx, amount, balance)
            }
    return AccountStatement(month, opening, lines, balance)
}

/** The statement as CSV, safe to open in a spreadsheet, with the opening and closing balances. */
internal fun statementCsv(accountName: String, statement: AccountStatement): String = buildString {
    fun row(vararg cells: String) {
        append(cells.joinToString(",") { Csv.text(spreadsheetSafe(it)) })
        append("\r\n")
    }
    row("account", accountName)
    row("month", statement.month.toString())
    row("date", "type", "description", "category", "amount", "balance")
    row(
        statement.month.atDay(1).toString(),
        "OPENING",
        "Opening balance",
        "",
        "",
        Money.input(statement.openingMinor),
    )
    statement.lines.forEach {
        row(
            it.tx.date,
            it.tx.kind,
            it.tx.description,
            it.tx.category,
            Money.input(it.signedMinor),
            Money.input(it.balanceMinor),
        )
    }
    row(
        statement.month.atEndOfMonth().toString(),
        "CLOSING",
        "Closing balance",
        "",
        "",
        Money.input(statement.closingMinor),
    )
}

/** A pardna hand that has come round and is still sitting in the pardna, ready to be moved. */
internal data class PardnaPayout(val amountMinor: Long, val handsWaiting: Int, val finished: Boolean)

/**
 * What is ready to come out of the pardna [row] on [today]: each hand that has come round but has
 * not been moved out yet, or, once the last round is past, whatever the pardna still holds. Hands
 * moved out are counted by money, not by records: everything transferred out of the pardna, divided
 * by one hand's pool and rounded down. So one transfer for two hands counts as two, and a part
 * payment counts as none until the rest follows. Nothing new needs storing.
 */
internal fun pardnaPayout(data: FinanceSnapshot, row: AccountBalance, today: LocalDate): PardnaPayout? {
    val id = row.account.id
    val plan =
        data.accountTypes.pardna(id)?.plan()?.takeIf {
            runCatching { PardnaMath.validate(it) }.isSuccess
        } ?: return null
    val progress = PardnaMath.progress(plan, today)
    val transfers = data.ledger.transactions.filter { it.kind == "TRANSFER" }.map { it.id }.toSet()
    val movedOutMinor =
        Money.sum(
            data.accountEntries
                .filter { it.accountId == id && it.transactionId in transfers && it.signedMinor < 0 }
                .map { -it.signedMinor }
        )
    val hand = PardnaMath.drawMinor(plan)
    val handsMoved = (movedOutMinor / hand).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val waiting = (progress.drawsDue - handsMoved).coerceAtLeast(0)
    val held = row.balanceMinor
    return when {
        held <= 0 -> null
        waiting > 0 ->
            PardnaPayout(minOf(held, Math.multiplyExact(hand, waiting.toLong())), waiting, progress.complete)
        progress.complete -> PardnaPayout(held, 0, true)
        else -> null
    }
}

/** The accounts a pardna payout can go to: cash first, then every other account but pardnas. */
internal fun payoutDestinations(data: FinanceSnapshot, pardnaId: String): List<AccountBalance> =
    data.ledger.accounts
        .filter { it.account.id != pardnaId && it.account.kind != "PARDNA" }
        .sortedBy { if (it.account.kind == "CASH") 0 else 1 }

/** One bank account's part of the savings share: what this period's pay set aside, and what moved. */
internal data class LinkedSavingsRow(
    val account: AccountBalance,
    val shareMinor: Long,
    val movedMinor: Long,
) {
    /** Savings share still sitting in the bank account. */
    val waitingMinor
        get() = (shareMinor - movedMinor).coerceAtLeast(0)
}

internal data class LinkedSavings(val balanceMinor: Long, val rows: List<LinkedSavingsRow>) {
    /** This account's balance and every share not moved yet: what saving comes to, all told. */
    val totalMinor
        get() = Money.sum(listOf(balanceMinor) + rows.map { it.waitingMinor })
}

/**
 * The savings account [savings] together with the Savings share of this pay period's income in every
 * account that splits its pay ([budgetAccountIds]). For each, the share is the Savings part of the
 * income that landed there since the period began; moved is what has gone from that account into any
 * savings account since then.
 */
internal fun linkedSavings(data: FinanceSnapshot, savings: AccountBalance, today: LocalDate): LinkedSavings {
    val profile = data.ledger.profile ?: return LinkedSavings(savings.balanceMinor, emptyList())
    val current =
        data.ledger.transactions.filter { it.date >= profile.periodStart && it.date <= today.toString() }
    val income = current.filter { it.kind == "INCOME" }.map { it.id }.toSet()
    val transfers = current.filter { it.kind == "TRANSFER" }.map { it.id }.toSet()
    val savingsAccounts =
        data.ledger.accounts.filter { it.account.kind == "SAVINGS" }.map { it.account.id }.toSet()
    val byTransaction = data.accountEntries.groupBy { it.transactionId }
    val split = BudgetSplit(profile.needsBp, profile.wantsBp, profile.savingsBp)
    val budget = budgetAccountIds(data)
    val rows =
        data.ledger.accounts
            .filter { it.account.id in budget && it.account.id != savings.account.id }
            .map { bank ->
                val id = bank.account.id
                val received =
                    Money.sum(
                        data.accountEntries
                            .filter { it.accountId == id && it.transactionId in income && it.signedMinor > 0 }
                            .map { it.signedMinor }
                    )
                val moved =
                    Money.sum(
                        transfers.mapNotNull { tx ->
                            val entries = byTransaction[tx].orEmpty()
                            val out = entries.firstOrNull { it.accountId == id && it.signedMinor < 0 }
                            val into = entries.firstOrNull { it.accountId in savingsAccounts && it.signedMinor > 0 }
                            if (out != null && into != null) into.signedMinor else null
                        }
                    )
                LinkedSavingsRow(bank, split.allocate(received)[2], moved)
            }
    return LinkedSavings(savings.balanceMinor, rows)
}

package jm.yardmoney.ui

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import jm.yardmoney.core.CreditCardMath
import jm.yardmoney.core.Money
import jm.yardmoney.core.PardnaMath
import jm.yardmoney.core.owedMinor
import jm.yardmoney.data.*

/*
 * What the Record sheet shows about the account it is on, worked out once from the snapshot: the
 * one figure that matters for that kind of account, a meter where there is one, a few short facts,
 * and the record most likely wanted next. Kept apart from the drawing so it can be tested.
 */

internal enum class FactTone {
    PLAIN,
    GOOD,
    WARN,
}

internal data class RecordFact(val text: String, val tone: FactTone = FactTone.PLAIN)

/** A pardna's rounds as dots: how many, how many have come round, and which are yours. */
internal data class RoundDots(val rounds: Int, val done: Int, val yours: List<Int>, val label: String)

internal data class RecordSummary(
    val name: String,
    /** The account kind, or what "All accounts" means, in one line. */
    val kindLine: String,
    /** Null when no single account is in view. */
    val kind: String?,
    val figureLabel: String,
    val figure: String,
    val meter: Float? = null,
    val meterLabel: String? = null,
    val rounds: RoundDots? = null,
    val facts: List<RecordFact> = emptyList(),
    /** The record offered first, and a line saying why. */
    val suggested: RecordChoice? = null,
    val suggestedDetail: String = "",
    /** Everything else that can be recorded here, in the sheet's order. */
    val others: List<RecordChoice> = emptyList(),
)

internal fun recordSummary(data: FinanceSnapshot, scope: String?, today: LocalDate): RecordSummary {
    val choices = recordChoices(data, scope, today)
    val row = scope?.let { id -> data.ledger.accounts.find { it.account.id == id } }
    if (row == null) return allAccountsSummary(data, today, choices)
    val account = row.account
    val id = account.id
    val family = accountFamily(account.kind)
    val schedule = accountScheduleRows(data, id, 50)
    val next = schedule.firstOrNull()
    val kindLine =
        accountKindLabel(account.kind) +
            if (account.included && canFundBudget(account.kind)) " · part of your budget" else ""
    val heroDetail by lazy {
        runCatching { accountHero(data, data, row, today).detail }
            .getOrDefault("")
            .split(" · ")
            .filter { it.isNotBlank() }
            .map { RecordFact(it) }
    }
    fun pick(route: (String) -> Boolean) = choices.firstOrNull { route(it.route) }
    val base =
        RecordSummary(
            account.name,
            kindLine,
            account.kind,
            "Balance",
            Money.format(row.balanceMinor),
        )
    val summary =
        when (family) {
            AccountFamily.EVERYDAY,
            AccountFamily.CASH -> {
                val reserved = Money.sum(schedule.map { it.remainingMinor })
                val last = lastExpense(data, id)
                base.copy(
                    facts =
                        listOfNotNull(
                            RecordFact("Pay lands here", FactTone.GOOD).takeIf {
                                data.ledger.profile?.incomeAccountId == id
                            },
                            RecordFact("${Money.format(reserved)} set aside for bills").takeIf {
                                reserved > 0
                            },
                            next?.let { dueFact(it, today) },
                        ),
                    suggested = pick { it == "record:EXPENSE" },
                    suggestedDetail =
                        last?.let {
                            "Last here: ${it.description.ifBlank { it.category }} " +
                                Money.format(it.amountMinor)
                        } ?: "Money spent from ${account.name}",
                )
            }
            AccountFamily.CARD -> {
                val owed = owedMinor(row.balanceMinor)
                val terms = data.accountTypes.credit(id)?.terms()
                val due =
                    terms?.let {
                        CreditCardMath.onDayFrom(
                            CreditCardMath.onDayFrom(today, it.statementDay),
                            it.paymentDueDay,
                        )
                    }
                val minimum =
                    terms?.takeIf { owed > 0 }?.let {
                        runCatching { CreditCardMath.minimumPaymentMinor(owed, it) }.getOrNull()
                    }
                val pay = pick { it.startsWith("payLiability:") }
                base.copy(
                    figureLabel = "You owe",
                    figure = Money.format(owed),
                    meter =
                        terms?.creditLimitMinor?.takeIf { it > 0 }?.let {
                            (owed.toFloat() / it).coerceIn(0f, 1f)
                        },
                    meterLabel =
                        terms?.takeIf { it.creditLimitMinor > 0 }?.let {
                            "${Money.format(CreditCardMath.availableMinor(owed, it.creditLimitMinor))} " +
                                "of ${Money.format(it.creditLimitMinor)} still available"
                        },
                    facts =
                        listOfNotNull(
                            due?.takeIf { owed > 0 }?.let {
                                RecordFact("Payment due ${whenText(it, today)}", FactTone.WARN)
                            },
                            minimum?.let { RecordFact("Minimum ${Money.format(it)}") },
                            terms?.let { RecordFact("${percent(it.aprBp)} a year") },
                        ),
                    suggested = pay ?: pick { it == "record:EXPENSE" },
                    suggestedDetail =
                        if (pay != null)
                            "Full ${Money.format(owed)}" +
                                (minimum?.let { " or the minimum ${Money.format(it)}" } ?: "")
                        else "Spending on ${account.name}",
                )
            }
            AccountFamily.LOAN -> {
                val owed = owedMinor(row.balanceMinor)
                val terms = data.accountTypes.loan(id)?.terms()
                val repaid = terms?.let { (it.principalMinor - owed).coerceAtLeast(0) }
                base.copy(
                    figureLabel = "You owe",
                    figure = Money.format(owed),
                    meter =
                        terms?.principalMinor?.takeIf { it > 0 }?.let {
                            (repaid!!.toFloat() / it).coerceIn(0f, 1f)
                        },
                    meterLabel =
                        terms?.takeIf { it.principalMinor > 0 }?.let {
                            "${Money.format(repaid!!)} of ${Money.format(it.principalMinor)} paid off"
                        },
                    facts =
                        listOfNotNull(
                            next?.let { dueFact(it, today) },
                            terms?.let { RecordFact("${percent(it.annualRateBp)} a year") },
                        ),
                    suggested = pick { it.startsWith("payLiability:") },
                    suggestedDetail =
                        next?.let {
                            "${Money.format(it.remainingMinor)} due ${dueText(it, today)}"
                        } ?: "Split into interest and what you owe",
                )
            }
            AccountFamily.PARDNA -> {
                val plan =
                    data.accountTypes.pardna(id)?.plan()?.takeIf {
                        runCatching { PardnaMath.validate(it) }.isSuccess
                    }
                val progress = plan?.let { PardnaMath.progress(it, today) }
                val round = progress?.let { (it.roundsDue + 1).coerceAtMost(it.rounds) }
                val throwMinor = plan?.let { PardnaMath.throwMinor(it) }
                val nextYours =
                    plan?.drawPositions?.sorted()?.firstOrNull { it > (progress?.roundsDue ?: 0) }
                base.copy(
                    figureLabel = "Thrown so far",
                    rounds =
                        if (plan != null && progress != null)
                            RoundDots(
                                progress.rounds,
                                progress.roundsDue.coerceAtMost(progress.rounds),
                                plan.drawPositions,
                                "Round ${progress.roundsDue.coerceAtMost(progress.rounds)} " +
                                    "of ${progress.rounds}" +
                                    (nextYours?.let { ", your draw is round $it" } ?: ""),
                            )
                        else null,
                    facts =
                        listOfNotNull(
                            plan?.let { p ->
                                RecordFact(
                                    "${Money.format(PardnaMath.throwMinor(p))} ${frequencyText(p.frequency)}"
                                )
                            },
                            nextYours?.let {
                                RecordFact(
                                    "Your hand: round $it · ${Money.format(PardnaMath.drawMinor(plan!!))}",
                                    FactTone.GOOD,
                                )
                            },
                            progress?.nextThrowDate?.let {
                                RecordFact("Next throw ${whenText(it, today)}", FactTone.WARN)
                            },
                        ),
                    suggested =
                        pick { it.startsWith("pardnaDraw:") }
                            ?: choices.firstOrNull()?.let { first ->
                                throwMinor?.let {
                                    first.copy(label = "Throw ${Money.format(it)}")
                                } ?: first
                            },
                    suggestedDetail =
                        if (pick { it.startsWith("pardnaDraw:") } != null)
                            "Your hand has come round"
                        else
                            listOfNotNull(
                                    round?.let { "Round $it" },
                                    progress?.nextThrowDate?.let { "due ${whenText(it, today)}" },
                                )
                                .joinToString(" ")
                                .ifBlank { "This round's hand money" },
                )
            }
            AccountFamily.SAVINGS,
            AccountFamily.EMERGENCY -> {
                val goal = data.ledger.goals.firstOrNull { it.goal.accountId == id }
                base.copy(
                    figureLabel = "Saved",
                    meter =
                        goal?.goal?.targetMinor?.takeIf { it > 0 }?.let {
                            (goal.savedMinor.toFloat() / it).coerceIn(0f, 1f)
                        },
                    meterLabel =
                        goal?.let {
                            "${it.goal.name} · ${Money.format(it.savedMinor)} of " +
                                Money.format(it.goal.targetMinor)
                        },
                    facts = if (family == AccountFamily.EMERGENCY) heroDetail.drop(1) else emptyList(),
                    suggested = choices.firstOrNull(),
                    suggestedDetail = "From an everyday account",
                )
            }
            AccountFamily.INVESTMENT,
            AccountFamily.BOND -> {
                val hero = runCatching { accountHero(data, data, row, today) }.getOrNull()
                base.copy(
                    figureLabel = hero?.label ?: "Worth now",
                    figure = hero?.figure ?: base.figure,
                    facts = heroDetail,
                    suggested = choices.firstOrNull(),
                    suggestedDetail = choices.firstOrNull()?.detail.orEmpty(),
                )
            }
            AccountFamily.INSURANCE -> {
                val hero = runCatching { accountHero(data, data, row, today) }.getOrNull()
                base.copy(
                    figureLabel = hero?.label ?: "Your cover",
                    figure = hero?.figure ?: base.figure,
                    facts = heroDetail,
                    suggested = choices.firstOrNull(),
                    suggestedDetail =
                        next?.let {
                            "${Money.format(it.remainingMinor)} due ${dueText(it, today)}"
                        } ?: "Keeps the cover going",
                )
            }
        }
    val chosenRoute = summary.suggested?.route
    return summary.copy(others = choices.filter { it.route != chosenRoute })
}

private fun allAccountsSummary(
    data: FinanceSnapshot,
    today: LocalDate,
    choices: List<RecordChoice>,
): RecordSummary {
    val profile = data.ledger.profile
    val daily = profile?.let { runCatching { safe(data, today).dailyMinor }.getOrNull() }
    val payday =
        profile?.nextPayday?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val billsThisWeek =
        data.ledger.commitments.count { due ->
            due.remainingMinor > 0 &&
                due.commitment.dueDate
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?.let { !it.isAfter(today.plusDays(7)) } == true
        }
    val last = lastExpense(data, null)
    val suggested = choices.firstOrNull { it.route == "record:EXPENSE" } ?: choices.firstOrNull()
    return RecordSummary(
        "All accounts",
        "Pick an account to see its own choices",
        null,
        if (daily != null) "Safe to spend today" else "Across your accounts",
        if (daily != null) Money.format(daily)
        else Money.format(Money.sum(data.ledger.accounts.map { it.balanceMinor })),
        facts =
            listOfNotNull(
                payday?.let {
                    val days = ChronoUnit.DAYS.between(today, it)
                    RecordFact(
                        when {
                            days <= 0 -> "Payday is here"
                            days == 1L -> "Payday tomorrow"
                            else -> "Payday in $days days"
                        },
                        FactTone.GOOD,
                    )
                },
                RecordFact(
                        "$billsThisWeek ${if (billsThisWeek == 1) "bill" else "bills"} due this week",
                        FactTone.WARN,
                    )
                    .takeIf { billsThisWeek > 0 },
            ),
        suggested = suggested,
        suggestedDetail =
            last?.let {
                "Last: ${it.description.ifBlank { it.category }} ${Money.format(it.amountMinor)}"
            } ?: "Money spent",
        others = choices.filter { it.route != suggested?.route },
    )
}

/** The latest expense, on [accountId] when one is given. */
private fun lastExpense(data: FinanceSnapshot, accountId: String?): MoneyTransaction? {
    val onAccount =
        accountId?.let { id ->
            data.accountEntries.filter { it.accountId == id }.map { it.transactionId }.toSet()
        }
    return data.ledger.transactions
        .filter { it.kind == "EXPENSE" && (onAccount == null || it.id in onAccount) }
        .maxByOrNull { it.date }
}

private fun dueFact(due: CommitmentBalance, today: LocalDate): RecordFact {
    val date = due.commitment.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val soon = date != null && !date.isAfter(today.plusDays(7))
    return RecordFact(
        "${due.commitment.name} due ${dueText(due, today)}",
        if (soon) FactTone.WARN else FactTone.PLAIN,
    )
}

private fun dueText(due: CommitmentBalance, today: LocalDate): String =
    due.commitment.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let {
        whenText(it, today)
    } ?: "soon"

/** "today", "tomorrow", "in 3 days" for the week ahead, otherwise the date. */
internal fun whenText(date: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days < 0 -> "${-days} ${if (days == -1L) "day" else "days"} ago"
        days == 0L -> "today"
        days == 1L -> "tomorrow"
        days < 7 -> "in $days days"
        else -> readableDate(date.toString())
    }
}

private fun percent(bp: Int): String {
    val whole = bp / 100
    val part = bp % 100
    return if (part == 0) "$whole%" else "$whole.${part.toString().padStart(2, '0').trimEnd('0')}%"
}

private fun frequencyText(frequency: String) =
    when (frequency) {
        "WEEKLY" -> "a week"
        "FORTNIGHTLY" -> "a fortnight"
        "MONTHLY" -> "a month"
        "QUARTERLY" -> "a quarter"
        "YEARLY" -> "a year"
        "DAILY" -> "a day"
        else -> "a round"
    }

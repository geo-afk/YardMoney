package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import java.time.LocalDate
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/*
 * Paying something that has a balance behind it. The amount is what was actually paid, not what the
 * schedule said, which matters for a loan: the figure moves, and what it does to the debt depends
 * on how much of it was interest.
 */

private fun parsedMoney(text: String) = runCatching {
    Money.parse(text.ifBlank { "0" })
}.getOrNull()

@Composable
private fun Hint(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/**
 * A payment against a loan or card. The total is editable, and the split between interest and what
 * comes off the debt is prefilled from the loan's own terms and editable too.
 */
@Composable
internal fun LiabilityPaymentSheet(
    model: AppModel,
    data: FinanceSnapshot,
    liability: AccountBalance,
    commitment: Commitment?,
    busy: Boolean,
    initialAccountId: String?,
    close: () -> Unit,
) {
    val today = model.repo.today
    val key = rememberSaveable { FinanceRepository.id() }
    val outstanding = owedMinor(liability.balanceMinor)
    val loanTerms = data.accountTypes.loan(liability.account.id)?.terms()
    val cardTerms = data.accountTypes.credit(liability.account.id)?.terms()
    val reserved = commitment?.let { c ->
        data.ledger.commitments.firstOrNull { it.commitment.id == c.id }?.remainingMinor
    }
    // What the schedule expects, as a starting figure only.
    val scheduled =
        reserved?.takeIf { it > 0 }
            ?: loanTerms?.let {
                it.instalmentMinor.takeIf { v -> v > 0 } ?: LoanMath.instalmentMinor(it)
            }
            ?: cardTerms?.let { CreditCardMath.minimumPaymentMinor(outstanding, it) }
            ?: 0
    var total by rememberSaveable {
        mutableStateOf(scheduled.takeIf { it > 0 }?.let(Money::input) ?: "")
    }
    var date by rememberSaveable { mutableStateOf(today.toString()) }
    var from by rememberSaveable {
        mutableStateOf(
            (commitment?.accountId ?: initialAccountId)?.takeIf { id ->
                id != liability.account.id && data.ledger.accounts.any { it.account.id == id }
            }
                ?: data.ledger.accounts
                    .firstOrNull { it.account.included && it.account.id != liability.account.id }
                    ?.account
                    ?.id
                ?: ""
        )
    }
    var settleRemainder by rememberSaveable { mutableStateOf(false) }
    var overrideSplit by rememberSaveable { mutableStateOf(false) }
    var interestEntry by rememberSaveable { mutableStateOf("") }
    val totalMinor = parsedMoney(total)
    // The split the terms imply for this payment, which the person can take or replace.
    val suggested = totalMinor?.let { paid ->
        when {
            loanTerms != null ->
                LoanMath.split(
                    outstanding,
                    paid,
                    loanTerms.annualRateBp,
                    LoanMath.periodsPerYear(loanTerms),
                )
            cardTerms != null ->
                LoanSplit(
                    CreditCardMath.monthlyInterestMinor(outstanding, cardTerms.aprBp)
                        .coerceAtMost(paid),
                    (paid - CreditCardMath.monthlyInterestMinor(outstanding, cardTerms.aprBp))
                        .coerceIn(0, outstanding),
                    0,
                )
            else ->
                LoanSplit(0, paid.coerceAtMost(outstanding), (paid - outstanding).coerceAtLeast(0))
        }
    }
    val interestMinor = if (overrideSplit) parsedMoney(interestEntry) else suggested?.interestMinor
    val principalMinor = totalMinor?.let { paid ->
        interestMinor?.let { interest -> (paid - interest).coerceAtLeast(0) }
    }
    val canSave =
        totalMinor != null &&
            totalMinor > 0 &&
            interestMinor != null &&
            interestMinor <= totalMinor &&
            principalMinor != null &&
            from.isNotBlank() &&
            from != liability.account.id &&
            runCatching { LocalDate.parse(date) <= today }.getOrDefault(false)
    val isCard = liability.account.kind == "CREDIT_CARD"
    val baseInstalment =
        loanTerms?.let { it.instalmentMinor.takeIf { v -> v > 0 } ?: LoanMath.instalmentMinor(it) }
    // What paying a little more each time would do: worked out from the loan's own terms.
    val baseline =
        remember(outstanding, loanTerms, today) {
            loanTerms?.let { runCatching { LoanMath.project(outstanding, it, today) }.getOrNull() }
        }
    MoneyEntrySheet(
        commitment?.name ?: liability.account.name,
        "Record payment",
        busy,
        canSave,
        {
            model.act(close) {
                model.repo.payLoanInstalment(
                    key,
                    from,
                    liability.account.id,
                    LocalDate.parse(date),
                    interestMinor ?: 0,
                    principalMinor ?: 0,
                    commitment?.name ?: liability.account.name,
                    commitment?.id,
                    interestCategory =
                        if (liability.account.kind == "CREDIT_CARD") "Card interest"
                        else "Loan interest",
                    settleRemainder = settleRemainder,
                )
            }
        },
        close,
        keyValue = total,
        dirty = total != (scheduled.takeIf { it > 0 }?.let(Money::input) ?: ""),
        afterThis =
            principalMinor?.takeIf { totalMinor != null && totalMinor > 0 }?.let {
                "Owed ${Money.format(outstanding)} → ${Money.format((outstanding - it).coerceAtLeast(0))}"
            },
    ) {
        RecordAmountHeader(
            "REPAYMENT",
            if (isCard) "Pay the card" else "Loan repayment",
            liability.account.name,
            liability.account.kind,
            total,
            subline =
                listOfNotNull(
                        commitment?.dueDate?.let { "Due ${readableDate(it)}" },
                        reserved?.let { "${Money.format(it)} set aside" }
                            ?: scheduled.takeIf { it > 0 }?.let {
                                if (isCard) "Minimum ${Money.format(it)}" else "Your usual payment"
                            },
                        "${Money.format(outstanding)} owed",
                    )
                    .joinToString(" · "),
            label = "Amount paid (J$)",
        ) {
            total = it
        }
        if (suggested != null && totalMinor != null && totalMinor > 0) {
            val tokens = yardColors()
            MoneyEntrySection("How it splits") {
                ShareBar(
                    listOf(
                        Triple("Interest", interestMinor ?: suggested.interestMinor, tokens.overdue),
                        Triple(
                            if (isCard) "Off the card" else "Off the loan",
                            principalMinor ?: suggested.principalMinor,
                            tokens.moneyIn,
                        ),
                    )
                )
                if (suggested.overpaymentMinor > 0 && !overrideSplit)
                    Hint(
                        "${Money.format(suggested.overpaymentMinor)} is more than is owed. Reduce the " +
                            "amount, or it will be recorded against the balance all the same."
                    )
                Hint(
                    if (loanTerms != null)
                        "Worked out from this loan's rate: the interest for one period on what is " +
                            "still owed, with the rest reducing the debt."
                    else if (cardTerms != null)
                        "Worked out from the card's rate: a month's interest on what is owed, with " +
                            "the rest reducing the balance."
                    else "With no rate recorded, the whole payment reduces the balance."
                )
                Tick("Enter the interest myself", overrideSplit) { chosen ->
                    overrideSplit = chosen
                    if (chosen) interestEntry = Money.input(suggested.interestMinor)
                }
                if (overrideSplit) {
                    MoneyField("Interest charged (J$)", interestEntry) { interestEntry = it }
                    Hint("Take it from your statement. The rest of the payment reduces the balance.")
                }
            }
        }
        MoneyEntrySection("Paid from") {
            IdentityPicker(
                "Paid from",
                from,
                data.ledger.accounts
                    .filter { it.account.id != liability.account.id }
                    .map {
                        IdentityOption(
                            it.account.id,
                            it.account.name,
                            Money.format(it.balanceMinor),
                            accountIdentity(it.account),
                        )
                    },
            ) {
                from = it
            }
            Field("Date (YYYY-MM-DD)", date) { date = it }
        }
        // A loan with a regular payment can show what a little extra each time would save.
        if (loanTerms != null && baseInstalment != null && baseInstalment > 0) {
            MoneyEntrySection("Pay a little more?") {
                val extras = listOf(0L, 200_000L, 500_000L)
                ChoiceChips(
                    "Each payment",
                    extras
                        .firstOrNull { totalMinor == baseInstalment + it }
                        ?.let { if (it == 0L) "No" else "+${Money.format(it)}" }
                        .orEmpty(),
                    extras.map { if (it == 0L) "No" else "+${Money.format(it)}" },
                    { choice ->
                        val extra = extras.first {
                            (if (it == 0L) "No" else "+${Money.format(it)}") == choice
                        }
                        total = Money.input(baseInstalment + extra)
                    },
                )
                val extra = totalMinor?.let { it - baseInstalment }?.takeIf { it > 0 }
                val faster =
                    extra?.let {
                        runCatching { LoanMath.project(outstanding, loanTerms, today, it) }
                            .getOrNull()
                    }
                val sooner =
                    if (baseline?.payoffDate != null && faster?.payoffDate != null)
                        java.time.temporal.ChronoUnit.MONTHS.between(
                            faster.payoffDate,
                            baseline.payoffDate,
                        )
                    else null
                if (extra != null && sooner != null && sooner > 0)
                    Text(
                        "+${Money.format(extra)} each time ends the loan $sooner " +
                            "${if (sooner == 1L) "month" else "months"} sooner" +
                            (baseline?.let { b ->
                                faster?.let { f ->
                                    " and saves ${Money.format((b.totalInterestMinor - f.totalInterestMinor).coerceAtLeast(0))} in interest"
                                }
                            } ?: "") +
                            ".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = yardColors().moneyIn,
                    )
                else Hint("Anything over the usual payment comes straight off what you owe.")
            }
        }
        if (reserved != null && totalMinor != null && totalMinor < reserved)
            MoneyEntrySection("It came to less") {
                Tick("This is the whole payment", settleRemainder) { settleRemainder = it }
                Hint(
                    if (settleRemainder)
                        "This payment closes at ${Money.format(totalMinor)} and nothing stays reserved."
                    else
                        "${Money.format(reserved - totalMinor)} stays reserved for the rest of this payment."
                )
            }
        Hint(
            "Enter what you actually paid. The interest is recorded as spending and the rest as a " +
                "movement into this account, together in one record."
        )
    }
}

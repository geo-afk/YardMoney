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
    ) {
        MoneyEntrySection("Still outstanding") {
            Text(Money.format(outstanding), style = MaterialTheme.typography.headlineMedium)
            reserved?.let {
                Hint("${Money.format(it)} was reserved for this payment.")
            }
        }
        MoneyEntrySection("What you are paying") {
            MoneyField("Amount paid (J$)", total, prominent = true) { total = it }
            Hint(
                "Enter what you actually paid. It does not have to match the scheduled amount: " +
                    "pay more and the extra is ordinary spending, pay less and the rest stays " +
                    "reserved unless you say otherwise."
            )
            Field("Date (YYYY-MM-DD)", date) { date = it }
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
        MoneyEntrySection("How it is applied") {
            suggested?.let { split ->
                Text(
                    "${Money.format(interestMinor ?: split.interestMinor)} interest · " +
                        "${Money.format(principalMinor ?: split.principalMinor)} off the balance",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (split.overpaymentMinor > 0 && !overrideSplit)
                    Hint(
                        "${Money.format(split.overpaymentMinor)} is more than is owed. Reduce the " +
                            "amount, or it will be recorded against the balance all the same."
                    )
            }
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
                if (chosen) interestEntry = Money.input(suggested?.interestMinor ?: 0)
            }
            if (overrideSplit) {
                MoneyField("Interest charged (J$)", interestEntry) { interestEntry = it }
                Hint("Take it from your statement. The rest of the payment reduces the balance.")
            }
            Hint(
                "The interest is recorded as spending and the rest as a movement into this " +
                    "account, together in one record."
            )
        }
    }
}

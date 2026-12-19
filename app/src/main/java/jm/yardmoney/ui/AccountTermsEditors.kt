package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import jm.yardmoney.ui.charts.ChartMath

/*
 * The terms an account's type carries. Each editor holds only what its type needs, and says what
 * the figures mean, since a rate or a draw position is no use without knowing what it does.
 */

/** A rate entered as a percentage, stored as basis points. */
private fun parsedRateBp(text: String): Int? {
    val value =
        text.trim().ifBlank {
            return null
        }
    val percent = value.toDoubleOrNull() ?: return null
    if (percent < 0 || percent > 1000) return null
    return Math.round(percent * 100).toInt()
}

private fun rateText(bp: Int): String =
    if (bp % 100 == 0) (bp / 100).toString() else (bp / 100.0).toString()

private fun parsedAmount(text: String) = runCatching {
    Money.parse(text.ifBlank { "0" })
}.getOrNull()

internal val planFrequencyLabels =
    linkedMapOf(
        "WEEKLY" to "Weekly",
        "FORTNIGHTLY" to "Every two weeks",
        "MONTHLY" to "Monthly",
        "QUARTERLY" to "Every three months",
        "YEARLY" to "Yearly",
        "DAILY" to "Daily",
    )

/** Plan frequencies plus the fixed-day option, for plans that do not work out interest. */
internal val planFrequencyLabelsWithCustom =
    planFrequencyLabels + mapOf("CUSTOM" to "Every so many days")

@Composable
private fun Explain(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/** A credit card's limit, dates, interest rate and minimum payment. */
@Composable
internal fun CreditTermsEditor(
    model: AppModel,
    row: AccountBalance,
    existing: CreditAccount?,
    busy: Boolean,
    close: () -> Unit,
) {
    var issuer by rememberSaveable { mutableStateOf(existing?.issuer ?: "") }
    var limit by rememberSaveable {
        mutableStateOf(existing?.creditLimitMinor?.let(Money::input) ?: "")
    }
    var statementDay by rememberSaveable {
        mutableStateOf((existing?.statementDay ?: 25).toString())
    }
    var dueDay by rememberSaveable { mutableStateOf((existing?.paymentDueDay ?: 15).toString()) }
    var rate by rememberSaveable { mutableStateOf(existing?.aprBp?.let(::rateText) ?: "") }
    var minimumPercent by rememberSaveable {
        mutableStateOf(existing?.minimumBp?.let(::rateText) ?: "5")
    }
    var floor by rememberSaveable {
        mutableStateOf(existing?.minimumFloorMinor?.let(Money::input) ?: "")
    }
    val terms = runCatching {
        CreditTerms(
                requireNotNull(parsedAmount(limit)),
                requireNotNull(statementDay.toIntOrNull()),
                requireNotNull(dueDay.toIntOrNull()),
                parsedRateBp(rate) ?: 0,
                parsedRateBp(minimumPercent) ?: 0,
                requireNotNull(parsedAmount(floor)),
            )
            .also(CreditCardMath::validate)
    }
        .getOrNull()
    val owed = owedMinor(row.balanceMinor)
    MoneyEntrySheet(
        "Card terms",
        "Save card terms",
        busy,
        terms != null,
        {
            model.act(close) {
                model.repo.saveCreditTerms(row.account.id, issuer, requireNotNull(terms))
            }
        },
        close,
        keyValue = row.account.id,
    ) {
        MoneyEntrySection("Owed on the card") {
            Text(Money.format(owed), style = MaterialTheme.typography.headlineMedium)
            terms?.let {
                Explain(
                    "${Money.format(CreditCardMath.availableMinor(owed, it.creditLimitMinor))} of " +
                        "${Money.format(it.creditLimitMinor)} still available, " +
                        "${ChartMath.percent(owed, it.creditLimitMinor)} of the limit in use."
                )
            }
        }
        MoneyEntrySection("The card") {
            Field("Issuer", issuer) { issuer = it }
            MoneyField("Credit limit (J$)", limit) { limit = it }
            Explain("Spending on the card is recorded against it; paying it is a transfer in.")
        }
        MoneyEntrySection("Dates") {
            Choice("Statement day of the month", statementDay, (1..31).map { it.toString() }) {
                statementDay = it
            }
            Choice("Payment due day of the month", dueDay, (1..31).map { it.toString() }) {
                dueDay = it
            }
            Explain(
                "A month shorter than the chosen day uses its last day. What a statement reports " +
                    "is the balance when it closes, which is what a lender passes on."
            )
        }
        MoneyEntrySection("Interest and the minimum") {
            Field("Interest rate (% a year)", rate) { rate = it }
            Field("Minimum payment (% of the balance)", minimumPercent) { minimumPercent = it }
            MoneyField("Smallest minimum payment (J$)", floor) { floor = it }
            Explain("The minimum is whichever is larger, and never more than the whole balance.")
            terms
                ?.takeIf { owed > 0 }
                ?.let { current ->
                    Text(
                        "Minimum now: ${Money.format(CreditCardMath.minimumPaymentMinor(owed, current))}" +
                            " · a month's interest: " +
                            Money.format(CreditCardMath.monthlyInterestMinor(owed, current.aprBp)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val payoff = CreditCardMath.minimumOnlyPayoff(owed, current)
                    Explain(
                        if (payoff == null)
                            "Paying only the minimum would never clear this balance: the minimum does not cover the interest."
                        else if (payoff.months == 0) "Nothing is owed."
                        else
                            "Paying only the minimum would take about ${payoff.months} months and cost " +
                                "${Money.format(payoff.interestMinor)} in interest."
                    )
                }
        }
    }
}

/** Borrowed amount, rate, instalment and when payments fall due. */
@Composable
internal fun LoanTermsEditor(
    model: AppModel,
    row: AccountBalance,
    existing: LoanAccount?,
    busy: Boolean,
    close: () -> Unit,
) {
    val today = model.repo.today
    var lender by rememberSaveable { mutableStateOf(existing?.lender ?: "") }
    var principal by rememberSaveable {
        mutableStateOf(existing?.principalMinor?.let(Money::input) ?: "")
    }
    var rate by rememberSaveable { mutableStateOf(existing?.annualRateBp?.let(::rateText) ?: "") }
    var frequency by rememberSaveable { mutableStateOf(existing?.frequency ?: "MONTHLY") }
    var termPayments by rememberSaveable {
        mutableStateOf((existing?.termPayments ?: 24).toString())
    }
    var instalment by rememberSaveable {
        mutableStateOf(existing?.instalmentMinor?.takeIf { it > 0 }?.let(Money::input) ?: "")
    }
    var first by rememberSaveable { mutableStateOf(existing?.firstPaymentDate ?: today.toString()) }
    val terms = runCatching {
        LoanTerms(
                requireNotNull(parsedAmount(principal)).also { require(it > 0) },
                parsedRateBp(rate) ?: 0,
                frequency,
                requireNotNull(termPayments.toIntOrNull()),
                parsedAmount(instalment) ?: 0,
                LocalDate.parse(first),
            )
            .also(LoanMath::validate)
    }
        .getOrNull()
    val outstanding = owedMinor(row.balanceMinor)
    MoneyEntrySheet(
        "Loan terms",
        "Save loan terms",
        busy,
        terms != null,
        {
            model.act(close) {
                model.repo.saveLoanTerms(row.account.id, lender, requireNotNull(terms))
            }
        },
        close,
        keyValue = row.account.id,
    ) {
        MoneyEntrySection("Still outstanding") {
            Text(Money.format(outstanding), style = MaterialTheme.typography.headlineMedium)
            Explain(
                "What the balance says is owed. A repayment moves principal in here and records " +
                    "the interest as spending."
            )
        }
        MoneyEntrySection("The loan") {
            Field("Lender", lender) { lender = it }
            MoneyField("Amount borrowed (J$)", principal) { principal = it }
            Field("Interest rate (% a year)", rate) { rate = it }
        }
        MoneyEntrySection("Repayment") {
            DropdownField("Payments fall due", frequency, planFrequencyLabels) { frequency = it }
            Field("Number of payments", termPayments) { termPayments = it }
            MoneyField("Instalment (J$; optional)", instalment) { instalment = it }
            Explain(
                terms?.let {
                    "Leave the instalment blank to use ${Money.format(LoanMath.instalmentMinor(it))}, " +
                        "the level payment that clears this loan over its term."
                } ?: "Leave the instalment blank to work it out from the other terms."
            )
            DateDropdown("First payment date (YYYY-MM-DD)", first, window = DateWindow.Any) {
                first = it
            }
        }
        terms
            ?.takeIf { outstanding > 0 }
            ?.let { current ->
                val split =
                    LoanMath.split(
                        outstanding,
                        current.instalmentMinor.takeIf { it > 0 }
                            ?: LoanMath.instalmentMinor(current),
                        current.annualRateBp,
                        LoanMath.periodsPerYear(current),
                    )
                val projection = LoanMath.project(outstanding, current, today)
                MoneyEntrySection("What this means") {
                    Text(
                        "Next payment: ${Money.format(split.interestMinor)} interest and " +
                            "${Money.format(split.principalMinor)} off the debt.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Explain(
                        if (projection.clears)
                            "Paid to the end, this clears on ${readableDate(projection.payoffDate.toString())} " +
                                "with ${Money.format(projection.totalInterestMinor)} of interest still to pay."
                        else
                            "At this instalment the debt never clears: the payment does not cover the interest."
                    )
                }
            }
    }
}

/** A pardna: the banker, the hand, how often you throw, and when your hand comes round. */
@Composable
internal fun PardnaPlanEditor(
    model: AppModel,
    row: AccountBalance,
    existing: PardnaAccount?,
    busy: Boolean,
    close: () -> Unit,
) {
    val today = model.repo.today
    var banker by rememberSaveable { mutableStateOf(existing?.banker ?: "") }
    var bankerPhone by rememberSaveable { mutableStateOf(existing?.bankerPhone ?: "") }
    var hand by rememberSaveable { mutableStateOf(existing?.handMinor?.let(Money::input) ?: "") }
    var frequency by rememberSaveable { mutableStateOf(existing?.frequency ?: "MONTHLY") }
    var customDays by rememberSaveable { mutableStateOf((existing?.customDays ?: 14).toString()) }
    var start by rememberSaveable { mutableStateOf(existing?.startDate ?: today.toString()) }
    var hands by rememberSaveable { mutableStateOf((existing?.hands ?: 10).toString()) }
    var handsHeld by rememberSaveable { mutableStateOf((existing?.handsHeld ?: 1).toString()) }
    var positions by rememberSaveable { mutableStateOf(existing?.drawPositions ?: "1") }
    var bankerTakesHand by rememberSaveable { mutableStateOf(existing?.bankerTakesHand == true) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    val plan = runCatching {
        PardnaPlan(
                requireNotNull(parsedAmount(hand)).also { require(it > 0) },
                frequency,
                LocalDate.parse(start),
                requireNotNull(hands.toIntOrNull()),
                requireNotNull(handsHeld.toIntOrNull()),
                parseDrawPositions(positions),
                customDays.toIntOrNull() ?: 1,
                bankerTakesHand,
            )
            .also(PardnaMath::validate)
    }
        .getOrNull()
    MoneyEntrySheet(
        "Pardna plan",
        "Save pardna plan",
        busy,
        plan != null && validPhone(bankerPhone),
        {
            model.act(close) {
                model.repo.savePardnaPlan(row.account.id, banker, requireNotNull(plan), notes, bankerPhone)
            }
        },
        close,
        keyValue = row.account.id,
    ) {
        MoneyEntrySection("The arrangement") {
            Field("Banker", banker) { banker = it }
            PhoneField("Banker's phone (optional)", bankerPhone) { bankerPhone = it.take(30) }
            if (!validPhone(bankerPhone))
                Text(
                    "Use digits, with spaces, dashes or brackets if you like.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            MoneyField("One hand (J$)", hand) { hand = it }
            Explain(
                "What one hand throws each round. Everyone throws the same, and whoever's hand " +
                    "comes round takes the whole pool."
            )
            Field("Hands in the pardna", hands) { hands = it }
            Explain("Usually the number of members. The pardna runs for one round per hand.")
        }
        MoneyEntrySection("When you throw") {
            DropdownField("How often", frequency, planFrequencyLabelsWithCustom) { frequency = it }
            if (frequency == "CUSTOM") Field("Days between throws", customDays) { customDays = it }
            DateDropdown("First throw (YYYY-MM-DD)", start, window = DateWindow.Any) { start = it }
        }
        MoneyEntrySection("Your hands") {
            Field("Hands you hold", handsHeld) { handsHeld = it }
            Explain("More than one is common: you throw double and draw twice.")
            Field("Your draw rounds", positions) { positions = it }
            Explain(
                "Which rounds your hands come round on, counting from 1. For two hands drawing " +
                    "third and eighth, enter 3,8."
            )
            Tick("The banker takes a hand for running it", bankerTakesHand) {
                bankerTakesHand = it
            }
        }
        if (plan != null) {
            val progress = PardnaMath.progress(plan, today)
            MoneyEntrySection("What this means") {
                Text(
                    "You throw ${Money.format(PardnaMath.throwMinor(plan))} " +
                        "${Schedules.describe(plan.frequency, plan.customDays)} and draw " +
                        "${Money.format(PardnaMath.drawMinor(plan))} " +
                        if (plan.handsHeld == 1) "once." else "${plan.handsHeld} times.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Explain(
                    "Over the whole arrangement you throw " +
                        "${Money.format(PardnaMath.totalThrownMinor(plan))} and take back the same. " +
                        "A pardna puts money aside on a schedule; it adds nothing to it."
                )
                Explain(
                    "Round ${progress.roundsDue} of ${progress.rounds}. " +
                        (progress.nextDrawDate?.let {
                            "Your next hand comes round on ${readableDate(it.toString())}."
                        } ?: "Every hand of yours has come round.") +
                        " The arrangement ends ${readableDate(progress.lastDate.toString())}."
                )
            }
        }
        MoneyEntrySection("Notes") {
            Field("Notes (optional)", notes) { notes = it }
            Explain(
                "What the group agreed: the order, what happens if someone misses a throw, and " +
                    "who else can see the record."
            )
        }
    }
}

/** A phone number, with the phone keypad. */
@Composable
internal fun PhoneField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(
        value,
        change,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions =
            androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
    )
}

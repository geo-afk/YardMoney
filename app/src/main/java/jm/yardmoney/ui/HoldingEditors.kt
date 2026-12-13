package jm.yardmoney.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.AppModel
import jm.yardmoney.core.*
import jm.yardmoney.data.*

/*
 * What is inside an investment, bond or insurance account. The app records what its owner tells
 * it and the day they told it; it never fetches a price, so a valuation always carries its date.
 */

private fun parsedRateBp(text: String): Int? {
    val percent =
        text
            .trim()
            .ifBlank {
                return null
            }
            .toDoubleOrNull() ?: return null
    if (percent < 0 || percent > 1000) return null
    return Math.round(percent * 100).toInt()
}

private fun rateText(bp: Int): String =
    if (bp % 100 == 0) (bp / 100).toString() else (bp / 100.0).toString()

private fun parsedAmount(text: String) = runCatching {
    Money.parse(text.ifBlank { "0" })
}.getOrNull()

@Composable
private fun Explain(text: String) =
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/** One investment or bond: what it is, what it cost, and what it was last worth. */
@Composable
internal fun HoldingEditor(
    model: AppModel,
    accountId: String,
    existing: Holding?,
    busy: Boolean,
    close: () -> Unit,
    delete: (() -> Unit)? = null,
) {
    val today = model.repo.today
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: HoldingKinds.UNIT_TRUST) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var reference by rememberSaveable { mutableStateOf(existing?.reference ?: "") }
    var units by rememberSaveable { mutableStateOf(existing?.units ?: "1") }
    var cost by rememberSaveable { mutableStateOf(existing?.costMinor?.let(Money::input) ?: "") }
    var value by rememberSaveable { mutableStateOf(existing?.valueMinor?.let(Money::input) ?: "") }
    var valueDate by rememberSaveable { mutableStateOf(existing?.valueDate ?: today.toString()) }
    val bond = existing?.bondTerms()
    var faceValue by rememberSaveable {
        mutableStateOf(bond?.faceValueMinor?.let(Money::input) ?: "")
    }
    var couponRate by rememberSaveable { mutableStateOf(bond?.couponRateBp?.let(::rateText) ?: "") }
    var couponFrequency by rememberSaveable { mutableStateOf(bond?.frequency ?: "QUARTERLY") }
    var firstCoupon by rememberSaveable { mutableStateOf(bond?.firstCouponDate?.toString() ?: "") }
    var maturity by rememberSaveable { mutableStateOf(bond?.maturityDate?.toString() ?: "") }
    val isBond = kind == HoldingKinds.BOND
    val costMinor = parsedAmount(cost)
    val valueMinor = parsedAmount(value)
    val bondTerms =
        if (!isBond) null
        else
            runCatching {
                BondTerms(
                        requireNotNull(parsedAmount(faceValue)).also { require(it > 0) },
                        costMinor ?: 0,
                        parsedRateBp(couponRate) ?: 0,
                        couponFrequency,
                        LocalDate.parse(firstCoupon),
                        LocalDate.parse(maturity),
                    )
                    .also(BondMath::validate)
            }
                .getOrNull()
    val canSave =
        name.isNotBlank() &&
            costMinor != null &&
            valueMinor != null &&
            runCatching { Quantity.parse(units) }.isSuccess &&
            runCatching { LocalDate.parse(valueDate) <= today }.getOrDefault(false) &&
            (!isBond || bondTerms != null)
    MoneyEntrySheet(
        if (existing == null) "Add holding" else existing.name,
        if (existing == null) "Save holding" else "Save changes",
        busy,
        canSave,
        {
            model.act(close) {
                model.repo.saveHolding(
                    accountId,
                    existing?.id,
                    kind,
                    name,
                    reference,
                    units,
                    costMinor ?: 0,
                    valueMinor ?: 0,
                    LocalDate.parse(valueDate),
                    bondTerms,
                )
            }
        },
        close,
        keyValue = existing?.id ?: "newHolding",
    ) {
        MoneyEntrySection("What it is") {
            IdentityPicker(
                "Kind of holding",
                kind,
                HoldingKinds.all.map { IdentityOption(it, HoldingKinds.label(it)) },
            ) {
                kind = it
            }
            Field("Name", name) { name = it }
            Field("Account or certificate number (optional)", reference) { reference = it }
            Field("Units or quantity", units) { units = it }
            Explain("Whole or fractional, as your statement shows it.")
        }
        MoneyEntrySection("Cost and value") {
            MoneyField("What you paid (J$)", cost) { cost = it }
            MoneyField("What it is worth now (J$)", value) { value = it }
            DateDropdown("Valued on (YYYY-MM-DD)", valueDate, window = DateWindow.UpToToday) {
                valueDate = it
            }
            Explain(
                "The app does not look prices up. This is the figure you entered, and it is always " +
                    "shown with the date you entered it for."
            )
            if (costMinor != null && valueMinor != null && costMinor > 0) {
                val gain = HoldingGain(costMinor, valueMinor)
                Text(
                    (if (gain.gainMinor >= 0) "Up " else "Down ") +
                        Money.format(kotlin.math.abs(gain.gainMinor)) +
                        (gain.gainBp?.let { " · ${it / 100.0}%" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (isBond) {
            MoneyEntrySection("Bond terms") {
                MoneyField("Face value repaid at maturity (J$)", faceValue) { faceValue = it }
                Field("Coupon rate (% a year on the face value)", couponRate) { couponRate = it }
                DropdownField("Coupon paid", couponFrequency, planFrequencyLabels) {
                    couponFrequency = it
                }
                DateDropdown("First coupon (YYYY-MM-DD)", firstCoupon, window = DateWindow.Any) {
                    firstCoupon = it
                }
                DateDropdown("Matures (YYYY-MM-DD)", maturity, window = DateWindow.Any) {
                    maturity = it
                }
            }
            bondTerms?.let { terms ->
                MoneyEntrySection("What this pays") {
                    Text(
                        "${Money.format(BondMath.couponMinor(terms))} each coupon · " +
                            "${BondMath.couponDates(terms).size} in all",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Explain(
                        "Held to maturity that comes to " +
                            "${Money.format(BondMath.totalCouponsMinor(terms))} in coupons plus the " +
                            "${Money.format(terms.faceValueMinor)} face value, a return of " +
                            "${Money.format(BondMath.totalReturnMinor(terms))} on what you paid."
                    )
                    BondMath.nextCouponDate(terms, today)?.let {
                        Explain("Next coupon ${readableDate(it.toString())}.")
                    } ?: Explain("Matured ${readableDate(terms.maturityDate.toString())}.")
                }
            }
        }
        if (existing != null && delete != null)
            MoneyEntrySection("Remove holding") {
                Explain(
                    "Removing it leaves the money that went into this account where it is. " +
                        "Record a withdrawal if the money came back out."
                )
                OutlinedButton(
                    onClick = delete,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text("Remove holding")
                }
            }
    }
}

/** A new valuation on its own, for the common case of updating a figure from a statement. */
@Composable
internal fun RevalueHoldingSheet(
    model: AppModel,
    holding: Holding,
    busy: Boolean,
    close: () -> Unit,
) {
    val today = model.repo.today
    var value by rememberSaveable { mutableStateOf(Money.input(holding.valueMinor)) }
    var valueDate by rememberSaveable { mutableStateOf(today.toString()) }
    val valueMinor = parsedAmount(value)
    MoneyEntrySheet(
        "Update value",
        "Save value",
        busy,
        valueMinor != null &&
            runCatching { LocalDate.parse(valueDate) <= today }.getOrDefault(false),
        {
            model.act(close) {
                model.repo.revalueHolding(
                    holding.id,
                    valueMinor ?: 0,
                    LocalDate.parse(valueDate),
                )
            }
        },
        close,
        keyValue = holding.id,
    ) {
        MoneyEntrySection(holding.name) {
            Explain(
                "Last valued at ${Money.format(holding.valueMinor)} on " +
                    readableDate(holding.valueDate) +
                    "."
            )
            MoneyField("What it is worth now (J$)", value) { value = it }
            DateDropdown("Valued on (YYYY-MM-DD)", valueDate, window = DateWindow.UpToToday) {
                valueDate = it
            }
            if (valueMinor != null && holding.costMinor > 0) {
                val gain = HoldingGain(holding.costMinor, valueMinor)
                Text(
                    "Against the ${Money.format(holding.costMinor)} you paid, that is " +
                        (if (gain.gainMinor >= 0) "up " else "down ") +
                        Money.format(kotlin.math.abs(gain.gainMinor)) +
                        (gain.gainBp?.let { " (${it / 100.0}%)" } ?: "") +
                        ".",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** One insurance policy: what it covers, what it costs and when it falls due. */
@Composable
internal fun PolicyEditor(
    model: AppModel,
    accountId: String,
    existing: InsurancePolicy?,
    busy: Boolean,
    close: () -> Unit,
    delete: (() -> Unit)? = null,
) {
    val today = model.repo.today
    var insurer by rememberSaveable { mutableStateOf(existing?.insurer ?: "") }
    var number by rememberSaveable { mutableStateOf(existing?.policyNumber ?: "") }
    var type by rememberSaveable { mutableStateOf(existing?.policyType ?: PolicyTypes.TERM_LIFE) }
    var premium by rememberSaveable {
        mutableStateOf(existing?.premiumMinor?.let(Money::input) ?: "")
    }
    var frequency by rememberSaveable { mutableStateOf(existing?.frequency ?: "MONTHLY") }
    var customDays by rememberSaveable { mutableStateOf((existing?.customDays ?: 30).toString()) }
    var nextDue by rememberSaveable { mutableStateOf(existing?.nextDueDate ?: "") }
    var renewal by rememberSaveable { mutableStateOf(existing?.renewalDate ?: "") }
    var coverage by rememberSaveable {
        mutableStateOf(existing?.coverageMinor?.let(Money::input) ?: "")
    }
    var grace by rememberSaveable {
        mutableStateOf(
            (existing?.graceDays ?: PolicyTypes.suggestedGraceDays(PolicyTypes.TERM_LIFE))
                .toString()
        )
    }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }
    val terms = runCatching {
        PolicyTerms(
                requireNotNull(parsedAmount(premium)),
                frequency,
                nextDue.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                renewal.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                requireNotNull(grace.toIntOrNull()),
                customDays.toIntOrNull() ?: 1,
            )
            .also(PolicyMath::validate)
    }
        .getOrNull()
    MoneyEntrySheet(
        if (existing == null) "Add policy" else existing.insurer.ifBlank { "Policy" },
        if (existing == null) "Save policy" else "Save changes",
        busy,
        insurer.isNotBlank() && terms != null && parsedAmount(coverage) != null,
        {
            model.act(close) {
                model.repo.savePolicy(
                    accountId,
                    existing?.id,
                    insurer,
                    number,
                    type,
                    requireNotNull(terms),
                    parsedAmount(coverage) ?: 0,
                    notes,
                )
            }
        },
        close,
        keyValue = existing?.id ?: "newPolicy",
    ) {
        MoneyEntrySection("The policy") {
            IdentityPicker(
                "Kind of cover",
                type,
                PolicyTypes.all.map { IdentityOption(it, PolicyTypes.label(it)) },
            ) { chosen ->
                type = chosen
                // Grace differs sharply by cover, so the suggestion follows the kind until it is
                // changed by hand.
                grace = PolicyTypes.suggestedGraceDays(chosen).toString()
            }
            Field("Insurer", insurer) { insurer = it }
            Field("Policy number (optional)", number) { number = it }
            MoneyField("Sum insured (J$)", coverage) { coverage = it }
        }
        MoneyEntrySection("Premium") {
            MoneyField("Premium (J$)", premium) { premium = it }
            DropdownField("Paid", frequency, planFrequencyLabelsWithCustom) { frequency = it }
            if (frequency == "CUSTOM")
                Field("Days between premiums", customDays) {
                    customDays = it
                }
            terms?.let {
                Explain(
                    "That comes to ${Money.format(PolicyMath.annualPremiumMinor(it))} a year. " +
                        "Premiums are recorded as spending, not as money held in this account."
                )
            }
        }
        MoneyEntrySection("Dates") {
            DateDropdown(
                "Next premium due (YYYY-MM-DD; optional)",
                nextDue,
                optional = true,
                window = DateWindow.Any,
            ) {
                nextDue = it
            }
            DateDropdown(
                "Cover renews (YYYY-MM-DD; optional)",
                renewal,
                optional = true,
                window = DateWindow.Any,
            ) {
                renewal = it
            }
            Field("Grace days after a missed premium", grace) { grace = it }
            Explain(
                if (PolicyTypes.suggestedGraceDays(type) == 0)
                    "Cover of this kind in Jamaica commonly ends on its expiry date, with no grace at all. " +
                        "Check your own policy wording."
                else
                    "Life cover in Jamaica usually allows about a month. Check your own policy wording."
            )
            terms?.let { current ->
                PolicyMath.lapseDate(current)?.let {
                    Explain("Unpaid, cover would hold until ${readableDate(it.toString())}.")
                }
                Explain(policyStatusText(PolicyMath.status(current, today), current, today))
            }
        }
        MoneyEntrySection("Notes") { Field("Notes (optional)", notes) { notes = it } }
        if (existing != null && delete != null)
            MoneyEntrySection("Remove policy") {
                Explain("Premiums already recorded stay in your activity.")
                OutlinedButton(
                    onClick = delete,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.small,
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                ) {
                    Text("Remove policy")
                }
            }
    }
}

/** A policy's standing, said plainly. */
internal fun policyStatusText(
    status: PolicyStatus,
    terms: PolicyTerms,
    today: LocalDate,
): String =
    when (status) {
        PolicyStatus.CURRENT ->
            terms.nextDueDate?.let { "Next premium ${readableDate(it.toString())}." }
                ?: "Cover is current."
        PolicyStatus.DUE -> "The premium falls due today."
        PolicyStatus.IN_GRACE ->
            "The premium is late. Cover holds while the grace lasts" +
                (PolicyMath.lapseDate(terms)?.let { ", until ${readableDate(it.toString())}" }
                    ?: "") +
                "."
        PolicyStatus.LAPSED -> "Grace has run out. This policy would have lapsed."
        PolicyStatus.RENEWAL_DUE ->
            PolicyMath.daysToRenewal(terms, today)?.let {
                when {
                    it <= 0L -> "Cover renews today."
                    it == 1L -> "Cover renews tomorrow."
                    else -> "Cover renews in $it days."
                }
            } ?: "Cover renews soon."
        PolicyStatus.UNKNOWN -> "Add a due or renewal date to track this policy."
    }

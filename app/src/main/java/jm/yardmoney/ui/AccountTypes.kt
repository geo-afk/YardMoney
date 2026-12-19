package jm.yardmoney.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import jm.yardmoney.core.Money
import jm.yardmoney.core.PolicyTypes
import jm.yardmoney.core.owedMinor
import jm.yardmoney.data.Account
import jm.yardmoney.data.FinanceRepository
import jm.yardmoney.data.FinanceSnapshot

/*
 * What each kind of account is, in the words the app uses for it. An account's kind decides how
 * its balance reads and which terms it carries; it never changes how the balance is worked out.
 */

internal val accountKindLabels =
    linkedMapOf(
        "CASH" to "Cash",
        "CURRENT" to "Current (chequing)",
        "SAVINGS" to "Savings",
        "WALLET" to "Mobile wallet",
        "EMERGENCY" to "Emergency fund",
        "CREDIT_CARD" to "Credit card",
        "LOAN" to "Loan",
        "PARDNA" to "Pardna (partner plan)",
        "INVESTMENT" to "Investment",
        "BOND" to "Bond",
        "INSURANCE" to "Insurance policy",
    )

internal fun accountKindLabel(kind: String) = accountKindLabels[kind] ?: kind.lowercase()

/** One line saying what an account of this kind is for, shown when it is being chosen. */
internal fun accountKindDetail(kind: String) =
    when (kind) {
        "CASH" -> "Notes and coins you spend from."
        "CURRENT" -> "A bank account for everyday money."
        "SAVINGS" -> "Money put aside, kept out of safe to spend."
        "WALLET" -> "A phone wallet such as Lynk."
        "EMERGENCY" -> "Money kept for emergencies, with a target to build to."
        "CREDIT_CARD" -> "Spending on the card, with its limit and payment dates."
        "LOAN" -> "What you still owe, with interest and a payoff date."
        "PARDNA" -> "A partner plan: throws you make, and when your hand comes round."
        "INVESTMENT" -> "Unit trusts, shares and funds, with what they are worth."
        "BOND" -> "A bond's coupons, maturity and return."
        "INSURANCE" -> "Policies, premiums, due dates and renewals."
        else -> ""
    }

/** How the accounts list groups a kind, so like sits with like. */
internal enum class AccountGroup(val title: String, val detail: String) {
    EVERYDAY("Everyday money", "Counts towards safe to spend."),
    SET_ASIDE("Set aside", "Protected from everyday spending."),
    OWED("What you owe", "Balances to pay down."),
    INVESTED("Invested", "Held at what you paid, valued separately."),
    COVER("Cover", "Policies and the premiums that keep them."),
}

internal fun accountGroup(kind: String) =
    when (kind) {
        "SAVINGS",
        "EMERGENCY",
        "PARDNA" -> AccountGroup.SET_ASIDE
        "CREDIT_CARD",
        "LOAN" -> AccountGroup.OWED
        "INVESTMENT",
        "BOND" -> AccountGroup.INVESTED
        "INSURANCE" -> AccountGroup.COVER
        else -> AccountGroup.EVERYDAY
    }

/** True when this kind's balance is money owed rather than money held. */
internal fun isLiabilityKind(kind: String) = kind in FinanceRepository.LIABILITY_KINDS

/**
 * What to call [account]'s balance once its terms are known: an insurance account holds a cash
 * value only when one of its policies builds one (whole life, endowment); otherwise, with no
 * policies added yet included, it is cover.
 */
internal fun accountBalanceLabel(account: Account, data: FinanceSnapshot): String =
    if (account.kind == "INSURANCE")
        if (data.accountTypes.policies(account.id).any { PolicyTypes.buildsCashValue(it.policyType) })
            "Cash value"
        else "Cover"
    else accountBalanceLabel(account.kind)

/** What to call this account's balance, given what its kind means. */
internal fun accountBalanceLabel(kind: String) =
    when (kind) {
        "CREDIT_CARD" -> "Owed on the card"
        "LOAN" -> "Still outstanding"
        "PARDNA" -> "Thrown in so far"
        "EMERGENCY" -> "Set aside"
        "INVESTMENT",
        "BOND" -> "Put in at cost"
        "INSURANCE" -> "Cash value"
        else -> "Balance"
    }

/**
 * The figure to show for this account. A liability's balance runs negative while money is owed, so
 * it reads as the amount owed rather than as a negative balance.
 */
internal fun accountDisplayMinor(kind: String, balanceMinor: Long) =
    if (isLiabilityKind(kind)) owedMinor(balanceMinor) else balanceMinor

/** A plain sentence about what this account's figure means, for the line beneath it. */
internal fun accountBalanceNote(account: Account, balanceMinor: Long) =
    when {
        account.kind == "CREDIT_CARD" && balanceMinor > 0 ->
            "In credit by ${Money.format(balanceMinor)}."
        account.kind == "CREDIT_CARD" -> "What you owe on this card. Paying it is a transfer in."
        account.kind == "LOAN" && balanceMinor >= 0 -> "Cleared. Nothing left outstanding."
        account.kind == "LOAN" -> "What is still owed. A repayment moves principal in here."
        account.kind == "PARDNA" -> "Throws you have made, less any hand you have already drawn."
        account.kind == "EMERGENCY" ->
            account.targetMinor?.let { "Towards a target of ${Money.format(it)}." }
                ?: "Protected from everyday spending. Set a target to track it."
        account.kind == "INVESTMENT" || account.kind == "BOND" ->
            "What you have put in. What it is worth is recorded per holding."
        account.kind == "INSURANCE" -> "Any surrender value. Premiums are recorded as spending."
        account.included -> "Counts towards safe to spend"
        else -> "Protected from everyday spending"
    }

/** The terms route this kind opens, or null when the kind carries no terms of its own. */
internal fun accountTermsRoute(kind: String, accountId: String) =
    when (kind) {
        "CREDIT_CARD" -> "creditTerms:$accountId"
        "LOAN" -> "loanTerms:$accountId"
        "PARDNA" -> "pardnaPlan:$accountId"
        else -> null
    }

internal fun accountKindIcon(kind: String): ImageVector =
    when (kind) {
        "SAVINGS" -> Icons.Default.Savings
        "CURRENT" -> Icons.Default.AccountBalance
        "WALLET" -> Icons.Default.PhoneAndroid
        "EMERGENCY" -> Icons.Default.HealthAndSafety
        "CREDIT_CARD" -> Icons.Default.CreditCard
        "LOAN" -> Icons.Default.RequestQuote
        "PARDNA" -> Icons.Default.Groups
        "INVESTMENT" -> Icons.AutoMirrored.Filled.TrendingUp
        "BOND" -> Icons.Default.Toll
        "INSURANCE" -> Icons.Default.Shield
        "CASH" -> Icons.Default.Payments
        else -> Icons.Default.Payments
    }

/**
 * The bright tint of a kind, for marking the chosen account on the dark header and its home: the
 * same hue family as [accountKindHue], light enough to read against the app's dark surfaces.
 */
internal fun accountAccent(kind: String) =
    androidx.compose.ui.graphics.Color.hsl(accountKindHue(kind).toFloat(), .72f, .66f)

/** The hue family each kind sits in, so accounts of a kind read together at a glance. */
internal fun accountKindHue(kind: String) =
    when (kind) {
        "CASH" -> 155
        "CURRENT" -> 218
        "SAVINGS" -> 278
        "WALLET" -> 20
        "EMERGENCY" -> 340
        "CREDIT_CARD" -> 8
        "LOAN" -> 32
        "PARDNA" -> 48
        "INVESTMENT" -> 190
        "BOND" -> 240
        "INSURANCE" -> 300
        else -> 185
    }

/**
 * Picking an account type. Each kind shows its badge and a line on what it is for, since the kind
 * decides what the account can then do.
 */
@Composable
internal fun AccountKindPicker(kind: String, change: (String) -> Unit) =
    IdentityPicker(
        "Account type",
        kind,
        FinanceRepository.ACCOUNT_KINDS.map {
            IdentityOption(it, accountKindLabel(it), accountKindDetail(it), accountKindIdentity(it))
        },
    ) {
        change(it)
    }

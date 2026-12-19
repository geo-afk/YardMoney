package jm.yardmoney.data

import androidx.room.*
import java.time.LocalDate
import jm.yardmoney.core.*

/*
 * Type detail for accounts whose kind carries behaviour. Each row hangs off an account and goes
 * with it, so an account's balance and ledger entries remain the single source of what it holds;
 * these tables only say what the account is for and on what terms.
 *
 * Room entities here, the rules they feed in core; the bridges below convert one to the other, as
 * ImportMapping does for StatementMapping.
 */

@Entity(
    tableName = "account_credit",
    foreignKeys =
        [
            ForeignKey(
                entity = Account::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class CreditAccount(
    @PrimaryKey val accountId: String,
    val issuer: String,
    val creditLimitMinor: Long,
    val statementDay: Int,
    val paymentDueDay: Int,
    val aprBp: Int,
    val minimumBp: Int,
    val minimumFloorMinor: Long,
)

fun CreditAccount.terms() =
    CreditTerms(creditLimitMinor, statementDay, paymentDueDay, aprBp, minimumBp, minimumFloorMinor)

@Entity(
    tableName = "account_loan",
    foreignKeys =
        [
            ForeignKey(
                entity = Account::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class LoanAccount(
    @PrimaryKey val accountId: String,
    val lender: String,
    val principalMinor: Long,
    val annualRateBp: Int,
    val frequency: String,
    val termPayments: Int,
    /** The agreed instalment, or zero to work it out from the other terms. */
    val instalmentMinor: Long,
    val firstPaymentDate: String,
)

fun LoanAccount.terms() =
    LoanTerms(
        principalMinor,
        annualRateBp,
        frequency,
        termPayments,
        instalmentMinor,
        LocalDate.parse(firstPaymentDate),
    )

@Entity(
    tableName = "pardna_plans",
    foreignKeys =
        [
            ForeignKey(
                entity = Account::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class PardnaAccount(
    @PrimaryKey val accountId: String,
    val banker: String,
    /** One throw, for one hand, each round. */
    val handMinor: Long,
    val frequency: String,
    val customDays: Int,
    val startDate: String,
    val hands: Int,
    val handsHeld: Int,
    /** The rounds this person's hands come round on, as "3" or "3,7". */
    val drawPositions: String,
    val bankerTakesHand: Boolean,
    val notes: String,
    /** The banker's phone number, so a throw or a hand can be chased with one tap. */
    @ColumnInfo(defaultValue = "''") val bankerPhone: String = "",
)

fun PardnaAccount.plan() =
    PardnaPlan(
        handMinor,
        frequency,
        LocalDate.parse(startDate),
        hands,
        handsHeld,
        parseDrawPositions(drawPositions),
        customDays,
        bankerTakesHand,
    )

/** "3,7" to [3, 7]; blank or unreadable entries become an empty list for validation to reject. */
fun parseDrawPositions(text: String): List<Int> =
    text.split(',').mapNotNull { it.trim().toIntOrNull() }

fun formatDrawPositions(positions: List<Int>): String = positions.sorted().joinToString(",")

/**
 * A phone number someone would type: blank, or 3 to 20 digits with spaces, dashes, dots or
 * brackets between them and at most a leading +. Kept loose because local formats vary.
 */
fun validPhone(phone: String): Boolean {
    val text = phone.trim()
    if (text.isEmpty()) return true
    if (text.length > 30 || !Regex("""\+?[0-9 ()\-.]+""").matches(text)) return false
    return text.count { it.isDigit() } in 3..20
}

@Entity(
    tableName = "holdings",
    foreignKeys =
        [
            ForeignKey(
                entity = Account::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices = [Index("accountId")],
)
data class Holding(
    @PrimaryKey val id: String,
    val accountId: String,
    /** One of [HoldingKinds]. */
    val kind: String,
    val name: String,
    /** An account or certificate number, for finding it again. */
    val reference: String,
    /** Units held, as entered, so fractional unit-trust holdings keep their precision. */
    val units: String,
    /** What was paid for it. */
    val costMinor: Long,
    /** The value its owner last entered. Never fetched; always read with [valueDate]. */
    val valueMinor: Long,
    val valueDate: String,
    val faceValueMinor: Long? = null,
    val couponRateBp: Int? = null,
    val couponFrequency: String? = null,
    val firstCouponDate: String? = null,
    val maturityDate: String? = null,
)

/** A holding's bond terms, or null when it is not a bond or its terms are incomplete. */
fun Holding.bondTerms(): BondTerms? {
    val face = faceValueMinor ?: return null
    val rate = couponRateBp ?: return null
    val frequency = couponFrequency ?: return null
    val first = firstCouponDate ?: return null
    val maturity = maturityDate ?: return null
    return runCatching {
        BondTerms(
            face,
            costMinor,
            rate,
            frequency,
            LocalDate.parse(first),
            LocalDate.parse(maturity),
        )
    }
        .getOrNull()
}

fun Holding.gain() = HoldingGain(costMinor, valueMinor)

@Entity(
    tableName = "insurance_policies",
    foreignKeys =
        [
            ForeignKey(
                entity = Account::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices = [Index("accountId")],
)
data class InsurancePolicy(
    @PrimaryKey val id: String,
    val accountId: String,
    val insurer: String,
    val policyNumber: String,
    /** One of [PolicyTypes]. */
    val policyType: String,
    val premiumMinor: Long,
    val frequency: String,
    val customDays: Int,
    val nextDueDate: String? = null,
    val renewalDate: String? = null,
    /** The sum insured. */
    val coverageMinor: Long = 0,
    val graceDays: Int = 0,
    val notes: String = "",
)

/**
 * A claim on an insurance account, from filing to payment. Paying it records the payout as income
 * on an everyday account, and [paidTransactionId] points at that record.
 */
@Entity(
    tableName = "insurance_claims",
    foreignKeys =
        [
            ForeignKey(
                entity = Account::class,
                parentColumns = ["id"],
                childColumns = ["accountId"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = InsurancePolicy::class,
                parentColumns = ["id"],
                childColumns = ["policyId"],
                onDelete = ForeignKey.SET_NULL,
            ),
            ForeignKey(
                entity = MoneyTransaction::class,
                parentColumns = ["id"],
                childColumns = ["paidTransactionId"],
                onDelete = ForeignKey.SET_NULL,
            ),
        ],
    indices = [Index("accountId"), Index("policyId"), Index("paidTransactionId")],
)
data class InsuranceClaim(
    @PrimaryKey val id: String,
    val accountId: String,
    val policyId: String?,
    val filedDate: String,
    /** What was claimed; a paid claim's payout may differ and is the linked record's amount. */
    val amountMinor: Long,
    /** One of [ClaimStatus]. */
    val status: String,
    val paidTransactionId: String? = null,
    val notes: String = "",
)

/** Where a claim stands. Filed, then approved or denied; an approved claim is then paid. */
object ClaimStatus {
    const val FILED = "FILED"
    const val APPROVED = "APPROVED"
    const val PAID = "PAID"
    const val DENIED = "DENIED"
    val all = listOf(FILED, APPROVED, PAID, DENIED)

    /** The statuses a claim can move to from [from]. A paid or denied claim is finished. */
    fun next(from: String): List<String> =
        when (from) {
            FILED -> listOf(APPROVED, DENIED, PAID)
            APPROVED -> listOf(PAID, DENIED)
            else -> emptyList()
        }

    fun label(status: String) =
        when (status) {
            FILED -> "Filed"
            APPROVED -> "Approved"
            PAID -> "Paid"
            DENIED -> "Denied"
            else -> status
        }
}

fun InsurancePolicy.terms() =
    PolicyTerms(
        premiumMinor,
        frequency,
        nextDueDate?.let(LocalDate::parse),
        renewalDate?.let(LocalDate::parse),
        graceDays,
        customDays,
    )

@Entity(
    tableName = "goal_items",
    foreignKeys =
        [
            ForeignKey(
                entity = Goal::class,
                parentColumns = ["id"],
                childColumns = ["goalId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices = [Index("goalId")],
)
data class GoalItem(
    @PrimaryKey val id: String,
    val goalId: String,
    val name: String,
    val quantity: String,
    /** What it is expected to cost, for the whole quantity. */
    val estimateMinor: Long,
    /** A price-history key, when the estimate came from a recorded receipt price. */
    val productKey: String? = null,
    val purchased: Boolean = false,
)

/** Everything type-specific about the current accounts, read alongside the ledger. */
data class AccountTypeState(
    val credit: List<CreditAccount> = emptyList(),
    val loans: List<LoanAccount> = emptyList(),
    val pardnas: List<PardnaAccount> = emptyList(),
    val holdings: List<Holding> = emptyList(),
    val policies: List<InsurancePolicy> = emptyList(),
    val goalItems: List<GoalItem> = emptyList(),
    val claims: List<InsuranceClaim> = emptyList(),
) {
    fun claims(accountId: String) = claims.filter { it.accountId == accountId }

    fun credit(accountId: String) = credit.firstOrNull { it.accountId == accountId }

    fun loan(accountId: String) = loans.firstOrNull { it.accountId == accountId }

    fun pardna(accountId: String) = pardnas.firstOrNull { it.accountId == accountId }

    fun holdings(accountId: String) = holdings.filter { it.accountId == accountId }

    fun policies(accountId: String) = policies.filter { it.accountId == accountId }

    fun items(goalId: String) = goalItems.filter { it.goalId == goalId }
}

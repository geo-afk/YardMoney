package jm.yardmoney.ui

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import jm.yardmoney.core.Money
import jm.yardmoney.core.PardnaMath
import jm.yardmoney.core.PolicyTypes
import jm.yardmoney.core.SavingsTargets
import jm.yardmoney.data.AccountBalance
import jm.yardmoney.data.ClaimStatus
import jm.yardmoney.data.FinanceRepository
import jm.yardmoney.data.FinanceSnapshot
import jm.yardmoney.data.InsuranceClaim
import jm.yardmoney.data.plan

/*
 * The figures behind the savings, emergency fund, pardna and insurance screens: where savings sit,
 * what essentials cost, how a fund refills, how each pardna round stands and where claims are.
 * They are plain functions over the snapshot, so each rule is tested on its own.
 */

// ---- Savings --------------------------------------------------------------------------------

/** One place savings sit: a savings account, or a bank account's share not yet moved across. */
internal data class SavingsPlace(
    val label: String,
    val amountMinor: Long,
    /** The savings account this is, or, for a waiting share, the bank account holding it. */
    val accountId: String,
    val waiting: Boolean,
)

/**
 * Total savings and where they are. Savings accounts count with their balance; each bank account
 * that splits its pay adds the Savings share of this period's income it still holds. Emergency
 * funds and pardnas are savings of their own kind, kept apart in [separate] and out of the total.
 */
internal data class SavingsBreakdown(
    val places: List<SavingsPlace>,
    val separate: List<AccountBalance>,
) {
    val totalMinor
        get() = Money.sum(places.map { it.amountMinor })

    /** Each place's whole-number share of [totalMinor]; they add up to 100 when there is any. */
    fun percents(): List<Int> {
        val total = totalMinor
        if (total <= 0) return places.map { 0 }
        // Largest remainder, so rounding never makes the shares add to 99 or 101.
        val exact = places.map { it.amountMinor.coerceAtLeast(0) * 100.0 / total }
        val floors = exact.map { it.toInt() }.toMutableList()
        var left = 100 - floors.sum()
        exact.indices.sortedByDescending { exact[it] - floors[it] }.forEach {
            if (left > 0 && places[it].amountMinor > 0) {
                floors[it]++
                left--
            }
        }
        return floors
    }
}

internal fun savingsBreakdown(data: FinanceSnapshot, today: LocalDate): SavingsBreakdown {
    val accounts =
        data.ledger.accounts
            .filter { it.account.kind == "SAVINGS" }
            .map { SavingsPlace(it.account.name, it.balanceMinor, it.account.id, waiting = false) }
    val waiting =
        waitingSavingsShares(data, today)
            .filter { it.waitingMinor > 0 }
            .map {
                SavingsPlace(
                    "Waiting in ${it.account.account.name}",
                    it.waitingMinor,
                    it.account.account.id,
                    waiting = true,
                )
            }
    val separate = data.ledger.accounts.filter { it.account.kind in setOf("EMERGENCY", "PARDNA") }
    return SavingsBreakdown(accounts + waiting, separate)
}

/**
 * For each account that splits its pay: the Savings share of the income it received this pay
 * period, and what has moved from it into any savings account since. See [linkedSavings].
 */
internal fun waitingSavingsShares(data: FinanceSnapshot, today: LocalDate): List<LinkedSavingsRow> {
    val anySavings = data.ledger.accounts.firstOrNull { it.account.kind == "SAVINGS" }
    val holder = anySavings ?: AccountBalance(jm.yardmoney.data.Account("", "", "SAVINGS", 0, false), 0)
    return linkedSavings(data, holder, today).rows
}

/** One thing that sets how savings grow, with the route that changes it. */
internal data class SavingsSetting(val label: String, val value: String, val route: String)

/**
 * What feeds savings: the Savings percentage, which accounts split their pay, where pay lands,
 * how often and when, and any repeating transfer into [accountId].
 */
internal fun savingsSettings(data: FinanceSnapshot, accountId: String): List<SavingsSetting> {
    val profile = data.ledger.profile ?: return emptyList()
    val accounts = data.ledger.accounts.map { it.account }
    val income = accounts.find { it.id == profile.incomeAccountId }
    return buildList {
        add(
            SavingsSetting(
                "Savings share of pay",
                "${profile.savingsBp / 100}%" + if (profile.savingsBp % 100 != 0) ".${profile.savingsBp % 100 / 10}" else "",
                "split",
            )
        )
        accounts
            .filter { canFundBudget(it.kind) }
            .forEach {
                add(
                    SavingsSetting(
                        "${it.name} splits its pay",
                        if (it.budgetSplit) "On" else "Off",
                        "editAccount:${it.id}",
                    )
                )
            }
        add(SavingsSetting("Pay lands in", income?.name ?: "Not chosen", "settings"))
        add(
            SavingsSetting(
                "Paid",
                payFrequencyLabels[profile.frequency] ?: profile.frequency,
                "profile",
            )
        )
        add(SavingsSetting("Next payday", readableDate(profile.nextPayday), "profile"))
        data.templates
            .filter {
                it.active && !it.deleted && it.kind == "SAVINGS" &&
                    (it.accountId == accountId || it.liabilityAccountId == accountId)
            }
            .forEach {
                add(
                    SavingsSetting(
                        "Repeats: ${it.name}",
                        "${Money.format(it.amountMinor)} ${repeatLabel(it.frequency)}",
                        "editRecurring:${it.id}",
                    )
                )
            }
    }
}

private fun repeatLabel(frequency: String) =
    when (frequency) {
        "WEEKLY" -> "weekly"
        "FORTNIGHTLY" -> "every two weeks"
        "MONTHLY" -> "monthly"
        "YEARLY" -> "yearly"
        else -> frequency.lowercase()
    }

/** A date that matters to savings: the next payday, then each goal's target date, soonest first. */
internal data class SavingsDate(val date: LocalDate, val label: String)

internal fun savingsDates(data: FinanceSnapshot, accountId: String, today: LocalDate): List<SavingsDate> {
    val payday =
        data.ledger.profile?.nextPayday?.let(LocalDate::parse)?.takeIf { it >= today }?.let {
            SavingsDate(it, "Payday: move this period's savings share")
        }
    val goals =
        data.ledger.goals
            .filter { it.goal.accountId == accountId || it.goal.accountId == null }
            .mapNotNull { g ->
                g.goal.targetDate?.let(LocalDate::parse)?.let { SavingsDate(it, "${g.goal.name} target") }
            }
            .sortedBy { it.date }
    return listOfNotNull(payday) + goals
}

/** Interest recorded on [accountId] since 1 January. */
internal fun interestThisYear(data: FinanceSnapshot, accountId: String, today: LocalDate): Long {
    val start = today.withDayOfYear(1).toString()
    val income =
        data.ledger.transactions.filter { it.kind == "INCOME" && it.date >= start && it.date <= today.toString() }
            .map { it.id }
            .toSet()
    return Money.sum(
        data.accountEntries.filter { it.accountId == accountId && it.transactionId in income }.map { it.signedMinor }
    )
}

/**
 * What [balanceMinor] would earn between [today] and the end of the year at [rateBp] a year,
 * simple interest by the day. A rough guide: banks compound and pay on their own dates.
 */
internal fun expectedInterestRestOfYear(balanceMinor: Long, rateBp: Int, today: LocalDate): Long {
    if (balanceMinor <= 0 || rateBp <= 0) return 0
    val end = today.withDayOfYear(today.lengthOfYear())
    val days = ChronoUnit.DAYS.between(today, end)
    return (balanceMinor.toBigInteger() * rateBp.toBigInteger() * days.toBigInteger() /
            (10_000L * today.lengthOfYear()).toBigInteger())
        .toLong()
}

// ---- Emergency fund -------------------------------------------------------------------------

/** Reasons money is taken from an emergency fund; one is kept as the withdrawal's category. */
internal val emergencyReasons = listOf("Job loss", "Medical", "Home repair", "Car", "Family", "Other")

/**
 * What essentials cost a month: spending in the Needs group, averaged over the last full months.
 * An emergency fund is meant to carry these, not every purchase.
 */
internal fun essentialMonthlySpend(data: FinanceSnapshot, today: LocalDate): Long? =
    SavingsTargets.averageMonthlySpendMinor(
            data.ledger.transactions
                .filter { it.kind == "EXPENSE" && it.bucket == "NEEDS" }
                .map { LocalDate.parse(it.date) to it.amountMinor },
            today,
        )
        .takeIf { it > 0 }

/** The fund's target now: months of essentials when set that way, otherwise the fixed amount. */
internal fun emergencyTarget(row: AccountBalance, essentialsMinor: Long?): Long? =
    row.account.targetMonths?.let { months -> essentialsMinor?.let { Math.multiplyExact(it, months.toLong()) } }
        ?: row.account.targetMinor

/** Months the fund carries at essential spending, in tenths: 34 is 3.4 months. */
internal fun monthsCoveredTenths(balanceMinor: Long, essentialsMinor: Long?): Int? =
    essentialsMinor?.let { SavingsTargets.monthsCoveredTenths(balanceMinor, it) }

/** After money came out: what was taken, what to put back each month, and when it is full again. */
internal data class EmergencyRefill(
    val takenMinor: Long,
    val gapMinor: Long,
    val monthlyMinor: Long,
    val fullBy: LocalDate,
)

/**
 * The refill plan, shown while the fund is below [targetMinor] after a withdrawal. The pace is
 * what has been going in over the last three months; with nothing going in, six months is the
 * suggestion.
 */
internal fun emergencyRefill(
    data: FinanceSnapshot,
    row: AccountBalance,
    targetMinor: Long?,
    today: LocalDate,
): EmergencyRefill? {
    val target = targetMinor ?: return null
    val gap = target - row.balanceMinor
    if (gap <= 0) return null
    val id = row.account.id
    val transfers = data.ledger.transactions.filter { it.kind == "TRANSFER" }.associateBy { it.id }
    val movements = data.accountEntries.filter { it.accountId == id && it.transactionId in transfers }
    val lastOut =
        movements.filter { it.signedMinor < 0 }.maxByOrNull { transfers.getValue(it.transactionId).date }
            ?: return null
    val since = today.minusMonths(3).toString()
    val toppedUp =
        Money.sum(
            movements
                .filter { it.signedMinor > 0 && transfers.getValue(it.transactionId).date >= since }
                .map { it.signedMinor }
        )
    val pace = toppedUp / 3
    val monthly = if (pace > 0) pace else (gap + 5) / 6
    val months = ((gap + monthly - 1) / monthly).coerceAtLeast(1)
    return EmergencyRefill(-lastOut.signedMinor, gap, monthly, today.plusMonths(months))
}

// ---- Pardna ---------------------------------------------------------------------------------

internal enum class RoundStatus(val label: String) {
    THROWN("Thrown"),
    DUE("Due"),
    MISSED("Missed"),
}

/** One round of a pardna: its number, throw date, what is thrown, and whether it has been. */
internal data class PardnaRound(
    val number: Int,
    val date: LocalDate,
    val amountMinor: Long,
    val status: RoundStatus,
)

/**
 * Every round of the pardna [accountId], in order. A round is thrown when its scheduled throw has
 * been paid; one whose date has passed without that is missed; the rest are due.
 */
internal fun pardnaRounds(data: FinanceSnapshot, accountId: String, today: LocalDate): List<PardnaRound> {
    val plan =
        data.accountTypes.pardna(accountId)?.plan()?.takeIf {
            runCatching { PardnaMath.validate(it) }.isSuccess
        } ?: return emptyList()
    val series = "${FinanceRepository.pardnaTemplateId(accountId)}@"
    val occurrences =
        data.ledger.commitments
            .filter { it.commitment.occurrenceKey.startsWith(series) }
            .associateBy { it.commitment.dueDate }
    val amount = PardnaMath.throwMinor(plan)
    return PardnaMath.roundDates(plan).mapIndexed { index, date ->
        val due = occurrences[date.toString()]
        val status =
            when {
                due != null && due.remainingMinor <= 0 -> RoundStatus.THROWN
                date < today -> RoundStatus.MISSED
                else -> RoundStatus.DUE
            }
        PardnaRound(index + 1, date, amount, status)
    }
}

// ---- Insurance ------------------------------------------------------------------------------

/** Whether any policy on [accountId] builds a cash value, which is what Adjustments are for. */
internal fun buildsCashValue(data: FinanceSnapshot, accountId: String) =
    data.accountTypes.policies(accountId).any { PolicyTypes.buildsCashValue(it.policyType) }

/** A claim with the money it brought in, for the Claims list. */
internal data class ClaimRow(val claim: InsuranceClaim, val paidMinor: Long?) {
    val open
        get() = claim.status == ClaimStatus.FILED || claim.status == ClaimStatus.APPROVED
}

/** The claims on [accountId], open ones first, then newest first. */
internal fun claimRows(data: FinanceSnapshot, accountId: String): List<ClaimRow> {
    val amounts = data.ledger.transactions.associate { it.id to it.amountMinor }
    return data.accountTypes
        .claims(accountId)
        .map { ClaimRow(it, it.paidTransactionId?.let(amounts::get)) }
        .sortedWith(compareByDescending<ClaimRow> { it.open }.thenByDescending { it.claim.filedDate })
}

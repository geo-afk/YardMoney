package jm.yardmoney.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Annualisation is for planning, not a payroll filing or a historical annual tax return. */
object IncomeEstimate {
    data class TaxConfig(
        val effective: LocalDate,
        val threshold: Long,
        val nisBp: Int = 300,
        val nisCeiling: Long = 500_000_000,
        val nhtBp: Int = 200,
        val educationBp: Int = 225,
        val upperBand: Long = 600_000_000,
        val lowerRateBp: Int = 2500,
        val upperRateBp: Int = 3000,
        val source: String = "https://jis.gov.jm/increase-in-income-tax-threshold-now-in-effect/",
        val checked: LocalDate = LocalDate.of(2026, 10, 22),
    )

    val rates =
        listOf(
            TaxConfig(LocalDate.of(2025, 4, 1), 179_937_600),
            TaxConfig(LocalDate.of(2026, 4, 1), 190_236_000),
        )

    data class Result(
        val gross: Long,
        val nis: Long,
        val nht: Long,
        val education: Long,
        val paye: Long,
        val config: TaxConfig,
    ) {
        val deductions
            get() = Money.sum(listOf(nis, nht, education, paye))

        val net
            get() = gross - deductions
    }

    fun annual(amount: Long, frequency: String, customDays: Int = 1): Long =
        when (frequency) {
            "DAILY" -> Math.multiplyExact(amount, 365)
            "WEEKLY" -> Math.multiplyExact(amount, 52)
            "FORTNIGHTLY" -> Math.multiplyExact(amount, 26)
            "TWICE_MONTHLY" -> Math.multiplyExact(amount, 24)
            "QUARTERLY" -> Math.multiplyExact(amount, 4)
            "YEARLY" -> amount
            "CUSTOM" -> scale(amount, 365, customDays.also { require(it > 0) })
            else -> Math.multiplyExact(amount, 12)
        }

    fun scale(amount: Long, numerator: Int, denominator: Int): Long =
        BigDecimal.valueOf(amount)
            .multiply(BigDecimal(numerator))
            .divide(BigDecimal(denominator), 0, RoundingMode.HALF_UP)
            .longValueExact()

    fun calculate(amount: Long, frequency: String, payDate: LocalDate): Result {
        require(amount in 0..Money.MAX_MINOR)
        val config =
            rates.lastOrNull { it.effective <= payDate }
                ?: error("Tax estimates are available from April 2025.")
        val gross = annual(amount, frequency)
        val nis = scale(minOf(gross, config.nisCeiling), config.nisBp, 10000)
        val taxable = (gross - nis).coerceAtLeast(0)
        return Result(
            gross,
            nis,
            scale(gross, config.nhtBp, 10000),
            scale(taxable, config.educationBp, 10000),
            scale(
                (minOf(taxable, config.upperBand) - config.threshold).coerceAtLeast(0),
                config.lowerRateBp,
                10000,
            ) + scale((taxable - config.upperBand).coerceAtLeast(0), config.upperRateBp, 10000),
            config,
        )
    }
}

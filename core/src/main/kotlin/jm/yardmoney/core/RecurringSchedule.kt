package jm.yardmoney.core

import java.time.LocalDate
import java.time.YearMonth

/** Calendar-based payment periods keep the original day after short months. */
object RecurringSchedule {
    val frequencies = setOf("DAILY", "WEEKLY", "FORTNIGHTLY", "MONTHLY", "QUARTERLY", "YEARLY")

    fun nextAfter(current: LocalDate, frequency: String, firstDate: LocalDate): LocalDate =
        when (frequency) {
            "DAILY" -> current.plusDays(1)
            "WEEKLY" -> current.plusWeeks(1)
            "FORTNIGHTLY" -> current.plusWeeks(2)
            "MONTHLY",
            "QUARTERLY" ->
                YearMonth.from(current).plusMonths(if (frequency == "MONTHLY") 1 else 3).let {
                    it.atDay(minOf(firstDate.dayOfMonth, it.lengthOfMonth()))
                }
            "YEARLY" -> java.time.MonthDay.from(firstDate).atYear(current.year + 1)
            else -> error("Choose a supported repeat period.")
        }
}

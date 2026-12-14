package jm.yardmoney.core

import java.time.LocalDate

/**
 * Dates for anything that repeats on a plan: pardna throws, loan instalments, bond coupons and
 * insurance premiums. Built on [RecurringSchedule] so a plan's dates land on the same days a
 * recurring payment would, with "CUSTOM" adding a fixed number of days like a bill template.
 */
object Schedules {
    /** Every frequency a plan may use, including the fixed-day option. */
    val frequencies = RecurringSchedule.frequencies + "CUSTOM"

    /**
     * How many payments a year, for turning a rate or a premium into a period figure. "CUSTOM" is
     * approximated from its day count, so it is unsuitable for interest and is rejected there.
     */
    fun periodsPerYear(frequency: String, customDays: Int = 1): Int =
        when (frequency) {
            "DAILY" -> 365
            "WEEKLY" -> 52
            "FORTNIGHTLY" -> 26
            "MONTHLY" -> 12
            "QUARTERLY" -> 4
            "YEARLY" -> 1
            "CUSTOM" -> {
                require(customDays in 1..3650) { "Choose a repeat of 1 to 3,650 days." }
                (365 / customDays).coerceAtLeast(1)
            }
            else -> error("Choose a supported repeat period.")
        }

    /** The date after [current], keeping [first]'s day of the month through short months. */
    fun next(
        current: LocalDate,
        frequency: String,
        first: LocalDate,
        customDays: Int = 1,
    ): LocalDate =
        if (frequency == "CUSTOM") {
            require(customDays in 1..3650) { "Choose a repeat of 1 to 3,650 days." }
            current.plusDays(customDays.toLong())
        } else RecurringSchedule.nextAfter(current, frequency, first)

    /** [count] dates starting at [first], the first one included. */
    fun dates(
        first: LocalDate,
        frequency: String,
        count: Int,
        customDays: Int = 1,
    ): List<LocalDate> {
        require(count in 0..3000) { "That plan has too many dates to work out." }
        val result = ArrayList<LocalDate>(count)
        var date = first
        repeat(count) {
            result += date
            date = next(date, frequency, first, customDays)
        }
        return result
    }

    /** The first date on or after [from], or null once [last] has passed. */
    fun upcoming(
        first: LocalDate,
        frequency: String,
        from: LocalDate,
        last: LocalDate,
        customDays: Int = 1,
    ): LocalDate? {
        var date = first
        var guard = 0
        while (date < from) {
            if (date > last || guard++ > 3000) return null
            date = next(date, frequency, first, customDays)
        }
        return date.takeIf { it <= last }
    }

    /** A frequency as a word for a sentence, such as "monthly" or "every 10 days". */
    fun describe(frequency: String, customDays: Int = 1): String =
        when (frequency) {
            "DAILY" -> "daily"
            "WEEKLY" -> "weekly"
            "FORTNIGHTLY" -> "fortnightly"
            "MONTHLY" -> "monthly"
            "QUARTERLY" -> "quarterly"
            "YEARLY" -> "yearly"
            "CUSTOM" -> if (customDays == 1) "daily" else "every $customDays days"
            else -> error("Choose a supported repeat period.")
        }
}

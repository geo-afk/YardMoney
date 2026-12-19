package jm.yardmoney

import android.content.Context
import android.content.SharedPreferences

/** SharedPreferences file and key names, kept in one place so a typo cannot split a setting. */
internal object Prefs {
    // Files
    const val APPEARANCE = "appearance"
    const val NAVIGATION = "navigation"
    const val SAVED_ITEMS = "saved_items"

    // Keys in APPEARANCE
    const val THEME = "theme"
    const val DYNAMIC = "dynamic"
    const val ACCENT = "accent"
    const val MOTION = "motion"
    const val CORNERS = "corners"
    const val SPACING = "spacing"
    const val LOCK = "lock"
    const val REMINDERS = "reminders"
    const val REMINDER_DAY = "reminder_day"
    const val RECEIPT_LAYOUT = "receiptLayout"
    const val RECEIPT_BACKGROUND = "receiptBackground"
    const val RECEIPT_SYNC = "receiptSync"
    /** Whether a cash account's Plan shows Recurring as well as Overview. */
    const val CASH_RECURRING = "cashRecurring"
    /** The day the last missed-throw note was posted, so it comes once a day. */
    const val THROW_REMINDER_DAY = "throwReminderDay"
    /** Whether a payday note reminds the person to move their savings share. */
    const val SAVINGS_REMINDER = "savingsReminder"
    /** The payday the last savings note was posted for. */
    const val SAVINGS_REMINDER_DAY = "savingsReminderDay"

    /** How one section draws its chart. Each section keeps its own, under its own name. */
    fun chartStyle(section: String) = "chartStyle_$section"

    // Keys in NAVIGATION
    const val ACCOUNT_SCOPE = "account_scope"
    const val NAV_TABS = "nav_tabs"
}

internal fun Context.appearancePrefs(): SharedPreferences =
    getSharedPreferences(Prefs.APPEARANCE, Context.MODE_PRIVATE)

internal fun Context.navigationPrefs(): SharedPreferences =
    getSharedPreferences(Prefs.NAVIGATION, Context.MODE_PRIVATE)

internal fun Context.savedItemsPrefs(): SharedPreferences =
    getSharedPreferences(Prefs.SAVED_ITEMS, Context.MODE_PRIVATE)

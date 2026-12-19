package jm.yardmoney.ui

/*
 * What choosing an account turns the app into. Every account kind belongs to one experience, and the
 * experience decides which tools appear, what part the account plays in the budget, what the
 * bottom bar's slots become and which records can be made on it. Screens ask this file rather than
 * testing kinds themselves, so a new kind needs one entry here and nothing scattered elsewhere.
 */

/** The ten experiences the eleven account kinds share. */
internal enum class AccountFamily {
    /** Bank (current) accounts and mobile wallets. */
    EVERYDAY,
    /** Notes and coins. Everyday money too, with its own tools and income off unless chosen. */
    CASH,
    SAVINGS,
    EMERGENCY,
    CARD,
    LOAN,
    PARDNA,
    INVESTMENT,
    BOND,
    INSURANCE,
}

internal fun accountFamily(kind: String): AccountFamily =
    when (kind) {
        "CASH" -> AccountFamily.CASH
        "SAVINGS" -> AccountFamily.SAVINGS
        "EMERGENCY" -> AccountFamily.EMERGENCY
        "CREDIT_CARD" -> AccountFamily.CARD
        "LOAN" -> AccountFamily.LOAN
        "PARDNA" -> AccountFamily.PARDNA
        "INVESTMENT" -> AccountFamily.INVESTMENT
        "BOND" -> AccountFamily.BOND
        "INSURANCE" -> AccountFamily.INSURANCE
        // Current and wallet accounts, and any kind not known yet, are everyday money.
        else -> AccountFamily.EVERYDAY
    }

/** A tool or rule that only some accounts have. */
internal enum class AccountFeature {
    /** Safe to spend and the pay-period countdown. */
    SAFE_TO_SPEND,
    /** The 50/30/20 bars and category limits as this account's own plan. */
    BUDGET_SPLIT,
    CATEGORY_LIMITS,
    /** Shopping lists, receipts and the price guide. */
    SHOP,
    RECEIPTS,
    /** Scanning or importing a bank statement into this account. */
    STATEMENTS,
    GOALS,
    PAYOFF,
    CARD_LIMIT,
    MONTHS_COVERED,
    PARDNA_CYCLE,
    HOLDINGS,
    COUPONS,
    POLICIES,
}

/**
 * The part an account plays in the 50/30/20 split. Only [FUNDS] accounts bring money into it;
 * everything else either has its spending counted from the account that paid, receives the savings
 * share, or stays outside it.
 */
internal enum class BudgetRole(val summary: String) {
    FUNDS("funds the budget"),
    SPENDS_IN("spending counts"),
    RECEIVES_SAVINGS("gets the savings share"),
    PAID_AS_NEED("paid as a need"),
    TRACKED("tracked only"),
}

/** One slot of the bottom bar: what it is called here, and the page it opens. */
internal data class ExperienceTab(val label: String, val destination: String)

internal data class AccountExperience(
    val family: AccountFamily,
    val features: Set<AccountFeature>,
    val budgetRole: BudgetRole,
    /** The slots, in order: the account's home first and More last, up to five in all. */
    val tabs: List<ExperienceTab>,
    /** Pages offered on the bar's second page. */
    val moreTabs: List<String>,
) {
    fun has(feature: AccountFeature) = feature in features
}

private val home = ExperienceTab("Home", "Home")
private val more = ExperienceTab("More", "More")

private fun experience(
    family: AccountFamily,
    role: BudgetRole,
    features: Set<AccountFeature>,
    records: ExperienceTab,
    tool: ExperienceTab,
    helper: ExperienceTab,
    moreTabs: List<String> = listOf("Search", "Accounts"),
) = AccountExperience(family, features, role, listOf(home, records, tool, helper, more), moreTabs)

/** A bar with fewer slots, for an account that has only a few things to show. */
private fun compact(
    family: AccountFamily,
    role: BudgetRole,
    features: Set<AccountFeature>,
    middle: List<ExperienceTab>,
    moreTabs: List<String> = listOf("Search", "Accounts"),
) = AccountExperience(family, features, role, listOf(home) + middle + more, moreTabs)

private fun everyday(family: AccountFamily) =
    experience(
        family,
        BudgetRole.FUNDS,
        setOf(
            AccountFeature.SAFE_TO_SPEND,
            AccountFeature.BUDGET_SPLIT,
            AccountFeature.CATEGORY_LIMITS,
            AccountFeature.SHOP,
            AccountFeature.RECEIPTS,
            AccountFeature.STATEMENTS,
        ),
        ExperienceTab("Activity", "Activity"),
        ExperienceTab("Plan", "Plan"),
        ExperienceTab("Shop", "Shop"),
        listOf("Insights", "Search", "Accounts"),
    )

private val experiences: Map<AccountFamily, AccountExperience> =
    mapOf(
        AccountFamily.EVERYDAY to everyday(AccountFamily.EVERYDAY),
        // Cash keeps a bank account's bar and tools, with a home of its own (Purchase, Pay a bill,
        // Add cash, Cash out, Statement) and a Plan that shows only what cash needs; see planTabs.
        AccountFamily.CASH to everyday(AccountFamily.CASH),
        // Savings is about where the money is and what it is for, so its home shows every place
        // savings sit and Goals holds every goal; records stay in Search.
        AccountFamily.SAVINGS to
            compact(
                AccountFamily.SAVINGS,
                BudgetRole.RECEIVES_SAVINGS,
                setOf(AccountFeature.GOALS, AccountFeature.STATEMENTS),
                listOf(ExperienceTab("Goals", "Goals"), ExperienceTab("Insights", "Insights")),
            ),
        AccountFamily.EMERGENCY to
            experience(
                AccountFamily.EMERGENCY,
                BudgetRole.RECEIVES_SAVINGS,
                setOf(
                    AccountFeature.GOALS,
                    AccountFeature.MONTHS_COVERED,
                    AccountFeature.STATEMENTS,
                ),
                ExperienceTab("Activity", "Activity"),
                ExperienceTab("Target", "Target"),
                ExperienceTab("Insights", "Insights"),
            ),
        AccountFamily.CARD to
            experience(
                AccountFamily.CARD,
                BudgetRole.SPENDS_IN,
                setOf(
                    AccountFeature.CATEGORY_LIMITS,
                    AccountFeature.SHOP,
                    AccountFeature.RECEIPTS,
                    AccountFeature.STATEMENTS,
                    AccountFeature.PAYOFF,
                    AccountFeature.CARD_LIMIT,
                ),
                ExperienceTab("Activity", "Activity"),
                ExperienceTab("Payoff", "Payoff"),
                ExperienceTab("Shop", "Shop"),
                listOf("Insights", "Search", "Accounts"),
            ),
        AccountFamily.LOAN to
            experience(
                AccountFamily.LOAN,
                BudgetRole.PAID_AS_NEED,
                setOf(AccountFeature.PAYOFF),
                ExperienceTab("Payments", "Activity"),
                ExperienceTab("Payoff", "Payoff"),
                ExperienceTab("Insights", "Insights"),
            ),
        // A pardna is throws in and a hand out: its bar is the throws and the hands.
        AccountFamily.PARDNA to
            compact(
                AccountFamily.PARDNA,
                BudgetRole.RECEIVES_SAVINGS,
                setOf(AccountFeature.PARDNA_CYCLE, AccountFeature.GOALS),
                listOf(ExperienceTab("Throws", "Activity"), ExperienceTab("Hands", "Hands")),
            ),
        AccountFamily.INVESTMENT to
            experience(
                AccountFamily.INVESTMENT,
                BudgetRole.RECEIVES_SAVINGS,
                setOf(AccountFeature.HOLDINGS),
                ExperienceTab("Activity", "Activity"),
                ExperienceTab("Holdings", "Holdings"),
                ExperienceTab("Insights", "Insights"),
            ),
        AccountFamily.BOND to
            experience(
                AccountFamily.BOND,
                BudgetRole.TRACKED,
                setOf(AccountFeature.HOLDINGS, AccountFeature.COUPONS),
                ExperienceTab("Activity", "Activity"),
                ExperienceTab("Coupons", "Holdings"),
                ExperienceTab("Insights", "Insights"),
            ),
        AccountFamily.INSURANCE to
            experience(
                AccountFamily.INSURANCE,
                BudgetRole.PAID_AS_NEED,
                setOf(AccountFeature.POLICIES),
                ExperienceTab("Premiums", "Activity"),
                ExperienceTab("Policies", "Policies"),
                ExperienceTab("Renewals", "Renewals"),
            ),
    )

internal fun accountExperience(kind: String): AccountExperience =
    experiences.getValue(accountFamily(kind))

internal fun accountSupports(kind: String, feature: AccountFeature) =
    accountExperience(kind).has(feature)

/** Kinds that may fund the 50/30/20 split; only these can be switched into the budget. */
internal fun canFundBudget(kind: String) = accountExperience(kind).budgetRole == BudgetRole.FUNDS

/** Everyday money, cash included: these keep the person's own bar. */
internal fun AccountFamily.isEveryday() =
    this == AccountFamily.EVERYDAY || this == AccountFamily.CASH

/**
 * Whether choosing an account of [kind] opens that account's own home rather than the main one.
 * Bank accounts and wallets share the main Home; cash and every other kind have their own.
 */
internal fun hasAccountHome(kind: String) = accountFamily(kind) != AccountFamily.EVERYDAY

/**
 * The bar for the chosen account: its page names, in order, and the on-screen names that differ.
 * Everyday accounts and "All accounts" (a null kind) keep the bar the person set up, [saved].
 */
internal fun accountBar(
    kind: String?,
    saved: List<String>,
): Pair<List<String>, Map<String, String>> {
    val experience = kind?.let(::accountExperience)
    if (experience == null || experience.family.isEveryday())
        return saved to emptyMap()
    return (experience.tabs.map { it.destination } + experience.moreTabs).distinct() to
        experience.tabs
            .filter { it.label != it.destination }
            .associate { it.destination to it.label }
}

/**
 * Where switching accounts leaves you. A page the new account also has stays; otherwise the same
 * slot in the new bar, so a bank account's Plan becomes a loan's Payoff; otherwise Home.
 */
internal fun tabAfterSwitch(tab: String, before: List<String>, after: List<String>): String {
    if (tab in after || tab == "Settings") return tab
    val slot = before.indexOf(tab)
    return after.getOrNull(slot)?.takeIf { slot in 0 until 5 } ?: "Home"
}

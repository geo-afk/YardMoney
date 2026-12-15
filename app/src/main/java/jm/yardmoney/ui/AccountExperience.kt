package jm.yardmoney.ui

/*
 * What choosing an account turns the app into. Every account kind belongs to one experience, and the
 * experience decides which tools appear, what part the account plays in the budget, what the
 * bottom bar's slots become and which records can be made on it. Screens ask this file rather than
 * testing kinds themselves, so a new kind needs one entry here and nothing scattered elsewhere.
 */

/** The nine experiences the eleven account kinds share. */
internal enum class AccountFamily {
    EVERYDAY,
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
        "SAVINGS" -> AccountFamily.SAVINGS
        "EMERGENCY" -> AccountFamily.EMERGENCY
        "CREDIT_CARD" -> AccountFamily.CARD
        "LOAN" -> AccountFamily.LOAN
        "PARDNA" -> AccountFamily.PARDNA
        "INVESTMENT" -> AccountFamily.INVESTMENT
        "BOND" -> AccountFamily.BOND
        "INSURANCE" -> AccountFamily.INSURANCE
        // Cash, current and wallet accounts, and any kind not known yet, are everyday money.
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
    /** Slots 1–5, in order. Slot 1 is always the account's home and slot 5 always More. */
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

private val experiences: Map<AccountFamily, AccountExperience> =
    mapOf(
        AccountFamily.EVERYDAY to
            experience(
                AccountFamily.EVERYDAY,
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
            ),
        AccountFamily.SAVINGS to
            experience(
                AccountFamily.SAVINGS,
                BudgetRole.RECEIVES_SAVINGS,
                setOf(AccountFeature.GOALS, AccountFeature.STATEMENTS),
                ExperienceTab("Activity", "Activity"),
                ExperienceTab("Goals", "Goals"),
                ExperienceTab("Saving for", "SavingFor"),
                listOf("Insights", "Search", "Accounts"),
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
        AccountFamily.PARDNA to
            experience(
                AccountFamily.PARDNA,
                BudgetRole.RECEIVES_SAVINGS,
                setOf(AccountFeature.PARDNA_CYCLE, AccountFeature.GOALS),
                ExperienceTab("Throws", "Activity"),
                ExperienceTab("Hands", "Hands"),
                ExperienceTab("Goals", "Goals"),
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

package jm.yardmoney.ui

import jm.yardmoney.data.FinanceRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountExperienceTest {
    @Test
    fun everyKindHasAnExperienceWithSteadySlots() {
        FinanceRepository.ACCOUNT_KINDS.forEach { kind ->
            val tabs = accountExperience(kind).tabs
            // Savings and pardnas have less to show, so their bars are shorter; none has more than five.
            assertEquals(kind, if (kind in setOf("SAVINGS", "PARDNA")) 4 else 5, tabs.size)
            assertEquals(kind, "Home", tabs.first().destination)
            assertEquals(kind, "More", tabs.last().destination)
            assertEquals(kind, tabs.size, tabs.map { it.label }.distinct().size)
        }
    }

    @Test
    fun onlyEverydayMoneyFundsTheBudgetOrShowsSafeToSpend() {
        val funding = FinanceRepository.ACCOUNT_KINDS.filter(::canFundBudget).toSet()
        assertEquals(setOf("CASH", "CURRENT", "WALLET"), funding)
        FinanceRepository.ACCOUNT_KINDS.forEach { kind ->
            assertEquals(kind, kind in funding, accountSupports(kind, AccountFeature.SAFE_TO_SPEND))
            assertEquals(kind, kind in funding, accountSupports(kind, AccountFeature.BUDGET_SPLIT))
        }
    }

    @Test
    fun budgetRolesMatchWhatEachAccountIsFor() {
        assertEquals(BudgetRole.SPENDS_IN, accountExperience("CREDIT_CARD").budgetRole)
        assertEquals(BudgetRole.RECEIVES_SAVINGS, accountExperience("SAVINGS").budgetRole)
        assertEquals(BudgetRole.RECEIVES_SAVINGS, accountExperience("EMERGENCY").budgetRole)
        assertEquals(BudgetRole.PAID_AS_NEED, accountExperience("LOAN").budgetRole)
        assertEquals(BudgetRole.PAID_AS_NEED, accountExperience("INSURANCE").budgetRole)
        assertEquals(BudgetRole.TRACKED, accountExperience("BOND").budgetRole)
    }

    @Test
    fun statementsAreOfferedWhereABankStatementExists() {
        listOf("CASH", "CURRENT", "WALLET", "SAVINGS", "EMERGENCY", "CREDIT_CARD").forEach {
            assertTrue(it, accountSupports(it, AccountFeature.STATEMENTS))
        }
        listOf("PARDNA", "INVESTMENT", "BOND", "INSURANCE").forEach {
            assertFalse(it, accountSupports(it, AccountFeature.STATEMENTS))
        }
    }

    @Test
    fun shopOnlyAppearsWhereThingsAreBought() {
        val shopping =
            FinanceRepository.ACCOUNT_KINDS.filter { accountSupports(it, AccountFeature.SHOP) }
        assertEquals(setOf("CASH", "CURRENT", "WALLET", "CREDIT_CARD"), shopping.toSet())
        assertFalse(accountExperience("LOAN").tabs.any { it.destination == "Shop" })
    }

    @Test
    fun cashHasItsOwnFamilyButStaysEverydayMoney() {
        assertEquals(AccountFamily.CASH, accountFamily("CASH"))
        assertTrue(AccountFamily.CASH.isEveryday())
        assertTrue(canFundBudget("CASH"))
        val saved = listOf("Home", "Activity", "Plan", "Shop", "More")
        assertEquals(saved to emptyMap<String, String>(), accountBar("CASH", saved))
        assertEquals(FinanceRepository.BUDGET_SPLIT_KINDS, FinanceRepository.ACCOUNT_KINDS.filter(::canFundBudget).toSet())
    }

    @Test
    fun unknownKindsFallBackToEverydayMoney() {
        assertEquals(AccountFamily.EVERYDAY, accountFamily("SOMETHING_NEW"))
    }

    @Test
    fun everydayAccountsKeepTheBarThePersonSetUp() {
        val saved = listOf("Home", "Activity", "Insights", "Shop", "More", "Search")
        assertEquals(saved to emptyMap<String, String>(), accountBar(null, saved))
        assertEquals(saved to emptyMap<String, String>(), accountBar("CURRENT", saved))
    }

    @Test
    fun otherAccountsGetTheirOwnRenamedSlots() {
        val (tabs, titles) = accountBar("LOAN", defaultNavigationTabs)
        assertEquals(listOf("Home", "Activity", "Payoff", "Insights", "More"), tabs.take(5))
        assertEquals("Payments", titles["Activity"])
        assertFalse("Shop" in tabs)
        assertTrue(tabs.all { navigationDestination(it) != null })
        FinanceRepository.ACCOUNT_KINDS.forEach { kind ->
            assertTrue(
                kind,
                accountBar(kind, defaultNavigationTabs).first.all {
                    navigationDestination(it) != null
                },
            )
        }
    }

    @Test
    fun switchingAccountsKeepsTheSlot() {
        val everyday = defaultNavigationTabs
        val loan = accountBar("LOAN", everyday).first
        assertEquals("Payoff", tabAfterSwitch("Plan", everyday, loan))
        assertEquals("Activity", tabAfterSwitch("Activity", everyday, loan))
        assertEquals("Plan", tabAfterSwitch("Payoff", loan, everyday))
        val pardna = accountBar("PARDNA", everyday).first
        assertEquals(
            "Home",
            tabAfterSwitch("Insights", everyday + "Insights", pardna),
        )
        assertEquals("Settings", tabAfterSwitch("Settings", everyday, loan))
    }
}

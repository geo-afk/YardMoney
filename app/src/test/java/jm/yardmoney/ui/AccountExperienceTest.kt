package jm.yardmoney.ui

import jm.yardmoney.data.FinanceRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountExperienceTest {
    @Test
    fun everyKindHasAnExperienceWithFiveSteadySlots() {
        FinanceRepository.ACCOUNT_KINDS.forEach { kind ->
            val tabs = accountExperience(kind).tabs
            assertEquals(kind, 5, tabs.size)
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
    fun unknownKindsFallBackToEverydayMoney() {
        assertEquals(AccountFamily.EVERYDAY, accountFamily("SOMETHING_NEW"))
    }
}

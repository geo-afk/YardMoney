package jm.yardmoney.ui

import jm.yardmoney.data.Account
import jm.yardmoney.data.AccountBalance
import jm.yardmoney.data.FinanceRepository
import org.junit.Assert.*
import org.junit.Test

class AccountTypesTest {
    private fun account(id: String, kind: String, balance: Long, target: Long? = null) =
        AccountBalance(
            Account(id, id, kind, 0, kind !in FinanceRepository.PROTECTED_KINDS, target),
            balance,
        )

    @Test
    fun everyKindTheRepositoryAcceptsHasAName() {
        FinanceRepository.ACCOUNT_KINDS.forEach { kind ->
            assertNotEquals(
                "$kind has no label",
                kind.lowercase(),
                accountKindLabel(kind),
            )
            assertTrue("$kind has no detail", accountKindDetail(kind).isNotBlank())
            assertTrue("$kind has no balance label", accountBalanceLabel(kind).isNotBlank())
        }
    }

    @Test
    fun whatIsOwedIsShownAsAnAmountOwedNotAsANegativeBalance() {
        assertEquals(4_500_000L, accountDisplayMinor("CREDIT_CARD", -4_500_000))
        assertEquals(60_000_000L, accountDisplayMinor("LOAN", -60_000_000))
        // Money held is shown as it is.
        assertEquals(7_000L, accountDisplayMinor("CASH", 7_000))
        assertEquals(-7_000L, accountDisplayMinor("CASH", -7_000))
        // A card paid past its balance owes nothing.
        assertEquals(0L, accountDisplayMinor("CREDIT_CARD", 2_000))
    }

    @Test
    fun onlyCardsAndLoansCountAsMoneyOwed() {
        assertTrue(isLiabilityKind("CREDIT_CARD"))
        assertTrue(isLiabilityKind("LOAN"))
        // A pardna holds what has been thrown in; it is not a debt.
        assertFalse(isLiabilityKind("PARDNA"))
        assertFalse(isLiabilityKind("SAVINGS"))
        assertFalse(isLiabilityKind("INVESTMENT"))
    }

    @Test
    fun likeKindsAreGroupedTogether() {
        assertEquals(AccountGroup.EVERYDAY, accountGroup("CASH"))
        assertEquals(AccountGroup.EVERYDAY, accountGroup("CURRENT"))
        assertEquals(AccountGroup.SET_ASIDE, accountGroup("SAVINGS"))
        assertEquals(AccountGroup.SET_ASIDE, accountGroup("PARDNA"))
        assertEquals(AccountGroup.OWED, accountGroup("LOAN"))
        assertEquals(AccountGroup.INVESTED, accountGroup("BOND"))
        assertEquals(AccountGroup.COVER, accountGroup("INSURANCE"))
        // Every kind lands in a group, so none can go missing from the list.
        assertTrue(FinanceRepository.ACCOUNT_KINDS.all { accountGroup(it) in AccountGroup.entries })
    }

    @Test
    fun totalsSeparateWhatIsHeldFromWhatIsOwed() {
        val totals =
            accountTotals(
                listOf(
                    account("cash", "CASH", 7_000),
                    account("saving", "SAVINGS", 1_500_000),
                    account("card", "CREDIT_CARD", -4_500_000),
                    account("loan", "LOAN", -60_000_000),
                )
            )
        assertEquals(1_507_000L, totals.heldMinor)
        assertEquals(64_500_000L, totals.owedMinor)
        assertEquals(1_507_000L - 64_500_000L, totals.netMinor)
    }

    @Test
    fun aCardPaidPastItsBalanceCountsAsMoneyHeld() {
        val totals =
            accountTotals(
                listOf(account("cash", "CASH", 7_000), account("card", "CREDIT_CARD", 300_000))
            )
        assertEquals(307_000L, totals.heldMinor)
        assertEquals(0L, totals.owedMinor)
        assertEquals(307_000L, totals.netMinor)
    }

    @Test
    fun withNothingOwedTheNetIsSimplyWhatIsHeld() {
        val totals = accountTotals(listOf(account("cash", "CASH", 7_000)))
        assertEquals(7_000L, totals.netMinor)
        assertEquals(0L, totals.owedMinor)
        assertEquals(AccountTotals(0, 0), accountTotals(emptyList()))
    }

    @Test
    fun theNoteUnderAFigureSaysWhatThatKindsFigureMeans() {
        assertTrue(
            accountBalanceNote(account("card", "CREDIT_CARD", -4_500_000).account, -4_500_000)
                .contains("owe")
        )
        assertTrue(
            accountBalanceNote(account("card", "CREDIT_CARD", 300_000).account, 300_000)
                .contains("In credit")
        )
        assertTrue(accountBalanceNote(account("loan", "LOAN", 0).account, 0).contains("Cleared"))
        // An emergency fund with a target says what it is building to.
        assertTrue(
            accountBalanceNote(
                    account("fund", "EMERGENCY", 1_000_000, 60_000_000).account,
                    1_000_000,
                )
                .contains("600,000")
        )
        assertTrue(
            accountBalanceNote(account("fund", "EMERGENCY", 1_000_000).account, 1_000_000)
                .contains("Set a target")
        )
    }

    @Test
    fun onlyTheKindsWithTermsOfTheirOwnOfferAnEditor() {
        assertEquals("creditTerms:abc", accountTermsRoute("CREDIT_CARD", "abc"))
        assertEquals("loanTerms:abc", accountTermsRoute("LOAN", "abc"))
        assertEquals("pardnaPlan:abc", accountTermsRoute("PARDNA", "abc"))
        assertNull(accountTermsRoute("CASH", "abc"))
        assertNull(accountTermsRoute("EMERGENCY", "abc"))
    }

    @Test
    fun protectedKindsAreTheOnesWhoseMoneyIsNotEverydaySpending() {
        assertTrue(FinanceRepository.PROTECTED_KINDS.all { it in FinanceRepository.ACCOUNT_KINDS })
        assertTrue(
            FinanceRepository.LIABILITY_KINDS.all { it in FinanceRepository.PROTECTED_KINDS }
        )
        // Everyday money stays spendable.
        listOf("CASH", "CURRENT", "WALLET").forEach {
            assertFalse(it in FinanceRepository.PROTECTED_KINDS)
        }
    }
}

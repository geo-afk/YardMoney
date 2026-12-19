package jm.yardmoney.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The default Savings account, emergency targets and rates, the banker's phone, and claims. */
@RunWith(AndroidJUnit4::class)
class AccountFeaturesRepositoryTest {
    private lateinit var db: YardDatabase
    private lateinit var repo: FinanceRepository

    private fun profile(today: LocalDate, savingsBp: Int = 2000) =
        Profile(
            name = "Test",
            typicalNetMinor = 100000,
            frequency = "MONTHLY",
            nextPayday = today.plusDays(14).toString(),
            anchorDay = 15,
            secondDay = 30,
            needsBp = 5000,
            wantsBp = 5000 - savingsBp,
            savingsBp = savingsBp,
            periodStart = today.toString(),
            budgetIncomeMinor = 0,
        )

    @Before
    fun open() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, YardDatabase::class.java).build()
        repo = FinanceRepository(db)
    }

    @After fun close() = db.close()

    private suspend fun savings() = repo.dao.readAccounts().map { it.account }.filter { it.kind == "SAVINGS" }

    @Test
    fun setupWithASplitMakesOneSavingsAccountAndRunningAgainChangesNothing() = runBlocking<Unit> {
        repo.onboard(profile(repo.today), 0)
        val made = savings()
        assertEquals(1, made.size)
        assertEquals("Savings", made.single().name)
        assertFalse("Savings stay out of safe to spend", made.single().included)
        assertNull(repo.ensureSavingsAccount())
        repo.addAccount("Bank", "CURRENT", 0, true)
        repo.updateSplit(jm.yardmoney.core.BudgetSplit(5000, 3000, 2000))
        assertEquals(1, savings().size)
    }

    @Test
    fun noSavingsShareOrNoSplitMeansNoSavingsAccount() = runBlocking<Unit> {
        repo.onboard(profile(repo.today, savingsBp = 0), 0)
        assertTrue(savings().isEmpty())
        // Turning the share on later makes one.
        repo.updateSplit(jm.yardmoney.core.BudgetSplit(5000, 3000, 2000))
        assertEquals(1, savings().size)
        // Someone who deletes it and turns the split off on every account is left alone.
        val cash = repo.dao.readAccounts().map { it.account }.first { it.kind == "CASH" }
        repo.editAccount(cash.id, cash.name, cash.included, budgetSplit = false)
        repo.deleteAccount(savings().single().id)
        assertNull(repo.ensureSavingsAccount())
        assertTrue(savings().isEmpty())
    }

    @Test
    fun anEmergencyFundKeepsMonthsAndARateOnlyWhereTheyMeanSomething() = runBlocking<Unit> {
        repo.onboard(profile(repo.today), 0)
        val fund = repo.addAccount("Rainy day", "EMERGENCY", 0, false)
        repo.editAccount(fund, "Rainy day", false, targetMinor = 90_000, changeTarget = true, targetMonths = 6, interestRateBp = 350, changeInterest = true)
        val saved = repo.dao.account(fund)!!
        assertEquals(6, saved.targetMonths)
        assertEquals(350, saved.interestRateBp)
        // As a bank account the months and rate no longer apply.
        repo.editAccount(fund, "Rainy day", false, kind = "CURRENT")
        val bank = repo.dao.account(fund)!!
        assertNull(bank.targetMonths)
        assertNull(bank.interestRateBp)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.editAccount(fund, "Rainy day", false, kind = "EMERGENCY", targetMonths = 0, changeTarget = true) }
        }
    }

    @Test
    fun aClaimIsFiledApprovedAndPaidIntoABankAccount() = runBlocking<Unit> {
        repo.onboard(profile(repo.today), 0)
        val bank = repo.addAccount("Bank", "CURRENT", 0, true)
        val cover = repo.addAccount("Cover", "INSURANCE", 0, false)
        val claim = repo.fileClaim(cover, null, repo.today, 50_000, "Windscreen")
        assertEquals(ClaimStatus.FILED, repo.dao.claim(claim)!!.status)
        repo.setClaimStatus(claim, ClaimStatus.APPROVED)
        val payout = repo.markClaimPaid(claim, bank, 45_000, repo.today)
        val paid = repo.dao.claim(claim)!!
        assertEquals(ClaimStatus.PAID, paid.status)
        assertEquals(payout, paid.paidTransactionId)
        assertEquals(45_000, repo.dao.accountBalance(bank))
        assertEquals("INCOME", repo.dao.transaction(payout)!!.kind)
        // A paid claim is finished.
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.setClaimStatus(claim, ClaimStatus.DENIED) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.markClaimPaid(claim, bank, 1_000, repo.today) }
        }
        // Claims belong to insurance accounts only.
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.fileClaim(bank, null, repo.today, 1_000) }
        }
    }

    @Test
    fun aPardnaKeepsTheBankersPhone() = runBlocking<Unit> {
        repo.onboard(profile(repo.today), 0)
        val pardna = repo.addAccount("Pardna", "PARDNA", 0, false)
        val plan = jm.yardmoney.core.PardnaPlan(100_000, "WEEKLY", repo.today, 4, 1, listOf(2))
        repo.savePardnaPlan(pardna, "Miss Joy", plan, "", "876-555-0199")
        assertEquals("876-555-0199", repo.dao.readPardnaAccounts().single().bankerPhone)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.savePardnaPlan(pardna, "Miss Joy", plan, "", "call me") }
        }
    }
}

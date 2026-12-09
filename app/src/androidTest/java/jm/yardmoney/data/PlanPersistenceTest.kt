package jm.yardmoney.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PlanPersistenceTest {
    @get:Rule
    val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), YardDatabase::class.java)

    @Test
    fun migrationPreservesIncomeAndExistingBills() {
        val name = "plan-migration-${System.nanoTime()}"
        helper.createDatabase(name, 6).use { db ->
            db.execSQL(
                "INSERT INTO profile VALUES (1,'Test',13800000,'MONTHLY','2026-10-30',30,15,5000,3000,2000,'2026-10-01',0)"
            )
            db.execSQL(
                "INSERT INTO bill_templates VALUES ('fuel','Fuel','BILL',400000,'2026-10-17','WEEKLY',17,1,NULL,'09:00')"
            )
        }
        helper.runMigrationsAndValidate(name, 7, true, YardDatabase.MIGRATION_6_7).use { db ->
            db.query("SELECT typicalNetMinor,grossMinor,spendingPeriod FROM profile").use { c ->
                c.moveToFirst()
                assertEquals(13800000L, c.getLong(0))
                assertTrue(c.isNull(1))
                assertEquals("MONTHLY", c.getString(2))
            }
            db.query("SELECT amountMinor,bucket,groupName,customDays FROM bill_templates").use { c
                ->
                c.moveToFirst()
                assertEquals(400000L, c.getLong(0))
                assertEquals("NEEDS", c.getString(1))
                assertEquals("Other", c.getString(2))
                assertEquals(1, c.getInt(3))
            }
        }
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(name)
    }

    @Test
    fun incomeRecurringMatchingPauseAndDeletePersist() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YardDatabase::class.java).build()
        try {
            val repo = FinanceRepository(db)
            val today = repo.today
            repo.dao.put(
                Profile(
                    name = "Test",
                    typicalNetMinor = 13800000,
                    frequency = "MONTHLY",
                    nextPayday = today.plusDays(14).toString(),
                    anchorDay = 30,
                    secondDay = 15,
                    needsBp = 5000,
                    wantsBp = 3000,
                    savingsBp = 2000,
                    periodStart = today.minusDays(14).toString(),
                    budgetIncomeMinor = 0,
                )
            )
            repo.dao.insert(Account("bank", "Bank", "CURRENT", 20000000, true))
            repo.saveIncome(15000000, "MONTHLY", 13800000)
            assertEquals(15000000L, repo.dao.getProfile()!!.grossMinor)
            val tx =
                MoneyTransaction(
                    "fuel-tx",
                    "fuel-tx",
                    "EXPENSE",
                    400000,
                    today.toString(),
                    "Fuel",
                    "Transportation",
                    "NEEDS",
                )
            repo.dao.insert(tx)
            repo.dao.insertEntries(listOf(AccountEntry("entry", tx.id, "bank", -tx.amountMinor)))
            repo.dao.insertSplits(
                listOf(TransactionSplit("split", tx.id, tx.category, tx.bucket, tx.amountMinor))
            )
            repo.addCommitment(
                "Fuel",
                "BILL",
                400000,
                today,
                frequency = "WEEKLY",
                submissionKey = "fuel",
                accountId = "bank",
                category = "Transportation",
                groupName = "Transportation",
                notes = "Work travel",
                linkedTransactionId = tx.id,
            )
            val snapshot = repo.snapshot.first()
            assertEquals(
                0L,
                snapshot.ledger.commitments
                    .first { it.commitment.dueDate == today.toString() }
                    .remainingMinor,
            )
            assertEquals(1, repo.dao.readTransactions().size)
            assertEquals("Work travel", repo.dao.template("fuel")!!.notes)
            repo.setRecurringActive("fuel", false)
            assertFalse(repo.dao.template("fuel")!!.active)
            repo.setRecurringActive("fuel", true)
            assertEquals(1, repo.dao.readSettlements().size)
            repo.deleteRecurring("fuel")
            assertTrue(repo.dao.allTemplates().isEmpty())
            assertEquals(1, repo.dao.readTransactions().size)
            assertEquals(1, repo.dao.readCommitments().size)
        } finally {
            db.close()
        }
    }
}

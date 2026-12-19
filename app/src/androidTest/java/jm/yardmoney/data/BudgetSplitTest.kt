package jm.yardmoney.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Needs/Wants/Savings chosen per account, and where pay lands. */
@RunWith(AndroidJUnit4::class)
class BudgetSplitTest {
    private fun profile(today: java.time.LocalDate) =
        Profile(
            name = "Test",
            typicalNetMinor = 100000,
            frequency = "MONTHLY",
            nextPayday = today.plusDays(14).toString(),
            anchorDay = 15,
            secondDay = 30,
            needsBp = 5000,
            wantsBp = 3000,
            savingsBp = 2000,
            periodStart = today.toString(),
            budgetIncomeMinor = 0,
        )

    @Test
    fun newAccountsStartAsTheirKindSuggestsAndPayFollowsTheChosenAccount() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, YardDatabase::class.java).build()
        try {
            val repo = FinanceRepository(db)
            repo.onboard(profile(repo.today), 0)
            // Setup makes the cash account, and a Savings account for its savings share.
            val first = repo.dao.readAccounts().single { it.account.kind == "CASH" }.account
            assertEquals(1, repo.dao.readAccounts().count { it.account.kind == "SAVINGS" })
            // The setup account is where pay starts, so it splits and is the income account.
            assertTrue(first.budgetSplit)
            assertEquals(first.id, repo.dao.getProfile()!!.incomeAccountId)

            val bank = repo.addAccount("Bank", "CURRENT", 0, true)
            val wallet = repo.addAccount("Wallet", "WALLET", 0, true)
            val pocket = repo.addAccount("Pocket cash", "CASH", 0, true)
            val saving = repo.addAccount("Savings", "SAVINGS", 0, false, budgetSplit = true)
            val byId = repo.dao.readAccounts().associate { it.account.id to it.account }
            assertTrue(byId.getValue(bank).budgetSplit)
            assertFalse(byId.getValue(wallet).budgetSplit)
            assertFalse(byId.getValue(pocket).budgetSplit)
            // Savings can't split income, whatever was asked.
            assertFalse(byId.getValue(saving).budgetSplit)

            repo.editAccount(pocket, "Pocket cash", true, budgetSplit = true)
            assertTrue(repo.dao.account(pocket)!!.budgetSplit)
            // Editing without a choice keeps it; becoming savings drops it.
            repo.editAccount(pocket, "Pocket cash", true)
            assertTrue(repo.dao.account(pocket)!!.budgetSplit)
            repo.editAccount(pocket, "Pocket cash", false, kind = "SAVINGS")
            assertFalse(repo.dao.account(pocket)!!.budgetSplit)

            repo.setIncomeAccount(bank)
            assertEquals(bank, repo.snapshot.first().ledger.profile!!.incomeAccountId)
            repo.deleteAccount(bank)
            assertNull(repo.dao.getProfile()!!.incomeAccountId)
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repo.setIncomeAccount("missing") }
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun upgradingKeepsTheSplitOnEverydayAccountsInTheBudget() = runBlocking<Unit> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "budget-split-migration-" + System.nanoTime() + ".db"
        val schema =
            JSONObject(
                    instrumentation.context.assets
                        .open("jm.yardmoney.data.YardDatabase/9.json")
                        .bufferedReader()
                        .use { it.readText() }
                )
                .getJSONObject("database")
        val old = context.openOrCreateDatabase(name, 0, null)
        try {
            val entities = schema.getJSONArray("entities")
            val table = 36.toChar().toString() + "{TABLE_NAME}"
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                old.execSQL(entity.getString("createSql").replace(table, entity.getString("tableName")))
                val indices = entity.optJSONArray("indices") ?: JSONArray()
                for (i in 0 until indices.length())
                    old.execSQL(
                        indices
                            .getJSONObject(i)
                            .getString("createSql")
                            .replace(table, entity.getString("tableName"))
                    )
            }
            old.execSQL(
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)"
            )
            old.execSQL(
                "INSERT INTO room_master_table (id,identity_hash) VALUES (42,?)",
                arrayOf(schema.getString("identityHash")),
            )
            old.execSQL("INSERT INTO accounts (id,name,kind,openingMinor,included) VALUES ('cash','Cash','CASH',0,1)")
            old.execSQL("INSERT INTO accounts (id,name,kind,openingMinor,included) VALUES ('bank','Bank','CURRENT',0,1)")
            old.execSQL("INSERT INTO accounts (id,name,kind,openingMinor,included) VALUES ('side','Side wallet','WALLET',0,0)")
            old.execSQL("INSERT INTO accounts (id,name,kind,openingMinor,included) VALUES ('save','Savings','SAVINGS',0,0)")
            old.version = 9
        } finally {
            old.close()
        }
        val db =
            Room.databaseBuilder(context, YardDatabase::class.java, name)
                .addMigrations(*YardDatabase.MIGRATIONS)
                .build()
        try {
            val accounts = FinanceRepository(db).dao.readAccounts().associate { it.account.id to it.account }
            assertTrue(accounts.getValue("cash").budgetSplit)
            assertTrue(accounts.getValue("bank").budgetSplit)
            assertFalse(accounts.getValue("side").budgetSplit)
            assertFalse(accounts.getValue("save").budgetSplit)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}

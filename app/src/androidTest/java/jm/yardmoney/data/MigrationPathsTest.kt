package jm.yardmoney.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

// https://developer.android.com/training/data-storage/room/migrating-db-versions
// Validate every supported starting schema and the intermediate upgrade, not only an empty DB.
class MigrationPathsTest {
    @get:Rule
    val helper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), YardDatabase::class.java)

    @Test
    fun eachUpgradePathPreservesLinkedFinancialAndReceiptRecords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for ((from, to) in
            listOf(
                1 to 2,
                1 to 3,
                2 to 3,
                1 to 4,
                2 to 4,
                3 to 4,
                1 to 5,
                2 to 5,
                3 to 5,
                4 to 5,
                1 to 6,
                2 to 6,
                3 to 6,
                4 to 6,
                5 to 6,
                1 to 7,
                5 to 7,
                6 to 7,
                1 to 8,
                5 to 8,
                6 to 8,
                7 to 8,
                1 to 9,
                6 to 9,
                8 to 9,
            )) {
            val name = "quality-migration-$from-$to-${System.nanoTime()}"
            try {
                helper.createDatabase(name, from).use { db ->
                    db.execSQL("INSERT INTO accounts VALUES ('cash','Cash 💰','CASH',100000,1)")
                    db.execSQL(
                        "INSERT INTO transactions VALUES ('purchase','purchase','EXPENSE',2500,'2026-10-01','Market 🍚','Groceries','NEEDS',NULL)"
                    )
                    db.execSQL("INSERT INTO entries VALUES ('entry','purchase','cash',-2500)")
                    db.execSQL(
                        "INSERT INTO splits VALUES ('split','purchase','Groceries','NEEDS',2500)"
                    )
                    db.execSQL(
                        "INSERT INTO receipts VALUES ('receipt','purchase','Market','','','2026-10-01',2500,0,'RICE 25.00','scan-fingerprint',NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO receipt_items VALUES ('product','receipt','RICE','Rice','1',2500,'1','kg',1)"
                    )
                    db.execSQL(
                        "INSERT INTO price_observations VALUES ('price','product','rice','Rice','1','kg',2500,2500,'Market','','','2026-10-01')"
                    )
                    db.execSQL("INSERT INTO shopping_lists (id,name) VALUES ('list','Weekly shop')")
                    db.execSQL(
                        "INSERT INTO shopping_items (id,listId,name,quantity,productKey,manualPriceMinor,checked,optional) VALUES ('item','list','Rice','2','rice',NULL,1,1)"
                    )
                    val binding = if (from == 1) "" else ",NULL"
                    db.execSQL(
                        "INSERT INTO commitments VALUES ('bill','bill','Internet','BILL',5000,'2026-10-10',NULL$binding)"
                    )
                }
                // Every migration from the starting schema up to the target, in order.
                val migrations =
                    listOf(
                            1 to YardDatabase.MIGRATION_1_2,
                            2 to YardDatabase.MIGRATION_2_3,
                            3 to YardDatabase.MIGRATION_3_4,
                            4 to YardDatabase.MIGRATION_4_5,
                            5 to YardDatabase.MIGRATION_5_6,
                            6 to YardDatabase.MIGRATION_6_7,
                            7 to YardDatabase.MIGRATION_7_8,
                            8 to YardDatabase.MIGRATION_8_9,
                        )
                        .filter { it.first in from until to }
                        .map { it.second }
                        .toTypedArray()
                helper.runMigrationsAndValidate(name, to, true, *migrations).use { db ->
                    db.query(
                            "SELECT openingMinor + (SELECT SUM(signedMinor) FROM entries WHERE accountId='cash') FROM accounts WHERE id='cash'"
                        )
                        .use { c ->
                            assertTrue(c.moveToFirst())
                            assertEquals(97500L, c.getLong(0))
                        }
                    db.query("SELECT rawText,totalMinor FROM receipts WHERE id='receipt'").use { c
                        ->
                        assertTrue(c.moveToFirst())
                        assertEquals("RICE 25.00", c.getString(0))
                        assertEquals(2500L, c.getLong(1))
                    }
                    db.query(
                            "SELECT checked,optional,manualPriceMinor FROM shopping_items WHERE id='item'"
                        )
                        .use { c ->
                            assertTrue(c.moveToFirst())
                            assertEquals(1, c.getInt(0))
                            assertEquals(1, c.getInt(1))
                            // Only the v2-to-v3 upgrade snapshots the observed shopping price.
                            // A v3 row with no manual price must stay unspecified in v4.
                            if (from < 3 && to >= 3) assertEquals(2500L, c.getLong(2))
                            else assertTrue(c.isNull(2))
                        }
                    if (to >= 4)
                        db.query("SELECT COUNT(*) FROM category_rules").use { c ->
                            assertTrue(c.moveToFirst())
                            assertEquals(0, c.getInt(0))
                        }
                    if (to >= 6)
                        db.query("SELECT dueTime FROM commitments WHERE id='bill'").use { c ->
                            assertTrue(c.moveToFirst())
                            assertTrue(c.isNull(0))
                        }
                    if (to >= 9)
                        // A payment from before a series could finish keeps running, with no end.
                        db.query("SELECT COUNT(*) FROM bill_templates WHERE endDate IS NOT NULL")
                            .use { c ->
                                assertTrue(c.moveToFirst())
                                assertEquals(0, c.getInt(0))
                            }
                    if (to >= 8) {
                        // An account from before account types had behaviour keeps its balance and
                        // simply has no target set.
                        db.query("SELECT kind,targetMinor FROM accounts WHERE id='cash'").use { c ->
                            assertTrue(c.moveToFirst())
                            assertEquals("CASH", c.getString(0))
                            assertTrue(c.isNull(1))
                        }
                        // The tables that carry type detail arrive empty, not missing.
                        listOf(
                                "account_credit",
                                "account_loan",
                                "pardna_plans",
                                "holdings",
                                "insurance_policies",
                                "goal_items",
                            )
                            .forEach { table ->
                                db.query("SELECT COUNT(*) FROM $table").use { c ->
                                    assertTrue(c.moveToFirst())
                                    assertEquals(0, c.getInt(0))
                                }
                            }
                    }
                    db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
    }
}

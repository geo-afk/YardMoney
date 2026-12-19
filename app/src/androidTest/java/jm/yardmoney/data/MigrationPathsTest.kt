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
                1 to 11,
                8 to 11,
                9 to 11,
                10 to 11,
            )) {
            val name = "quality-migration-$from-$to-${System.nanoTime()}"
            try {
                helper.createDatabase(name, from).use { db ->
                    // Columns are named, not positional: a table that gains one at a later schema
                    // would otherwise break every insert that starts from it.
                    db.execSQL(
                        "INSERT INTO accounts (id,name,kind,openingMinor,included) VALUES ('cash','Cash 💰','CASH',100000,1)"
                    )
                    db.execSQL(
                        "INSERT INTO transactions (id,submissionKey,kind,amountMinor,date,description,category,bucket,refundOfId) VALUES ('purchase','purchase','EXPENSE',2500,'2026-10-01','Market 🍚','Groceries','NEEDS',NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO entries (id,transactionId,accountId,signedMinor) VALUES ('entry','purchase','cash',-2500)"
                    )
                    db.execSQL(
                        "INSERT INTO splits (id,transactionId,category,bucket,amountMinor) VALUES ('split','purchase','Groceries','NEEDS',2500)"
                    )
                    db.execSQL(
                        "INSERT INTO receipts (id,transactionId,merchant,branch,parish,date,totalMinor,adjustmentMinor,rawText,fingerprint,imageRef) VALUES ('receipt','purchase','Market','','','2026-10-01',2500,0,'RICE 25.00','scan-fingerprint',NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO receipt_items (id,receiptId,rawName,confirmedName,quantity,totalMinor,packageSize,unit,confirmed) VALUES ('product','receipt','RICE','Rice','1',2500,'1','kg',1)"
                    )
                    db.execSQL(
                        "INSERT INTO price_observations (id,itemId,productKey,name,packageSize,unit,packPriceMinor,unitPriceMinor,merchant,branch,parish,date) VALUES ('price','product','rice','Rice','1','kg',2500,2500,'Market','','','2026-10-01')"
                    )
                    db.execSQL("INSERT INTO shopping_lists (id,name) VALUES ('list','Weekly shop')")
                    db.execSQL(
                        "INSERT INTO shopping_items (id,listId,name,quantity,productKey,manualPriceMinor,checked,optional) VALUES ('item','list','Rice','2','rice',NULL,1,1)"
                    )
                    db.execSQL(
                        "INSERT INTO commitments (id,occurrenceKey,name,kind,amountMinor,dueDate,goalId) VALUES ('bill','bill','Internet','BILL',5000,'2026-10-10',NULL)"
                    )
                }
                // Every migration from the starting schema up to the target, in order, taken from
                // the one list the app opens the database with.
                val migrations =
                    YardDatabase.MIGRATIONS.toList()
                        .subList(from - 1, to - 1)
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
                    if (to >= 11) {
                        // No account had a month target or a rate before they could be set, and
                        // claims arrive as an empty table.
                        db.query("SELECT targetMonths,interestRateBp FROM accounts WHERE id='cash'")
                            .use { c ->
                                assertTrue(c.moveToFirst())
                                assertTrue(c.isNull(0))
                                assertTrue(c.isNull(1))
                            }
                        db.query("SELECT COUNT(*) FROM insurance_claims").use { c ->
                            assertTrue(c.moveToFirst())
                            assertEquals(0, c.getInt(0))
                        }
                    }
                    db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
    }

    @Test
    fun aPardnaPlanKeepsEverythingAndGainsAnEmptyBankerPhone() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "quality-migration-pardna-${System.nanoTime()}"
        try {
            helper.createDatabase(name, 10).use { db ->
                db.execSQL(
                    "INSERT INTO accounts (id,name,kind,openingMinor,included,targetMinor,budgetSplit) VALUES ('pardna','Pardna','PARDNA',0,0,NULL,0)"
                )
                db.execSQL(
                    "INSERT INTO pardna_plans (accountId,banker,handMinor,frequency,customDays,startDate,hands,handsHeld,drawPositions,bankerTakesHand,notes) VALUES ('pardna','Miss Joy',500000,'WEEKLY',1,'2026-09-01',10,1,'4',0,'Church')"
                )
            }
            helper.runMigrationsAndValidate(name, 11, true, YardDatabase.MIGRATION_10_11).use { db ->
                db.query("SELECT banker,handMinor,drawPositions,notes,bankerPhone FROM pardna_plans").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals("Miss Joy", c.getString(0))
                    assertEquals(500000L, c.getLong(1))
                    assertEquals("4", c.getString(2))
                    assertEquals("Church", c.getString(3))
                    assertEquals("", c.getString(4))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}

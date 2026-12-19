package jm.yardmoney.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities =
        [
            Profile::class,
            Account::class,
            MoneyTransaction::class,
            AccountEntry::class,
            TransactionSplit::class,
            Commitment::class,
            Settlement::class,
            Goal::class,
            GoalContribution::class,
            ReceiptDraft::class,
            Receipt::class,
            ReceiptItem::class,
            PriceObservation::class,
            ShoppingList::class,
            ShoppingItem::class,
            BillTemplate::class,
            RecurringGroup::class,
            CategoryLimit::class,
            CategoryRule::class,
            ImportBatch::class,
            ImportRecord::class,
            ImportMapping::class,
            CreditAccount::class,
            LoanAccount::class,
            PardnaAccount::class,
            Holding::class,
            InsurancePolicy::class,
            GoalItem::class,
            InsuranceClaim::class,
        ],
    version = 11,
    exportSchema = true,
)
abstract class YardDatabase : RoomDatabase() {
    abstract fun finance(): FinanceDao

    companion object {
        /**
         * Every migration, in order, as the one list the app and its tests both open the database
         * with. Keeping it here is the point: a list copied into each test goes stale the moment a
         * schema step is added, and the database then refuses to open on exactly the upgrade the
         * test existed to cover.
         */
        val MIGRATIONS
            get() =
                arrayOf(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                )

        /** The migrations needed to come from [from] up to the current schema. */
        fun migrationsFrom(from: Int) = MIGRATIONS.drop(from - 1).toTypedArray()

        /**
         * A recurring payment may now finish. A pardna runs for one round per hand and then ends,
         * so its series needs a last date; existing payments have none and run on as before.
         */
        /**
         * Needs/Wants/Savings becomes a choice per account, and pay gets a home. Everyday accounts
         * that were part of the budget keep the split, so nobody's budget changes on the update;
         * savings, cards and the rest never had income split and now say so. No income account is
         * chosen yet.
         */
        /**
         * An emergency fund can aim at months of essential spending, savings accounts can carry an
         * interest rate, a pardna keeps its banker's phone, and insurance claims are tracked from
         * filing to payment. Every existing record stays as it was: the new columns start empty.
         */
        val MIGRATION_10_11 =
            object : androidx.room.migration.Migration(10, 11) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE accounts ADD COLUMN targetMonths INTEGER")
                    db.execSQL("ALTER TABLE accounts ADD COLUMN interestRateBp INTEGER")
                    db.execSQL(
                        "ALTER TABLE pardna_plans ADD COLUMN bankerPhone TEXT NOT NULL DEFAULT ''"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `insurance_claims` (`id` TEXT NOT NULL, `accountId` TEXT NOT NULL, `policyId` TEXT, `filedDate` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `status` TEXT NOT NULL, `paidTransactionId` TEXT, `notes` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`policyId`) REFERENCES `insurance_policies`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , FOREIGN KEY(`paidTransactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
                    )
                    listOf("accountId", "policyId", "paidTransactionId").forEach { column ->
                        db.execSQL(
                            "CREATE INDEX IF NOT EXISTS `index_insurance_claims_$column` ON `insurance_claims` (`$column`)"
                        )
                    }
                }
            }

        val MIGRATION_9_10 =
            object : androidx.room.migration.Migration(9, 10) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE accounts ADD COLUMN budgetSplit INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL(
                        "UPDATE accounts SET budgetSplit = 1 WHERE included = 1 AND kind IN ('CASH','CURRENT','WALLET')"
                    )
                    db.execSQL("ALTER TABLE profile ADD COLUMN incomeAccountId TEXT")
                }
            }

        val MIGRATION_8_9 =
            object : androidx.room.migration.Migration(8, 9) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE bill_templates ADD COLUMN endDate TEXT")
                }
            }

        /**
         * Account types that carry behaviour: their terms hang off the account and cascade with it.
         * Existing accounts, goals and recurring payments keep every record they had; the new
         * columns start empty or at the value they had before they could be set.
         */
        val MIGRATION_7_8 =
            object : androidx.room.migration.Migration(7, 8) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `account_credit` (`accountId` TEXT NOT NULL, `issuer` TEXT NOT NULL, `creditLimitMinor` INTEGER NOT NULL, `statementDay` INTEGER NOT NULL, `paymentDueDay` INTEGER NOT NULL, `aprBp` INTEGER NOT NULL, `minimumBp` INTEGER NOT NULL, `minimumFloorMinor` INTEGER NOT NULL, PRIMARY KEY(`accountId`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `account_loan` (`accountId` TEXT NOT NULL, `lender` TEXT NOT NULL, `principalMinor` INTEGER NOT NULL, `annualRateBp` INTEGER NOT NULL, `frequency` TEXT NOT NULL, `termPayments` INTEGER NOT NULL, `instalmentMinor` INTEGER NOT NULL, `firstPaymentDate` TEXT NOT NULL, PRIMARY KEY(`accountId`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `pardna_plans` (`accountId` TEXT NOT NULL, `banker` TEXT NOT NULL, `handMinor` INTEGER NOT NULL, `frequency` TEXT NOT NULL, `customDays` INTEGER NOT NULL, `startDate` TEXT NOT NULL, `hands` INTEGER NOT NULL, `handsHeld` INTEGER NOT NULL, `drawPositions` TEXT NOT NULL, `bankerTakesHand` INTEGER NOT NULL, `notes` TEXT NOT NULL, PRIMARY KEY(`accountId`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `holdings` (`id` TEXT NOT NULL, `accountId` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `reference` TEXT NOT NULL, `units` TEXT NOT NULL, `costMinor` INTEGER NOT NULL, `valueMinor` INTEGER NOT NULL, `valueDate` TEXT NOT NULL, `faceValueMinor` INTEGER, `couponRateBp` INTEGER, `couponFrequency` TEXT, `firstCouponDate` TEXT, `maturityDate` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_holdings_accountId` ON `holdings` (`accountId`)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `insurance_policies` (`id` TEXT NOT NULL, `accountId` TEXT NOT NULL, `insurer` TEXT NOT NULL, `policyNumber` TEXT NOT NULL, `policyType` TEXT NOT NULL, `premiumMinor` INTEGER NOT NULL, `frequency` TEXT NOT NULL, `customDays` INTEGER NOT NULL, `nextDueDate` TEXT, `renewalDate` TEXT, `coverageMinor` INTEGER NOT NULL, `graceDays` INTEGER NOT NULL, `notes` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_insurance_policies_accountId` ON `insurance_policies` (`accountId`)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `goal_items` (`id` TEXT NOT NULL, `goalId` TEXT NOT NULL, `name` TEXT NOT NULL, `quantity` TEXT NOT NULL, `estimateMinor` INTEGER NOT NULL, `productKey` TEXT, `purchased` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`goalId`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_goal_items_goalId` ON `goal_items` (`goalId`)"
                    )
                    db.execSQL("ALTER TABLE accounts ADD COLUMN targetMinor INTEGER")
                    db.execSQL("ALTER TABLE goals ADD COLUMN kind TEXT NOT NULL DEFAULT 'GENERAL'")
                    db.execSQL("ALTER TABLE goals ADD COLUMN targetDate TEXT")
                    db.execSQL("ALTER TABLE goals ADD COLUMN accountId TEXT")
                    db.execSQL(
                        "ALTER TABLE bill_templates ADD COLUMN variableAmount INTEGER NOT NULL DEFAULT 0"
                    )
                    db.execSQL("ALTER TABLE bill_templates ADD COLUMN liabilityAccountId TEXT")
                }
            }

        val MIGRATION_6_7 =
            object : androidx.room.migration.Migration(6, 7) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS recurring_groups (name TEXT NOT NULL, PRIMARY KEY(name))"
                    )
                    db.execSQL("ALTER TABLE profile ADD COLUMN grossMinor INTEGER")
                    db.execSQL(
                        "ALTER TABLE profile ADD COLUMN incomeFrequency TEXT NOT NULL DEFAULT 'MONTHLY'"
                    )
                    db.execSQL("ALTER TABLE profile ADD COLUMN actualNetMinor INTEGER")
                    db.execSQL(
                        "ALTER TABLE profile ADD COLUMN spendingPeriod TEXT NOT NULL DEFAULT 'MONTHLY'"
                    )
                    listOf(
                            "bucket" to "NEEDS",
                            "category" to "Other",
                            "groupName" to "Other",
                            "notes" to "",
                        )
                        .forEach { (column, value) ->
                            db.execSQL(
                                "ALTER TABLE bill_templates ADD COLUMN $column TEXT NOT NULL DEFAULT '$value'"
                            )
                        }
                    db.execSQL("UPDATE bill_templates SET bucket='SAVINGS' WHERE kind='SAVINGS'")
                    db.execSQL(
                        "ALTER TABLE bill_templates ADD COLUMN customDays INTEGER NOT NULL DEFAULT 1"
                    )
                    db.execSQL(
                        "ALTER TABLE bill_templates ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }

        val MIGRATION_5_6 =
            object : androidx.room.migration.Migration(5, 6) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE commitments ADD COLUMN dueTime TEXT")
                    db.execSQL("ALTER TABLE bill_templates ADD COLUMN dueTime TEXT")
                }
            }

        val MIGRATION_4_5 =
            object : androidx.room.migration.Migration(4, 5) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS import_batches (id TEXT NOT NULL, accountId TEXT NOT NULL, createdAt INTEGER NOT NULL, rowCount INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS index_import_batches_accountId ON import_batches(accountId)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS import_records (transactionId TEXT NOT NULL, batchId TEXT NOT NULL, rowHash TEXT NOT NULL, PRIMARY KEY(transactionId), FOREIGN KEY(batchId) REFERENCES import_batches(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(transactionId) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                    )
                    db.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS index_import_records_batchId_rowHash ON import_records(batchId,rowHash)"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS import_mappings (accountId TEXT NOT NULL, dateColumn INTEGER NOT NULL, descriptionColumn INTEGER NOT NULL, amountColumn INTEGER NOT NULL, debitColumn INTEGER NOT NULL, creditColumn INTEGER NOT NULL, balanceColumn INTEGER NOT NULL, dateFormat TEXT NOT NULL, header INTEGER NOT NULL, PRIMARY KEY(accountId), FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                    )
                }
            }

        val MIGRATION_3_4 =
            object : androidx.room.migration.Migration(3, 4) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS category_rules (id TEXT NOT NULL, pattern TEXT NOT NULL, matchType TEXT NOT NULL, category TEXT NOT NULL, bucket TEXT NOT NULL, accountId TEXT, createdAt INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS index_category_rules_accountId ON category_rules(accountId)"
                    )
                }
            }

        val MIGRATION_2_3 =
            object : androidx.room.migration.Migration(2, 3) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    // Unknown historic dates stay unknown; item prices and checklist state stay
                    // intact.
                    db.execSQL("ALTER TABLE shopping_lists ADD COLUMN createdDate TEXT")
                    // Preserve the explicitly selected receipt price for historic checklist items.
                    db.execSQL(
                        "UPDATE shopping_items SET manualPriceMinor=(SELECT packPriceMinor FROM price_observations p WHERE p.productKey=shopping_items.productKey ORDER BY p.date DESC,p.rowid DESC LIMIT 1) WHERE manualPriceMinor IS NULL AND productKey IS NOT NULL"
                    )
                    db.execSQL(
                        "ALTER TABLE shopping_items ADD COLUMN category TEXT NOT NULL DEFAULT 'Other'"
                    )
                    db.execSQL(
                        "ALTER TABLE shopping_items ADD COLUMN note TEXT NOT NULL DEFAULT ''"
                    )
                }
            }

        val MIGRATION_1_2 =
            object : androidx.room.migration.Migration(1, 2) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    // Existing reservations remain unassigned until the user chooses a funding
                    // account.
                    listOf("commitments", "bill_templates", "category_limits").forEach {
                        db.execSQL("ALTER TABLE $it ADD COLUMN accountId TEXT")
                    }
                }
            }
    }
}

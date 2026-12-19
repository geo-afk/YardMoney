package jm.yardmoney.security

import android.database.Cursor
import androidx.room.withTransaction
import java.time.LocalDate
import jm.yardmoney.YardMoneyApplication
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import org.json.JSONArray
import org.json.JSONObject

/** Versioned portable snapshot, independent of device Keystore; no unencrypted temporary file. */
class PortableBackup(private val app: YardMoneyApplication) {
    private val tables =
        listOf(
            "profile",
            "accounts",
            "category_limits",
            "transactions",
            "entries",
            "splits",
            "goals",
            "bill_templates",
            "recurring_groups",
            "commitments",
            "settlements",
            "goal_contributions",
            "receipt_drafts",
            "receipts",
            "receipt_items",
            "price_observations",
            "shopping_lists",
            "shopping_items",
            "category_rules",
            "import_batches",
            "import_records",
            "import_mappings",
            "account_credit",
            "account_loan",
            "pardna_plans",
            "holdings",
            "insurance_policies",
            "goal_items",
            "insurance_claims",
        )

    /** Tables the format gained at version 11; an older backup simply has none of them. */
    private val tablesAddedIn11 = listOf("insurance_claims")

    /** Tables the format gained at version 8; an older backup simply has none of them. */
    private val tablesAddedIn8 =
        listOf(
            "account_credit",
            "account_loan",
            "pardna_plans",
            "holdings",
            "insurance_policies",
            "goal_items",
        )

    suspend fun export(password: CharArray): ByteArray =
        try {
            exportInside(password)
        } finally {
            // Wipe secrets even when validation, storage, or a cancelled database read fails early.
            password.fill('\u0000')
        }

    private suspend fun exportInside(password: CharArray): ByteArray {
        require(password.size >= 12) { "Use a backup password of at least 12 characters." }
        val root =
            app.database.withTransaction {
                val json = JSONObject().put("version", 11)
                val images = JSONObject()
                var used = 0L
                tables.forEach { table ->
                    val rows = JSONArray()
                    app.database.openHelper.readableDatabase
                        .query("SELECT * FROM $table ORDER BY rowid")
                        .use { cursor ->
                            while (cursor.moveToNext()) {
                                val row = JSONObject()
                                cursor.columnNames.forEachIndexed { i, name ->
                                    val value: Any =
                                        when (cursor.getType(i)) {
                                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
                                            Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
                                            else -> error("Unsupported backup column")
                                        }
                                    // Photos never enter new backups. Reviewed text/items power
                                    // previews.
                                    row.put(
                                        name,
                                        if (name == "imageRef") JSONObject.NULL else value,
                                    )
                                }
                                used += row.toString().toByteArray(Charsets.UTF_8).size + 2
                                require(used <= 45_000_000) {
                                    "Records exceed the pilot backup limit."
                                }
                                rows.put(row)
                            }
                        }
                    json.put(table, rows)
                }
                json.put("images", images)
            }
        val clear = root.toString().toByteArray(Charsets.UTF_8)
        require(clear.size <= 50_000_000) { "This backup exceeds the pilot's 50 MB limit." }
        return try {
            BackupCipher.encrypt(clear, password)
        } finally {
            clear.fill(0)
            password.fill('\u0000')
        }
    }

    suspend fun restore(bytes: ByteArray, password: CharArray) {
        try {
            restoreInside(bytes, password)
        } finally {
            password.fill('\u0000')
        }
    }

    private suspend fun restoreInside(bytes: ByteArray, password: CharArray) {
        require(bytes.size <= 50_000_064 && bytes.size > 49) { "Invalid or oversized backup." }
        val clear =
            try {
                BackupCipher.decrypt(bytes, password)
            } catch (e: javax.crypto.AEADBadTagException) {
                error("Incorrect password or damaged backup. Your current data is unchanged.")
            } finally {
                password.fill('\u0000')
            }
        val root =
            try {
                JSONObject(clear.toString(Charsets.UTF_8))
            } finally {
                clear.fill(0)
            }
        val version = root.getInt("version")
        require(version in 1..11) { "Unsupported backup version." }
        val expectedTables = tables.filterNot {
            (version < 11 && it in tablesAddedIn11) ||
            (version < 8 && it in tablesAddedIn8) ||
            (version < 7 && it == "recurring_groups") ||
            (version < 4 && it == "category_rules") ||
                (version < 5 && it in listOf("import_batches", "import_records", "import_mappings"))
        }
        require(
            root.keys().asSequence().toSet() ==
                (expectedTables + listOf("version", "images")).toSet()
        ) {
            "Unexpected backup content."
        }
        if (version < 11) tablesAddedIn11.forEach { root.put(it, JSONArray()) }
        if (version < 8) tablesAddedIn8.forEach { root.put(it, JSONArray()) }
        if (version < 7) root.put("recurring_groups", JSONArray())
        if (version < 4) root.put("category_rules", JSONArray())
        if (version < 5)
            listOf("import_batches", "import_records", "import_mappings").forEach {
                root.put(it, JSONArray())
            }
        val images = root.getJSONObject("images")
        try {
            images.keys().forEach { ref ->
                require(ReceiptNames.storedFile.matches(ref))
                // Approved photo-free recovery: accept old backup records without saving photos.
                require(images.get(ref) is String) { "Invalid legacy receipt image." }
            }
            app.database.withTransaction {
                val sql = app.database.openHelper.writableDatabase
                val columns = tables.associateWith { table ->
                    sql.query("PRAGMA table_info($table)").use { c ->
                        buildMap<String, String> {
                            while (c.moveToNext()) put(c.getString(1), c.getString(2))
                        }
                    }
                }
                // Everything, including validation, is transactional: a rejected backup leaves the
                // ledger unchanged.
                tables.asReversed().forEach { sql.execSQL("DELETE FROM $it") }
                tables.forEach { table ->
                    val rows = root.getJSONArray(table)
                    require(rows.length() <= 100_000) { "Too many records." }
                    val shape = columns.getValue(table)
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        // Backups from schema 1 have no account binding; preserve them as shared
                        // plans.
                        if (
                            root.getInt("version") == 1 &&
                                table in listOf("commitments", "bill_templates", "category_limits")
                        )
                            row.put("accountId", JSONObject.NULL)
                        if (root.getInt("version") < 3) {
                            if (table == "shopping_lists") row.put("createdDate", JSONObject.NULL)
                            if (table == "shopping_items") {
                                row.put("category", "Other")
                                row.put("note", "")
                            }
                        }
                        if (
                            root.getInt("version") < 6 &&
                                table in listOf("commitments", "bill_templates")
                        )
                            row.put("dueTime", JSONObject.NULL)
                        if (version < 7 && table == "profile") {
                            row.put("grossMinor", JSONObject.NULL).put("actualNetMinor", JSONObject.NULL)
                                .put("incomeFrequency", "MONTHLY").put("spendingPeriod", "MONTHLY")
                        }
                        if (version < 9 && table == "bill_templates")
                            row.put("endDate", JSONObject.NULL)
                        // As the database upgrade does: everyday accounts in the budget keep the
                        // split, and no income account is chosen yet.
                        if (version < 10 && table == "accounts")
                            row.put(
                                "budgetSplit",
                                if (
                                    row.getInt("included") == 1 &&
                                        row.getString("kind") in FinanceRepository.BUDGET_SPLIT_KINDS
                                )
                                    1
                                else 0,
                            )
                        if (version < 10 && table == "profile")
                            row.put("incomeAccountId", JSONObject.NULL)
                        // As the database upgrade does: no month targets, rates or banker phones.
                        if (version < 11 && table == "accounts")
                            row.put("targetMonths", JSONObject.NULL)
                                .put("interestRateBp", JSONObject.NULL)
                        if (version < 11 && table == "pardna_plans") row.put("bankerPhone", "")
                        if (version < 8) {
                            if (table == "accounts") row.put("targetMinor", JSONObject.NULL)
                            if (table == "goals")
                                row.put("kind", "GENERAL")
                                    .put("targetDate", JSONObject.NULL)
                                    .put("accountId", JSONObject.NULL)
                            if (table == "bill_templates")
                                row.put("variableAmount", 0)
                                    .put("liabilityAccountId", JSONObject.NULL)
                        }
                        if (version < 7 && table == "bill_templates") {
                            row.put("bucket", if(row.getString("kind") == "SAVINGS") "SAVINGS" else "NEEDS")
                                .put("category", "Other").put("groupName", "Other").put("notes", "")
                                .put("customDays", 1).put("deleted", 0)
                        }
                        require(row.keys().asSequence().toSet() == shape.keys) {
                            "Invalid $table columns."
                        }
                        val args =
                            shape
                                .map { (name, type) ->
                                    if (row.isNull(name)) null
                                    else if (type == "INTEGER") {
                                        val value = row.get(name)
                                        require(value is Int || value is Long) {
                                            "Amounts must be exact integers."
                                        }
                                        (value as Number).toLong()
                                    } else {
                                        val value = row.get(name)
                                        require(value is String && value.length <= 300_000)
                                        if (name == "imageRef") {
                                            require(images.has(value)) {
                                                "Missing legacy receipt image."
                                            }
                                            null
                                        } else value
                                    }
                                }
                                .toTypedArray<Any?>()
                        sql.execSQL(
                            "INSERT INTO $table (${shape.keys.joinToString(",")}) VALUES (${shape.keys.joinToString(","){"?"}})",
                            args,
                        )
                    }
                }
                sql.query("SELECT * FROM category_rules").use { c ->
                    while (c.moveToNext()) {
                        fun text(name: String) = c.getString(c.getColumnIndexOrThrow(name))
                        val accountIndex = c.getColumnIndexOrThrow("accountId")
                        CategoryRuleMatcher.validate(
                            CategorySuggestion(
                                text("id"),
                                text("pattern"),
                                text("matchType"),
                                text("category"),
                                text("bucket"),
                                if (c.isNull(accountIndex)) null else c.getString(accountIndex),
                                c.getLong(c.getColumnIndexOrThrow("createdAt")),
                            )
                        )
                    }
                }
                listOf(
                        "commitments",
                        "bill_templates",
                        "category_limits",
                        "category_rules",
                        "goals",
                    )
                    .forEach { table ->
                        sql.query(
                                "SELECT id FROM $table WHERE accountId IS NOT NULL AND accountId NOT IN (SELECT id FROM accounts)"
                            )
                            .use {
                                require(!it.moveToFirst()) { "Invalid plan account." }
                            }
                    }
                sql.query(
                        "SELECT id FROM import_batches WHERE rowCount<0 OR rowCount>20000 OR createdAt<0 OR length(id)<>64"
                    )
                    .use {
                        require(!it.moveToFirst()) { "Invalid import batch." }
                    }
                sql.query(
                        "SELECT accountId FROM import_mappings WHERE dateColumn<0 OR descriptionColumn<0 OR dateColumn>127 OR descriptionColumn>127 OR amountColumn>127 OR debitColumn>127 OR creditColumn>127 OR balanceColumn>127 OR amountColumn< -1 OR debitColumn< -1 OR creditColumn< -1 OR balanceColumn< -1 OR header NOT IN (0,1) OR dateFormat NOT IN ('dd/MM/yyyy','MM/dd/yyyy','yyyy-MM-dd')"
                    )
                    .use {
                        require(!it.moveToFirst()) { "Invalid statement column mapping." }
                    }
                sql.query("SELECT transactionId FROM import_records WHERE length(rowHash)<>64")
                    .use {
                        require(!it.moveToFirst()) { "Invalid import row." }
                    }
                sql.query(
                        "SELECT id FROM bill_templates WHERE liabilityAccountId IS NOT NULL AND liabilityAccountId NOT IN (SELECT id FROM accounts)"
                    )
                    .use {
                        require(!it.moveToFirst()) { "Invalid plan account." }
                    }
                sql.query("PRAGMA foreign_key_check").use {
                    require(!it.moveToFirst()) { "Backup relationships are invalid." }
                }
                validateAccountTypes(sql)
                fun check(query: String, message: String) {
                    sql.query(query).use { require(!it.moveToFirst()) { message } }
                }
                check(
                    "SELECT id FROM accounts WHERE included NOT IN (0,1) OR openingMinor < -${Money.MAX_MINOR} OR openingMinor > ${Money.MAX_MINOR}",
                    "Invalid account balance.",
                )
                check(
                    "SELECT id FROM transactions WHERE amountMinor=0 OR amountMinor < -${Money.MAX_MINOR} OR amountMinor > ${Money.MAX_MINOR} OR kind NOT IN ('EXPENSE','INCOME','TRANSFER','REFUND','ADJUSTMENT') OR bucket NOT IN ('NEEDS','WANTS','SAVINGS') OR (kind<>'ADJUSTMENT' AND amountMinor<0)",
                    "Invalid transaction.",
                )
                check(
                    "SELECT t.id FROM transactions t WHERE (t.kind='TRANSFER' AND ((SELECT COUNT(*) FROM entries e WHERE e.transactionId=t.id)<>2 OR (SELECT SUM(signedMinor) FROM entries e WHERE e.transactionId=t.id)<>0 OR (SELECT COUNT(DISTINCT accountId) FROM entries e WHERE e.transactionId=t.id)<>2 OR (SELECT MAX(signedMinor) FROM entries e WHERE e.transactionId=t.id)<>t.amountMinor)) OR (t.kind<>'TRANSFER' AND ((SELECT COUNT(*) FROM entries e WHERE e.transactionId=t.id)<>1 OR (SELECT SUM(signedMinor) FROM entries e WHERE e.transactionId=t.id)<>CASE WHEN t.kind='EXPENSE' THEN -t.amountMinor ELSE t.amountMinor END))",
                    "Account movements do not reconcile.",
                )
                check(
                    "SELECT c.id FROM commitments c WHERE c.amountMinor<=0 OR c.amountMinor>${Money.MAX_MINOR} OR COALESCE((SELECT SUM(amountMinor) FROM settlements WHERE commitmentId=c.id),0)>c.amountMinor",
                    "Invalid reservation.",
                )
                check("SELECT id FROM settlements WHERE amountMinor<=0", "Invalid payment.")
                check(
                    // A debt payment may be either leg: the interest as spending, the principal as
                    // a movement into the account that holds the debt.
                    "SELECT s.id FROM settlements s JOIN transactions t ON t.id=s.transactionId JOIN commitments c ON c.id=s.commitmentId WHERE s.amountMinor>t.amountMinor OR t.kind NOT IN ('EXPENSE','TRANSFER') OR (c.kind='BILL' AND t.kind<>'EXPENSE') OR (c.kind='SAVINGS' AND t.kind<>'TRANSFER')",
                    "Invalid linked payment.",
                )
                check(
                    "SELECT id FROM transactions WHERE kind='REFUND' AND refundOfId IS NOT NULL AND NOT EXISTS (SELECT 1 FROM transactions original WHERE original.id=transactions.refundOfId AND original.kind='EXPENSE' AND original.bucket=transactions.bucket)",
                    "Invalid linked refund.",
                )
                check(
                    "SELECT t.id FROM transactions t WHERE t.kind='EXPENSE' AND COALESCE((SELECT SUM(amountMinor) FROM transactions WHERE refundOfId=t.id),0)>t.amountMinor",
                    "Refunds exceed spending.",
                )
                check(
                    "SELECT a.id FROM accounts a WHERE a.openingMinor+COALESCE((SELECT SUM(signedMinor) FROM entries WHERE accountId=a.id),0) < -${Money.MAX_MINOR} OR a.openingMinor+COALESCE((SELECT SUM(signedMinor) FROM entries WHERE accountId=a.id),0) > ${Money.MAX_MINOR}",
                    "Account balance exceeds range.",
                )
                check(
                    "SELECT id FROM goals WHERE targetMinor<=0 OR targetMinor>${Money.MAX_MINOR} OR initialSavedMinor<0 OR initialSavedMinor>${Money.MAX_MINOR} OR initialSavedMinor+COALESCE((SELECT SUM(amountMinor) FROM goal_contributions WHERE goalId=goals.id),0)<0",
                    "Invalid goal amounts.",
                )
                check(
                    "SELECT g.id FROM goal_contributions g JOIN transactions t ON t.id=g.transactionId WHERE t.kind<>'TRANSFER' OR abs(g.amountMinor)<>t.amountMinor",
                    "Goal contribution does not match its transfer.",
                )
                check(
                    "SELECT id FROM category_limits WHERE limitMinor<0 OR limitMinor>${Money.MAX_MINOR} OR bucket NOT IN ('NEEDS','WANTS','SAVINGS')",
                    "Invalid category limit.",
                )
                require(app.repository.dao.accountCount() <= 1000)
                sql.query("SELECT COUNT(*),MIN(id),MAX(id) FROM profile").use { c ->
                    c.moveToFirst()
                    require(c.getInt(0) == 1 && c.getInt(1) == 1 && c.getInt(2) == 1)
                }
                check(
                    "SELECT t.id FROM transactions t WHERE kind IN ('EXPENSE','REFUND') AND COALESCE((SELECT SUM(amountMinor) FROM splits s WHERE s.transactionId=t.id),0) <> CASE WHEN kind='REFUND' THEN -t.amountMinor ELSE t.amountMinor END",
                    "Expense splits do not reconcile.",
                )
                check(
                    "SELECT s.id FROM splits s JOIN transactions t ON t.id=s.transactionId WHERE t.kind NOT IN ('EXPENSE','REFUND') OR s.bucket<>t.bucket OR (t.kind='EXPENSE' AND s.amountMinor<=0) OR (t.kind='REFUND' AND s.amountMinor>=0)",
                    "Invalid spending split.",
                )
                val profile = app.repository.dao.getProfile() ?: error("Backup has no profile.")
                BudgetSplit(profile.needsBp, profile.wantsBp, profile.savingsBp)
                require(profile.grossMinor == null || profile.grossMinor in 0..Money.MAX_MINOR)
                require(profile.actualNetMinor == null || profile.actualNetMinor in 0..Money.MAX_MINOR)
                require(profile.incomeFrequency in setOf("YEARLY", "MONTHLY", "FORTNIGHTLY", "WEEKLY", "DAILY"))
                require(profile.spendingPeriod in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY"))
                sql.query("SELECT bucket,customDays,deleted,endDate FROM bill_templates").use { c ->
                    while(c.moveToNext()) {
                        require(c.getString(0) in setOf("NEEDS", "WANTS", "SAVINGS") && c.getInt(1) in 1..3650 && c.getInt(2) in 0..1)
                        if (!c.isNull(3)) LocalDate.parse(c.getString(3))
                    }
                }
                PayFrequency.valueOf(profile.frequency)
                LocalDate.parse(profile.periodStart)
                LocalDate.parse(profile.nextPayday)
                require(
                    profile.typicalNetMinor in 0..Money.MAX_MINOR &&
                        profile.anchorDay in 1..31 &&
                        profile.secondDay in 1..31
                )
                tables
                    .filter { it in listOf("transactions", "receipts", "price_observations") }
                    .forEach { table ->
                        sql.query("SELECT date FROM $table").use { c ->
                            while (c.moveToNext()) LocalDate.parse(c.getString(0))
                        }
                    }
                sql.query("SELECT dueDate FROM commitments WHERE dueDate IS NOT NULL").use { c ->
                    while (c.moveToNext()) LocalDate.parse(c.getString(0))
                }
                sql.query("SELECT quantity,packageSize,confirmed FROM receipt_items").use { c ->
                    while (c.moveToNext()) {
                        Quantity.parse(c.getString(0))
                        if (c.getString(1).isNotBlank()) Quantity.parse(c.getString(1))
                        require(c.getInt(2) == 1)
                    }
                }
                // Schema-1/2 backups preserve their selected receipt estimates just like the Room
                // migration.
                if (root.getInt("version") < 3)
                    sql.execSQL(
                        "UPDATE shopping_items SET manualPriceMinor=(SELECT packPriceMinor FROM price_observations p WHERE p.productKey=shopping_items.productKey ORDER BY p.date DESC,p.rowid DESC LIMIT 1) WHERE manualPriceMinor IS NULL AND productKey IS NOT NULL"
                    )
                sql.query("SELECT quantity,manualPriceMinor,category,note FROM shopping_items")
                    .use { c ->
                        while (c.moveToNext()) {
                            Quantity.parse(c.getString(0))
                            if (!c.isNull(1)) {
                                require(c.getLong(1) in 0..Money.MAX_MINOR)
                                Quantity.estimate(c.getLong(1), c.getString(0))
                            }
                            require(c.getString(2).length in 1..120 && c.getString(3).length <= 500)
                        }
                    }
                listOf("commitments", "bill_templates").forEach { table ->
                    sql.query("SELECT dueTime FROM $table WHERE dueTime IS NOT NULL").use { c ->
                        while (c.moveToNext()) java.time.LocalTime.parse(c.getString(0))
                    }
                }
                sql.query("SELECT createdDate FROM shopping_lists WHERE createdDate IS NOT NULL")
                    .use { c ->
                        while (c.moveToNext()) LocalDate.parse(c.getString(0))
                    }
                sql.query(
                        "SELECT firstDate,frequency,anchorDay,amountMinor,active FROM bill_templates"
                    )
                    .use { c ->
                        while (c.moveToNext()) {
                            LocalDate.parse(c.getString(0))
                            require(
                                (c.getString(1) in RecurringSchedule.frequencies || c.getString(1) == "CUSTOM") &&
                                    c.getInt(2) in 1..31 &&
                                    c.getLong(3) in 1..Money.MAX_MINOR &&
                                    c.getInt(4) in 0..1
                            )
                        }
                    }
            }
        } catch (e: Exception) {
            throw e
        }
        app.storage.removeUnusedReceiptFiles(emptySet())
    }

    /**
     * Restored account terms go through the same rules the app applies when they are entered, so a
     * hand-edited backup cannot introduce a plan the app would never have accepted.
     */
    private fun validateAccountTypes(sql: androidx.sqlite.db.SupportSQLiteDatabase) {
        fun text(c: Cursor, name: String) = c.getString(c.getColumnIndexOrThrow(name))
        fun number(c: Cursor, name: String) = c.getLong(c.getColumnIndexOrThrow(name))
        fun date(c: Cursor, name: String): LocalDate? {
            val index = c.getColumnIndexOrThrow(name)
            return if (c.isNull(index)) null else LocalDate.parse(c.getString(index))
        }
        sql.query("SELECT * FROM account_credit").use { c ->
            while (c.moveToNext())
                CreditCardMath.validate(
                    CreditTerms(
                        number(c, "creditLimitMinor"),
                        number(c, "statementDay").toInt(),
                        number(c, "paymentDueDay").toInt(),
                        number(c, "aprBp").toInt(),
                        number(c, "minimumBp").toInt(),
                        number(c, "minimumFloorMinor"),
                    )
                )
        }
        sql.query("SELECT * FROM account_loan").use { c ->
            while (c.moveToNext())
                LoanMath.validate(
                    LoanTerms(
                        number(c, "principalMinor"),
                        number(c, "annualRateBp").toInt(),
                        text(c, "frequency"),
                        number(c, "termPayments").toInt(),
                        number(c, "instalmentMinor"),
                        requireNotNull(date(c, "firstPaymentDate")),
                    )
                )
        }
        sql.query("SELECT * FROM pardna_plans").use { c ->
            while (c.moveToNext()) {
                require(text(c, "notes").length <= 500) { "Invalid pardna notes." }
                require(validPhone(text(c, "bankerPhone"))) { "Invalid banker phone." }
                PardnaMath.validate(
                    PardnaPlan(
                        number(c, "handMinor"),
                        text(c, "frequency"),
                        requireNotNull(date(c, "startDate")),
                        number(c, "hands").toInt(),
                        number(c, "handsHeld").toInt(),
                        parseDrawPositions(text(c, "drawPositions")),
                        number(c, "customDays").toInt(),
                        number(c, "bankerTakesHand") == 1L,
                    )
                )
            }
        }
        sql.query("SELECT * FROM holdings").use { c ->
            while (c.moveToNext()) {
                require(text(c, "kind") in HoldingKinds.all) { "Invalid holding kind." }
                Quantity.parse(text(c, "units"))
                require(
                    number(c, "costMinor") in 0..Money.MAX_MINOR &&
                        number(c, "valueMinor") in 0..Money.MAX_MINOR
                ) {
                    "Invalid holding value."
                }
                requireNotNull(date(c, "valueDate"))
                val face = c.getColumnIndexOrThrow("faceValueMinor")
                if (!c.isNull(face))
                    BondMath.validate(
                        BondTerms(
                            c.getLong(face),
                            number(c, "costMinor"),
                            number(c, "couponRateBp").toInt(),
                            text(c, "couponFrequency"),
                            requireNotNull(date(c, "firstCouponDate")),
                            requireNotNull(date(c, "maturityDate")),
                        )
                    )
            }
        }
        sql.query("SELECT * FROM insurance_policies").use { c ->
            while (c.moveToNext()) {
                require(text(c, "policyType") in PolicyTypes.all) { "Invalid policy type." }
                require(number(c, "coverageMinor") in 0..Money.MAX_MINOR) {
                    "Invalid sum insured."
                }
                require(text(c, "notes").length <= 500) { "Invalid policy notes." }
                PolicyMath.validate(
                    PolicyTerms(
                        number(c, "premiumMinor"),
                        text(c, "frequency"),
                        date(c, "nextDueDate"),
                        date(c, "renewalDate"),
                        number(c, "graceDays").toInt(),
                        number(c, "customDays").toInt(),
                    )
                )
            }
        }
        sql.query("SELECT * FROM goal_items").use { c ->
            while (c.moveToNext()) {
                require(text(c, "name").length in 1..120) { "Invalid goal item name." }
                Quantity.parse(text(c, "quantity"))
                require(number(c, "estimateMinor") in 0..Money.MAX_MINOR) {
                    "Invalid goal item estimate."
                }
                require(number(c, "purchased") in 0..1) { "Invalid goal item." }
            }
        }
        sql.query("SELECT kind,targetDate FROM goals").use { c ->
            while (c.moveToNext()) {
                require(c.getString(0) in FinanceRepository.GOAL_KINDS) { "Invalid goal kind." }
                if (!c.isNull(1)) LocalDate.parse(c.getString(1))
            }
        }
        sql.query("SELECT kind,targetMonths,interestRateBp FROM accounts").use { c ->
            while (c.moveToNext()) {
                require(
                    c.isNull(1) ||
                        (c.getString(0) == "EMERGENCY" &&
                            c.getLong(1) in 1..FinanceRepository.MAX_TARGET_MONTHS.toLong())
                ) {
                    "Invalid emergency target."
                }
                require(
                    c.isNull(2) ||
                        (c.getString(0) in FinanceRepository.INTEREST_KINDS &&
                            c.getLong(2) in 0..FinanceRepository.MAX_INTEREST_BP.toLong())
                ) {
                    "Invalid interest rate."
                }
            }
        }
        sql.query(
                "SELECT c.status,c.amountMinor,c.filedDate,c.paidTransactionId,c.notes,a.kind,t.kind FROM insurance_claims c JOIN accounts a ON a.id=c.accountId LEFT JOIN transactions t ON t.id=c.paidTransactionId"
            )
            .use { c ->
                while (c.moveToNext()) {
                    require(c.getString(0) in ClaimStatus.all) { "Invalid claim status." }
                    require(c.getLong(1) in 1..Money.MAX_MINOR) { "Invalid claim amount." }
                    LocalDate.parse(c.getString(2))
                    require(c.getString(4).length <= 500) { "Invalid claim notes." }
                    require(c.getString(5) == "INSURANCE") { "A claim belongs to an insurance account." }
                    // Only a paid claim points at its payout, and that payout is income. A paid
                    // claim whose payout record was later deleted keeps its status, unlinked.
                    require(
                        if (c.getString(0) == ClaimStatus.PAID)
                            c.isNull(3) || c.getString(6) == "INCOME"
                        else c.isNull(3)
                    ) {
                        "Invalid claim payout."
                    }
                }
            }
        sql.query("SELECT kind,targetMinor,budgetSplit FROM accounts").use { c ->
            while (c.moveToNext()) {
                require(c.getString(0) in FinanceRepository.ACCOUNT_KINDS) {
                    "Invalid account type."
                }
                require(c.isNull(1) || c.getLong(1) in 0..Money.MAX_MINOR) {
                    "Invalid account target."
                }
                require(
                    c.getInt(2) == 0 ||
                        (c.getInt(2) == 1 && c.getString(0) in FinanceRepository.BUDGET_SPLIT_KINDS)
                ) {
                    "Invalid account budget split."
                }
            }
        }
        sql.query(
                "SELECT COUNT(*) FROM profile WHERE incomeAccountId IS NOT NULL AND incomeAccountId NOT IN (SELECT id FROM accounts)"
            )
            .use { c ->
                c.moveToFirst()
                require(c.getInt(0) == 0) { "Invalid income account." }
            }
    }
}

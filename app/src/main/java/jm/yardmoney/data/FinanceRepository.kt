package jm.yardmoney.data

import androidx.room.withTransaction
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import jm.yardmoney.core.*
import kotlinx.coroutines.flow.*

class FinanceRepository(private val db: YardDatabase) {
    val dao = db.finance()
    val today
        get() = jamaicaToday()

    suspend fun setSpendingPeriod(period: String) = db.withTransaction {
        require(period in setOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY"))
        dao.put(requireNotNull(dao.getProfile()).copy(spendingPeriod = period))
    }

    suspend fun saveIncome(gross: Long, frequency: String, actual: Long?) = db.withTransaction {
        require(frequency in setOf("YEARLY", "MONTHLY", "FORTNIGHTLY", "WEEKLY", "DAILY"))
        require(gross in 0..Money.MAX_MINOR && (actual == null || actual in 0..Money.MAX_MINOR))
        val p = requireNotNull(dao.getProfile())
        dao.put(p.copy(grossMinor = gross, incomeFrequency = frequency, actualNetMinor = actual))
    }

    suspend fun updateRecurring(template: BillTemplate) = db.withTransaction {
        val old = requireNotNull(dao.template(template.id))
        require(template.name.isNotBlank() && template.amountMinor in 1..Money.MAX_MINOR)
        require(template.bucket in setOf("NEEDS", "WANTS", "SAVINGS"))
        require(template.frequency in RecurringSchedule.frequencies || template.frequency == "CUSTOM")
        require(template.customDays in 1..3650)
        require(template.accountId == null || dao.account(template.accountId) != null)
        val first = LocalDate.parse(template.firstDate)
        require(first >= today.minusYears(1))
        dao.cancelUnpaidSeries("${old.id}@%")
        dao.update(template.copy(anchorDay = first.dayOfMonth))
        materializeBills()
    }

    suspend fun setRecurringActive(id: String, active: Boolean) = db.withTransaction {
        val template = requireNotNull(dao.template(id))
        // Paused occurrences are retained so resuming cannot recreate an already paid date.
        dao.update(template.copy(active = active))
        if (active) materializeBills()
    }

    suspend fun deleteRecurring(id: String) = db.withTransaction {
        val template = requireNotNull(dao.template(id))
        dao.cancelUnpaidSeries("$id@%")
        dao.update(template.copy(active = false, deleted = true))
    }

    // Shopping edits (a checkbox tap) are frequent and independent of the ledger, so they are
    // read on their own instead of reloading every table. conflate(): when writes arrive faster
    // than a read finishes, only the newest state is read.
    private val shoppingState: Flow<ShoppingState> =
        db.invalidationTracker.createFlow("shopping_lists", "shopping_items").conflate().map {
            db.withTransaction { ShoppingState(dao.readLists(), dao.readShoppingItems()) }
        }

    private val ledgerSnapshot: Flow<FinanceSnapshot> =
        db.invalidationTracker
            .createFlow(
                "profile",
                "accounts",
                "transactions",
                "entries",
                "splits",
                "commitments",
                "settlements",
                "goals",
                "goal_contributions",
                "receipt_drafts",
                "receipts",
                "receipt_items",
                "price_observations",
                "bill_templates",
                "recurring_groups",
                "category_limits",
            )
            .conflate()
            .map {
                // One committed revision prevents a payment from briefly being counted twice in the
                // UI.
                db.withTransaction {
                    FinanceSnapshot(
                        LedgerState(
                            dao.getProfile(),
                            dao.readAccounts(),
                            dao.readTransactions(),
                            dao.readCommitments(),
                            dao.readGoals(),
                        ),
                        ReceiptState(dao.readDrafts(), dao.readReceipts(), dao.readPrices()),
                        ShoppingState(emptyList(), emptyList()), // replaced by shoppingState below
                        dao.readSplits(),
                        dao.readCategoryLimits(),
                        dao.readEntries(),
                        dao.readContributions(),
                        dao.readReceiptItems(),
                        templates = dao.allTemplates(),
                        recurringGroups = dao.recurringGroups(),
                        settlements = dao.readSettlements(),
                    )
                }
            }

    private val categoryRules: Flow<List<CategoryRule>> =
        db.invalidationTracker.createFlow("category_rules").conflate().map {
            dao.readCategoryRules()
        }

    suspend fun saveCategoryRule(rule: CategoryRule) = db.withTransaction {
        CategoryRuleMatcher.validate(rule.suggestion())
        require(rule.accountId == null || dao.account(rule.accountId) != null) {
            "Choose a valid account."
        }
        dao.put(rule.copy(pattern = rule.pattern.trim(), category = rule.category.trim()))
    }

    suspend fun deleteCategoryRule(id: String) {
        dao.deleteCategoryRule(id)
    }

    suspend fun categorySuggestion(merchant: String, accountId: String?) =
        CategoryRuleMatcher.match(
            merchant,
            accountId,
            dao.readCategoryRules().map { it.suggestion() },
        )

    // Account terms and goal items change far less often than the ledger, so they are read on
    // their own rather than reloading every table when a holding is revalued.
    private val accountTypes: Flow<AccountTypeState> =
        db.invalidationTracker
            .createFlow(
                "account_credit",
                "account_loan",
                "pardna_plans",
                "holdings",
                "insurance_policies",
                "goal_items",
                "insurance_claims",
            )
            .conflate()
            .map {
                db.withTransaction {
                    AccountTypeState(
                        dao.readCreditAccounts(),
                        dao.readLoanAccounts(),
                        dao.readPardnaAccounts(),
                        dao.readHoldings(),
                        dao.readPolicies(),
                        dao.readGoalItems(),
                        dao.readClaims(),
                    )
                }
            }

    private val imports =
        db.invalidationTracker
            .createFlow("import_batches", "import_mappings", "import_records")
            .conflate()
            .map {
                db.withTransaction {
                    ImportState(dao.readImportBatches(), dao.readImportMappings())
                }
            }

    /** A single transaction: mapping, provenance, entries and splits commit together. */
    suspend fun importStatement(
        batchId: String,
        accountId: String,
        mapping: StatementMapping,
        rows: List<StatementRow>,
        allowDuplicates: Boolean = false,
        /**
         * Whether this mapping becomes the account's remembered one. A scanned statement writes
         * its own columns, so remembering them would mis-map the next CSV for that account.
         */
        rememberMapping: Boolean = true,
        progress: (Int, Int) -> Unit = { _, _ -> },
    ): Int = db.withTransaction {
        StatementCsv.validateMapping(mapping)
        require(batchId.matches(Regex("[a-f0-9]{64}"))) { "Choose a valid statement batch." }
        require(dao.account(accountId) != null) { "Choose a valid account." }
        require(
            rows.size in 1..StatementCsv.MAX_ROWS &&
                rows.all { it.issues.isEmpty() && it.date != null && it.signedMinor != null }
        ) {
            "Select valid statement rows before importing."
        }
        if (dao.importBatch(batchId) != null) return@withTransaction 0
        val entries = dao.readEntries().groupBy { it.transactionId }
        val known =
            dao.readTransactions()
                .filter { it.kind in listOf("EXPENSE", "INCOME") }
                .flatMap { tx ->
                    entries[tx.id]
                        .orEmpty()
                        .filter { it.accountId == accountId }
                        .map {
                            StatementCsv.fingerprint(
                                accountId,
                                LocalDate.parse(tx.date),
                                it.signedMinor,
                                tx.description,
                            )
                        }
                }
                .toMutableSet()
        val rules = dao.readCategoryRules().map { it.suggestion() }
        dao.insert(ImportBatch(batchId, accountId, System.currentTimeMillis(), rows.size))
        if (rememberMapping) dao.put(mapping.persisted(accountId))
        var count = 0
        rows.forEachIndexed { index, row ->
            val date = requireNotNull(row.date)
            val signed = requireNotNull(row.signedMinor)
            require(row.hash.matches(Regex("[a-f0-9]{64}")) && signed != 0L) {
                "Check the statement row."
            }
            val duplicate =
                !known.add(StatementCsv.fingerprint(accountId, date, signed, row.description))
            if (!duplicate || allowDuplicates) {
                val rule = CategoryRuleMatcher.match(row.description, accountId, rules)
                val id =
                    postInside(
                        TransactionInput(
                            "import:$batchId:${row.hash}",
                            if (signed < 0) "EXPENSE" else "INCOME",
                            kotlin.math.abs(signed),
                            date,
                            row.description,
                            rule?.category ?: "Other",
                            rule?.bucket ?: "NEEDS",
                            accountId,
                        )
                    )
                dao.insert(ImportRecord(id, batchId, row.hash))
                count++
            }
            progress(index + 1, rows.size)
        }
        // A zero-row batch is still recorded, making a retry idempotent.
        count
    }

    suspend fun undoStatementImport(batchId: String) = db.withTransaction {
        val records = dao.importRecords(batchId)
        require(records.none { dao.refundCount(it.transactionId) > 0 }) {
            "Remove linked refunds before undoing this import."
        }
        require(records.none { dao.transactionReceipts(it.transactionId).isNotEmpty() }) {
            "Remove linked receipts before undoing this import."
        }
        records.forEach { dao.deleteTransaction(it.transactionId) }
        dao.deleteImportBatch(batchId)
    }

    val snapshot: Flow<FinanceSnapshot> =
        combine(ledgerSnapshot, shoppingState, categoryRules, imports, accountTypes) {
            ledger,
            shopping,
            rules,
            importState,
            types ->
            ledger.copy(
                shopping = shopping,
                categoryRules = rules,
                imports = importState,
                accountTypes = types,
            )
        }

    suspend fun onboard(profile: Profile, openingMinor: Long) = db.withTransaction {
        require(dao.getProfile() == null) { "Setup is already complete." }
        validateProfile(profile)
        require(openingMinor in 0..Money.MAX_MINOR) { "Enter your starting cash as zero or more." }
        // The first account is where everything starts, pay included, so it begins with the
        // split on and as the income account. Cash accounts added later start with it off.
        val cash = id()
        dao.insert(Account(cash, "Cash", "CASH", openingMinor, true, budgetSplit = true))
        dao.put(profile.copy(incomeAccountId = cash))
        ensureSavingsAccount()
    }

    /**
     * Once any account splits its pay and the split keeps a Savings share, that share needs
     * somewhere to go: a savings account named "Savings" is made if there is none. It is protected
     * money, so it is left out of safe to spend. Running it again changes nothing.
     */
    suspend fun ensureSavingsAccount(): String? = db.withTransaction {
        val profile = dao.getProfile() ?: return@withTransaction null
        val accounts = dao.readAccounts().map { it.account }
        if (
            profile.savingsBp <= 0 ||
                accounts.none { it.budgetSplit } ||
                accounts.any { it.kind == "SAVINGS" } ||
                accounts.size >= 1000
        )
            return@withTransaction null
        val savings = id()
        dao.insert(Account(savings, "Savings", "SAVINGS", 0, false))
        savings
    }

    /** Where pay lands. Null clears the choice; any account may be chosen. */
    suspend fun setIncomeAccount(accountId: String?) = db.withTransaction {
        val p = dao.getProfile() ?: error("Complete setup first.")
        require(accountId == null || dao.account(accountId) != null) { "Account not found." }
        dao.put(p.copy(incomeAccountId = accountId))
    }

    private fun validateProfile(p: Profile, checkPayday: Boolean = true) {
        require(p.typicalNetMinor in 0..Money.MAX_MINOR) {
            "Enter your typical take-home pay as zero or more."
        }
        BudgetSplit(p.needsBp, p.wantsBp, p.savingsBp)
        require(!checkPayday || LocalDate.parse(p.nextPayday) in today..today.plusYears(5)) {
            "Choose a planning payday within the next five years."
        }
        LocalDate.parse(p.periodStart)
        PayFrequency.valueOf(p.frequency)
        require(p.anchorDay in 1..31 && p.secondDay in 1..31) {
            "Pay days must be between 1 and 31."
        }
        if (p.frequency == "TWICE_MONTHLY")
            require(p.anchorDay < p.secondDay) { "The second pay day must come after the first." }
    }

    suspend fun updateSplit(split: BudgetSplit) = db.withTransaction {
        val p = dao.getProfile() ?: error("Complete setup first.")
        dao.put(p.copy(needsBp = split.needs, wantsBp = split.wants, savingsBp = split.savings))
        ensureSavingsAccount()
    }

    suspend fun confirmPayday(newDate: LocalDate, receivedBudgetIncome: Long) {
        val p = dao.getProfile() ?: error("Complete setup first.")
        require(
            newDate > today &&
                newDate <= today.plusYears(5) &&
                receivedBudgetIncome in 0..Money.MAX_MINOR
        ) {
            "Choose a future payday within five years."
        }
        dao.put(
            p.copy(
                nextPayday = newDate.toString(),
                periodStart = today.toString(),
                budgetIncomeMinor = receivedBudgetIncome,
            )
        )
        materializeBills()
    }

    suspend fun addAccount(
        name: String,
        kind: String,
        opening: Long,
        included: Boolean,
        targetMinor: Long? = null,
        /** Split income here into Needs, Wants and Savings; only everyday kinds may. */
        budgetSplit: Boolean = kind in SPLIT_BY_DEFAULT_KINDS,
    ): String {
        require(name.isNotBlank()) { "Enter an account name." }
        require(opening in -Money.MAX_MINOR..Money.MAX_MINOR) { "Enter a smaller opening balance." }
        require(kind in ACCOUNT_KINDS) { "Choose an account type." }
        require(targetMinor == null || targetMinor in 0..Money.MAX_MINOR) {
            "Enter a smaller target."
        }
        require(dao.accountCount() < 1000) { "The pilot supports up to 1,000 accounts." }
        val accountId = id()
        dao.insert(
            Account(
                accountId,
                name.trim().take(100),
                kind,
                opening,
                included,
                targetMinor,
                budgetSplit = budgetSplit && kind in BUDGET_SPLIT_KINDS,
            )
        )
        ensureSavingsAccount()
        return accountId
    }

    suspend fun post(input: TransactionInput): String = db.withTransaction { postInside(input) }

    private suspend fun postInside(i: TransactionInput): String {
        dao.submitted(i.key)?.let {
            return it.id
        }
        require(i.kind in setOf("EXPENSE", "INCOME", "TRANSFER", "REFUND", "ADJUSTMENT"))
        require(i.amountMinor in -Money.MAX_MINOR..Money.MAX_MINOR && i.amountMinor != 0L) {
            "Enter an amount that is not zero and not too large."
        }
        if (i.kind != "ADJUSTMENT") require(i.amountMinor > 0) { "Enter an amount above zero." }
        require(dao.account(i.accountId) != null) { "Choose a valid account." }
        require(i.bucket in setOf("NEEDS", "WANTS", "SAVINGS"))
        require(i.date <= today) {
            "Record received money or purchases on today or an earlier date. Use a bill reservation for future spending."
        }
        val transfer = i.kind == "TRANSFER"
        if (transfer) {
            require(i.toAccountId != null && i.toAccountId != i.accountId) {
                "Choose a different account to transfer to."
            }
            require(dao.account(i.toAccountId) != null) { "Choose a valid account to transfer to." }
        }
        if (i.kind == "REFUND" && i.refundOfId != null) {
            val original = dao.transaction(i.refundOfId) ?: error("Original expense not found.")
            require(original.kind == "EXPENSE") { "A refund must refer to an expense." }
            require(i.bucket == original.bucket) { "Use the original expense's budget group." }
            require(i.amountMinor <= original.amountMinor - dao.refunded(original.id)) {
                "Refunds cannot exceed the original expense."
            }
        }
        val tx = id()
        dao.insert(
            MoneyTransaction(
                tx,
                i.key,
                i.kind,
                i.amountMinor,
                i.date.toString(),
                i.description.trim().take(240),
                i.category,
                i.bucket,
                i.refundOfId,
            )
        )
        val signed = if (i.kind == "EXPENSE" || transfer) -i.amountMinor else i.amountMinor
        require(
            Math.addExact(dao.accountBalance(i.accountId), signed) in
                -Money.MAX_MINOR..Money.MAX_MINOR
        ) {
            "This account would exceed the supported balance range."
        }
        if (transfer)
            require(
                Math.addExact(dao.accountBalance(i.toAccountId!!), i.amountMinor) in
                    -Money.MAX_MINOR..Money.MAX_MINOR
            ) {
                "The destination balance would exceed the supported range."
            }
        val entries = mutableListOf(AccountEntry(id(), tx, i.accountId, signed))
        if (transfer) entries += AccountEntry(id(), tx, i.toAccountId!!, i.amountMinor)
        dao.insertEntries(entries)
        if (i.kind == "EXPENSE" || i.kind == "REFUND") {
            val splits = if (i.splits.isEmpty()) listOf(i.category to i.amountMinor) else i.splits
            require(splits.all { it.first.isNotBlank() && it.second > 0 })
            require(Money.sum(splits.map { it.second }) == i.amountMinor)
            dao.insertSplits(
                splits.map {
                    TransactionSplit(
                        id(),
                        tx,
                        it.first,
                        i.bucket,
                        if (i.kind == "REFUND") -it.second else it.second,
                    )
                }
            )
        }
        i.commitmentId?.let { cid ->
            require(i.kind == "EXPENSE" || transfer)
            val c = dao.commitment(cid) ?: error("Commitment not found.")
            if (c.kind == "SAVINGS") require(transfer) { "Move savings to a protected account." }
            // A debt payment is both: the interest is spending, the principal moves into the
            // account that holds the debt. So either leg may settle it.
            if (c.kind == "BILL")
                require(i.kind == "EXPENSE") { "Bill payments must be recorded as spending." }
            if (transfer)
                require(!dao.account(i.toAccountId!!)!!.included) {
                    "Use a protected destination before releasing this reservation."
                }
            val remaining = c.amountMinor - dao.settled(cid)
            require(remaining > 0) { "This payment is already settled in full." }
            // The amount actually paid is recorded in full. A payment larger than was reserved
            // releases the reservation and no more; the rest is ordinary spending, counted once.
            val settled = minOf(i.amountMinor, remaining)
            dao.insert(Settlement(id(), cid, tx, settled))
            // Paid less, and that was the whole payment: the occurrence closes at what was paid,
            // so a bill that came to less stops being chased.
            if (i.settleRemainder && settled < remaining)
                dao.update(c.copy(amountMinor = dao.settled(cid)))
        }
        i.goalId?.let { gid ->
            require(transfer)
            val goal = dao.goal(gid) ?: error("Goal not found.")
            val source = dao.account(i.accountId)!!
            val destination = dao.account(i.toAccountId!!)!!
            require(source.included != destination.included) {
                "Link a goal when moving between spendable and protected accounts."
            }
            val contribution = if (destination.included) -i.amountMinor else i.amountMinor
            require(goal.initialSavedMinor + dao.contributed(gid) + contribution >= 0) {
                "Withdrawal exceeds the recorded goal savings."
            }
            dao.insert(GoalContribution(id(), gid, tx, contribution))
        }
        return tx
    }

    /**
     * One loan instalment, recorded as the two things it is: the interest, which is spending, and
     * the principal, which moves into the account holding the debt. Both commit together, so a
     * payment can never land half-recorded.
     *
     * [interestMinor] and [principalMinor] are what was actually paid, whatever the schedule said.
     * Either may be zero: an interest-only payment moves no principal, and a payment on a loan
     * charging no interest is all principal.
     */
    suspend fun payLoanInstalment(
        key: String,
        fromAccountId: String,
        loanAccountId: String,
        date: LocalDate,
        interestMinor: Long,
        principalMinor: Long,
        description: String,
        commitmentId: String? = null,
        interestCategory: String = "Loan interest",
        settleRemainder: Boolean = false,
    ): List<String> = db.withTransaction {
        val loan = dao.account(loanAccountId) ?: error("Choose a valid loan account.")
        require(loan.kind in ACCOUNT_KINDS && !loan.included) {
            "A loan payment pays into a protected account."
        }
        require(fromAccountId != loanAccountId) { "Choose the account the payment comes from." }
        require(interestMinor >= 0 && principalMinor >= 0) { "Enter amounts of zero or more." }
        require(Math.addExact(interestMinor, principalMinor) > 0) {
            "Enter what you are paying."
        }
        val posted = mutableListOf<String>()
        if (interestMinor > 0)
            posted +=
                postInside(
                    TransactionInput(
                        "$key:interest",
                        "EXPENSE",
                        interestMinor,
                        date,
                        description,
                        interestCategory,
                        "NEEDS",
                        fromAccountId,
                        commitmentId = commitmentId,
                        // Only the last leg may close a short occurrence, so the principal is
                        // never shut out by the interest settling first.
                        settleRemainder = settleRemainder && principalMinor == 0L,
                    )
                )
        if (principalMinor > 0)
            posted +=
                postInside(
                    TransactionInput(
                        "$key:principal",
                        "TRANSFER",
                        principalMinor,
                        date,
                        description,
                        interestCategory,
                        "NEEDS",
                        fromAccountId,
                        loanAccountId,
                        commitmentId = commitmentId,
                        settleRemainder = settleRemainder,
                    )
                )
        posted
    }

    suspend fun deleteTransaction(id: String) = db.withTransaction {
        require(dao.refundCount(id) == 0) {
            "Remove linked refunds before deleting their original expense."
        }
        dao.deleteTransaction(id)
        require(dao.readGoals().all { it.savedMinor >= 0 }) {
            "Remove linked savings withdrawals before deleting this contribution."
        }
    }

    suspend fun addCommitment(
        name: String,
        kind: String,
        amount: Long,
        dueDate: LocalDate?,
        goalId: String? = null,
        frequency: String = "ONCE",
        dueTime: String? = null,
        submissionKey: String = id(),
        accountId: String? = null,
        bucket: String = if (kind == "SAVINGS") "SAVINGS" else "NEEDS",
        category: String = "Other",
        groupName: String = "Other",
        notes: String = "",
        customDays: Int = 1,
        linkedTransactionId: String? = null,
    ) = db.withTransaction {
        require(bucket in setOf("NEEDS", "WANTS", "SAVINGS"))
        require(customDays in 1..3650)
        require(accountId == null || dao.account(accountId) != null) {
            "Choose a valid funding account."
        }
        require(submissionKey.isNotBlank() && submissionKey.length <= 120)
        if (dao.commitment(submissionKey) != null || dao.template(submissionKey) != null)
            return@withTransaction
        require(name.isNotBlank() && amount in 1..Money.MAX_MINOR) {
            "Enter a name and an amount above zero."
        }
        require(kind in setOf("BILL", "SAVINGS", "DEBT", "RESERVE"))
        require(dueTime == null || runCatching { java.time.LocalTime.parse(dueTime) }.isSuccess) {
            "Choose a valid due time."
        }
        if (frequency == "ONCE")
            dao.insert(
                Commitment(
                    submissionKey,
                    submissionKey,
                    name.trim().take(120),
                    kind,
                    amount,
                    dueDate?.toString(),
                    goalId,
                    accountId,
                    dueTime = dueTime,
                )
            )
        else {
            require(dueDate != null && dueDate >= today.minusYears(1)) {
                "Recurring bills need a recent or future due date."
            }
            require(frequency in RecurringSchedule.frequencies || frequency == "CUSTOM")
            dao.insert(
                BillTemplate(
                    submissionKey,
                    name.trim().take(120),
                    kind,
                    amount,
                    dueDate.toString(),
                    frequency,
                    dueDate.dayOfMonth,
                    bucket = bucket, category = category, groupName = groupName.ifBlank { "Other" },
                    notes = notes, customDays = customDays,
                    accountId = accountId,
                    dueTime = dueTime,
                )
            )
            materializeBills()
            if (linkedTransactionId != null) {
                val tx = dao.transaction(linkedTransactionId) ?: error("Transaction not found.")
                require(tx.kind == "EXPENSE" && tx.amountMinor == amount && tx.bucket == bucket)
                require(dao.readSettlements().none { it.transactionId == tx.id }) { "This payment is already linked." }
                require(accountId == null || dao.readEntries().any { it.transactionId == tx.id && it.accountId == accountId })
                require(LocalDate.parse(tx.date) <= dueDate && LocalDate.parse(tx.date) >= dueDate.minusDays(31))
                val occurrenceKey = "$submissionKey@${tx.date}"
                var occurrence = dao.readCommitments().firstOrNull { it.commitment.occurrenceKey == occurrenceKey }?.commitment
                if(occurrence == null) {
                    occurrence = Commitment(id(), occurrenceKey, name.trim(), kind, amount, tx.date, accountId = accountId)
                    dao.insert(occurrence)
                }
                dao.insert(Settlement(id(), occurrence.id, tx.id, amount))
            }
        }
    }

    suspend fun materializeBills() = db.withTransaction {
        val p = dao.getProfile() ?: return@withTransaction
        val horizon = maxOf(today.plusMonths(2), LocalDate.parse(p.nextPayday))
        require(horizon <= today.plusYears(5))
        dao.templates().forEach { template ->
            // One lookup per series instead of one query per occurrence: a weekly bill started
            // years ago would otherwise cost hundreds of queries on every launch.
            val existing = dao.occurrenceKeys("${template.id}@%").toHashSet()
            val end = template.endDate?.let(LocalDate::parse)
            var date = LocalDate.parse(template.firstDate)
            var count = 0
            // A series that finishes stops on its last date; one without an end date keeps the
            // long-standing behaviour of always having at least one occurrence ahead.
            while ((date <= horizon || (count == 0 && end == null)) && (end == null || date <= end)) {
                require(count++ < 3000)
                val occurrence = "${template.id}@$date"
                if (existing.add(occurrence))
                    dao.insert(
                        Commitment(
                            id(),
                            occurrence,
                            template.name,
                            template.kind,
                            template.amountMinor,
                            date.toString(),
                            accountId = template.accountId,
                            dueTime = template.dueTime,
                        )
                    )
                date =
                    if (template.frequency == "CUSTOM") date.plusDays(template.customDays.toLong()) else RecurringSchedule.nextAfter(
                        date,
                        template.frequency,
                        LocalDate.parse(template.firstDate),
                    )
            }
        }
    }

    suspend fun editCommitment(
        id: String,
        name: String,
        amount: Long,
        due: LocalDate?,
        accountId: String? = null,
        dueTime: String? = null,
    ) = db.withTransaction {
        val c = dao.commitment(id) ?: error("Reservation not found.")
        require(dueTime == null || runCatching { java.time.LocalTime.parse(dueTime) }.isSuccess) {
            "Choose a valid due time."
        }
        require(name.isNotBlank() && amount in 1..Money.MAX_MINOR && amount >= dao.settled(id)) {
            "Amount cannot be below payments already made."
        }
        require(accountId == null || dao.account(accountId) != null) { "Choose a valid account." }
        dao.update(
            c.copy(
                name = name.trim(),
                amountMinor = amount,
                dueDate = due?.toString(),
                accountId = accountId,
                dueTime = dueTime,
            )
        )
    }

    suspend fun removeCommitment(id: String) = db.withTransaction {
        val c = dao.commitment(id) ?: error("Reservation not found.")
        require(dao.settled(id) == 0L) {
            "Paid reservations are retained with their payment history."
        }
        dao.deleteCommitment(id)
        if (c.occurrenceKey.contains('@')) {
            val template = c.occurrenceKey.substringBefore('@')
            dao.template(template)?.let { dao.update(it.copy(active = false, deleted = true)) }
            dao.cancelUnpaidSeries("$template@%")
        }
    }

    suspend fun addGoal(
        name: String,
        target: Long,
        saved: Long,
        kind: String = "GENERAL",
        targetDate: LocalDate? = null,
        accountId: String? = null,
    ): String = db.withTransaction {
        validateGoal(name, target, saved, kind, targetDate, accountId)
        val goalId = id()
        dao.insert(
            Goal(
                goalId,
                name.trim().take(120),
                target,
                saved,
                kind,
                targetDate?.toString(),
                accountId,
            )
        )
        goalId
    }

    private suspend fun validateGoal(
        name: String,
        target: Long,
        saved: Long,
        kind: String,
        targetDate: LocalDate?,
        accountId: String?,
    ) {
        require(name.isNotBlank()) { "Enter a goal name." }
        require(target in 1..Money.MAX_MINOR) { "Enter a target above zero." }
        require(saved in 0..Money.MAX_MINOR) { "Enter savings of zero or more." }
        require(kind in GOAL_KINDS) { "Choose what kind of goal this is." }
        require(targetDate == null || targetDate <= today.plusYears(50)) {
            "Choose a target date within the next fifty years."
        }
        require(accountId == null || dao.account(accountId) != null) { "Choose a valid account." }
    }

    suspend fun editGoal(
        id: String,
        name: String,
        target: Long,
        kind: String,
        targetDate: LocalDate?,
        accountId: String?,
    ) = db.withTransaction {
        val goal = dao.goal(id) ?: error("Goal not found.")
        validateGoal(name, target, goal.initialSavedMinor, kind, targetDate, accountId)
        dao.update(
            goal.copy(
                name = name.trim().take(120),
                targetMinor = target,
                kind = kind,
                targetDate = targetDate?.toString(),
                accountId = accountId,
            )
        )
    }

    /** Why a goal cannot be deleted, or null when it can. Recorded savings are never discarded. */
    suspend fun goalDeleteBlocker(id: String): String? =
        if (dao.goalContributionCount(id) > 0)
            "This goal has recorded savings. Delete those transfers first, or rename the goal."
        else null

    suspend fun deleteGoal(id: String) = db.withTransaction {
        dao.goal(id) ?: error("Goal not found.")
        goalDeleteBlocker(id)?.let { throw IllegalArgumentException(it) }
        // Its items go with it; the transfers that fed it never existed, or it could not be here.
        dao.deleteGoal(id)
    }

    /** One thing a purchase goal is being saved for. A blank [itemId] adds a new one. */
    suspend fun saveGoalItem(
        goalId: String,
        itemId: String?,
        name: String,
        quantity: String,
        estimateMinor: Long,
        productKey: String? = null,
        purchased: Boolean = false,
    ): String = db.withTransaction {
        dao.goal(goalId) ?: error("Goal not found.")
        require(name.isNotBlank() && name.trim().length <= 120) {
            "Enter an item name of up to 120 characters."
        }
        require(estimateMinor in 0..Money.MAX_MINOR) { "Enter a smaller estimate." }
        Quantity.parse(quantity)
        require(productKey == null || productKey.length <= 240) { "Check this item's price link." }
        val existing = itemId?.takeIf { it.isNotBlank() }?.let { dao.goalItem(it) }
        require(itemId.isNullOrBlank() || existing != null) { "This item is no longer available." }
        require(existing == null || existing.goalId == goalId) { "This item belongs to another goal." }
        require(existing != null || dao.goalItems(goalId).size < 200) {
            "A goal holds up to 200 items."
        }
        val resolved = existing?.id ?: id()
        dao.put(
            GoalItem(
                resolved,
                goalId,
                name.trim().take(120),
                quantity,
                estimateMinor,
                productKey,
                purchased,
            )
        )
        resolved
    }

    suspend fun deleteGoalItem(id: String) {
        dao.deleteGoalItem(id)
    }

    /** The sum of a goal's item estimates, for offering it as the target. */
    suspend fun goalItemTotalMinor(goalId: String): Long =
        Money.sum(dao.goalItems(goalId).map { it.estimateMinor })

    suspend fun saveCreditTerms(
        accountId: String,
        issuer: String,
        terms: CreditTerms,
    ) = db.withTransaction {
        requireKind(accountId, "CREDIT_CARD")
        CreditCardMath.validate(terms)
        require(issuer.trim().length <= 120) { "Use an issuer name of up to 120 characters." }
        dao.put(
            CreditAccount(
                accountId,
                issuer.trim(),
                terms.creditLimitMinor,
                terms.statementDay,
                terms.paymentDueDay,
                terms.aprBp,
                terms.minimumBp,
                terms.minimumFloorMinor,
            )
        )
    }

    suspend fun saveLoanTerms(accountId: String, lender: String, terms: LoanTerms) =
        db.withTransaction {
            requireKind(accountId, "LOAN")
            LoanMath.validate(terms)
            require(lender.trim().length <= 120) { "Use a lender name of up to 120 characters." }
            require(terms.firstPaymentDate in today.minusYears(50)..today.plusYears(50)) {
                "Choose a first payment date within fifty years."
            }
            dao.put(
                LoanAccount(
                    accountId,
                    lender.trim(),
                    terms.principalMinor,
                    terms.annualRateBp,
                    terms.frequency,
                    terms.termPayments,
                    terms.instalmentMinor,
                    terms.firstPaymentDate.toString(),
                )
            )
        }

    suspend fun savePardnaPlan(
        accountId: String,
        banker: String,
        plan: PardnaPlan,
        notes: String = "",
        bankerPhone: String = "",
    ) = db.withTransaction {
        requireKind(accountId, "PARDNA")
        PardnaMath.validate(plan)
        require(banker.trim().length <= 120) { "Use a banker name of up to 120 characters." }
        require(validPhone(bankerPhone)) {
            "Enter the banker's phone as digits, with spaces, dashes, brackets or a leading +."
        }
        require(notes.length <= 500) { "Keep notes under 500 characters." }
        require(plan.startDate in today.minusYears(10)..today.plusYears(5)) {
            "Choose a start date within the last ten years or the next five."
        }
        dao.put(
            PardnaAccount(
                accountId,
                banker.trim(),
                plan.handMinor,
                plan.frequency,
                plan.customDays,
                plan.startDate.toString(),
                plan.hands,
                plan.handsHeld,
                formatDrawPositions(plan.drawPositions),
                plan.bankerTakesHand,
                notes.trim(),
                bankerPhone.trim(),
            )
        )
        materializePardnaThrows(accountId, plan)
    }

    /** A claim filed on an insurance account, optionally against one of its policies. */
    suspend fun fileClaim(
        accountId: String,
        policyId: String?,
        filedDate: LocalDate,
        amountMinor: Long,
        notes: String = "",
    ): String = db.withTransaction {
        requireKind(accountId, "INSURANCE")
        require(policyId == null || dao.policy(policyId)?.accountId == accountId) {
            "Choose a policy on this account."
        }
        require(amountMinor in 1..Money.MAX_MINOR) { "Enter the amount claimed." }
        require(filedDate in today.minusYears(10)..today) {
            "Choose a filing date in the last ten years, up to today."
        }
        require(notes.length <= 500) { "Keep notes under 500 characters." }
        val claim = id()
        dao.put(
            InsuranceClaim(claim, accountId, policyId, filedDate.toString(), amountMinor, ClaimStatus.FILED, null, notes.trim())
        )
        claim
    }

    /** Approves or denies a claim. Paying one goes through [markClaimPaid], which records the money. */
    suspend fun setClaimStatus(claimId: String, status: String) = db.withTransaction {
        val claim = dao.claim(claimId) ?: error("Claim not found.")
        require(status != ClaimStatus.PAID) { "Record the payout to mark a claim paid." }
        require(status in ClaimStatus.next(claim.status)) {
            "A ${ClaimStatus.label(claim.status).lowercase()} claim can't become ${ClaimStatus.label(status).lowercase()}."
        }
        dao.put(claim.copy(status = status))
    }

    /**
     * The insurer has paid: the payout is recorded as income on [depositAccountId], the account it
     * landed in, and the claim is marked paid and linked to that record, in one step.
     */
    suspend fun markClaimPaid(
        claimId: String,
        depositAccountId: String,
        amountMinor: Long,
        date: LocalDate,
    ): String = db.withTransaction {
        val claim = dao.claim(claimId) ?: error("Claim not found.")
        require(ClaimStatus.PAID in ClaimStatus.next(claim.status)) {
            "This claim is already ${ClaimStatus.label(claim.status).lowercase()}."
        }
        require(date >= LocalDate.parse(claim.filedDate)) { "A claim is paid on or after it was filed." }
        val policy = claim.policyId?.let { dao.policy(it) }
        val account = dao.account(claim.accountId) ?: error("Account not found.")
        val tx =
            postInside(
                TransactionInput(
                    key = "claim:$claimId",
                    kind = "INCOME",
                    amountMinor = amountMinor,
                    date = date,
                    description = "${policy?.insurer ?: account.name} claim",
                    category = "Insurance claim",
                    bucket = "NEEDS",
                    accountId = depositAccountId,
                )
            )
        dao.put(claim.copy(status = ClaimStatus.PAID, paidTransactionId = tx))
        tx
    }

    /** Removes a claim. A paid claim's payout stays recorded in the account it landed in. */
    suspend fun deleteClaim(claimId: String) = db.withTransaction { dao.deleteClaim(claimId) }

    /**
     * A pardna's throws, as the recurring payment they are. Plan, Home, the due badges and the
     * bill reminder then cover a pardna with no scheduling of their own: each round becomes a
     * reservation of the throw, settled by the transfer into the pardna account.
     */
    private suspend fun materializePardnaThrows(accountId: String, plan: PardnaPlan) {
        val account = requireNotNull(dao.account(accountId))
        val id = pardnaTemplateId(accountId)
        val rounds = PardnaMath.roundDates(plan)
        val template =
            BillTemplate(
                id = id,
                name = account.name,
                kind = "SAVINGS",
                amountMinor = PardnaMath.throwMinor(plan),
                firstDate = plan.startDate.toString(),
                frequency = plan.frequency,
                anchorDay = plan.startDate.dayOfMonth,
                active = true,
                bucket = "SAVINGS",
                category = "Pardna",
                groupName = "Pardna",
                notes =
                    "One throw for each of ${plan.handsHeld} " +
                        (if (plan.handsHeld == 1) "hand" else "hands") +
                        " in a ${plan.hands}-hand pardna.",
                customDays = plan.customDays,
                deleted = false,
                endDate = rounds.last().toString(),
            )
        // Unpaid rounds are rebuilt from the new plan; rounds already thrown keep their payments.
        dao.cancelUnpaidSeries("$id@%")
        if (dao.template(id) == null) dao.insert(template) else dao.update(template)
        materializeBills()
    }

    /** One investment or bond inside an investment account. A blank [holdingId] adds a new one. */
    suspend fun saveHolding(
        accountId: String,
        holdingId: String?,
        kind: String,
        name: String,
        reference: String,
        units: String,
        costMinor: Long,
        valueMinor: Long,
        valueDate: LocalDate,
        bond: BondTerms? = null,
    ): String = db.withTransaction {
        val account = dao.account(accountId) ?: error("Choose a valid account.")
        require(account.kind == "INVESTMENT" || account.kind == "BOND") {
            "Holdings belong to an investment or bond account."
        }
        require(kind in HoldingKinds.all) { "Choose what kind of holding this is." }
        require(name.isNotBlank() && name.trim().length <= 120) {
            "Enter a name of up to 120 characters."
        }
        require(reference.length <= 120) { "Use a reference of up to 120 characters." }
        Quantity.parse(units)
        require(costMinor in 0..Money.MAX_MINOR && valueMinor in 0..Money.MAX_MINOR) {
            "Enter smaller amounts."
        }
        require(valueDate <= today) { "A valuation cannot be dated in the future." }
        bond?.let {
            BondMath.validate(it)
            require(kind == HoldingKinds.BOND) { "Only a bond holding carries coupon terms." }
        }
        val existing = holdingId?.takeIf { it.isNotBlank() }?.let { dao.holding(it) }
        require(holdingId.isNullOrBlank() || existing != null) {
            "This holding is no longer available."
        }
        require(existing == null || existing.accountId == accountId) {
            "This holding belongs to another account."
        }
        require(existing != null || dao.holdingCount(accountId) < 200) {
            "An account holds up to 200 holdings."
        }
        val resolved = existing?.id ?: id()
        dao.put(
            Holding(
                resolved,
                accountId,
                kind,
                name.trim().take(120),
                reference.trim(),
                units,
                costMinor,
                valueMinor,
                valueDate.toString(),
                bond?.faceValueMinor,
                bond?.couponRateBp,
                bond?.frequency,
                bond?.firstCouponDate?.toString(),
                bond?.maturityDate?.toString(),
            )
        )
        resolved
    }

    /** A new valuation for a holding, kept with the date it was read. */
    suspend fun revalueHolding(id: String, valueMinor: Long, valueDate: LocalDate) =
        db.withTransaction {
            val holding = dao.holding(id) ?: error("Holding not found.")
            require(valueMinor in 0..Money.MAX_MINOR) { "Enter a smaller value." }
            require(valueDate <= today) { "A valuation cannot be dated in the future." }
            dao.put(holding.copy(valueMinor = valueMinor, valueDate = valueDate.toString()))
        }

    suspend fun deleteHolding(id: String) {
        dao.deleteHolding(id)
    }

    /** One policy inside an insurance account. A blank [policyId] adds a new one. */
    suspend fun savePolicy(
        accountId: String,
        policyId: String?,
        insurer: String,
        policyNumber: String,
        policyType: String,
        terms: PolicyTerms,
        coverageMinor: Long,
        notes: String = "",
    ): String = db.withTransaction {
        requireKind(accountId, "INSURANCE")
        PolicyMath.validate(terms)
        require(policyType in PolicyTypes.all) { "Choose the kind of policy." }
        require(insurer.isNotBlank() && insurer.trim().length <= 120) {
            "Enter an insurer of up to 120 characters."
        }
        require(policyNumber.length <= 120) { "Use a policy number of up to 120 characters." }
        require(coverageMinor in 0..Money.MAX_MINOR) { "Enter a smaller sum insured." }
        require(notes.length <= 500) { "Keep notes under 500 characters." }
        require(
            terms.nextDueDate == null || terms.nextDueDate in today.minusYears(10)..today.plusYears(50)
        ) {
            "Choose a due date within the last ten years or the next fifty."
        }
        require(
            terms.renewalDate == null || terms.renewalDate in today.minusYears(10)..today.plusYears(50)
        ) {
            "Choose a renewal date within the last ten years or the next fifty."
        }
        val existing = policyId?.takeIf { it.isNotBlank() }?.let { dao.policy(it) }
        require(policyId.isNullOrBlank() || existing != null) { "This policy is no longer available." }
        require(existing == null || existing.accountId == accountId) {
            "This policy belongs to another account."
        }
        require(existing != null || dao.policyCount(accountId) < 200) {
            "An account holds up to 200 policies."
        }
        val resolved = existing?.id ?: id()
        dao.put(
            InsurancePolicy(
                resolved,
                accountId,
                insurer.trim(),
                policyNumber.trim(),
                policyType,
                terms.premiumMinor,
                terms.frequency,
                terms.customDays,
                terms.nextDueDate?.toString(),
                terms.renewalDate?.toString(),
                coverageMinor,
                terms.graceDays,
                notes.trim(),
            )
        )
        resolved
    }

    suspend fun deletePolicy(id: String) {
        dao.deletePolicy(id)
    }

    private suspend fun requireKind(accountId: String, kind: String) {
        val account = dao.account(accountId) ?: error("Choose a valid account.")
        require(account.kind == kind) { "These settings need a ${kind.lowercase()} account." }
    }

    suspend fun saveDraft(raw: String, imageRef: String?, fingerprint: String): String {
        require(raw.length <= 300_000)
        val key = id()
        dao.put(ReceiptDraft(key, raw, today.toString(), imageRef, fingerprint))
        return key
    }

    suspend fun saveScannedDraft(raw: String, fingerprint: String): String = db.withTransaction {
        val key = saveDraft(raw, null, fingerprint)
        saveReviewDraft(key, ReceiptDraftCodec.encode(raw))
        key
    }

    suspend fun duplicates(r: ConfirmedReceipt): List<Receipt> {
        val d = dao.draft(r.draftId) ?: error("Draft not found.")
        return dao.duplicateCandidates(d.fingerprint, r.date.toString(), r.totalMinor).filter {
            it.fingerprint == d.fingerprint ||
                it.merchant.equals(r.merchant.trim(), ignoreCase = true)
        }
    }

    suspend fun saveReviewDraft(draftId: String, reviewJson: String) = db.withTransaction {
        val draft = dao.draft(draftId) ?: error("Draft no longer exists.")
        val raw = draft.rawText.substringBefore("\n\n[Review edits]\n")
        val updated = raw + "\n\n[Review edits]\n" + reviewJson
        require(updated.length <= 300_000) {
            "This draft is too large. Reduce the number or length of item notes."
        }
        dao.put(draft.copy(rawText = updated))
    }

    suspend fun confirmReceipt(r: ConfirmedReceipt): String = db.withTransaction {
        // A double-tap retry resolves by its transaction key even after the draft was consumed.
        dao.submitted(r.submissionKey)?.let {
            return@withTransaction it.id
        }
        val draft = dao.draft(r.draftId) ?: error("Draft no longer exists.")
        require(r.merchant.isNotBlank() && r.totalMinor in 1..Money.MAX_MINOR) {
            "Enter the store name and a total above zero."
        }
        require(r.date <= today) { "A purchase date cannot be in the future." }
        if (!r.allowDuplicate)
            require(duplicates(r).isEmpty()) {
                "This looks like a receipt already saved. View it or explicitly save anyway."
            }
        if (!r.totalOnly) {
            require(
                r.items.isNotEmpty() &&
                    r.items.all {
                        it.verified &&
                            it.name.isNotBlank() &&
                            it.totalMinor in 0..Money.MAX_MINOR &&
                            Quantity.parse(it.quantity) > BigDecimal.ZERO
                    }
            )
            r.items.filter { it.size.isNotBlank() }.forEach { Quantity.parse(it.size) }
            require(
                ReceiptParser.reconciles(
                    r.items.map { it.totalMinor },
                    r.adjustmentMinor,
                    r.totalMinor,
                )
            ) {
                "Items, tax and discounts must match the total, or save a total-only expense."
            }
        }
        val categoryRule = categorySuggestion(r.merchant, r.accountId)
        val transactionId =
            if (r.existingTransactionId != null) {
                val existing =
                    dao.transaction(r.existingTransactionId) ?: error("Expense not found.")
                require(existing.kind == "EXPENSE" && existing.amountMinor == r.totalMinor) {
                    "Linked expense must match this total."
                }
                existing.id
            } else
                postInside(
                    TransactionInput(
                        r.submissionKey,
                        "EXPENSE",
                        r.totalMinor,
                        r.date,
                        r.merchant,
                        categoryRule?.category ?: "Groceries",
                        categoryRule?.bucket ?: "NEEDS",
                        r.accountId,
                    )
                )
        val receiptId = id()
        dao.insert(
            Receipt(
                receiptId,
                transactionId,
                r.merchant.trim(),
                r.branch.trim(),
                r.parish.trim(),
                r.date.toString(),
                r.totalMinor,
                r.adjustmentMinor,
                // Retain captured/reviewed lines for the receipt preview, including total-only
                // expenses. Price history still comes exclusively from confirmed receipt_items.
                draft.rawText +
                    if (r.metadata.isEmpty()) ""
                    else
                        "\n\n[Verified receipt details]\n" +
                            r.metadata.entries.joinToString("\n") { (label, value) ->
                                require(
                                    label in
                                        setOf(
                                            "Time",
                                            "Payment",
                                            "Receipt number",
                                            "Transaction number",
                                            "Subtotal",
                                            "Tax",
                                            "Discount",
                                        )
                                )
                                require(value.length <= 240 && !value.contains('\n'))
                                "$label: $value"
                            },
                draft.fingerprint,
                draft.imageRef,
            )
        )
        if (!r.totalOnly) {
            val items =
                r.items.map {
                    ReceiptItem(
                        id(),
                        receiptId,
                        it.raw,
                        it.name.trim(),
                        it.quantity,
                        it.totalMinor,
                        it.size,
                        it.unit,
                        true,
                    )
                }
            dao.insertItems(items)
            // Receipt-level adjustments require reviewed item allocation before comparable prices
            // can be emitted.
            if (r.adjustmentMinor == 0L)
                dao.insertObservations(
                    items
                        .filter {
                            it.totalMinor > 0 &&
                                it.packageSize.toBigDecimalOrNull()?.let { v ->
                                    v > BigDecimal.ZERO
                                } == true &&
                                it.unit in setOf("kg", "L", "item")
                        }
                        .map { item ->
                            val size = BigDecimal(item.packageSize)
                            val qty = BigDecimal(item.quantity)
                            val productKey =
                                "${item.confirmedName.lowercase().trim()}|${size.stripTrailingZeros().toPlainString()}|${item.unit}"
                            PriceObservation(
                                id(),
                                item.id,
                                productKey,
                                item.confirmedName,
                                item.packageSize,
                                item.unit,
                                Money.unitPrice(item.totalMinor, qty),
                                Money.unitPrice(item.totalMinor, qty * size),
                                r.merchant.trim(),
                                r.branch.trim(),
                                r.parish.trim(),
                                r.date.toString(),
                            )
                        }
                )
        }
        dao.deleteDraft(draft.id)
        transactionId
    }

    suspend fun createList(name: String) {
        require(name.isNotBlank()) { "Enter a list name." }
        dao.insert(ShoppingList(id(), name.trim().take(120), today.toString()))
    }

    suspend fun addListItem(
        listId: String,
        name: String,
        quantity: String,
        key: String?,
        manual: Long?,
        optional: Boolean,
    ) {
        require(name.isNotBlank()) { "Enter an item name." }
        Quantity.parse(quantity)
        require(manual == null || manual in 1..Money.MAX_MINOR) { "Enter a price above zero." }
        manual?.let { Quantity.estimate(it, quantity) }
        dao.put(ShoppingItem(id(), listId, name.trim().take(120), quantity, key, manual, optional))
    }

    suspend fun saveShoppingList(
        list: ShoppingList,
        items: List<ShoppingItem>,
        replacing: Boolean = false,
    ) = db.withTransaction {
        require(list.name.trim().length in 1..120) {
            "Use a list name between 1 and 120 characters."
        }
        require(items.isNotEmpty()) { "Add at least one item." }
        require(items.map { it.id }.distinct().size == items.size)
        items.forEach {
            require(it.listId == list.id && it.name.trim().length in 1..120) {
                "Each item needs a name of up to 120 characters."
            }
            require(
                it.category.isNotBlank() && it.category.length <= 120 && it.note.length <= 500
            ) {
                "Each item needs a category and a note under 500 characters."
            }
            Quantity.parse(it.quantity)
            require(it.manualPriceMinor == null || it.manualPriceMinor in 0..Money.MAX_MINOR) {
                "Enter a price of zero or more."
            }
            it.manualPriceMinor?.let { price -> Quantity.estimate(price, it.quantity) }
        }
        Money.sum(
            items.mapNotNull {
                it.manualPriceMinor?.let { price -> Quantity.estimate(price, it.quantity) }
            }
        )
        // A stable draft ID makes retrying a completed save idempotent, never a duplicate list.
        if (!replacing && dao.shoppingList(list.id) != null) return@withTransaction
        dao.put(list.copy(name = list.name.trim()))
        dao.clearShoppingItems(list.id)
        items.forEach { dao.put(it) }
    }

    suspend fun restoreShoppingList(list: ShoppingList, items: List<ShoppingItem>) =
        db.withTransaction {
            dao.put(list)
            items.forEach { dao.put(it) }
        }

    suspend fun duplicateShoppingList(list: ShoppingList, items: List<ShoppingItem>) {
        val copy =
            list.copy(
                id = id(),
                name = (list.name.take(113) + " (copy)"),
                createdDate = today.toString(),
            )
        saveShoppingList(copy, items.map { it.copy(id = id(), listId = copy.id, checked = false) })
    }

    suspend fun setCategoryLimit(
        category: String,
        bucket: String,
        amount: Long,
        accountId: String? = null,
        originalId: String? = null,
    ) = db.withTransaction {
        require(accountId == null || dao.account(accountId) != null) { "Choose a valid account." }
        require(
            category.isNotBlank() &&
                bucket in setOf("NEEDS", "WANTS", "SAVINGS") &&
                amount in 0..Money.MAX_MINOR
        )
        // Rekeying an edited limit replaces its previous identity atomically.
        if (originalId != null) dao.deleteCategoryLimit(originalId)
        dao.put(
            CategoryLimit(
                (accountId?.let { "$it:" } ?: "") + "$bucket:${category.trim().lowercase()}",
                category.trim(),
                bucket,
                amount,
                accountId,
            )
        )
    }

    suspend fun editAccount(
        id: String,
        name: String,
        included: Boolean,
        kind: String? = null,
        openingMinor: Long? = null,
        targetMinor: Long? = null,
        /** False keeps the stored target; true applies [targetMinor], null included. */
        changeTarget: Boolean = false,
        /** Null keeps the stored choice. */
        budgetSplit: Boolean? = null,
        /** An emergency fund's target in months of essentials; applied with [changeTarget]. */
        targetMonths: Int? = null,
        /** The yearly interest rate in basis points; applied when [changeInterest] is true. */
        interestRateBp: Int? = null,
        changeInterest: Boolean = false,
    ) {
        val account = dao.account(id) ?: error("Account not found.")
        require(targetMinor == null || targetMinor in 0..Money.MAX_MINOR) {
            "Enter a smaller target."
        }
        require(targetMonths == null || targetMonths in 1..MAX_TARGET_MONTHS) {
            "Choose 1 to $MAX_TARGET_MONTHS months."
        }
        require(interestRateBp == null || interestRateBp in 0..MAX_INTEREST_BP) {
            "Enter an interest rate between 0% and 100%."
        }
        require(name.isNotBlank()) { "Enter an account name." }
        val newKind = kind ?: account.kind
        require(newKind in ACCOUNT_KINDS) { "Choose an account type." }
        val opening = openingMinor ?: account.openingMinor
        require(opening in -Money.MAX_MINOR..Money.MAX_MINOR) { "Enter a smaller opening balance." }
        val balance = dao.accountBalance(id) - account.openingMinor + opening
        require(balance in -Money.MAX_MINOR..Money.MAX_MINOR) {
            "This opening balance would make the account balance too large."
        }
        dao.update(
            account.copy(
                name = name.trim().take(100),
                kind = newKind,
                openingMinor = opening,
                included = included,
                targetMinor = if (changeTarget) targetMinor else account.targetMinor,
                // A kind that can't fund the budget never splits income, whatever was asked.
                budgetSplit = (budgetSplit ?: account.budgetSplit) && newKind in BUDGET_SPLIT_KINDS,
                // Months of essentials only mean something for an emergency fund, and interest
                // only for the kinds that earn it; other kinds drop them.
                targetMonths =
                    (if (changeTarget) targetMonths else account.targetMonths)?.takeIf {
                        newKind == "EMERGENCY"
                    },
                interestRateBp =
                    (if (changeInterest) interestRateBp else account.interestRateBp)?.takeIf {
                        newKind in INTEREST_KINDS
                    },
            )
        )
        // Terms belong to the kind that asked for them; changing the kind clears the ones that no
        // longer apply rather than leaving a loan's rate on a savings account.
        if (newKind != account.kind) clearTermsFor(id, newKind)
        ensureSavingsAccount()
    }

    /** Removes the type detail that an account of [kind] has no use for. */
    private suspend fun clearTermsFor(accountId: String, kind: String) {
        if (kind != "CREDIT_CARD") dao.deleteCredit(accountId)
        if (kind != "LOAN") dao.deleteLoan(accountId)
        if (kind != "PARDNA") dao.deletePardna(accountId)
    }

    /** Why an account cannot be deleted, or null when it can. */
    suspend fun accountDeleteBlocker(id: String): String? =
        when {
            dao.accountCount() <= 1 -> "Keep at least one account."
            dao.entryCount(id) > 0 ->
                "This account has records. Delete them first, or keep the account and rename it."
            dao.holdingCount(id) > 0 ->
                "This account holds investments. Remove them first, or keep the account and rename it."
            dao.policyCount(id) > 0 ->
                "This account holds policies. Remove them first, or keep the account and rename it."
            else -> null
        }

    /**
     * Deletes an account that has no records. Bills and reservations assigned to it become
     * unassigned; its spending limits, category rules and statement settings are removed.
     */
    suspend fun deleteAccount(id: String) = db.withTransaction {
        dao.account(id) ?: error("Account not found.")
        accountDeleteBlocker(id)?.let { throw IllegalArgumentException(it) }
        dao.unassignCommitments(id)
        dao.unassignBillTemplates(id)
        dao.unassignTemplateLiability(id)
        dao.unassignGoals(id)
        dao.deleteAccountLimits(id)
        // A pardna's throws belong to the pardna, so they go with it. The account has no records,
        // or it could not be deleted, so no throw has been paid.
        pardnaTemplateId(id).let { series ->
            dao.cancelUnpaidSeries("$series@%")
            dao.deleteTemplate(series)
        }
        // Terms, holdings and policies cascade with the account; goals and plans only lose the link.
        dao.deleteAccount(id)
        // Pay can't keep landing in an account that is gone.
        dao.getProfile()
            ?.takeIf { it.incomeAccountId == id }
            ?.let { dao.put(it.copy(incomeAccountId = null)) }
    }

    suspend fun editProfile(
        name: String,
        typicalNetMinor: Long,
        frequency: String,
        anchorDay: Int,
        secondDay: Int,
    ) = db.withTransaction {
        val p = dao.getProfile() ?: error("Complete setup first.")
        val edited =
            p.copy(
                name = name.trim().take(100),
                typicalNetMinor = typicalNetMinor,
                frequency = frequency,
                anchorDay = anchorDay,
                secondDay = secondDay,
            )
        // The saved payday may already have passed; it is changed through "Start a new period".
        validateProfile(edited, checkPayday = false)
        dao.put(edited)
        ensureSavingsAccount()
    }

    suspend fun editRecord(
        id: String,
        description: String,
        category: String,
        bucket: String,
        date: LocalDate,
    ) = db.withTransaction {
        val t = dao.transaction(id) ?: error("Record not found.")
        require(
            category.isNotBlank() && bucket in setOf("NEEDS", "WANTS", "SAVINGS") && date <= today
        )
        if (t.bucket != bucket) {
            require(dao.refundCount(id) == 0) {
                "Change linked refunds before changing the original budget group."
            }
            t.refundOfId?.let {
                require(dao.transaction(it)?.bucket == bucket) {
                    "Use the original expense's budget group."
                }
            }
        }
        dao.update(
            t.copy(
                description = description.trim().take(240),
                category = category.trim(),
                bucket = bucket,
                date = date.toString(),
            )
        )
        val splits = dao.transactionSplits(id)
        dao.updateSplits(
            splits.map {
                it.copy(
                    bucket = bucket,
                    category = if (splits.size == 1) category.trim() else it.category,
                )
            }
        )
    }

    companion object {
        val ACCOUNT_KINDS =
            listOf(
                "CASH",
                "CURRENT",
                "SAVINGS",
                "WALLET",
                "EMERGENCY",
                "CREDIT_CARD",
                "LOAN",
                "PARDNA",
                "INVESTMENT",
                "BOND",
                "INSURANCE",
            )

        /** Kinds whose money is not everyday spending, so a new one starts protected. */
        val PROTECTED_KINDS =
            setOf(
                "SAVINGS",
                "EMERGENCY",
                "CREDIT_CARD",
                "LOAN",
                "PARDNA",
                "INVESTMENT",
                "BOND",
                "INSURANCE",
            )

        /** Everyday kinds: only these may split income into Needs, Wants and Savings. */
        val BUDGET_SPLIT_KINDS = setOf("CASH", "CURRENT", "WALLET")

        /** Kinds that start with the split on. Cash and wallets opt in; a bank account starts in. */
        val SPLIT_BY_DEFAULT_KINDS = setOf("CURRENT")
        /** Kinds that earn interest at a rate the person can set. */
        val INTEREST_KINDS = setOf("SAVINGS", "EMERGENCY")
        const val MAX_TARGET_MONTHS = 120
        const val MAX_INTEREST_BP = 10_000

        /** Kinds whose balance is money owed rather than money held. */
        val LIABILITY_KINDS = setOf("CREDIT_CARD", "LOAN")

        val GOAL_KINDS = listOf("GENERAL", "PURCHASE")

        /**
         * The one recurring payment that carries a pardna's throws. A deterministic id keeps
         * exactly one series per pardna, so saving a plan again replaces its unpaid rounds
         * instead of adding a second set.
         */
        fun pardnaTemplateId(accountId: String) = "pardna:$accountId"

        /** The pardna account a throw pays into, or null when this is not a pardna's series. */
        fun pardnaAccountId(templateId: String) =
            templateId.removePrefix("pardna:").takeIf {
                it != templateId && it.isNotBlank()
            }

        fun id() = UUID.randomUUID().toString()

        fun fingerprint(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
    }
}

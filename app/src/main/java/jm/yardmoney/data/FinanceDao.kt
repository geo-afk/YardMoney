package jm.yardmoney.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    // Account types that carry behaviour. Terms cascade with their account, so a deleted account
    // never leaves terms behind.
    @Query("SELECT * FROM account_credit") suspend fun readCreditAccounts(): List<CreditAccount>

    @Query("SELECT * FROM account_credit WHERE accountId=:id")
    suspend fun creditAccount(id: String): CreditAccount?

    @Upsert suspend fun put(credit: CreditAccount)

    @Query("DELETE FROM account_credit WHERE accountId=:id") suspend fun deleteCredit(id: String)

    @Query("SELECT * FROM account_loan") suspend fun readLoanAccounts(): List<LoanAccount>

    @Query("SELECT * FROM account_loan WHERE accountId=:id")
    suspend fun loanAccount(id: String): LoanAccount?

    @Upsert suspend fun put(loan: LoanAccount)

    @Query("DELETE FROM account_loan WHERE accountId=:id") suspend fun deleteLoan(id: String)

    @Query("SELECT * FROM pardna_plans") suspend fun readPardnaAccounts(): List<PardnaAccount>

    @Query("SELECT * FROM pardna_plans WHERE accountId=:id")
    suspend fun pardnaAccount(id: String): PardnaAccount?

    @Upsert suspend fun put(pardna: PardnaAccount)

    @Query("DELETE FROM pardna_plans WHERE accountId=:id") suspend fun deletePardna(id: String)

    @Query("SELECT * FROM holdings ORDER BY name") suspend fun readHoldings(): List<Holding>

    @Query("SELECT * FROM holdings WHERE id=:id") suspend fun holding(id: String): Holding?

    @Query("SELECT COUNT(*) FROM holdings WHERE accountId=:id")
    suspend fun holdingCount(id: String): Int

    @Upsert suspend fun put(holding: Holding)

    @Query("DELETE FROM holdings WHERE id=:id") suspend fun deleteHolding(id: String)

    @Query("SELECT * FROM insurance_policies ORDER BY insurer, policyNumber")
    suspend fun readPolicies(): List<InsurancePolicy>

    @Query("SELECT * FROM insurance_policies WHERE id=:id")
    suspend fun policy(id: String): InsurancePolicy?

    @Query("SELECT COUNT(*) FROM insurance_policies WHERE accountId=:id")
    suspend fun policyCount(id: String): Int

    @Upsert suspend fun put(policy: InsurancePolicy)

    @Query("DELETE FROM insurance_policies WHERE id=:id") suspend fun deletePolicy(id: String)

    @Query("SELECT * FROM insurance_claims ORDER BY filedDate DESC, id")
    suspend fun readClaims(): List<InsuranceClaim>

    @Query("SELECT * FROM insurance_claims WHERE id=:id")
    suspend fun claim(id: String): InsuranceClaim?

    @Query("SELECT COUNT(*) FROM insurance_claims WHERE accountId=:id")
    suspend fun claimCount(id: String): Int

    @Upsert suspend fun put(claim: InsuranceClaim)

    @Query("DELETE FROM insurance_claims WHERE id=:id") suspend fun deleteClaim(id: String)

    @Query("SELECT * FROM goal_items ORDER BY rowid") suspend fun readGoalItems(): List<GoalItem>

    @Query("SELECT * FROM goal_items WHERE goalId=:id") suspend fun goalItems(id: String): List<GoalItem>

    @Query("SELECT * FROM goal_items WHERE id=:id") suspend fun goalItem(id: String): GoalItem?

    @Upsert suspend fun put(item: GoalItem)

    @Query("DELETE FROM goal_items WHERE id=:id") suspend fun deleteGoalItem(id: String)

    @Update suspend fun update(goal: Goal)

    @Query("DELETE FROM goals WHERE id=:id") suspend fun deleteGoal(id: String)

    @Query("SELECT COUNT(*) FROM goal_contributions WHERE goalId=:id")
    suspend fun goalContributionCount(id: String): Int

    @Query("UPDATE goals SET accountId=NULL WHERE accountId=:id") suspend fun unassignGoals(id: String)

    @Query("UPDATE bill_templates SET liabilityAccountId=NULL WHERE liabilityAccountId=:id")
    suspend fun unassignTemplateLiability(id: String)

    @Query("DELETE FROM bill_templates WHERE id=:id") suspend fun deleteTemplate(id: String)

    @Query("SELECT * FROM import_batches ORDER BY createdAt DESC") suspend fun readImportBatches(): List<ImportBatch>
    @Query("SELECT * FROM import_mappings") suspend fun readImportMappings(): List<ImportMapping>
    @Query("SELECT * FROM import_batches WHERE id=:id") suspend fun importBatch(id: String): ImportBatch?
    @Query("SELECT * FROM import_records WHERE batchId=:id") suspend fun importRecords(id: String): List<ImportRecord>
    @Query("DELETE FROM import_batches WHERE id=:id") suspend fun deleteImportBatch(id: String)
    @Insert suspend fun insert(batch: ImportBatch)
    @Insert suspend fun insert(record: ImportRecord)
    @Upsert suspend fun put(mapping: ImportMapping)

    @Query("SELECT * FROM category_rules ORDER BY createdAt DESC, id")
    suspend fun readCategoryRules(): List<CategoryRule>

    @Upsert suspend fun put(rule: CategoryRule)

    @Query("DELETE FROM category_rules WHERE id=:id")
    suspend fun deleteCategoryRule(id: String)

    @Query("SELECT * FROM goal_contributions")
    suspend fun readContributions(): List<GoalContribution>

    @Query("SELECT * FROM receipt_items") suspend fun readReceiptItems(): List<ReceiptItem>

    @Query("SELECT * FROM profile WHERE id=1") fun profile(): Flow<Profile?>

    @Query("SELECT * FROM profile WHERE id=1") suspend fun getProfile(): Profile?

    @Upsert suspend fun put(profile: Profile)

    @Query(
        "SELECT a.*, a.openingMinor + COALESCE((SELECT SUM(e.signedMinor) FROM entries e WHERE e.accountId=a.id),0) AS balanceMinor FROM accounts a ORDER BY a.name"
    )
    fun accounts(): Flow<List<AccountBalance>>

    @Query("SELECT * FROM accounts WHERE id=:id") suspend fun account(id: String): Account?

    @Query(
        "SELECT openingMinor+COALESCE((SELECT SUM(signedMinor) FROM entries WHERE accountId=:id),0) FROM accounts WHERE id=:id"
    )
    suspend fun accountBalance(id: String): Long

    @Query("SELECT COUNT(*) FROM accounts") suspend fun accountCount(): Int

    @Insert suspend fun insert(account: Account)

    @Query("SELECT COUNT(*) FROM entries WHERE accountId=:id") suspend fun entryCount(id: String): Int

    @Query("UPDATE commitments SET accountId=NULL WHERE accountId=:id")
    suspend fun unassignCommitments(id: String)

    @Query("UPDATE bill_templates SET accountId=NULL WHERE accountId=:id")
    suspend fun unassignBillTemplates(id: String)

    @Query("DELETE FROM category_limits WHERE accountId=:id") suspend fun deleteAccountLimits(id: String)

    @Query("DELETE FROM accounts WHERE id=:id") suspend fun deleteAccount(id: String)

    @Query("SELECT * FROM transactions ORDER BY date DESC, rowid DESC")
    fun transactions(): Flow<List<MoneyTransaction>>

    @Query("SELECT * FROM transactions WHERE id=:id")
    suspend fun transaction(id: String): MoneyTransaction?

    @Query("SELECT * FROM transactions WHERE submissionKey=:key")
    suspend fun submitted(key: String): MoneyTransaction?

    @Query(
        "SELECT COALESCE(SUM(amountMinor),0) FROM transactions WHERE kind='REFUND' AND refundOfId=:id"
    )
    suspend fun refunded(id: String): Long

    @Query("SELECT COUNT(*) FROM transactions WHERE refundOfId=:id")
    suspend fun refundCount(id: String): Int

    @Insert suspend fun insert(transaction: MoneyTransaction)

    @Update suspend fun update(transaction: MoneyTransaction)

    @Update suspend fun updateSplits(splits: List<TransactionSplit>)

    @Query("SELECT * FROM splits WHERE transactionId=:id")
    suspend fun transactionSplits(id: String): List<TransactionSplit>

    @Query("SELECT * FROM category_limits ORDER BY category")
    fun categoryLimits(): Flow<List<CategoryLimit>>

    @Upsert suspend fun put(limit: CategoryLimit)

    @Query("DELETE FROM category_limits WHERE id=:id") suspend fun deleteCategoryLimit(id: String)

    @Query("SELECT * FROM entries") suspend fun readEntries(): List<AccountEntry>

    @Insert suspend fun insertEntries(entries: List<AccountEntry>)

    @Insert suspend fun insertSplits(splits: List<TransactionSplit>)

    @Query("SELECT * FROM splits") fun splits(): Flow<List<TransactionSplit>>

    @Query("DELETE FROM transactions WHERE id=:id") suspend fun deleteTransaction(id: String)

    @Query(
        "SELECT c.*, COALESCE((SELECT SUM(s.amountMinor) FROM settlements s WHERE s.commitmentId=c.id),0) AS fulfilledMinor FROM commitments c ORDER BY c.dueDate"
    )
    fun commitments(): Flow<List<CommitmentBalance>>

    @Query("SELECT * FROM commitments WHERE id=:id") suspend fun commitment(id: String): Commitment?

    @Query("SELECT COALESCE(SUM(amountMinor),0) FROM settlements WHERE commitmentId=:id")
    suspend fun settled(id: String): Long

    @Insert suspend fun insert(commitment: Commitment)

    @Update suspend fun update(commitment: Commitment)

    @Query("DELETE FROM commitments WHERE id=:id") suspend fun deleteCommitment(id: String)

    @Query("SELECT * FROM bill_templates WHERE active=1")
    suspend fun templates(): List<BillTemplate>

    @Query("SELECT * FROM bill_templates WHERE id=:id")
    suspend fun template(id: String): BillTemplate?

    @Query("SELECT * FROM recurring_groups ORDER BY name") suspend fun recurringGroups(): List<RecurringGroup>
    @Upsert suspend fun put(group: RecurringGroup)
    @Query("SELECT * FROM bill_templates WHERE deleted=0") suspend fun allTemplates(): List<BillTemplate>
    @Update suspend fun update(template: BillTemplate)
    @Query("SELECT * FROM settlements") suspend fun readSettlements(): List<Settlement>

    @Insert suspend fun insert(template: BillTemplate)

    @Query("UPDATE bill_templates SET active=0 WHERE id=:id") suspend fun stopTemplate(id: String)

    @Query(
        "DELETE FROM commitments WHERE occurrenceKey LIKE :prefix AND NOT EXISTS (SELECT 1 FROM settlements WHERE commitmentId=commitments.id)"
    )
    suspend fun cancelUnpaidSeries(prefix: String)

    @Query("SELECT COUNT(*) FROM commitments WHERE occurrenceKey=:key")
    suspend fun occurrenceCount(key: String): Int

    @Query("SELECT occurrenceKey FROM commitments WHERE occurrenceKey LIKE :prefix")
    suspend fun occurrenceKeys(prefix: String): List<String>

    @Insert suspend fun insert(settlement: Settlement)

    @Query(
        "SELECT g.*, COALESCE((SELECT SUM(c.amountMinor) FROM goal_contributions c WHERE c.goalId=g.id),0) AS contributedMinor FROM goals g ORDER BY g.name"
    )
    fun goals(): Flow<List<GoalBalance>>

    @Query("SELECT * FROM goals WHERE id=:id") suspend fun goal(id: String): Goal?

    @Query("SELECT COALESCE(SUM(amountMinor),0) FROM goal_contributions WHERE goalId=:id")
    suspend fun contributed(id: String): Long

    @Update suspend fun update(account: Account)

    @Insert suspend fun insert(goal: Goal)

    @Insert suspend fun insert(contribution: GoalContribution)

    @Upsert suspend fun put(draft: ReceiptDraft)

    @Query("SELECT * FROM receipt_drafts ORDER BY createdDate DESC")
    fun drafts(): Flow<List<ReceiptDraft>>

    @Query("SELECT * FROM receipt_drafts WHERE id=:id") suspend fun draft(id: String): ReceiptDraft?

    @Query("DELETE FROM receipt_drafts WHERE id=:id") suspend fun deleteDraft(id: String)

    @Query("SELECT * FROM receipts ORDER BY date DESC") fun receipts(): Flow<List<Receipt>>

    @Query("SELECT * FROM receipt_items WHERE receiptId=:id")
    suspend fun receiptItems(id: String): List<ReceiptItem>

    @Query("DELETE FROM receipts WHERE id=:id") suspend fun deleteReceipt(id: String)

    @Query("SELECT * FROM receipts WHERE transactionId=:id")
    suspend fun transactionReceipts(id: String): List<Receipt>

    @Query(
        "SELECT * FROM receipts WHERE fingerprint=:fingerprint OR (date=:date AND totalMinor=:total)"
    )
    suspend fun duplicateCandidates(
        fingerprint: String,
        date: String,
        total: Long,
    ): List<Receipt>

    @Insert suspend fun insert(receipt: Receipt)

    @Insert suspend fun insertItems(items: List<ReceiptItem>)

    @Insert suspend fun insertObservations(observations: List<PriceObservation>)

    @Query("SELECT * FROM price_observations ORDER BY date DESC")
    fun prices(): Flow<List<PriceObservation>>

    @Query("SELECT * FROM shopping_lists ORDER BY name") fun lists(): Flow<List<ShoppingList>>

    @Query("SELECT * FROM shopping_items ORDER BY rowid")
    fun shoppingItems(): Flow<List<ShoppingItem>>

    @Insert suspend fun insert(list: ShoppingList)

    @Upsert suspend fun put(list: ShoppingList)

    @Query("SELECT * FROM shopping_lists WHERE id=:id")
    suspend fun shoppingList(id: String): ShoppingList?

    @Query("DELETE FROM shopping_lists WHERE id=:id") suspend fun deleteShoppingList(id: String)

    @Query("DELETE FROM shopping_items WHERE listId=:listId")
    suspend fun clearShoppingItems(listId: String)

    @Upsert suspend fun put(item: ShoppingItem)

    @Query("UPDATE shopping_items SET checked=:checked WHERE id=:id AND checked=:expected")
    suspend fun setShoppingChecked(id: String, checked: Boolean, expected: Boolean)

    @Query("DELETE FROM shopping_items WHERE id=:id") suspend fun deleteShoppingItem(id: String)

    @Query("SELECT * FROM profile WHERE id=1") suspend fun readProfile(): Profile?

    @Query(
        "SELECT a.*, a.openingMinor + COALESCE((SELECT SUM(e.signedMinor) FROM entries e WHERE e.accountId=a.id),0) AS balanceMinor FROM accounts a ORDER BY a.name"
    )
    suspend fun readAccounts(): List<AccountBalance>

    @Query("SELECT * FROM transactions ORDER BY date DESC, rowid DESC")
    suspend fun readTransactions(): List<MoneyTransaction>

    @Query("SELECT * FROM category_limits ORDER BY category")
    suspend fun readCategoryLimits(): List<CategoryLimit>

    @Query("SELECT * FROM splits") suspend fun readSplits(): List<TransactionSplit>

    @Query(
        "SELECT c.*, COALESCE((SELECT SUM(s.amountMinor) FROM settlements s WHERE s.commitmentId=c.id),0) AS fulfilledMinor FROM commitments c ORDER BY c.dueDate"
    )
    suspend fun readCommitments(): List<CommitmentBalance>

    @Query(
        "SELECT g.*, COALESCE((SELECT SUM(c.amountMinor) FROM goal_contributions c WHERE c.goalId=g.id),0) AS contributedMinor FROM goals g ORDER BY g.name"
    )
    suspend fun readGoals(): List<GoalBalance>

    @Query("SELECT * FROM receipt_drafts ORDER BY createdDate DESC")
    suspend fun readDrafts(): List<ReceiptDraft>

    @Query("SELECT * FROM receipts ORDER BY date DESC") suspend fun readReceipts(): List<Receipt>

    @Query("SELECT * FROM price_observations ORDER BY date DESC")
    suspend fun readPrices(): List<PriceObservation>

    @Query("SELECT * FROM shopping_lists ORDER BY name") suspend fun readLists(): List<ShoppingList>

    @Query("SELECT * FROM shopping_items ORDER BY rowid")
    suspend fun readShoppingItems(): List<ShoppingItem>
}

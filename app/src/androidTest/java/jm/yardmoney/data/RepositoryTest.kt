package jm.yardmoney.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import jm.yardmoney.core.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    @Test
    fun recurringPaymentsRetainTimeAndDoNotPostAutomatically() = runBlocking {
        val before = repo.dao.readTransactions().size
        repo.addCommitment(
            "Internet",
            "BILL",
            5000,
            repo.today,
            frequency = "MONTHLY",
            dueTime = "15:45",
            submissionKey = "timed-series",
            accountId = cash,
        )
        val first =
            repo.snapshot.first().ledger.commitments.filter {
                it.commitment.occurrenceKey.startsWith("timed-series@")
            }
        assertTrue(first.isNotEmpty())
        assertTrue(
            first.all { it.commitment.dueTime == "15:45" && it.commitment.accountId == cash }
        )
        repo.materializeBills()
        assertEquals(
            first.size,
            repo.snapshot.first().ledger.commitments.count {
                it.commitment.occurrenceKey.startsWith("timed-series@")
            },
        )
        assertEquals(before, repo.dao.readTransactions().size)
        repo.removeCommitment(first.first().commitment.id)
        repo.materializeBills()
        assertFalse(
            repo.snapshot.first().ledger.commitments.any {
                it.commitment.occurrenceKey.startsWith("timed-series@")
            }
        )
    }

    @Test
    fun unknownPayAndEmptyOpeningBalanceAreAllowed() = runBlocking {
        db.clearAllTables()
        repo.onboard(
            Profile(
                name = "",
                typicalNetMinor = 0,
                frequency = "IRREGULAR",
                nextPayday = repo.today.plusDays(14).toString(),
                anchorDay = 15,
                secondDay = 30,
                needsBp = 5000,
                wantsBp = 3000,
                savingsBp = 2000,
                periodStart = repo.today.toString(),
                budgetIncomeMinor = 0,
            ),
            0,
        )
        val snapshot = repo.snapshot.first()
        assertEquals(0L, snapshot.ledger.accounts.single { it.account.kind == "CASH" }.balanceMinor)
        assertTrue(snapshot.ledger.transactions.isEmpty())
    }

    @Test
    fun textOnlyScansPersistAndCanBeParsedAgainWithoutAPhoto() = runBlocking {
        // Existing nullable imageRef and rawText columns cover new scans without a schema fork.
        val raw = "MARKET\n2026-10-04\nRICE 12.00\nTOTAL 12.00"
        val id = repo.saveScannedDraft(raw, "text-only-scan")
        val stored = requireNotNull(repo.dao.draft(id))
        assertNull(stored.imageRef)
        assertEquals(raw, stored.rawText.substringBefore("\n\n[Review edits]"))
        assertTrue(stored.rawText.contains("[Review edits]"))
        val parsed = ReceiptDraftCodec.parse(stored.rawText)
        assertEquals(1200L, parsed.totalMinor)
        assertEquals("RICE", parsed.lines.single().name)
    }

    @Test
    fun olderScansAndUnknownFieldsRemainReadableWithoutSchemaChanges() = runBlocking {
        val raw = "MARKET\nRICE 12.00"
        val oldId = repo.saveDraft(raw, null, "legacy-draft")
        val newId = repo.saveScannedDraft(raw, "parsed-draft")
        val legacy = ReceiptDraftCodec.parse(requireNotNull(repo.dao.draft(oldId)).rawText)
        val parsed = ReceiptDraftCodec.parse(requireNotNull(repo.dao.draft(newId)).rawText)
        assertEquals(legacy.merchant, parsed.merchant)
        assertEquals(legacy.lines, parsed.lines)
        assertNull(parsed.date)
        assertNull(parsed.totalMinor)
        assertNull(parsed.subtotalMinor)
    }

    private lateinit var db: YardDatabase
    private lateinit var repo: FinanceRepository
    private lateinit var cash: String
    private val today = LocalDate.of(2026, 10, 2)

    @Before
    fun setup() = runBlocking {
        System.loadLibrary("sqlcipher")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db =
            Room.inMemoryDatabaseBuilder(context, YardDatabase::class.java)
                .openHelperFactory(SupportOpenHelperFactory(ByteArray(32) { (it + 1).toByte() }))
                .build()
        repo = FinanceRepository(db)
        repo.onboard(
            Profile(
                name = "Test",
                typicalNetMinor = 100000,
                frequency = "FORTNIGHTLY",
                nextPayday = repo.today.plusDays(14).toString(),
                anchorDay = 15,
                secondDay = 30,
                needsBp = 5000,
                wantsBp = 3000,
                savingsBp = 2000,
                periodStart = repo.today.toString(),
                budgetIncomeMinor = 0,
            ),
            100000,
        )
        cash = repo.snapshot.first().ledger.accounts.single { it.account.kind == "CASH" }.account.id
    }

    @After
    fun cleanup() {
        db.close()
    }

    private fun expense(key: String = "expense", amount: Long = 10000, commit: String? = null) =
        TransactionInput(
            key,
            "EXPENSE",
            amount,
            today,
            "Food",
            "Groceries",
            "NEEDS",
            cash,
            commitmentId = commit,
        )

    private suspend fun fails(block: suspend () -> Unit) {
        var threw = false
        try {
            block()
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected invariant rejection", threw)
    }

    @Test
    fun accountSettingsEditEveryField() = runBlocking {
        repo.editAccount(cash, "  Wallet money ", false, "WALLET", 150000)
        val row = repo.snapshot.first().ledger.accounts.single { it.account.id == cash }
        assertEquals("Wallet money", row.account.name)
        assertEquals("WALLET", row.account.kind)
        assertFalse(row.account.included)
        assertEquals(150000L, row.balanceMinor)
        fails { repo.editAccount(cash, "Cash", true, "CRYPTO") }
        fails { repo.editAccount(cash, " ", true) }
        repo.post(expense())
        fails { repo.editAccount(cash, "Cash", true, openingMinor = -Money.MAX_MINOR) }
    }

    @Test
    fun onlyEmptyNonLastAccountsCanBeDeleted() = runBlocking {
        // Setup also made a Savings account; take it away so cash is the last account.
        repo.deleteAccount(repo.dao.readAccounts().single { it.account.kind == "SAVINGS" }.account.id)
        fails { repo.deleteAccount(cash) }
        repo.post(expense())
        val bank = repo.addAccount("Bank", "CURRENT", 0, true)
        assertNotNull(repo.accountDeleteBlocker(cash))
        fails { repo.deleteAccount(cash) }
        assertNull(repo.accountDeleteBlocker(bank))
        repo.addCommitment("Rent", "BILL", 1000, repo.today, accountId = bank)
        repo.deleteAccount(bank)
        val state = repo.snapshot.first()
        // Adding a bank that splits its pay brought a Savings account back; it is not the bank.
        assertEquals(listOf(cash), state.ledger.accounts.filter { it.account.kind != "SAVINGS" }.map { it.account.id })
        assertNull(state.ledger.commitments.single().commitment.accountId)
        fails { repo.deleteAccount(cash) }
    }

    @Test
    fun profileSettingsCanChangeAfterSetup() = runBlocking {
        repo.editProfile(" Dana ", 250000, "TWICE_MONTHLY", 10, 25)
        val profile = requireNotNull(repo.snapshot.first().ledger.profile)
        assertEquals("Dana", profile.name)
        assertEquals(250000L, profile.typicalNetMinor)
        assertEquals("TWICE_MONTHLY", profile.frequency)
        assertEquals(10, profile.anchorDay)
        assertEquals(25, profile.secondDay)
        fails { repo.editProfile("Dana", 0, "TWICE_MONTHLY", 25, 10) }
        fails { repo.editProfile("Dana", -1, "MONTHLY", 1, 1) }
    }

    @Test
    fun retryPostsOnce() = runBlocking {
        val a = repo.post(expense())
        assertEquals(a, repo.post(expense()))
        assertEquals(90000L, repo.snapshot.first().ledger.accounts.single { it.account.kind == "CASH" }.balanceMinor)
        assertEquals(1, repo.snapshot.first().ledger.transactions.size)
    }

    @Test
    fun invalidSplitRollsBackEverything() = runBlocking {
        fails { repo.post(expense().copy(splits = listOf("Food" to 9000))) }
        val state = repo.snapshot.first()
        assertTrue(state.ledger.transactions.isEmpty())
        assertEquals(100000L, state.ledger.accounts.single { it.account.kind == "CASH" }.balanceMinor)
    }

    @Test
    fun partialBillPaymentMovesAndReleasesOnce() = runBlocking {
        repo.addCommitment("Bill", "BILL", 20000, repo.today)
        val c = repo.snapshot.first().ledger.commitments.single().commitment
        repo.post(expense(commit = c.id))
        val state = repo.snapshot.first()
        assertEquals(90000L, state.ledger.accounts.single { it.account.kind == "CASH" }.balanceMinor)
        assertEquals(10000L, state.ledger.commitments.single().remainingMinor)
        val result =
            BudgetEngine.safeToSpend(
                90000,
                listOf(Reserve(c.id, 10000, repo.today)),
                repo.today,
                repo.today.plusDays(14),
            )
        assertEquals(80000L, result.safeMinor)
    }

    @Test
    fun payingMoreThanWasReservedReleasesItOnceAndSpendsTheRest() = runBlocking {
        // J$10 reserved, J$100 actually paid: what matters for a loan or a metered bill.
        repo.addCommitment("Bill", "BILL", 1000, repo.today)
        val c = repo.snapshot.first().ledger.commitments.single().commitment
        repo.post(expense(commit = c.id))
        val state = repo.snapshot.first()
        // The whole payment leaves the account and the whole payment is spending.
        assertEquals(90000L, state.ledger.accounts.single { it.account.kind == "CASH" }.balanceMinor)
        assertEquals(10000L, state.ledger.transactions.single { it.kind == "EXPENSE" }.amountMinor)
        assertEquals(10000L, Money.sum(state.splits.map { it.amountMinor }))
        // The reservation is released, and only by what was reserved: never counted twice.
        val row = state.ledger.commitments.single()
        assertEquals(0L, row.remainingMinor)
        assertEquals(1000L, row.fulfilledMinor)
    }

    @Test
    fun payingLessLeavesTheRestReservedUnlessItWasTheWholePayment() = runBlocking {
        repo.addCommitment("Light bill", "BILL", 20000, repo.today)
        val first = repo.snapshot.first().ledger.commitments.single().commitment
        repo.post(expense("part", 8000, first.id))
        assertEquals(12000L, repo.snapshot.first().ledger.commitments.single().remainingMinor)
        // The bill came to less than planned, and that was all of it.
        repo.post(
            TransactionInput(
                "rest",
                "EXPENSE",
                5000,
                today,
                "Light bill",
                "Utilities",
                "NEEDS",
                cash,
                commitmentId = first.id,
                settleRemainder = true,
            )
        )
        val row = repo.snapshot.first().ledger.commitments.single()
        assertEquals(0L, row.remainingMinor)
        assertEquals(13000L, row.fulfilledMinor)
        // The occurrence now stands at what was actually paid, so nothing is still chased.
        assertEquals(13000L, row.commitment.amountMinor)
    }

    @Test
    fun aSettledPaymentTakesNoFurtherPayment() = runBlocking {
        repo.addCommitment("Bill", "BILL", 1000, repo.today)
        val c = repo.snapshot.first().ledger.commitments.single().commitment
        repo.post(expense("first", 1000, c.id))
        fails { repo.post(expense("second", 1000, c.id)) }
        assertEquals(1000L, repo.snapshot.first().ledger.commitments.single().fulfilledMinor)
    }

    @Test
    fun aLoanPaymentSpendsItsInterestAndMovesTheRestAgainstTheDebt() = runBlocking {
        val loan = repo.addAccount("Car loan", "LOAN", -60_000_000, false)
        repo.saveLoanTerms(
            loan,
            "Credit union",
            LoanTerms(60_000_000, 1_200, "MONTHLY", 24, 0, repo.today),
        )
        repo.post(
            TransactionInput("top-up", "INCOME", 5_000_000, today, "Pay", "Salary", "NEEDS", cash)
        )
        val posted =
            repo.payLoanInstalment(
                "instalment-1",
                cash,
                loan,
                today,
                interestMinor = 600_000,
                principalMinor = 2_224_409,
                description = "Car loan",
            )
        assertEquals(2, posted.size)
        val state = repo.snapshot.first()
        // The debt falls by the principal only; the interest is gone, not owed.
        assertEquals(
            -57_775_591L,
            state.ledger.accounts.single { it.account.id == loan }.balanceMinor,
        )
        // The whole instalment leaves the account it was paid from.
        assertEquals(
            100000L + 5_000_000L - 600_000L - 2_224_409L,
            state.ledger.accounts.single { it.account.id == cash }.balanceMinor,
        )
        // Only the interest is spending. The principal is a movement, never an expense.
        assertEquals(600_000L, Money.sum(state.splits.map { it.amountMinor }))
        assertEquals(
            1,
            state.ledger.transactions.count { it.kind == "EXPENSE" && it.amountMinor == 600_000L },
        )
        assertEquals(
            1,
            state.ledger.transactions.count {
                it.kind == "TRANSFER" && it.amountMinor == 2_224_409L
            },
        )
    }

    @Test
    fun aLoanPaymentSettlesItsReservationFromBothItsLegs() = runBlocking {
        val loan = repo.addAccount("Car loan", "LOAN", -60_000_000, false)
        repo.post(
            TransactionInput("top-up", "INCOME", 5_000_000, today, "Pay", "Salary", "NEEDS", cash)
        )
        repo.addCommitment("Car loan", "DEBT", 2_824_409, repo.today)
        val c = repo.snapshot.first().ledger.commitments.single().commitment
        repo.payLoanInstalment(
            "instalment-1",
            cash,
            loan,
            today,
            interestMinor = 600_000,
            principalMinor = 2_224_409,
            description = "Car loan",
            commitmentId = c.id,
        )
        val row = repo.snapshot.first().ledger.commitments.single()
        // Both legs together release the reservation exactly once.
        assertEquals(2_824_409L, row.fulfilledMinor)
        assertEquals(0L, row.remainingMinor)
    }

    @Test
    fun anInterestOnlyPaymentMovesNoPrincipalAndAPaymentNeedsAnAmount() = runBlocking {
        val loan = repo.addAccount("Car loan", "LOAN", -60_000_000, false)
        val posted =
            repo.payLoanInstalment(
                "interest-only",
                cash,
                loan,
                today,
                interestMinor = 600_000,
                principalMinor = 0,
                description = "Car loan",
            )
        assertEquals(1, posted.size)
        assertEquals(
            -60_000_000L,
            repo.snapshot.first().ledger.accounts.single { it.account.id == loan }.balanceMinor,
        )
        fails { repo.payLoanInstalment("empty", cash, loan, today, 0, 0, "Car loan") }
        // A payment into the account it came from is not a payment at all.
        fails { repo.payLoanInstalment("same", loan, loan, today, 0, 1000, "Car loan") }
    }

    @Test
    fun savingsMovesToProtectedAccountWithoutExpense() = runBlocking {
        repo.addAccount("Savings", "SAVINGS", 0, false)
        val target = repo.snapshot.first().ledger.accounts.first { !it.account.included }.account.id
        repo.addGoal("Goal", 50000, 0)
        val goal = repo.snapshot.first().ledger.goals.single().goal.id
        repo.post(
            TransactionInput(
                "save",
                "TRANSFER",
                10000,
                today,
                "Save",
                "Savings",
                "SAVINGS",
                cash,
                target,
                goalId = goal,
            )
        )
        val state = repo.snapshot.first()
        assertEquals(100000L, Money.sum(state.ledger.accounts.map { it.balanceMinor }))
        assertEquals(10000L, state.ledger.goals.single().savedMinor)
        assertTrue(state.splits.isEmpty())
    }

    @Test
    fun savingsCannotReleaseIntoSpendableAccount() = runBlocking {
        repo.addAccount("Bank", "CURRENT", 0, true)
        val target =
            repo.snapshot.first().ledger.accounts.first { it.account.id != cash }.account.id
        repo.addCommitment("Save", "SAVINGS", 10000, null)
        val commit = repo.snapshot.first().ledger.commitments.single().commitment.id
        fails {
            repo.post(
                TransactionInput(
                    "save",
                    "TRANSFER",
                    10000,
                    today,
                    "Save",
                    "Savings",
                    "SAVINGS",
                    cash,
                    target,
                    commitmentId = commit,
                )
            )
        }
        assertTrue(repo.snapshot.first().ledger.transactions.isEmpty())
    }

    @Test
    fun cumulativeRefundCannotExceedOriginal() = runBlocking {
        val original = repo.post(expense())
        repo.post(
            TransactionInput(
                "refund1",
                "REFUND",
                6000,
                today,
                "Refund",
                "Groceries",
                "NEEDS",
                cash,
                refundOfId = original,
            )
        )
        fails {
            repo.post(
                TransactionInput(
                    "refund2",
                    "REFUND",
                    5000,
                    today,
                    "Refund",
                    "Groceries",
                    "NEEDS",
                    cash,
                    refundOfId = original,
                )
            )
        }
        assertEquals(96000L, repo.snapshot.first().ledger.accounts.single { it.account.kind == "CASH" }.balanceMinor)
    }

    @Test
    fun receiptRequiresReviewAndExactTotal() = runBlocking {
        val draft = repo.saveDraft("STORE\nRICE 100.00\nTOTAL 100.00", null, "sample")
        val r =
            ConfirmedReceipt(
                draft,
                "Store",
                "Branch",
                "Kingston",
                today,
                10000,
                0,
                listOf(ConfirmedItem("Rice", "Rice", "1", 9000, "1", "kg", false)),
                cash,
                "receipt",
                false,
            )
        fails { repo.confirmReceipt(r) }
        fails { repo.confirmReceipt(r.copy(items = listOf(r.items[0].copy(verified = true)))) }
        assertEquals(1, repo.snapshot.first().receipt.drafts.size)
        assertTrue(repo.snapshot.first().ledger.transactions.isEmpty())
    }

    @Test
    fun reviewedReceiptCreatesOneExpenseAndDatedPrice() = runBlocking {
        val draft = repo.saveDraft("STORE", null, "sample")
        val r =
            ConfirmedReceipt(
                draft,
                "Store",
                "Branch",
                "Kingston",
                today,
                10000,
                0,
                listOf(ConfirmedItem("Rice", "Rice", "2", 10000, "0.5", "kg", true)),
                cash,
                "receipt",
                false,
            )
        val id = repo.confirmReceipt(r)
        assertEquals(id, repo.confirmReceipt(r))
        val state = repo.snapshot.first()
        assertEquals(1, state.ledger.transactions.size)
        assertEquals(5000L, state.receipt.prices.single().packPriceMinor)
        assertEquals(10000L, state.receipt.prices.single().unitPriceMinor)
        assertEquals("Branch", state.receipt.prices.single().branch)
        assertTrue(state.receipt.drafts.isEmpty())
    }

    @Test
    fun merchantCaseChangeStillRequiresDuplicateAcknowledgement() = runBlocking {
        val firstDraft = repo.saveDraft("STORE", null, "first-image")
        val first =
            ConfirmedReceipt(
                firstDraft,
                "Café Store",
                "Branch",
                "Kingston",
                today,
                10000,
                0,
                emptyList(),
                cash,
                "first-receipt",
                true,
            )
        repo.confirmReceipt(first)
        val secondDraft = repo.saveDraft("STORE", null, "second-crop")
        val second =
            first.copy(
                draftId = secondDraft,
                merchant = "CAFÉ STORE",
                submissionKey = "second-receipt",
            )
        fails { repo.confirmReceipt(second) }
        assertEquals(1, repo.snapshot.first().ledger.transactions.size)
        assertEquals(1, repo.snapshot.first().receipt.drafts.size)
        val acknowledged = second.copy(allowDuplicate = true)
        val id = repo.confirmReceipt(acknowledged)
        assertEquals(id, repo.confirmReceipt(acknowledged))
        assertEquals(2, repo.snapshot.first().ledger.transactions.size)
    }

    @Test
    fun reservationRetriesWithSameSubmissionKeySaveOnlyOnce() = runBlocking {
        repeat(2) {
            repo.addCommitment("Power", "BILL", 10000, repo.today, submissionKey = "one-bill")
        }
        assertEquals(1, repo.snapshot.first().ledger.commitments.size)
        assertEquals("one-bill", repo.snapshot.first().ledger.commitments.single().commitment.id)
    }

    @Test
    fun recurringReservationRetriesDoNotCreateASecondSeries() = runBlocking {
        repeat(2) {
            repo.addCommitment(
                "Rent",
                "BILL",
                10000,
                repo.today,
                frequency = "MONTHLY",
                submissionKey = "recurring-bill",
            )
        }
        assertEquals(1, repo.dao.templates().size)
        val first = repo.snapshot.first().ledger.commitments
        assertTrue(first.size >= 2)
        repo.materializeBills()
        assertEquals(
            first.map { it.commitment.id },
            repo.snapshot.first().ledger.commitments.map { it.commitment.id },
        )
    }

    @Test
    fun recurrenceMaterializationIsIdempotent() = runBlocking {
        repo.addCommitment("Rent", "BILL", 10000, repo.today, frequency = "MONTHLY")
        val first = repo.snapshot.first().ledger.commitments.size
        repo.materializeBills()
        assertTrue(first >= 2)
        assertEquals(first, repo.snapshot.first().ledger.commitments.size)
    }

    @Test
    fun reviewEditsPersistWithoutPostingMoneyAndCanBeReplaced() = runBlocking {
        val id = repo.saveDraft("STORE\nSOAP 100.00\nTOTAL 100.00", null, "draft-photo")
        repo.saveReviewDraft(id, "{\"version\":1,\"merchant\":\"Corrected Store\"}")
        repo.saveReviewDraft(id, "{\"version\":1,\"merchant\":\"Final Store\"}")
        val raw = repo.dao.draft(id)!!.rawText
        assertTrue(raw.contains("Final Store"))
        assertFalse(raw.contains("Corrected Store"))
        assertEquals(1, Regex("\\[Review edits]").findAll(raw).count())
        assertTrue(repo.snapshot.first().ledger.transactions.isEmpty())
        assertEquals(1, ReceiptParser.parse(raw).lines.size)
    }

    @Test
    fun totalOnlyConfirmationRetainsReviewedDisplayItemsWithoutCreatingPrices() = runBlocking {
        val draft = repo.saveScannedDraft("STORE\n1 Rice 100.00\nTOTAL 100.00", "display-only")
        repo.saveReviewDraft(
            draft,
            """{"version":1,"merchant":"Store","date":"$today","total":"100.00","items":[{"raw":"1 Rice 100.00","name":"Brown rice","quantity":"1","quantitySpecified":true,"total":"100.00"}]}""",
        )
        repo.confirmReceipt(
            ConfirmedReceipt(
                draft,
                "Store",
                "",
                "",
                today,
                10000,
                0,
                emptyList(),
                cash,
                "display-only-save",
                true,
                metadata = mapOf("Receipt number" to "ABC"),
            )
        )
        val state = repo.snapshot.first()
        assertEquals(
            "Brown rice",
            ReceiptDraftCodec.parse(state.receipt.receipts.single().rawText).lines.single().name,
        )
        assertEquals(10000L, state.ledger.transactions.single().amountMinor)
        assertTrue(state.receiptItems.isEmpty())
        assertTrue(state.receipt.prices.isEmpty())
    }

    @Test
    fun receiptMetadataPersistsWithoutChangingSchemaOrLedgerTotal() = runBlocking {
        val draft = repo.saveDraft("STORE", null, "metadata-image")
        val r =
            ConfirmedReceipt(
                draft,
                "Store",
                "Branch",
                "Kingston",
                today,
                10000,
                0,
                emptyList(),
                cash,
                "metadata-receipt",
                true,
                metadata = mapOf("Time" to "14:32", "Receipt number" to "AB123"),
            )
        repo.confirmReceipt(r)
        val state = repo.snapshot.first()
        assertEquals(10000L, state.ledger.transactions.single().amountMinor)
        assertTrue(state.receipt.receipts.single().rawText.contains("Receipt number: AB123"))
    }

    @Test
    fun linkedSavingsWithdrawalReducesGoalAndCannotOverdrawIt() = runBlocking {
        repo.addAccount("Savings", "SAVINGS", 0, false)
        val target = repo.snapshot.first().ledger.accounts.first { !it.account.included }.account.id
        repo.addGoal("Goal", 50000, 0)
        val goal = repo.snapshot.first().ledger.goals.single().goal.id
        val deposit =
            repo.post(
                TransactionInput(
                    "save",
                    "TRANSFER",
                    10000,
                    repo.today,
                    "Save",
                    "Savings",
                    "SAVINGS",
                    cash,
                    target,
                    goalId = goal,
                )
            )
        repo.post(
            TransactionInput(
                "withdraw",
                "TRANSFER",
                4000,
                repo.today,
                "Withdraw",
                "Savings",
                "SAVINGS",
                target,
                cash,
                goalId = goal,
            )
        )
        assertEquals(6000L, repo.snapshot.first().ledger.goals.single().savedMinor)
        fails {
            repo.post(
                TransactionInput(
                    "overdraw",
                    "TRANSFER",
                    7000,
                    repo.today,
                    "Withdraw",
                    "Savings",
                    "SAVINGS",
                    target,
                    cash,
                    goalId = goal,
                )
            )
        }
        fails { repo.deleteTransaction(deposit) }
        assertEquals(6000L, repo.snapshot.first().ledger.goals.single().savedMinor)
    }

    @Test
    fun aPardnaPlanBecomesItsThrowsAndStopsWhenTheCycleEnds() = runBlocking {
        val account = repo.addAccount("Christmas pardna", "PARDNA", 0, false)
        val plan =
            PardnaPlan(
                handMinor = 500_000,
                frequency = "WEEKLY",
                startDate = repo.today,
                hands = 6,
                handsHeld = 1,
                drawPositions = listOf(3),
            )
        repo.savePardnaPlan(account, "Miss Pearl", plan)
        val series = FinanceRepository.pardnaTemplateId(account)
        val data = repo.snapshot.first()
        val template = data.templates.single { it.id == series }
        // The throws are an ordinary recurring payment, so Plan and the reminder cover them.
        assertEquals(500_000L, template.amountMinor)
        assertEquals("SAVINGS", template.kind)
        assertEquals("Pardna", template.groupName)
        // The series ends with the last round rather than running on for ever.
        assertEquals(repo.today.plusWeeks(5).toString(), template.endDate)
        val rounds =
            data.ledger.commitments.filter { it.commitment.occurrenceKey.startsWith("$series@") }
        assertEquals(6, rounds.size)
        assertEquals(repo.today.toString(), rounds.minOf { it.commitment.dueDate!! })
        assertEquals(repo.today.plusWeeks(5).toString(), rounds.maxOf { it.commitment.dueDate!! })
        // Running it again adds nothing: one pardna keeps one series.
        repo.materializeBills()
        assertEquals(
            6,
            repo.snapshot
                .first()
                .ledger
                .commitments
                .count { it.commitment.occurrenceKey.startsWith("$series@") },
        )
    }

    @Test
    fun aThrowIsATransferIntoThePardnaThatReleasesItsRound() = runBlocking {
        val account = repo.addAccount("Christmas pardna", "PARDNA", 0, false)
        val plan =
            PardnaPlan(
                handMinor = 500_000,
                frequency = "WEEKLY",
                startDate = repo.today,
                hands = 6,
                handsHeld = 1,
                drawPositions = listOf(3),
            )
        repo.savePardnaPlan(account, "Miss Pearl", plan)
        val series = FinanceRepository.pardnaTemplateId(account)
        val round =
            repo.snapshot
                .first()
                .ledger
                .commitments
                .first { it.commitment.occurrenceKey == "$series@${repo.today}" }
                .commitment
        repo.post(
            TransactionInput(
                "throw-1",
                "TRANSFER",
                500_000,
                repo.today,
                "Pardna throw",
                "Pardna",
                "SAVINGS",
                cash,
                account,
                commitmentId = round.id,
            )
        )
        val after = repo.snapshot.first()
        assertEquals(500_000L, after.ledger.accounts.single { it.account.id == account }.balanceMinor)
        assertEquals(
            0L,
            after.ledger.commitments.first { it.commitment.id == round.id }.remainingMinor,
        )
        // A throw is money moved, never spending, so no split is written for it.
        assertTrue(after.splits.none { it.category == "Pardna" })
    }

    @Test
    fun savingAPardnaPlanAgainRebuildsOnlyItsUnthrownRounds() = runBlocking {
        val account = repo.addAccount("Christmas pardna", "PARDNA", 0, false)
        val plan =
            PardnaPlan(
                handMinor = 500_000,
                frequency = "WEEKLY",
                startDate = repo.today,
                hands = 6,
                handsHeld = 1,
                drawPositions = listOf(3),
            )
        repo.savePardnaPlan(account, "Miss Pearl", plan)
        val series = FinanceRepository.pardnaTemplateId(account)
        val round =
            repo.snapshot
                .first()
                .ledger
                .commitments
                .first { it.commitment.occurrenceKey == "$series@${repo.today}" }
                .commitment
        repo.post(
            TransactionInput(
                "throw-1",
                "TRANSFER",
                500_000,
                repo.today,
                "Pardna throw",
                "Pardna",
                "SAVINGS",
                cash,
                account,
                commitmentId = round.id,
            )
        )
        // A bigger hand, and one more round: the throw already made keeps its payment.
        repo.savePardnaPlan(account, "Miss Pearl", plan.copy(handMinor = 600_000, hands = 7))
        val after = repo.snapshot.first()
        val rounds =
            after.ledger.commitments.filter { it.commitment.occurrenceKey.startsWith("$series@") }
        assertEquals(500_000L, rounds.single { it.commitment.id == round.id }.fulfilledMinor)
        assertEquals(7, rounds.size)
        assertEquals(600_000L, after.templates.single { it.id == series }.amountMinor)
    }

    @Test
    fun deletingAPardnaTakesItsThrowsWithIt() = runBlocking {
        val account = repo.addAccount("Christmas pardna", "PARDNA", 0, false)
        repo.savePardnaPlan(
            account,
            "Miss Pearl",
            PardnaPlan(500_000, "WEEKLY", repo.today, 6, 1, listOf(3)),
        )
        val series = FinanceRepository.pardnaTemplateId(account)
        assertTrue(repo.snapshot.first().templates.any { it.id == series })
        repo.deleteAccount(account)
        val after = repo.snapshot.first()
        assertTrue(after.templates.none { it.id == series })
        assertTrue(
            after.ledger.commitments.none { it.commitment.occurrenceKey.startsWith("$series@") }
        )
        assertTrue(after.accountTypes.pardnas.none { it.accountId == account })
    }
}

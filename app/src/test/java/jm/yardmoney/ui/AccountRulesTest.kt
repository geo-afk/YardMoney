package jm.yardmoney.ui

import java.time.LocalDate
import java.time.YearMonth
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

class AccountRulesTest {
    private val today = LocalDate.of(2026, 10, 10)

    private fun tx(id: String, kind: String, amount: Long, date: String = "2026-10-05") =
        MoneyTransaction(id, id, kind, amount, date, id, "Other", "NEEDS")

    private fun snapshot(
        accounts: List<AccountBalance>,
        transactions: List<MoneyTransaction> = emptyList(),
        entries: List<AccountEntry> = emptyList(),
        incomeAccountId: String? = null,
        types: AccountTypeState = AccountTypeState(),
        commitments: List<CommitmentBalance> = emptyList(),
        templates: List<BillTemplate> = emptyList(),
        settlements: List<Settlement> = emptyList(),
    ) =
        FinanceSnapshot(
            LedgerState(
                Profile(
                    name = "Test",
                    typicalNetMinor = 0,
                    frequency = "MONTHLY",
                    nextPayday = "2026-10-30",
                    anchorDay = 30,
                    secondDay = 15,
                    needsBp = 5000,
                    wantsBp = 3000,
                    savingsBp = 2000,
                    periodStart = "2026-10-01",
                    budgetIncomeMinor = 0,
                    incomeAccountId = incomeAccountId,
                ),
                accounts,
                transactions,
                commitments,
                emptyList(),
            ),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
            entries,
            templates = templates,
            accountTypes = types,
            settlements = settlements,
        )

    private val bank = Account("bank", "Bank", "CURRENT", 0, true, budgetSplit = true)
    private val cash = Account("cash", "Cash", "CASH", 5000, true)
    private val saving = Account("saving", "Savings", "SAVINGS", 0, false)

    @Test
    fun cashPlansFromItsOverviewUnlessAskedForMore() {
        assertEquals(listOf("Overview"), planTabs("CASH", receivesPay = false, cashRecurring = false))
        assertEquals(
            listOf("Overview", "Income", "Recurring"),
            planTabs("CASH", receivesPay = true, cashRecurring = true),
        )
        assertEquals(listOf("Overview", "Recurring"), planTabs("CASH", false, true))
        // Bank accounts and All accounts keep every tab, whatever the cash setting says.
        assertEquals(listOf("Overview", "Income", "Recurring"), planTabs("CURRENT", false, false))
        assertEquals(listOf("Overview", "Income", "Recurring"), planTabs(null, false, false))
        val data = snapshot(listOf(AccountBalance(cash, 0)), incomeAccountId = "cash")
        assertEquals(listOf("Overview", "Income"), planTabs(data, "cash", cashRecurring = false))
    }

    @Test
    fun aStatementOpensWithEverythingBeforeTheMonthAndRunsTheBalance() {
        val rows =
            listOf(
                tx("old", "EXPENSE", 1000, "2026-09-20"),
                tx("lunch", "EXPENSE", 700, "2026-10-03"),
                tx("topup", "TRANSFER", 2000, "2026-10-04"),
                tx("later", "EXPENSE", 100, "2026-11-01"),
            )
        val entries =
            listOf(
                AccountEntry("1", "old", "cash", -1000),
                AccountEntry("2", "lunch", "cash", -700),
                AccountEntry("3", "topup", "bank", -2000),
                AccountEntry("4", "topup", "cash", 2000),
                AccountEntry("5", "later", "cash", -100),
            )
        val row = AccountBalance(cash, 5200)
        val data = snapshot(listOf(AccountBalance(bank, 0), row), rows, entries)
        val statement = accountStatement(data, row, YearMonth.of(2026, 10))
        // Opening figure 5,000.00 less September's 10.00.
        assertEquals(4000, statement.openingMinor)
        assertEquals(listOf("lunch", "topup"), statement.lines.map { it.tx.id })
        assertEquals(listOf(3300L, 5300L), statement.lines.map { it.balanceMinor })
        assertEquals(5300, statement.closingMinor)
        assertEquals(2000, statement.inMinor)
        assertEquals(700, statement.outMinor)
        val csv = statementCsv("Cash", statement)
        assertTrue(csv.contains("\"OPENING\",\"Opening balance\""))
        assertTrue(csv.lines().any { it.contains("lunch") && it.contains("-7.00") && it.contains("33.00") })
        assertTrue(csv.contains("\"CLOSING\""))
        assertTrue(csv.endsWith("\r\n"))
    }

    @Test
    fun aStatementCellThatLooksLikeAFormulaIsDefused() {
        val row = AccountBalance(cash, 0)
        val data =
            snapshot(
                listOf(row),
                listOf(tx("=SUM(A1)", "EXPENSE", 100)),
                listOf(AccountEntry("1", "=SUM(A1)", "cash", -100)),
            )
        val csv = statementCsv("Cash", accountStatement(data, row, YearMonth.of(2026, 10)))
        assertFalse(csv.contains(",\"=SUM"))
    }

    private val pardnaAccount = Account("pardna", "Pardna", "PARDNA", 0, false)

    private fun pardnaPlan(draw: String = "2") =
        PardnaAccount(
            "pardna",
            "Miss Joy",
            100_000,
            "WEEKLY",
            1,
            "2026-09-01",
            4,
            1,
            draw,
            false,
            "",
        )

    @Test
    fun aHandThatCameRoundWaitsUntilItIsMovedOut() {
        val types = AccountTypeState(pardnas = listOf(pardnaPlan()))
        // Four weekly rounds from 1 September; the hand comes on round 2, 8 September.
        val holding = AccountBalance(pardnaAccount, 400_000)
        val waiting = pardnaPayout(snapshot(listOf(holding), types = types), holding, today)!!
        assertEquals(1, waiting.handsWaiting)
        assertEquals(400_000, waiting.amountMinor)
        assertTrue(waiting.finished)
        // Before the hand's round, there is nothing to prompt about.
        assertNull(pardnaPayout(snapshot(listOf(holding), types = types), holding, LocalDate.of(2026, 9, 3)))
    }

    /** The pardna on 10 September: hand due on the 8th, two rounds still to go, money still in it. */
    private fun midCycle(vararg outMinor: Long, types: AccountTypeState): Pair<FinanceSnapshot, AccountBalance> {
        val held = AccountBalance(pardnaAccount, 150_000)
        val rows = outMinor.mapIndexed { i, amount -> tx("out$i", "TRANSFER", amount, "2026-09-09") }
        val entries =
            outMinor.flatMapIndexed { i, amount ->
                listOf(
                    AccountEntry("p$i", "out$i", "pardna", -amount),
                    AccountEntry("c$i", "out$i", "cash", amount),
                )
            }
        return snapshot(listOf(held, AccountBalance(cash, 0)), rows, entries, types = types) to held
    }

    @Test
    fun handsMovedOutAreCountedByTheMoneyThatLeft() {
        val types = AccountTypeState(pardnas = listOf(pardnaPlan()))
        val tenth = LocalDate.of(2026, 9, 10)
        // Nothing moved yet: the hand is waiting, and the cycle is not over.
        val (none, row) = midCycle(types = types)
        val waiting = pardnaPayout(none, row, tenth)!!
        assertEquals(1, waiting.handsWaiting)
        assertFalse(waiting.finished)
        // The whole hand moved out: nothing more to ask about, with money still in the pardna.
        val (moved, movedRow) = midCycle(400_000, types = types)
        assertNull(pardnaPayout(moved, movedRow, tenth))
        // A part payment, or an unrelated small transfer, does not count as the hand.
        val (part, partRow) = midCycle(100_000, types = types)
        assertEquals(1, pardnaPayout(part, partRow, tenth)!!.handsWaiting)
        // Two part payments that add up to the hand do.
        val (both, bothRow) = midCycle(150_000, 250_000, types = types)
        assertNull(pardnaPayout(both, bothRow, tenth))
    }

    @Test
    fun oneTransferForTwoHandsCountsAsBoth() {
        val types = AccountTypeState(pardnas = listOf(pardnaPlan("1,2").copy(handsHeld = 2)))
        val tenth = LocalDate.of(2026, 9, 10)
        val (none, row) = midCycle(types = types)
        assertEquals(2, pardnaPayout(none, row, tenth)!!.handsWaiting)
        val (one, oneRow) = midCycle(400_000, types = types)
        assertEquals(1, pardnaPayout(one, oneRow, tenth)!!.handsWaiting)
        val (two, twoRow) = midCycle(800_000, types = types)
        assertNull(pardnaPayout(two, twoRow, tenth))
    }

    @Test
    fun aFinishedPardnaWithMoneyLeftOffersAllOfIt() {
        val types = AccountTypeState(pardnas = listOf(pardnaPlan()))
        val left =
            snapshot(
                listOf(AccountBalance(pardnaAccount, 50_000)),
                listOf(tx("hand", "TRANSFER", 400_000)),
                listOf(AccountEntry("1", "hand", "pardna", -400_000), AccountEntry("2", "hand", "cash", 400_000)),
                types = types,
            )
        val payout = pardnaPayout(left, AccountBalance(pardnaAccount, 50_000), today)!!
        assertEquals(0, payout.handsWaiting)
        assertEquals(50_000, payout.amountMinor)
    }

    @Test
    fun payoutsGoToCashFirstAndNeverToAnotherPardna() {
        val other = Account("other", "Other pardna", "PARDNA", 0, false)
        val data =
            snapshot(
                listOf(bank, cash, pardnaAccount, other, saving).map { AccountBalance(it, 0) }
            )
        assertEquals(listOf("cash", "bank", "saving"), payoutDestinations(data, "pardna").map { it.account.id })
    }

    @Test
    fun linkedSavingsAddsEachBankAccountsUnmovedShare() {
        val second = Account("second", "Second bank", "CURRENT", 0, true, budgetSplit = true)
        val offBudget = Account("wallet", "Wallet", "WALLET", 0, true)
        val rows =
            listOf(
                tx("pay", "INCOME", 100_000),
                tx("side", "INCOME", 50_000),
                tx("gift", "INCOME", 30_000),
                tx("save", "TRANSFER", 5_000),
                tx("lastMonth", "INCOME", 90_000, "2026-09-25"),
            )
        val entries =
            listOf(
                AccountEntry("1", "pay", "bank", 100_000),
                AccountEntry("2", "side", "second", 50_000),
                AccountEntry("3", "gift", "wallet", 30_000),
                AccountEntry("4", "save", "bank", -5_000),
                AccountEntry("5", "save", "saving", 5_000),
                AccountEntry("6", "lastMonth", "bank", 90_000),
            )
        val savings = AccountBalance(saving, 25_000)
        val data =
            snapshot(
                listOf(AccountBalance(bank, 0), AccountBalance(second, 0), AccountBalance(offBudget, 0), savings),
                rows,
                entries,
            )
        val linked = linkedSavings(data, savings, today)
        assertEquals(listOf("bank", "second"), linked.rows.map { it.account.account.id })
        // 20% of this period's pay in each: 200.00 less the 50.00 moved, and 100.00.
        assertEquals(listOf(20_000L, 10_000L), linked.rows.map { it.shareMinor })
        assertEquals(listOf(5_000L, 0L), linked.rows.map { it.movedMinor })
        assertEquals(listOf(15_000L, 10_000L), linked.rows.map { it.waitingMinor })
        assertEquals(50_000, linked.totalMinor)
    }

    @Test
    fun payingABillFromCashOpensTheNextOneDueOrABillsExpense() {
        val bill =
            CommitmentBalance(Commitment("light", "light", "Light", "BILL", 8000, "2026-10-20", accountId = "cash"), 0)
        val sooner =
            CommitmentBalance(Commitment("water", "water", "Water", "BILL", 3000, "2026-10-12", accountId = "cash"), 0)
        val paid =
            CommitmentBalance(Commitment("paid", "paid", "Paid", "BILL", 3000, "2026-10-11", accountId = "cash"), 3000)
        val elsewhere =
            CommitmentBalance(Commitment("rent", "rent", "Rent", "BILL", 3000, "2026-10-01", accountId = "bank"), 0)
        val data =
            snapshot(listOf(AccountBalance(cash, 0)), commitments = listOf(bill, sooner, paid, elsewhere))
        assertEquals("pay:water", payBillRoute(data, "cash"))
        assertEquals("record:EXPENSE:Bills", payBillRoute(snapshot(listOf(AccountBalance(cash, 0))), "cash"))
    }

    @Test
    fun cashOffersIncomeOnlyWhenPayLandsThere() {
        val accounts = listOf(AccountBalance(bank, 0), AccountBalance(cash, 0))
        val plain = recordChoices(snapshot(accounts), "cash", today).map { it.label }
        assertFalse("Income" in plain)
        assertTrue(plain.containsAll(listOf("Expense", "Pay a bill", "Add cash", "Move money", "Refund", "Fix balance")))
        assertFalse("Bank statement" in plain)
        val paid = recordChoices(snapshot(accounts, incomeAccountId = "cash"), "cash", today).map { it.label }
        assertTrue("Income" in paid)
        assertEquals("addCash", recordChoices(snapshot(accounts), "cash", today).first { it.label == "Add cash" }.route)
    }

    @Test
    fun aPardnaRecordsOnlyItsThrowsAndItsHand() {
        val labels =
            recordChoices(snapshot(listOf(AccountBalance(pardnaAccount, 0))), "pardna", today).map { it.label }
        // No plan yet, so no hand is due: a throw is all there is to record.
        assertEquals(listOf("Throw"), labels)
        val planned =
            snapshot(listOf(AccountBalance(pardnaAccount, 0)), types = AccountTypeState(pardnas = listOf(pardnaPlan())))
        assertEquals(listOf("Throw", "Draw my hand"), recordChoices(planned, "pardna", today).map { it.label })
    }

    @Test
    fun cardInterestStartsInItsOwnCategory() {
        val card = Account("card", "Card", "CREDIT_CARD", 0, false)
        val choices = recordChoices(snapshot(listOf(AccountBalance(card, 0))), "card", today)
        assertEquals("record:EXPENSE:Interest and fees", choices.first { it.label == "Interest or fee" }.route)
    }

    @Test
    fun aPremiumPaidFromTheBankShowsOnItsPolicy() {
        val policy = Account("policy", "Life cover", "INSURANCE", 0, false)
        val template =
            BillTemplate("tpl", "Premium", "BILL", 5000, "2026-10-01", "MONTHLY", 1, accountId = "policy")
        val due = CommitmentBalance(Commitment("due", "tpl@2026-10-01", "Premium", "BILL", 5000, "2026-10-01"), 5000)
        val data =
            snapshot(
                listOf(AccountBalance(bank, 0), AccountBalance(policy, 0)),
                listOf(tx("premium", "EXPENSE", 5000), tx("groceries", "EXPENSE", 900)),
                listOf(AccountEntry("1", "premium", "bank", -5000), AccountEntry("2", "groceries", "bank", -900)),
                commitments = listOf(due),
                templates = listOf(template),
                settlements = listOf(Settlement("s", "due", "premium", 5000)),
            )
        assertEquals(setOf("premium"), policyPayments(data, "policy"))
        assertEquals(listOf("premium"), scopedFinance(data, "policy").ledger.transactions.map { it.id })
        // A bank account gains nothing it didn't pay itself.
        assertEquals(emptySet<String>(), policyPayments(data, "bank"))
        assertEquals(2, scopedFinance(data, "bank").ledger.transactions.size)
    }

    @Test
    fun onlyPoliciesThatBuildValueCallTheBalanceCashValue() {
        val policy = Account("policy", "Cover", "INSURANCE", 0, false)
        fun withPolicy(type: String) =
            snapshot(
                listOf(AccountBalance(policy, 0)),
                types =
                    AccountTypeState(
                        policies =
                            listOf(
                                InsurancePolicy("p", "policy", "Insurer", "P-1", type, 1000, "MONTHLY", 1)
                            )
                    ),
            )
        assertEquals("Cover", accountBalanceLabel(policy, withPolicy("MOTOR")))
        assertEquals("Cash value", accountBalanceLabel(policy, withPolicy("WHOLE_LIFE")))
        // No policy yet: nothing is known to build cash value, so it is cover.
        assertEquals("Cover", accountBalanceLabel(policy, snapshot(listOf(AccountBalance(policy, 0)))))
        // Other kinds keep their own label.
        assertEquals("Owed on the card", accountBalanceLabel(Account("c", "Card", "CREDIT_CARD", 0, false), withPolicy("MOTOR")))
    }

    @Test
    fun cashAndEveryKindButBankAccountsHaveTheirOwnHome() {
        assertFalse(hasAccountHome("CURRENT"))
        assertFalse(hasAccountHome("WALLET"))
        assertTrue(hasAccountHome("CASH"))
        assertTrue(hasAccountHome("SAVINGS"))
        assertEquals(
            listOf("Home", "Goals", "Insights", "More"),
            accountExperience("SAVINGS").tabs.map { it.destination },
        )
        assertEquals(
            listOf("Home", "Throws", "Hands", "More"),
            accountExperience("PARDNA").tabs.map { it.label },
        )
    }
}

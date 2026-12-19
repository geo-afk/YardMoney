package jm.yardmoney.ui

import java.time.LocalDate
import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

class ActivityTabsTest {
    private val today = LocalDate.of(2026, 10, 10)

    private fun tx(id: String, kind: String, amount: Long = 1000) =
        MoneyTransaction(id, id, kind, amount, "2026-10-05", id, "Other", "NEEDS")

    private fun snapshot(
        accounts: List<Account>,
        transactions: List<MoneyTransaction>,
        entries: List<AccountEntry>,
        incomeAccountId: String? = null,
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
                accounts.map { AccountBalance(it, 0) },
                transactions,
                emptyList(),
                emptyList(),
            ),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
            entries,
        )

    private val bank = Account("bank", "Bank", "CURRENT", 0, true, budgetSplit = true)
    private val cash = Account("cash", "Cash", "CASH", 0, true)
    private val saving = Account("saving", "Savings", "SAVINGS", 0, false)

    @Test
    fun everyAccountTypeOpensOnATabThatFitsIt() {
        assertEquals(recordKinds.keys.toList(), activityTabs(null).map { it.key })
        assertEquals(recordKinds.keys.toList(), activityTabs("CURRENT").map { it.key })
        assertEquals("DEPOSIT", activityTabs("SAVINGS").first().key)
        assertEquals("Throws", activityTabs("PARDNA").first().label)
        assertEquals("Repayments", activityTabs("LOAN").first().label)
        assertEquals("Coupons", activityTabs("BOND").first().label)
        // An emergency fund only fills and is drawn on; interest shows once some is recorded.
        assertEquals(
            listOf("Top-ups", "Emergencies used"),
            activityTabs("EMERGENCY").map { it.label },
        )
        assertEquals(
            listOf("Top-ups", "Emergencies used", "Interest"),
            activityTabs("EMERGENCY", hasInterest = true).map { it.label },
        )
        // A pardna takes throws and pays out a hand, nothing else.
        assertEquals(listOf("Throws", "Payout"), activityTabs("PARDNA").map { it.label })
        assertEquals(
            listOf("Coupons", "Bought", "Matured or sold"),
            activityTabs("BOND").map { it.label },
        )
        assertEquals("Value updates", activityTabs("INVESTMENT").last().label)
        assertEquals(listOf("Premiums", "Claims"), activityTabs("INSURANCE").map { it.label })
        assertEquals(
            listOf("Premiums", "Claims", "Adjustments"),
            activityTabs("INSURANCE", cashValue = true).map { it.label },
        )
        FinanceRepository.ACCOUNT_KINDS.forEach { kind ->
            val tabs = activityTabs(kind)
            assertTrue(kind, tabs.isNotEmpty())
            assertEquals(kind, tabs.size, tabs.map { it.key }.distinct().size)
        }
    }

    @Test
    fun cashCallsItsIncomeAddCashUnlessPayLandsThere() {
        assertEquals(
            listOf("Expenses", "Transfers", "Deposits", "Add cash", "Refunds", "Adjustments"),
            activityTabs("CASH").map { it.label },
        )
        val paid = listOf("Expenses", "Transfers", "Deposits", "Income", "Refunds", "Adjustments")
        assertEquals(paid, activityTabs("CASH", receivesPay = true).map { it.label })
        val data = snapshot(listOf(cash), emptyList(), emptyList(), incomeAccountId = "cash")
        assertEquals(paid, activityTabs(data, "cash").map { it.label })
        // All accounts keeps the five record kinds, even with only one account.
        assertEquals(recordKinds.values.toList(), activityTabs(data, null).map { it.label })
    }

    @Test
    fun depositsAndWithdrawalsFollowWhichWayTheMoneyMoved() {
        val rows =
            listOf(tx("in", "TRANSFER"), tx("out", "TRANSFER", 400), tx("interest", "INCOME", 50))
        val entries =
            listOf(
                AccountEntry("a", "in", "bank", -1000),
                AccountEntry("b", "in", "saving", 1000),
                AccountEntry("c", "out", "saving", -400),
                AccountEntry("d", "out", "bank", 400),
                AccountEntry("e", "interest", "saving", 50),
            )
        val all = snapshot(listOf(bank, saving), rows, entries)
        val savings = scopedFinance(all, "saving")
        val from = today.minusDays(30)
        assertEquals(listOf("in"), activityTabRecords(savings, "DEPOSIT", from, today, "saving").map { it.id })
        assertEquals(
            listOf("out"),
            activityTabRecords(savings, "WITHDRAWAL", from, today, "saving").map { it.id },
        )
        assertEquals(
            listOf("interest"),
            activityTabRecords(savings, "INCOME", from, today, "saving").map { it.id },
        )
        // From the bank's side the same transfers run the other way.
        val bankView = scopedFinance(all, "bank")
        assertEquals(listOf("out"), activityTabRecords(bankView, "DEPOSIT", from, today, "bank").map { it.id })
        assertEquals(3, activityTabRecords(savings, "ALL", from, today, "saving").size)
        // A mixed tab signs each row by which way the money moved on the account in view.
        val mixed = ActivityTab("ALL", "Activity")
        assertEquals("+", activityRowSign(mixed, rows[0], "saving", entries))
        assertEquals("−", activityRowSign(mixed, rows[1], "saving", entries))
        assertEquals("−", activityRowSign(ActivityTab("EXPENSE", "Expenses", "−"), rows[0], "saving", entries))
    }
}

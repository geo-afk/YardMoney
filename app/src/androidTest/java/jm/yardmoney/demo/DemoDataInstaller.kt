package jm.yardmoney.demo

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import androidx.room.withTransaction
import jm.yardmoney.YardMoneyApplication
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Explicit development installer, never discovered as a regular test or shipped in the app. */
class DemoDataInstaller : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        super.onStart()
        Thread {
            val result = Bundle()
            try {
                check(targetContext.packageName == "jm.yardmoney.demo") {
                    "Dummy records may only be installed into the separate demo application."
                }
                val app = targetContext.applicationContext as YardMoneyApplication
                runBlocking {
                    app.database.withTransaction {
                        // Never overwrite an existing demo profile or duplicate its records on
                        // retry.
                        if (app.repository.dao.getProfile() == null) seed(app.repository)
                    }
                    val data = app.repository.snapshot.first()
                    check(data.ledger.transactions.size >= 400) {
                        "Expected at least 400 demo transactions; found ${data.ledger.transactions.size}."
                    }
                    // Additional manual demo receipts are preserved on repeat installs.
                    check(data.receipt.receipts.size >= 18) {
                        "Expected at least 18 demo receipts; found ${data.receipt.receipts.size}."
                    }
                    // The point of this fixture is that nothing is left unrepresented, so it says
                    // so rather than quietly installing a demo with a gap in it.
                    val kinds = data.ledger.accounts.map { it.account.kind }.toSet()
                    check(kinds == FinanceRepository.ACCOUNT_KINDS.toSet()) {
                        "Missing demo accounts for: " +
                            (FinanceRepository.ACCOUNT_KINDS.toSet() - kinds).joinToString()
                    }
                    val holdingKinds = data.accountTypes.holdings.map { it.kind }.toSet()
                    check(holdingKinds == HoldingKinds.all.toSet()) {
                        "Missing demo holdings for: " +
                            (HoldingKinds.all.toSet() - holdingKinds).joinToString()
                    }
                    val policyTypes = data.accountTypes.policies.map { it.policyType }.toSet()
                    check(policyTypes == PolicyTypes.all.toSet()) {
                        "Missing demo policies for: " +
                            (PolicyTypes.all.toSet() - policyTypes).joinToString()
                    }
                    val goalKinds = data.ledger.goals.map { it.goal.kind }.toSet()
                    check(goalKinds == FinanceRepository.GOAL_KINDS.toSet()) {
                        "Missing demo goals for: " +
                            (FinanceRepository.GOAL_KINDS.toSet() - goalKinds).joinToString()
                    }
                    check(data.accountTypes.goalItems.isNotEmpty()) {
                        "Expected a purchase goal with items."
                    }
                    check(
                        data.accountTypes.credit.isNotEmpty() &&
                            data.accountTypes.loans.isNotEmpty() &&
                            data.accountTypes.pardnas.isNotEmpty()
                    ) {
                        "Expected card, loan and pardna terms."
                    }
                    check(
                        data.templates.any { it.variableAmount && it.liabilityAccountId != null }
                    ) {
                        "Expected a recurring payment that varies and pays a liability down."
                    }
                    result.putString(
                        "summary",
                        "Loaded " +
                            data.ledger.transactions.size +
                            " transactions, " +
                            data.ledger.accounts.size +
                            " accounts, " +
                            data.ledger.commitments.size +
                            " scheduled reservations, " +
                            data.ledger.goals.size +
                            " goals, " +
                            data.receipt.receipts.size +
                            " receipts, " +
                            data.shopping.items.size +
                            " shopping items, " +
                            data.accountTypes.holdings.size +
                            " holdings and " +
                            data.accountTypes.policies.size +
                            " policies, covering every account kind, holding kind, policy type " +
                            "and goal kind.",
                    )
                }
                finish(Activity.RESULT_OK, result)
            } catch (error: Throwable) {
                result.putString("error", error.toString())
                finish(Activity.RESULT_CANCELED, result)
            }
        }
            .start()
    }

    private suspend fun seed(repo: FinanceRepository) {
        val today = repo.today
        repo.onboard(
            Profile(
                name = "Demo household",
                typicalNetMinor = 12000000,
                frequency = "MONTHLY",
                nextPayday = today.plusDays(14).toString(),
                anchorDay = 15,
                secondDay = 28,
                needsBp = 5000,
                wantsBp = 3000,
                savingsBp = 2000,
                periodStart = today.minusDays(13).toString(),
                budgetIncomeMinor = 0,
            ),
            2500000,
        )
        repo.addAccount("Demo current account", "CURRENT", 5000000, true)
        repo.addAccount("Demo savings", "SAVINGS", 8000000, false)
        repo.addAccount("Demo mobile wallet", "WALLET", 1000000, true)
        val accounts = repo.dao.readAccounts().map { it.account }
        val cash = accounts.first { it.kind == "CASH" }.id
        val bank = accounts.first { it.kind == "CURRENT" }.id
        val savings = accounts.first { it.kind == "SAVINGS" }.id
        val wallet = accounts.first { it.kind == "WALLET" }.id
        repo.addGoal("Demo emergency fund", 30000000, 8000000)
        repo.addGoal("Demo holiday", 15000000, 2500000)
        repo.addGoal("Demo new laptop", 18000000, 6000000)
        val goal = repo.dao.readGoals().first { it.goal.name == "Demo emergency fund" }.goal.id
        val needs = listOf("Groceries", "Transport", "Utilities", "Health", "Household")
        val wants = listOf("Dining", "Entertainment", "Clothing", "Hobbies", "Coffee")
        for (month in 0 until 6) {
            val date = today.minusDays(month * 30L)
            repo.post(
                TransactionInput(
                    "demo-salary-$month",
                    "INCOME",
                    12000000,
                    date,
                    "Demo monthly salary",
                    "Salary",
                    "NEEDS",
                    bank,
                )
            )
            repo.post(
                TransactionInput(
                    "demo-gig-$month",
                    "INCOME",
                    1800000 + month * 10000L,
                    date,
                    "Demo freelance work",
                    "Freelance",
                    "NEEDS",
                    bank,
                )
            )
        }
        for (month in 0 until 6) {
            val date = today.minusDays(month * 30L)
            repo.post(
                TransactionInput(
                    "demo-cash-fund-$month",
                    "TRANSFER",
                    3500000,
                    date,
                    "Demo cash withdrawal",
                    "Transfer",
                    "NEEDS",
                    bank,
                    toAccountId = cash,
                )
            )
            repo.post(
                TransactionInput(
                    "demo-wallet-fund-$month",
                    "TRANSFER",
                    2000000,
                    date,
                    "Demo wallet top-up",
                    "Transfer",
                    "NEEDS",
                    bank,
                    toAccountId = wallet,
                )
            )
        }
        for (day in 179 downTo 0) {
            val date = today.minusDays(day.toLong())
            val amount = 45000L + day % 9 * 12500L
            val expense =
                repo.post(
                    TransactionInput(
                        "demo-needs-$day",
                        "EXPENSE",
                        amount,
                        date,
                        "Demo " + needs[day % needs.size] + " purchase",
                        needs[day % needs.size],
                        "NEEDS",
                        cash,
                    )
                )
            repo.post(
                TransactionInput(
                    "demo-wants-$day",
                    "EXPENSE",
                    22000L + day % 7 * 9000L,
                    date,
                    "Demo " + wants[day % wants.size],
                    wants[day % wants.size],
                    "WANTS",
                    wallet,
                )
            )
            if (day % 15 == 0)
                repo.post(
                    TransactionInput(
                        "demo-refund-$day",
                        "REFUND",
                        amount / 3,
                        date,
                        "Demo partial refund",
                        needs[day % needs.size],
                        "NEEDS",
                        cash,
                        refundOfId = expense,
                    )
                )
            if (day % 14 == 0)
                repo.post(
                    TransactionInput(
                        "demo-save-$day",
                        "TRANSFER",
                        450000,
                        date,
                        "Demo emergency savings deposit",
                        "Savings",
                        "SAVINGS",
                        bank,
                        toAccountId = savings,
                        goalId = goal,
                    )
                )
            if (day % 30 == 0)
                repo.post(
                    TransactionInput(
                        "demo-adjust-$day",
                        "ADJUSTMENT",
                        if (day % 60 == 0) 12500 else -7500,
                        date,
                        "Demo balance reconciliation",
                        "Adjustment",
                        "NEEDS",
                        cash,
                    )
                )
        }
        val bills =
            listOf(
                "Demo rent" to 3800000L,
                "Demo electricity" to 850000L,
                "Demo internet" to 650000L,
                "Demo water" to 280000L,
            )
        bills.forEachIndexed { index, bill ->
            repo.addCommitment(
                bill.first,
                "BILL",
                bill.second,
                today.plusDays(index * 3L + 2),
                frequency = "MONTHLY",
                submissionKey = "demo-bill-$index",
            )
        }
        repo.addCommitment(
            "Demo overdue phone bill",
            "BILL",
            320000,
            today.minusDays(2),
            submissionKey = "demo-overdue",
        )
        repo.addCommitment(
            "Demo school supplies",
            "RESERVE",
            750000,
            today.plusDays(7),
            submissionKey = "demo-school",
        )
        repo.addCommitment(
            "Demo loan payment",
            "DEBT",
            1200000,
            today.plusDays(9),
            submissionKey = "demo-debt",
        )
        repo.addCommitment(
            "Demo next savings deposit",
            "SAVINGS",
            600000,
            today.plusDays(10),
            goalId = goal,
            submissionKey = "demo-reserve-savings",
        )
        repo.post(
            TransactionInput(
                "demo-partial-bill",
                "EXPENSE",
                100000,
                today,
                "Demo partial phone payment",
                "Utilities",
                "NEEDS",
                bank,
                commitmentId = "demo-overdue",
            )
        )
        needs.forEach { repo.setCategoryLimit(it, "NEEDS", 1500000) }
        wants.forEach { repo.setCategoryLimit(it, "WANTS", 650000) }
        for (index in 0 until 18) {
            val date = today.minusDays(index * 9L)
            val raw = "FICTIONAL DEMO RECEIPT $index\nRice, milk and bread"
            val draft = repo.saveDraft(raw, null, "demo-receipt-$index")
            val rice = 98000L + index * 1000
            val milk = 52000L + index * 500
            val bread = 39000L + index * 300
            repo.confirmReceipt(
                ConfirmedReceipt(
                    draft,
                    "Demo Market " + (index % 3 + 1),
                    "Demo branch",
                    "Kingston",
                    date,
                    rice + milk + bread,
                    0,
                    listOf(
                        ConfirmedItem("Rice", "Demo rice", "1", rice, "1", "kg", true),
                        ConfirmedItem("Milk", "Demo milk", "1", milk, "1", "l", true),
                        ConfirmedItem("Bread", "Demo bread", "1", bread, "500", "g", true),
                    ),
                    cash,
                    "demo-receipt-post-$index",
                    false,
                )
            )
        }
        for (index in 0 until 2) repo.saveDraft(
            "DEMO draft awaiting review $index",
            null,
            "demo-draft-$index",
        )
        for (name in
            listOf("Demo weekly groceries", "Demo household restock", "Demo weekend picnic")) {
            repo.createList(name)
            val list = repo.dao.readLists().first { it.name == name }
            for ((index, item) in
                listOf("Rice", "Milk", "Bread", "Eggs", "Fruit", "Soap", "Juice", "Snacks")
                    .withIndex()) {
                repo.addListItem(
                    list.id,
                    "Demo $item",
                    if (index % 3 == 0) "2" else "1",
                    null,
                    35000L + index * 10000,
                    index >= 6,
                )
            }
        }
        val items = repo.dao.readShoppingItems()
        items
            .filterIndexed { index, _ -> index % 4 == 0 }
            .forEach { repo.dao.setShoppingChecked(it.id, !it.checked, it.checked) }
        seedAccountTypes(repo, bank, cash)
    }

    /**
     * One account of every kind, with the terms that kind carries and enough activity to show it
     * working: every holding kind, every policy type, both kinds of goal, and the payment shapes
     * the ordinary flows cannot reach. Fictional throughout.
     */
    private suspend fun seedAccountTypes(repo: FinanceRepository, bank: String, cash: String) {
        val today = repo.today

        // --- Emergency fund: protected, with a target to build towards. ---
        val emergency =
            repo.addAccount("Demo emergency fund", "EMERGENCY", 4500000, false, 30000000)
        repo.post(
            TransactionInput(
                "demo-emergency-top-up",
                "TRANSFER",
                750000,
                today.minusDays(6),
                "Demo emergency top-up",
                "Savings",
                "SAVINGS",
                bank,
                emergency,
            )
        )

        // --- Credit card: owed money, with a limit, dates and a rate. ---
        val card = repo.addAccount("Demo credit card", "CREDIT_CARD", -2850000, false)
        repo.saveCreditTerms(
            card,
            "Demo Bank",
            CreditTerms(
                creditLimitMinor = 15000000,
                statementDay = 25,
                paymentDueDay = 15,
                aprBp = 4200,
                minimumBp = 500,
                minimumFloorMinor = 100000,
            ),
        )
        listOf("Demo card groceries" to 420000L, "Demo card fuel" to 310000L).forEachIndexed {
            index,
            (name, amount) ->
            repo.post(
                TransactionInput(
                    "demo-card-spend-$index",
                    "EXPENSE",
                    amount,
                    today.minusDays(index * 4L + 3),
                    name,
                    if (index == 0) "Groceries" else "Transport",
                    "NEEDS",
                    card,
                )
            )
        }
        // Paid as the two things a card payment is: its interest, and the rest off the balance.
        repo.payLoanInstalment(
            "demo-card-payment",
            bank,
            card,
            today.minusDays(5),
            interestMinor = 99750,
            principalMinor = 900250,
            description = "Demo credit card payment",
            interestCategory = "Card interest",
        )

        // --- Loan: outstanding principal, a rate, and a term. ---
        val loan = repo.addAccount("Demo car loan", "LOAN", -48000000, false)
        repo.saveLoanTerms(
            loan,
            "Demo Credit Union",
            LoanTerms(
                principalMinor = 60000000,
                annualRateBp = 1200,
                frequency = "MONTHLY",
                termPayments = 24,
                instalmentMinor = 0,
                firstPaymentDate = today.minusMonths(5).withDayOfMonth(5),
            ),
        )
        // A series whose amount changes each time and which pays the loan down.
        repo.addCommitment(
            "Demo car loan instalment",
            "DEBT",
            2824409,
            today.plusDays(5),
            frequency = "MONTHLY",
            submissionKey = "demo-loan-series",
            bucket = "NEEDS",
            category = "Loan",
            groupName = "Debt",
        )
        repo.dao.template("demo-loan-series")?.let {
            repo.dao.update(it.copy(variableAmount = true, liabilityAccountId = loan))
        }
        repo.materializeBills()
        repo.payLoanInstalment(
            "demo-loan-payment",
            bank,
            loan,
            today.minusDays(25),
            interestMinor = 490000,
            principalMinor = 2334409,
            description = "Demo car loan instalment",
        )

        // --- Pardna: a partner plan part way through its rounds. ---
        val pardna = repo.addAccount("Demo Christmas pardna", "PARDNA", 0, false)
        val plan =
            PardnaPlan(
                handMinor = 500000,
                frequency = "WEEKLY",
                startDate = today.minusWeeks(7),
                hands = 12,
                handsHeld = 2,
                drawPositions = listOf(10, 12),
                bankerTakesHand = true,
            )
        repo.savePardnaPlan(pardna, "Miss Pearl", plan, "Order agreed at the first throw.")
        // The throws whose dates have come, recorded as the transfers they are.
        val series = FinanceRepository.pardnaTemplateId(pardna)
        repo.dao
            .readCommitments()
            .filter { it.commitment.occurrenceKey.startsWith("$series@") }
            .filter { (it.commitment.dueDate ?: "") <= today.toString() }
            .forEachIndexed { index, row ->
                repo.post(
                    TransactionInput(
                        "demo-pardna-throw-$index",
                        "TRANSFER",
                        PardnaMath.throwMinor(plan),
                        java.time.LocalDate.parse(requireNotNull(row.commitment.dueDate)),
                        "Demo pardna throw",
                        "Pardna",
                        "SAVINGS",
                        bank,
                        pardna,
                        commitmentId = row.commitment.id,
                    )
                )
            }

        // --- Investment: one holding of every kind the app knows. ---
        val investment = repo.addAccount("Demo investment account", "INVESTMENT", 0, false)
        repo.post(
            TransactionInput(
                "demo-investment-contribution",
                "TRANSFER",
                9000000,
                today.minusMonths(4),
                "Demo investment contribution",
                "Savings",
                "SAVINGS",
                bank,
                investment,
            )
        )
        listOf(
                Triple(HoldingKinds.UNIT_TRUST, "Demo money market unit trust", "1250.5"),
                Triple(HoldingKinds.STOCK, "Demo listed shares", "400"),
                Triple(HoldingKinds.MONEY_MARKET, "Demo money market fund", "1"),
                Triple(HoldingKinds.REPO, "Demo repurchase agreement", "1"),
                Triple(HoldingKinds.OTHER, "Demo other holding", "1"),
            )
            .forEachIndexed { index, (kind, name, units) ->
                // A mix of gains and a loss, each dated when it was last read.
                val cost = 1500000L + index * 250000
                repo.saveHolding(
                    investment,
                    null,
                    kind,
                    name,
                    "DEMO-${index + 1}",
                    units,
                    cost,
                    if (index == 2) cost - 120000 else cost + 180000 + index * 40000,
                    today.minusDays(index * 5L + 1),
                )
            }

        // --- Bond: face value, coupons and a maturity date. ---
        val bondAccount = repo.addAccount("Demo bond holding", "BOND", 0, false)
        repo.post(
            TransactionInput(
                "demo-bond-purchase",
                "TRANSFER",
                4800000,
                today.minusMonths(9),
                "Demo bond purchase",
                "Savings",
                "SAVINGS",
                bank,
                bondAccount,
            )
        )
        val bondTerms =
            BondTerms(
                faceValueMinor = 5000000,
                purchaseMinor = 4800000,
                couponRateBp = 750,
                frequency = "QUARTERLY",
                firstCouponDate = today.minusMonths(6).withDayOfMonth(28),
                maturityDate = today.plusYears(4).withDayOfMonth(28),
            )
        repo.saveHolding(
            bondAccount,
            null,
            HoldingKinds.BOND,
            "Demo Government of Jamaica bond",
            "GOJ-DEMO-2030",
            "1",
            bondTerms.purchaseMinor,
            4950000,
            today.minusDays(3),
            bondTerms,
        )
        // A coupon that has been received is income, not a movement.
        repo.post(
            TransactionInput(
                "demo-bond-coupon",
                "INCOME",
                BondMath.couponMinor(bondTerms),
                today.minusMonths(3).withDayOfMonth(28),
                "Demo bond coupon",
                "Investment income",
                "SAVINGS",
                bondAccount,
            )
        )

        // --- Insurance: one policy of every type, and the premiums they cost. ---
        val insurance = repo.addAccount("Demo insurance policies", "INSURANCE", 1200000, false)
        PolicyTypes.all.forEachIndexed { index, type ->
            val monthly = type != PolicyTypes.MOTOR && type != PolicyTypes.HOME
            repo.savePolicy(
                insurance,
                null,
                "Demo Assurance",
                "DEMO-POL-${index + 1}",
                type,
                PolicyTerms(
                    premiumMinor = if (monthly) 180000L + index * 20000 else 6500000L,
                    frequency = if (monthly) "MONTHLY" else "YEARLY",
                    nextDueDate = today.plusDays(index * 3L + 4),
                    renewalDate = today.plusMonths(if (monthly) 11L else 1L),
                    graceDays = PolicyTypes.suggestedGraceDays(type),
                ),
                coverageMinor = 50000000L + index * 10000000,
                notes = "Fictional demo policy.",
            )
        }
        repo.addCommitment(
            "Demo life insurance premium",
            "BILL",
            180000,
            today.plusDays(4),
            frequency = "MONTHLY",
            submissionKey = "demo-premium-series",
            category = "Insurance",
            groupName = "Insurance",
        )
        repo.post(
            TransactionInput(
                "demo-premium-paid",
                "EXPENSE",
                180000,
                today.minusDays(26),
                "Demo life insurance premium",
                "Insurance",
                "NEEDS",
                bank,
            )
        )

        // --- Goals: an amount to reach, and specific things to buy. ---
        val datedGoal =
            repo.addGoal(
                "Demo fridge fund",
                9200000,
                1500000,
                kind = "PURCHASE",
                targetDate = today.plusMonths(7),
                accountId = emergency,
            )
        val priced = repo.dao.readPrices().firstOrNull()
        listOf(
                Triple("Demo fridge", 8000000L, false),
                Triple("Demo fridge stand", 1200000L, true),
            )
            .forEachIndexed { index, (name, estimate, bought) ->
                repo.saveGoalItem(
                    datedGoal,
                    null,
                    name,
                    if (index == 0) "1" else "2",
                    estimate,
                    // One item priced from a recorded receipt, so that link is visible too.
                    productKey = if (index == 1) priced?.productKey else null,
                    purchased = bought,
                )
            }
        // A goal whose money sits in the pardna, so its throws count towards it.
        val pardnaGoal =
            repo.addGoal(
                "Demo pardna payout plan",
                PardnaMath.totalDrawMinor(plan),
                0,
                kind = "GENERAL",
                targetDate = today.plusWeeks(6),
                accountId = pardna,
            )
        repo.post(
            TransactionInput(
                "demo-pardna-goal-contribution",
                "TRANSFER",
                PardnaMath.throwMinor(plan),
                today.minusDays(2),
                "Demo pardna throw towards payout",
                "Pardna",
                "SAVINGS",
                bank,
                pardna,
                goalId = pardnaGoal,
            )
        )

        // --- The payment shapes the ordinary flows cannot reach. ---
        repo.addCommitment(
            "Demo metered water bill",
            "BILL",
            280000,
            today.minusDays(9),
            submissionKey = "demo-variable-bill",
            category = "Utilities",
        )
        // More than was reserved: the reservation releases, the rest is ordinary spending.
        repo.post(
            TransactionInput(
                "demo-overpaid-bill",
                "EXPENSE",
                365000,
                today.minusDays(8),
                "Demo water bill, higher than planned",
                "Utilities",
                "NEEDS",
                bank,
                commitmentId = "demo-variable-bill",
            )
        )
        repo.addCommitment(
            "Demo cable bill",
            "BILL",
            420000,
            today.minusDays(4),
            submissionKey = "demo-settled-short",
            category = "Utilities",
        )
        // Less than was reserved, and that was the whole of it.
        repo.post(
            TransactionInput(
                "demo-underpaid-bill",
                "EXPENSE",
                310000,
                today.minusDays(3),
                "Demo cable bill, came to less",
                "Utilities",
                "NEEDS",
                bank,
                commitmentId = "demo-settled-short",
                settleRemainder = true,
            )
        )
        // Cash is used by the ordinary flows above; keep it in the account mix here too.
        repo.post(
            TransactionInput(
                "demo-cash-withdrawal",
                "TRANSFER",
                400000,
                today.minusDays(1),
                "Demo cash withdrawal",
                "Transfer",
                "NEEDS",
                bank,
                cash,
            )
        )
    }
}

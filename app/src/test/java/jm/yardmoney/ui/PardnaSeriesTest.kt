package jm.yardmoney.ui

import jm.yardmoney.data.*
import org.junit.Assert.*
import org.junit.Test

/** The link between a pardna, its throws and the account a throw pays into. */
class PardnaSeriesTest {
    private val profile =
        Profile(
            name = "Test",
            typicalNetMinor = 100000,
            frequency = "MONTHLY",
            nextPayday = "2026-12-31",
            anchorDay = 30,
            secondDay = 15,
            needsBp = 5000,
            wantsBp = 3000,
            savingsBp = 2000,
            periodStart = "2026-12-01",
            budgetIncomeMinor = 0,
        )

    private fun snapshot(
        templates: List<BillTemplate>,
        commitments: List<Commitment>,
        accounts: List<Account> =
            listOf(
                Account("cash", "Cash", "CASH", 0, true),
                Account("pardna", "Christmas pardna", "PARDNA", 0, false),
                Account("loan", "Car loan", "LOAN", 0, false),
            ),
    ) =
        FinanceSnapshot(
            LedgerState(
                profile,
                accounts.map { AccountBalance(it, 0) },
                emptyList(),
                commitments.map { CommitmentBalance(it, 0) },
                emptyList(),
            ),
            ReceiptState(emptyList(), emptyList(), emptyList()),
            ShoppingState(emptyList(), emptyList()),
            emptyList(),
            emptyList(),
            templates = templates,
        )

    private fun template(id: String, liability: String? = null) =
        BillTemplate(
            id = id,
            name = "Throw",
            kind = "SAVINGS",
            amountMinor = 500_000,
            firstDate = "2026-12-05",
            frequency = "WEEKLY",
            anchorDay = 5,
            liabilityAccountId = liability,
        )

    private fun occurrence(templateId: String, date: String) =
        Commitment(
            id = "occ-$date",
            occurrenceKey = "$templateId@$date",
            name = "Throw",
            kind = "SAVINGS",
            amountMinor = 500_000,
            dueDate = date,
        )

    @Test
    fun aPardnaSeriesIdNamesItsAccountAndReadsBackAgain() {
        val id = FinanceRepository.pardnaTemplateId("pardna")
        assertEquals("pardna:pardna", id)
        assertEquals("pardna", FinanceRepository.pardnaAccountId(id))
        // Any other series belongs to no pardna.
        assertNull(FinanceRepository.pardnaAccountId("a1b2c3"))
        assertNull(FinanceRepository.pardnaAccountId("pardna:"))
    }

    @Test
    fun aThrowPaysIntoItsPardnaAccount() {
        val id = FinanceRepository.pardnaTemplateId("pardna")
        val data = snapshot(listOf(template(id)), listOf(occurrence(id, "2026-12-05")))
        assertEquals(
            "pardna",
            paymentDestinationAccountId(data, data.ledger.commitments.single().commitment),
        )
    }

    @Test
    fun aPaymentAgainstALoanPaysDownThatLoan() {
        val data =
            snapshot(
                listOf(template("series", liability = "loan")),
                listOf(occurrence("series", "2026-12-05")),
            )
        assertEquals(
            "loan",
            paymentDestinationAccountId(data, data.ledger.commitments.single().commitment),
        )
    }

    @Test
    fun anOrdinaryBillSimplyLeavesAnAccount() {
        val data = snapshot(listOf(template("series")), listOf(occurrence("series", "2026-12-05")))
        assertNull(paymentDestinationAccountId(data, data.ledger.commitments.single().commitment))
    }

    @Test
    fun aDestinationThatNoLongerExistsIsNotOffered() {
        val id = FinanceRepository.pardnaTemplateId("gone")
        val data = snapshot(listOf(template(id)), listOf(occurrence(id, "2026-12-05")))
        assertNull(paymentDestinationAccountId(data, data.ledger.commitments.single().commitment))
    }

    @Test
    fun aOneOffReservationHasNoSeriesAndSoNoPlannedDestination() {
        val loose = Commitment("loose", "loose", "Rent", "BILL", 500_000, "2026-12-05")
        val data = snapshot(emptyList(), listOf(loose))
        assertNull(paymentDestinationAccountId(data, loose))
    }
}

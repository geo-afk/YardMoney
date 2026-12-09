package jm.yardmoney.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import jm.yardmoney.core.Money
import jm.yardmoney.data.FinanceSnapshot

@Composable
internal fun SearchPage(data: FinanceSnapshot, open: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Page {
        Field("Merchant, category, product or description", query) { query = it }
        val transactions =
            data.ledger.transactions.filter {
                (it.description + " " + it.category + " " + it.date + " " + readableDate(it.date))
                    .contains(query.trim(), true)
            }
        SectionHeading(if (query.isBlank()) "Recent records" else "Matching records")
        transactions.take(30).forEach {
            Record(
                it.description.ifBlank { it.category },
                readableDate(it.date) + " · " + it.kind.lowercase(),
                Money.format(it.amountMinor),
            ) {
                open("editTx:" + it.id)
            }
        }
        if (query.isNotBlank()) {
            val receipts =
                data.receipt.receipts.filter {
                    (it.merchant + " " + it.branch + " " + it.rawText).contains(query.trim(), true)
                }
            val prices =
                data.receipt.prices.filter {
                    (it.name + " " + it.merchant + " " + it.branch).contains(query.trim(), true)
                }
            if (receipts.isNotEmpty()) SectionHeading("Receipts")
            receipts.take(20).forEach {
                Record(
                    it.merchant,
                    it.branch + " · " + readableDate(it.date),
                    Money.format(it.totalMinor),
                ) {
                    open("receipt:" + it.id)
                }
            }
            if (prices.isNotEmpty()) SectionHeading("Products")
            prices.take(20).forEach {
                Record(
                    it.name,
                    it.merchant + " · " + it.branch + " · " + readableDate(it.date),
                    Money.format(it.packPriceMinor),
                )
            }
            if (transactions.isEmpty() && receipts.isEmpty() && prices.isEmpty())
                Text("No matching records")
        }
    }
}

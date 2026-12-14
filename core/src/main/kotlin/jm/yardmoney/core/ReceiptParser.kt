package jm.yardmoney.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class SuggestedLine(
    val raw: String,
    val name: String,
    val quantity: String,
    val totalMinor: Long?,
    val needsReview: Boolean = true,
    val unitPriceMinor: Long? = null,
    val confidence: String = "Check against photo",
    val quantitySpecified: Boolean = false,
)

data class ReceiptSuggestion(
    val merchant: String,
    val date: LocalDate?,
    val totalMinor: Long?,
    val lines: List<SuggestedLine>,
    val warnings: List<String>,
    val location: String = "",
    val time: String = "",
    val subtotalMinor: Long? = null,
    val taxMinor: Long? = null,
    val discountMinor: Long? = null,
    val paymentMethod: String = "",
    val receiptNumber: String = "",
    val transactionNumber: String = "",
) {
    val adjustmentMinor: Long
        get() = Math.subtractExact(taxMinor ?: 0, discountMinor ?: 0)
}

/** Layout-tolerant suggestions. Uncertain OCR never bypasses the review/ledger invariants. */
object ReceiptParser {
    /**
     * Where the recognizer keeps each row's own cells, so the parser can read a price from the
     * column it sits in rather than only from the end of a line of text. Appended like the other
     * sections the review and preview already append, so no stored draft changes shape.
     */
    const val COLUMNS = "[Columns]"

    private val ending =
        Regex(
            "(?i)(?<![A-Za-z0-9])(?:J\\s*\\$|JMD|\\$)?\\s*(-?[0-9OIl][0-9OIl,.]*[.,][0-9OIl]{2})\\s*[A-Z*]?\\s*$"
        )
    // Merchants word the same line very differently. Everything here is the wording seen on
    // Jamaican and common imported tills; anything unrecognised stays an item for review rather
    // than being guessed at.
    private val totals =
        Regex(
            "(?i)^(?:grand\\s+total|net\\s+total|total(?:\\s+(?:due|amount|sale|sales|payable|to\\s+pay|purchase|jmd))?|" +
                "amt?\\.?\\s+(?:due|paid)|amount\\s+(?:due|paid)|balance\\s+due|invoice\\s+total|purchase\\s+total)\\b"
        )
    private val sub = Regex("(?i)\\bsub[\\s.-]*total\\b")
    private val tax =
        Regex(
            "(?i)^(?:g\\.?\\s?c\\.?\\s?t|general\\s+consumption\\s+tax|tax|vat|sales\\s+tax|" +
                "s(?:er)?v(?:ice)?c?[\\s./-]*(?:charge|chg)|s/charge|gratuity)\\b"
        )
    private val discount =
        Regex("(?i)\\b(?:discount|coupon|savings|promotion|promo|mark\\s*down)\\b")
    /** A line that cancels the purchase printed above it. */
    private val voided =
        Regex("(?i)\\b(?:void(?:ed)?|cancel(?:led|ed)?|item\\s+removed|line\\s+void)\\b")
    private val excluded =
        Regex(
            "(?i)\\b(?:cash|change|tender(?:ed)?|visa|mastercard|debit|credit|payment|balance|receipt|transaction|invoice|tel|phone|trn|cashier|terminal|auth|approval|taxable|tax included|items?\\s+sold|thank)\\b"
        )
    private val qty = Regex("(?i)^(\\d+(?:[.,]\\d+)?)\\s*(?:x|@|at)\\s*")
    /** Sold by weight or volume: "0.750 kg @ 450.00/kg", "1.5 L x 320.00". */
    private val weighed =
        Regex("(?i)^(\\d+(?:[.,]\\d+)?)\\s*(kg|g|lbs?|l|ml)\\b\\s*(?:@|x|at)?\\s*")
    private val dateLike =
        Regex(
            "\\b(?:20\\d{2}[-/.]\\d{1,2}[-/.]\\d{1,2}|\\d{1,2}[-/.]\\d{1,2}[-/.](?:20)?\\d{2})\\b"
        )

    private fun matchAmount(line: String) = ending.find(line)

    private fun amount(line: String): Long? =
        matchAmount(line)?.groupValues?.get(1)?.let { token ->
            val cleaned =
                token
                    .replace('O', '0')
                    .replace('o', '0')
                    .replace('I', '1')
                    .replace('l', '1')
                    .replace(" ", "")
            val normalized =
                if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.'))
                    cleaned.replace(".", "").replace(',', '.')
                else cleaned
            runCatching { Money.parse(normalized, true) }.getOrNull()
        }

    private fun name(line: String) =
        matchAmount(line)?.let { line.substring(0, it.range.first).trim() } ?: line

    /** Amounts that a row's own cells reveal when the line as text has none at its end. */
    private fun columnAmounts(raw: String): Map<String, Long> {
        if (!raw.contains(COLUMNS)) return emptyMap()
        return raw.substringAfter(COLUMNS)
            .substringBefore("[Image review]")
            .substringBefore("[Review edits]")
            .substringBefore("[Verified receipt details]")
            .lines()
            .mapNotNull { row ->
                val cells = row.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
                if (cells.size < 2) return@mapNotNull null
                // The rightmost cell that is an amount is the price, whatever follows it. A
                // quantity printed in the last column no longer hides the price before it.
                val priced = cells.indexOfLast { cell ->
                    amount(cell) != null && cell.any(Char::isDigit)
                }
                if (priced <= 0) return@mapNotNull null
                val name = cells.take(priced).joinToString(" ")
                val value = amount(cells[priced]) ?: return@mapNotNull null
                if (name.none(Char::isLetter)) null else cells.joinToString(" ") to value
            }
            .toMap()
    }

    fun parse(raw: String): ReceiptSuggestion {
        val cellAmounts = columnAmounts(raw)
        val textLines =
            raw.substringBefore(COLUMNS)
                .substringBefore("[Review edits]")
                .substringBefore("[Image review]")
                .substringBefore("[Verified receipt details]")
                .lines()
                .map { it.trim().replace(Regex("[\\t ]+"), " ") }
                .filter { it.isNotEmpty() }
        val items = mutableListOf<SuggestedLine>()
        val taxes = mutableListOf<Long>()
        val discounts = mutableListOf<Long>()
        var subtotal: Long? = null
        var total: Long? = null
        var pending = ""
        var inSummary = false
        var pendingQty = "1"
        var pendingQtySpecified = false
        var pendingUnit: Long? = null
        val warnings =
            mutableListOf(
                "Check every suggestion against the photo. OCR confidence is not a guarantee."
            )
        if (raw.contains("[Image review]"))
            warnings.addAll(
                raw.substringAfter("[Image review]")
                    .substringBefore("[Verified receipt details]")
                    .lines()
                    .filter { it.isNotBlank() }
            )
        for ((index, line) in textLines.withIndex()) {
            val nextAmount =
                textLines.getOrNull(index + 1)?.takeIf { name(it).isBlank() }?.let(::amount)
            val value = amount(line) ?: nextAmount
            when {
                sub.containsMatchIn(line) -> {
                    subtotal = value
                    inSummary = true
                    pending = ""
                }
                totals.containsMatchIn(line) -> {
                    total = value?.takeIf { it > 0 }
                    inSummary = true
                    pending = ""
                }
                tax.containsMatchIn(line) -> {
                    if (value != null && !line.contains("included", true))
                        taxes.add(kotlin.math.abs(value))
                    pending = ""
                }
                voided.containsMatchIn(line) -> {
                    // A till that voids a line prints it after the purchase it cancels, so the
                    // purchase above comes off rather than being left to be reconciled against.
                    if (items.isNotEmpty()) {
                        warnings.add("A voided line removed: ${items.last().name}")
                        items.removeAt(items.lastIndex)
                    }
                    pending = ""
                }
                discount.containsMatchIn(line) -> {
                    val signed = amount(line)
                    val previous = items.lastOrNull()
                    // A discount printed as a negative, straight under a priced item, belongs to
                    // that item. A positive one is the receipt's own total discount.
                    if (signed != null && signed < 0 && previous?.totalMinor != null) {
                        val reduced = previous.totalMinor + signed
                        if (reduced >= 0)
                            items[items.lastIndex] =
                                previous.copy(
                                    totalMinor = reduced,
                                    raw = previous.raw + "\n" + line,
                                    confidence = "Item discount applied; verify",
                                )
                        else discounts.add(kotlin.math.abs(signed))
                    } else if (value != null) discounts.add(kotlin.math.abs(value))
                    pending = ""
                }
                excluded.containsMatchIn(line) ||
                    dateLike.containsMatchIn(line) ||
                    Regex("\\b\\d{1,2}:\\d{2}").containsMatchIn(line) -> {
                    pending = ""
                }
                inSummary -> Unit
                // Sold by weight: the quantity and the price a unit of it costs, then the
                // extended price either on the same line or just under it.
                weighed.containsMatchIn(line) && amount(line) == null -> {
                    val match = weighed.find(line)!!
                    pendingQty = match.groupValues[1].replace(',', '.')
                    pendingQtySpecified = true
                    pendingUnit =
                        Regex("[0-9][0-9,]*\\.[0-9]{2}")
                            .find(line.substring(match.range.last + 1))
                            ?.value
                            ?.let { runCatching { Money.parse(it) }.getOrNull() }
                }
                weighed.containsMatchIn(line) -> {
                    val match = weighed.find(line)!!
                    val values =
                        Regex("[0-9][0-9,]*\\.[0-9]{2}")
                            .findAll(line.substring(match.range.last + 1))
                            .mapNotNull { runCatching { Money.parse(it.value) }.getOrNull() }
                            .toList()
                    val quantity = match.groupValues[1].replace(',', '.')
                    if (values.isNotEmpty() && pending.isNotBlank()) {
                        items.add(
                            SuggestedLine(
                                "$pending\n$line",
                                pending,
                                quantity,
                                values.last(),
                                unitPriceMinor = values.firstOrNull().takeIf { values.size >= 2 },
                                confidence = "Sold by weight; check the quantity",
                                quantitySpecified = true,
                            )
                        )
                        pending = ""
                        pendingQty = "1"
                        pendingQtySpecified = false
                        pendingUnit = null
                    } else if (items.isNotEmpty() && pending.isBlank()) {
                        val previous = items.last()
                        items[items.lastIndex] =
                            previous.copy(
                                quantity = quantity,
                                quantitySpecified = true,
                                unitPriceMinor = values.firstOrNull() ?: previous.unitPriceMinor,
                                raw = previous.raw + "\n" + line,
                                confidence = "Sold by weight; check the quantity",
                            )
                    } else {
                        pendingQty = quantity
                        pendingQtySpecified = true
                        pendingUnit = values.firstOrNull()
                    }
                }
                qty.containsMatchIn(line) -> {
                    val q = qty.find(line)!!
                    val number = q.groupValues[1].replace(',', '.')
                    pendingQtySpecified = true
                    val remainder = line.substring(q.range.last + 1)
                    val values =
                        Regex("[0-9][0-9,]*\\.[0-9]{2}")
                            .findAll(remainder)
                            .mapNotNull { runCatching { Money.parse(it.value) }.getOrNull() }
                            .toList()
                    if (values.size >= 2 && pending.isNotBlank()) {
                        items.add(
                            SuggestedLine(
                                "$pending\n$line",
                                pending,
                                number,
                                values.last(),
                                unitPriceMinor = values.first(),
                                confidence = "Quantity and extended price detected",
                                quantitySpecified = true,
                            )
                        )
                        pending = ""
                        pendingQty = "1"
                        pendingQtySpecified = false
                        pendingUnit = null
                    } else if (items.isNotEmpty() && pending.isBlank()) {
                        val previous = items.last()
                        // Quantity printed below a priced item describes that item, not a second
                        // purchase.
                        if (
                            values.isNotEmpty() &&
                                runCatching {
                                        Quantity.estimate(values.first(), number) ==
                                            previous.totalMinor
                                    }
                                    .getOrDefault(false)
                        ) {
                            items[items.lastIndex] =
                                previous.copy(
                                    quantity = number,
                                    quantitySpecified = true,
                                    unitPriceMinor = values.first(),
                                    raw = previous.raw + "\n" + line,
                                )
                        } else {
                            pendingQty = number
                            pendingUnit = values.firstOrNull()
                            warnings.add("Check the quantity near: $line")
                        }
                    } else {
                        pendingQty = number
                        pendingUnit = values.firstOrNull()
                    }
                }
                amount(line) != null -> {
                    var n = name(line)
                    val columns =
                        Regex("\\s+(\\d+(?:\\.\\d+)?)\\s+([0-9][0-9,]*\\.[0-9]{2})$").find(n)
                    if (columns != null) {
                        pendingQty = columns.groupValues[1]
                        pendingQtySpecified = true
                        pendingUnit =
                            runCatching { Money.parse(columns.groupValues[2]) }.getOrNull()
                        n = n.substring(0, columns.range.first).trim()
                    }
                    val combined = listOf(pending, n).filter { it.isNotBlank() }.joinToString(" ")
                    if (combined.isNotBlank() && value != null && value >= 0) {
                        // Multiple numeric columns: the rightmost amount is the extended price.
                        val prefixQty =
                            Regex("^(\\d+(?:\\.\\d+)?)\\s+(.+)").find(combined)?.takeIf {
                                runCatching {
                                        Quantity.parse(it.groupValues[1]) <=
                                            java.math.BigDecimal("100")
                                    }
                                    .getOrDefault(false)
                            }
                        val product = prefixQty?.groupValues?.get(2) ?: combined
                        val quantity = prefixQty?.groupValues?.get(1) ?: pendingQty
                        items.add(
                            SuggestedLine(
                                listOf(pending, line).filter { it.isNotBlank() }.joinToString("\n"),
                                product.take(180),
                                quantity,
                                amount(line),
                                unitPriceMinor = pendingUnit,
                                quantitySpecified = prefixQty != null || pendingQtySpecified,
                                confidence =
                                    if (pending.isBlank()) "Price matched on the same line"
                                    else "Wrapped name / price matched; verify",
                            )
                        )
                    }
                    pending = ""
                    pendingQty = "1"
                    pendingQtySpecified = false
                    pendingUnit = null
                }
                // The line does not end with a price, but its own columns hold one: a quantity or
                // a code printed in the last column no longer hides the price before it.
                cellAmounts[line] != null && line.any(Char::isLetter) -> {
                    val value = cellAmounts.getValue(line)
                    val product =
                        line.substringBefore(Money.input(value)).trim().ifBlank { line }.take(180)
                    if (value >= 0)
                        items.add(
                            SuggestedLine(
                                line,
                                product,
                                pendingQty,
                                value,
                                unitPriceMinor = pendingUnit,
                                quantitySpecified = pendingQtySpecified,
                                confidence = "Price read from its column; verify",
                            )
                        )
                    pending = ""
                    pendingQty = "1"
                    pendingQtySpecified = false
                    pendingUnit = null
                }
                line.any(Char::isLetter) && index > 0 -> {
                    if (
                        !Regex(
                                "(?i)\\b(?:welcome|thank|address|road|street|avenue|kingston|jamaica|open|hours|www|http)\\b"
                            )
                            .containsMatchIn(line)
                    )
                        pending =
                            listOf(pending, line)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                                .take(240)
                }
            }
        }
        val dates =
            dateLike
                .findAll(raw)
                .mapNotNull { m ->
                    val p = m.value.split('-', '/', '.')
                    runCatching {
                        if (p[0].length == 4) LocalDate.of(p[0].toInt(), p[1].toInt(), p[2].toInt())
                        else
                            LocalDate.of(
                                if (p[2].length == 2) 2000 + p[2].toInt() else p[2].toInt(),
                                p[1].toInt(),
                                p[0].toInt(),
                            )
                    }
                        .getOrNull()
                }
                .toList()
        fun namedOn(day: String, month: String, year: String) = runCatching {
            LocalDate.parse(
                "$day ${month.take(3).lowercase().replaceFirstChar { it.uppercase() }} $year",
                DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH),
            )
        }
            .getOrNull()
        // "13 Dec 2026" and "Dec 13, 2026" are both common; neither is ambiguous, so both are read.
        val namedDate =
            Regex("(?i)\\b(\\d{1,2})[ -]([A-Z]{3,9})[ ,-]+(20\\d{2})\\b").find(raw)?.let { m ->
                namedOn(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            }
                ?: Regex("(?i)\\b([A-Z]{3,9})[ -]+(\\d{1,2})(?:st|nd|rd|th)?[ ,-]+(20\\d{2})\\b")
                    .find(raw)
                    ?.let { m -> namedOn(m.groupValues[2], m.groupValues[1], m.groupValues[3]) }
        val date = dates.firstOrNull() ?: namedDate
        if (date == null) warnings.add("Confirm the purchase date; none was read reliably.")
        if (Regex("\\b(?:0?[1-9]|1[0-2])/(?:0?[1-9]|1[0-2])/(?:20)?\\d{2}\\b").containsMatchIn(raw))
            warnings.add("Numeric dates are interpreted day/month/year. Confirm the date order.")
        val taxSum = taxes.takeIf { it.isNotEmpty() }?.let(Money::sum)
        val discountSum = discounts.takeIf { it.isNotEmpty() }?.let(Money::sum)
        val sum = runCatching { Money.sum(items.mapNotNull { it.totalMinor }) }.getOrNull()
        if (total == null) warnings.add("Enter the unreadable total manually.")
        if (items.isEmpty())
            warnings.add("No reliable item lines found. Add items or save a total-only expense.")
        if (subtotal != null && sum != subtotal)
            warnings.add(
                "Item sum does not match the subtotal; check missing lines and item discounts."
            )
        if (total != null && sum != null && sum + (taxSum ?: 0) - (discountSum ?: 0) != total)
            warnings.add(
                "Items, taxes and discounts do not reconcile with the total. Inclusive taxes or missing lines may explain the difference."
            )
        fun identifier(label: String) =
            Regex(
                    "(?im)\\b(?:$label)\\s*(?:no\\.?|number|#|id)?\\s*[:#-]?\\s*([A-Z0-9][A-Z0-9/-]{2,})"
                )
                .find(raw)
                ?.groupValues
                ?.get(1) ?: ""
        // The name is in the header block, which ends at the first priced line. Among those lines
        // the strongest candidate is the one with the most letters, so a short "RECEIPT" banner
        // above the name does not win, and an item below it is never considered at all.
        val header = textLines.takeWhile { amount(it) == null }.take(8)
        val headerCandidates = header.filter {
            it.any(Char::isLetter) &&
                !excluded.containsMatchIn(it) &&
                !dateLike.containsMatchIn(it) &&
                !Regex("(?i)\\b(?:road|rd|street|st|avenue|ave|tel|www|http)\\b")
                    .containsMatchIn(it)
        }
        val merchant =
            (headerCandidates.maxByOrNull { line -> line.count(Char::isLetter) }
                    ?: textLines.firstOrNull {
                        it.any(Char::isLetter) &&
                            !excluded.containsMatchIn(it) &&
                            !dateLike.containsMatchIn(it)
                    })
                ?.take(120) ?: ""
        val location =
            textLines
                .take(10)
                .filter {
                    Regex(
                            "(?i)\\b(?:road|rd|street|st|avenue|ave|plaza|kingston|montego|portmore|mandeville|town|branch|parish)\\b"
                        )
                        .containsMatchIn(it) && amount(it) == null
                }
                .joinToString(", ")
                .take(240)
        val payment =
            Regex("(?i)\\b(?:visa|mastercard|debit|credit card|cash|lynk|jam.?dex)\\b")
                .findAll(raw)
                .map { it.value.uppercase() }
                .distinct()
                .joinToString(" / ")
        val time =
            Regex("(?i)\\b(?:[01]?\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d)?(?:\\s*[AP]M)?\\b")
                .find(raw)
                ?.value ?: ""
        return ReceiptSuggestion(
            merchant,
            date,
            total,
            items,
            warnings.distinct(),
            location,
            time,
            subtotal,
            taxSum,
            discountSum,
            payment,
            identifier("receipt|invoice|bill"),
            identifier("transaction|txn|trans"),
        )
    }

    fun reconciles(items: List<Long>, adjustment: Long, total: Long): Boolean =
        total > 0 && Math.addExact(Money.sum(items), adjustment) == total
}

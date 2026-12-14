package jm.yardmoney.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/*
 * Reading a statement that arrived as a page rather than a file. The result is the same
 * StatementDocument a CSV produces, so the whole existing path runs over it unchanged: the same
 * column mapping, the same preview, the same duplicate fingerprints, the same provenance and the
 * same batch undo. Nothing here posts anything.
 *
 * The running balance is what makes a scan trustworthy. Every row's balance change must match the
 * amount printed beside it, and the opening balance plus the credits less the debits must come to
 * the closing balance. Those two checks catch what OCR gets wrong — a sign flipped, a digit misread,
 * a line dropped — so a row that fails them is put to the reviewer instead of being imported.
 */

/** What a scanned statement came to, ready for the ordinary import path. */
data class StatementScan(
    /** The rows as a document, in the shape a CSV would have produced. */
    val document: StatementDocument,
    val balance: BalanceCheck,
    /** What the reviewer should know before importing, in plain words. */
    val notes: List<String>,
)

/** What the running balance says about the rows that were read. */
data class BalanceCheck(
    val openingMinor: Long?,
    val closingMinor: Long?,
    val rowsRead: Int,
    /** Rows, counted from 1, whose balance change does not match the amount printed beside it. */
    val mismatchedRows: List<Int>,
    /** The balance the last row read leaves, which should be the closing balance it prints. */
    val lastRowBalanceMinor: Long?,
) {
    /**
     * Both checks passed: every row's balance moved by the amount beside it, and the last row
     * leaves the balance the page closes on. A missing row breaks the second without breaking the
     * first, so a scan is only trustworthy when both hold.
     */
    val reconciles
        get() =
            mismatchedRows.isEmpty() &&
                openingMinor != null &&
                closingMinor != null &&
                lastRowBalanceMinor != null &&
                lastRowBalanceMinor == closingMinor
}

object StatementTextParser {
    /** Past this a page is not a statement; a real one does not hold thousands of rows. */
    const val MAX_ROWS = 2_000

    /** The header the scan writes, so the existing mapping finds its columns without being told. */
    val header = listOf("date", "description", "debit", "credit", "balance")

    private val opening =
        Regex(
            "(?i)\\b(?:opening\\s+balance|balance\\s+(?:brought|b/?)\\s*(?:forward|fwd|/?f)|previous\\s+balance)\\b"
        )
    private val closing =
        Regex(
            "(?i)\\b(?:closing\\s+balance|balance\\s+(?:carried|c/?)\\s*(?:forward|fwd|/?f)|ending\\s+balance|new\\s+balance)\\b"
        )
    private val dateAtStart =
        Regex("^(\\d{1,2}[-/.]\\d{1,2}[-/.](?:20)?\\d{2}|20\\d{2}[-/.]\\d{1,2}[-/.]\\d{1,2})\\b")
    private val namedDateAtStart =
        Regex("(?i)^(\\d{1,2})[ -]([A-Z]{3,9})\\.?[ ,-]*((?:20)?\\d{2})?\\b")
    private val money = Regex("-?\\(?[0-9][0-9,]*\\.[0-9]{2}\\)?-?")
    private val skipped =
        Regex(
            "(?i)\\b(?:statement\\s+of|account\\s+(?:number|no)|page\\s+\\d|customer|branch|sort\\s+code|" +
                "date\\s+description|description\\s+debit|withdrawals?\\s+deposits?|continued)\\b"
        )

    /** An amount as printed on a statement: brackets or a trailing minus both mean a debit. */
    internal fun amount(text: String): Long? {
        val trimmed = text.trim().replace(Regex("(?i)^(?:J\\$|JMD\\s*|\\$)\\s*"), "")
        val bracketed = trimmed.startsWith('(') && trimmed.endsWith(')')
        val trailingMinus = trimmed.endsWith('-')
        val body =
            trimmed.removePrefix("(").removeSuffix(")").removeSuffix("-").trim().ifEmpty {
                return null
            }
        val parsed =
            runCatching { Money.parse(body, allowNegative = true) }.getOrNull() ?: return null
        return if (bracketed || trailingMinus) -kotlin.math.abs(parsed) else parsed
    }

    /** A date at the start of a row, in the order [dayFirst] says, or null when there is none. */
    internal fun rowDate(text: String, dayFirst: Boolean, year: Int): LocalDate? {
        dateAtStart.find(text)?.let { match ->
            val parts = match.groupValues[1].split('-', '/', '.')
            return runCatching {
                if (parts[0].length == 4)
                    LocalDate.of(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
                else {
                    val tail =
                        parts[2].let { if (it.length == 2) 2000 + it.toInt() else it.toInt() }
                    if (dayFirst) LocalDate.of(tail, parts[1].toInt(), parts[0].toInt())
                    else LocalDate.of(tail, parts[0].toInt(), parts[1].toInt())
                }
            }
                .getOrNull()
        }
        namedDateAtStart.find(text)?.let { match ->
            val day = match.groupValues[1]
            val month = match.groupValues[2].take(3).lowercase().replaceFirstChar { it.uppercase() }
            // A statement often prints the year once at the top and the day and month per row.
            val stated = match.groupValues[3]
            val resolved =
                when {
                    stated.isEmpty() -> year
                    stated.length == 2 -> 2000 + stated.toInt()
                    else -> stated.toInt()
                }
            return runCatching {
                LocalDate.parse(
                    "$day $month $resolved",
                    DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH)
                        .withResolverStyle(ResolverStyle.STRICT),
                )
            }
                .getOrNull()
        }
        return null
    }

    /** One row as it was read off the page, before its direction is settled. */
    private data class ScannedRow(
        val date: LocalDate,
        var description: String,
        val amountMinor: Long?,
        val balanceMinor: Long?,
    )

    /**
     * Reads a statement from recognised text. [dayFirst] says how to take an ambiguous numeric
     * date, and [fallbackYear] supplies the year for rows that print only a day and a month.
     */
    fun read(text: String, dayFirst: Boolean = true, fallbackYear: Int): StatementScan {
        val lines =
            text
                .substringBefore(ReceiptParser.COLUMNS)
                .lines()
                .map { it.trim().replace(Regex("[\\t ]+"), " ") }
                .filter { it.isNotEmpty() }
        val notes = mutableListOf<String>()
        var openingMinor: Long? = null
        var closingMinor: Long? = null
        val rows = mutableListOf<ScannedRow>()
        for (line in lines) {
            val amounts = money.findAll(line).mapNotNull { amount(it.value) }.toList()
            when {
                opening.containsMatchIn(line) -> openingMinor = amounts.lastOrNull()
                closing.containsMatchIn(line) -> closingMinor = amounts.lastOrNull()
                skipped.containsMatchIn(line) -> Unit
                else -> {
                    val date = rowDate(line, dayFirst, fallbackYear)
                    if (date == null) {
                        // A description that wrapped onto its own line belongs to the row above,
                        // not to a new row with no amount of its own.
                        val previous = rows.lastOrNull()
                        if (previous != null && amounts.isEmpty() && line.any(Char::isLetter))
                            previous.description =
                                (previous.description + " " + line).trim().take(240)
                        continue
                    }
                    // The rightmost amount is the running balance; the one before it is what moved.
                    val balance = amounts.lastOrNull().takeIf { amounts.size >= 2 }
                    val moved =
                        if (amounts.size >= 2) amounts[amounts.size - 2] else amounts.lastOrNull()
                    var description = line
                    amounts.forEach { _ ->
                        description = money.replace(description, "")
                    }
                    description =
                        description
                            .replaceFirst(dateAtStart, "")
                            .replaceFirst(namedDateAtStart, "")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                            .take(240)
                    rows += ScannedRow(date, description, moved, balance)
                    require(rows.size <= MAX_ROWS) { "This looks too long to be one statement." }
                }
            }
        }
        if (rows.isEmpty()) notes += "No statement rows were read. Try a sharper page, or a CSV."
        if (openingMinor == null)
            notes +=
                "No opening balance was found, so the first row's direction cannot be checked " +
                    "against it. Confirm that row before importing."
        if (closingMinor == null)
            notes += "No closing balance was found, so the page total cannot be checked."
        // Direction comes from the balance moving, never from guessing at the description: a
        // balance that fell is money out, one that rose is money in.
        val mismatched = mutableListOf<Int>()
        val records = mutableListOf(header)
        var previousBalance = openingMinor
        rows.forEachIndexed { index, row ->
            val delta =
                if (row.balanceMinor != null && previousBalance != null)
                    row.balanceMinor - previousBalance!!
                else null
            if (
                delta != null &&
                    row.amountMinor != null &&
                    kotlin.math.abs(delta) != kotlin.math.abs(row.amountMinor)
            )
                mismatched += index + 1
            val signed = delta ?: row.amountMinor?.takeIf { it != 0L }
            records +=
                listOf(
                    row.date.toString(),
                    row.description.ifBlank { "Not specified" },
                    if (delta == null || signed == null || signed >= 0) ""
                    else Money.input(-signed),
                    if (delta == null || signed == null || signed <= 0) "" else Money.input(signed),
                    row.balanceMinor?.let(Money::input) ?: "",
                )
            if (row.balanceMinor != null) previousBalance = row.balanceMinor
        }
        if (mismatched.isNotEmpty())
            notes +=
                "The balance does not move by the amount printed beside it on " +
                    "${mismatched.size} ${if (mismatched.size == 1) "row" else "rows"} " +
                    "(${mismatched.joinToString(", ")}). Check those against the page."
        // The page as a whole: the balance the last row leaves should be the closing balance it
        // prints. When it is not, a row between them was missed.
        val lastBalance = rows.lastOrNull { it.balanceMinor != null }?.balanceMinor
        val check = BalanceCheck(openingMinor, closingMinor, rows.size, mismatched, lastBalance)
        if (rows.isNotEmpty() && lastBalance == null)
            notes += "No running balance was read, so the rows cannot be checked against one."
        else if (closingMinor != null && lastBalance != null && lastBalance != closingMinor)
            notes +=
                "The last row leaves ${Money.format(lastBalance)}, but the closing balance is " +
                    "${Money.format(closingMinor)}. A row is probably missing."
        return StatementScan(StatementDocument(records, ',', true), check, notes.distinct())
    }

    /** The mapping a scanned statement always has, since the scan writes its own header. */
    fun mapping() =
        StatementMapping(
            dateColumn = 0,
            descriptionColumn = 1,
            amountColumn = -1,
            debitColumn = 2,
            creditColumn = 3,
            balanceColumn = 4,
            dateFormat = "yyyy-MM-dd",
            header = true,
        )
}

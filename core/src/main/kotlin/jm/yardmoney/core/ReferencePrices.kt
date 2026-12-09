package jm.yardmoney.core

import java.io.Reader
import java.net.URI
import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Public price observations are reference data, never ledger entries or confirmed purchases. */
data class ReferencePrice(
    val product: String,
    val brand: String,
    val packSize: String,
    val store: String,
    val area: String,
    val observedDate: String,
    val priceMinor: Long,
    val source: String,
    val sourceUrl: String,
) {
    // Deliberately conservative: different brands, variants and pack descriptions never auto-match.
    val productKey: String
        get() = referenceComposite(listOf(product, brand, packSize).map(::referenceKey))

    val observationKey: String
        get() =
            referenceComposite(
                listOf(productKey, referenceKey(store), referenceKey(area), observedDate, sourceUrl)
            )

    val label: String
        get() = "$brand $product · $packSize"

    fun ageDays(today: LocalDate): Long =
        ChronoUnit.DAYS.between(LocalDate.parse(observedDate), today)

    fun isOld(today: LocalDate): Boolean = ageDays(today) > 30
}

private fun referenceKey(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .trim()
        .replace(Regex("\\s+"), " ")

private fun referenceComposite(parts: List<String>): String =
    parts.joinToString("") { "${it.length}:$it" }

object ReferencePrices {
    const val MAX_ROWS = 3000
    const val MAX_BYTES = 1_000_000
    val columns =
        listOf(
            "product",
            "brand",
            "pack_size",
            "store",
            "area",
            "observed_date",
            "price_jmd",
            "currency",
            "source",
            "source_url",
        )

    /**
     * Accepts the normalized interchange format, not arbitrary PDF/legacy government CSV layouts.
     */
    fun read(reader: Reader, today: LocalDate): List<ReferencePrice> {
        val text = reader.readTextBounded()
        val records = StatementCsv.read(text.reader()).records
        val header = records.first().map { it.trim().lowercase(Locale.ROOT) }
        require(header.size == columns.size && header.toSet() == columns.toSet()) {
            "Use the price CSV template with columns: ${columns.joinToString(", ")}."
        }
        require(records.size in 2..MAX_ROWS + 1) { "Import 1 to $MAX_ROWS price observations." }
        return records
            .drop(1)
            .mapIndexed { index, row ->
                try {
                    require(row.size == header.size) { "Check the number of columns." }
                    val fields = header.zip(row.map { it.trim() }).toMap()
                    fun field(name: String, max: Int = 120): String =
                        fields.getValue(name).also {
                            require(
                                it.isNotBlank() &&
                                    it.length <= max &&
                                    it.none { c -> c.isISOControl() }
                            ) {
                                "Check $name."
                            }
                        }
                    val date = LocalDate.parse(field("observed_date"))
                    require(date <= today && date.year >= 2000) {
                        "The observation date must be between 2000 and today."
                    }
                    require(field("currency") == "JMD") {
                        "Only Jamaican dollar (JMD) prices are supported."
                    }
                    val url = field("source_url", 1000)
                    val uri = URI(url)
                    require(
                        uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null
                    ) {
                        "Use an HTTPS source URL."
                    }
                    ReferencePrice(
                        field("product"),
                        field("brand"),
                        field("pack_size"),
                        field("store"),
                        field("area"),
                        date.toString(),
                        Money.positive(field("price_jmd")),
                        field("source", 160),
                        url,
                    )
                } catch (e: Exception) {
                    throw IllegalArgumentException(
                        "Price row ${index + 2}: ${e.message ?: "Check the values."}",
                        e,
                    )
                }
            }
            .also { rows ->
                require(rows.map { it.observationKey }.distinct().size == rows.size) {
                    "The file contains duplicate observations. Keep one price per product, store, date and source."
                }
            }
    }

    fun merge(
        existing: List<ReferencePrice>,
        incoming: List<ReferencePrice>,
    ): List<ReferencePrice> =
        (existing + incoming)
            .associateBy { it.observationKey }
            .values
            .toList()
            .also {
                require(it.size <= MAX_ROWS) {
                    "Keep up to $MAX_ROWS observations. Clear imported prices before importing a new dataset."
                }
            }

    fun write(rows: List<ReferencePrice>): String =
        Csv.row(columns) +
            rows.joinToString("") { p ->
                Csv.row(
                    listOf(
                        p.product,
                        p.brand,
                        p.packSize,
                        p.store,
                        p.area,
                        p.observedDate,
                        Money.input(p.priceMinor),
                        "JMD",
                        p.source,
                        p.sourceUrl,
                    )
                )
            }

    private fun Reader.readTextBounded(): String {
        val result = StringBuilder()
        val buffer = CharArray(4096)
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            require(result.length + n <= MAX_BYTES) { "Choose a price CSV smaller than 1 MB." }
            result.append(buffer, 0, n)
        }
        return result.toString()
    }
}

/** GTIN-8, UPC-A, EAN-13 and GTIN-14, including their check digit. */
fun validatedBarcode(input: String): String {
    val code = input.trim()
    require(code.length in listOf(8, 12, 13, 14) && code.all { it in '0'..'9' }) {
        "Enter an 8, 12, 13 or 14 digit product barcode."
    }
    val sum =
        code
            .dropLast(1)
            .reversed()
            .mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 3 else 1 }
            .sum()
    require((10 - sum % 10) % 10 == code.last().digitToInt()) {
        "The barcode check digit does not match. Check the digits on the package."
    }
    return code
}

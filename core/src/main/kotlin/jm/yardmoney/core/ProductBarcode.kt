package jm.yardmoney.core

import java.util.concurrent.atomic.AtomicBoolean

/** One camera session can accept one unambiguous product, even across repeated frames. */
class ProductScanSession {
    private val accepted = AtomicBoolean(false)
    val complete: Boolean
        get() = accepted.get()

    fun accept(codes: List<String>): String? {
        val candidates = codes.mapNotNull { productBarcodeFromScan(it) }.distinct()
        return candidates.singleOrNull()?.takeIf { accepted.compareAndSet(false, true) }
    }
}

/** Normalize a camera result to the GTIN used by product catalogs; other payloads are ignored. */
fun productBarcodeFromScan(raw: String?, upcE: Boolean = false): String? {
    val digits = raw?.trim() ?: return null
    val normalized =
        if (upcE) {
            if (digits.length != 8 || digits.any { it !in '0'..'9' } || digits.first() !in "01")
                return null
            val compressed = digits.substring(1, 7)
            val body =
                when (val ending = compressed.last()) {
                    '0',
                    '1',
                    '2' -> compressed.take(2) + ending + "0000" + compressed.substring(2, 5)
                    '3' -> compressed.take(3) + "00000" + compressed.substring(3, 5)
                    '4' -> compressed.take(4) + "00000" + compressed[4]
                    else -> compressed.take(5) + "0000" + ending
                }
            digits.first() + body + digits.last()
        } else digits
    return try {
        validatedBarcode(normalized)
    } catch (_: IllegalArgumentException) {
        null
    }
}

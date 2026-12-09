package jm.yardmoney.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import javax.net.ssl.HttpsURLConnection
import jm.yardmoney.BuildConfig
import jm.yardmoney.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

internal data class BarcodeProduct(
    val barcode: String,
    val name: String,
    val brand: String,
    val packSize: String,
    val fetchedAt: String,
) {
    val label: String
        get() =
            listOf(brand.takeIf { !name.contains(it, ignoreCase = true) }, name, packSize)
                .filterNot { it.isNullOrBlank() }
                .joinToString(" · ")
                .take(120)

    val sourceUrl: String
        get() = "https://world.openfoodfacts.org/product/$barcode"
}

internal data class ProductLookup(
    val product: BarcodeProduct,
    val cached: Boolean,
    val message: String? = null,
)

internal data class PriceLibrary(
    val prices: List<ReferencePrice>,
    val importedCount: Int,
    val warning: String? = null,
)

internal fun interface BarcodeProductSource {
    suspend fun fetch(code: String): String
}

internal fun parseBarcodeProduct(
    text: String,
    barcode: String,
    fetchedAt: String,
): BarcodeProduct? {
    val root = Json.parseToJsonElement(text).jsonObject
    val product = root["product"] as? JsonObject ?: return null
    fun field(name: String, max: Int = 120): String =
        (product[name] as? JsonPrimitive)?.contentOrNull.orEmpty().trim().take(max)
    val code = field("code")
    // OFF may normalize UPC-A to EAN-13 by adding a leading zero.
    require(code.isNotBlank() && code.trimStart('0') == barcode.trimStart('0')) {
        "The service returned a different barcode."
    }
    val name = field("product_name").ifBlank { field("product_name_en") }
    if (name.isBlank()) return null
    return BarcodeProduct(barcode, name, field("brands"), field("quantity", 80), fetchedAt)
}

/** A separate, replaceable reference cache. Never writes to Room, receipts, or account balances. */
internal class ReferenceDataRepository(
    private val context: Context,
    private val productSource: BarcodeProductSource = OpenFoodFactsSource(),
) {
    private val directory
        get() = File(context.noBackupFilesDir, "reference-data").apply { mkdirs() }

    private val mutex = Mutex()
    private val requestTimes = ArrayDeque<Long>()

    private fun priceFile() = AtomicFile(File(directory, "prices.csv"))

    private fun productFile(code: String) = AtomicFile(File(directory, "barcode-$code.json"))

    suspend fun library(): PriceLibrary =
        withContext(Dispatchers.IO) { mutex.withLock { readLibrary() } }

    private fun readLibrary(): PriceLibrary {
        val seed =
            context.assets.open("reference/cac-2026-09.csv").bufferedReader().use {
                ReferencePrices.read(it, LocalDate.now())
            }
        val file = priceFile()
        val imported =
            try {
                file.openRead().bufferedReader().use { ReferencePrices.read(it, LocalDate.now()) }
            } catch (_: java.io.FileNotFoundException) {
                emptyList()
            } catch (_: Exception) {
                return PriceLibrary(
                    seed,
                    0,
                    "Imported prices could not be read. The bundled CAC survey is still available. Clear imported prices, then import the file again.",
                )
            }
        return PriceLibrary(ReferencePrices.merge(seed, imported), imported.size)
    }

    suspend fun preview(uri: Uri): List<ReferencePrice> =
        withContext(Dispatchers.IO) {
            val bytes =
                context.contentResolver.openInputStream(uri)?.use {
                    it.readBytesBounded(ReferencePrices.MAX_BYTES)
                } ?: throw IOException("Could not open this price file.")
            bytes.toString(Charsets.UTF_8).reader().use {
                ReferencePrices.read(it, LocalDate.now())
            }
        }

    suspend fun import(rows: List<ReferencePrice>): PriceLibrary =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                // Validate again at commit, including a possible change of date while the preview
                // was open.
                val checked =
                    ReferencePrices.read(ReferencePrices.write(rows).reader(), LocalDate.now())
                val old =
                    try {
                        priceFile().openRead().bufferedReader().use {
                            ReferencePrices.read(it, LocalDate.now())
                        }
                    } catch (_: java.io.FileNotFoundException) {
                        emptyList()
                    }
                val merged = ReferencePrices.merge(old, checked)
                val mergedKeys = merged.map { it.observationKey }.toSet()
                require(
                    readLibrary().prices.count { it.observationKey !in mergedKeys } + merged.size <=
                        ReferencePrices.MAX_ROWS
                ) {
                    "Too many observations. Clear imported prices before importing this file."
                }
                val encoded = ReferencePrices.write(merged)
                require(encoded.toByteArray(Charsets.UTF_8).size <= ReferencePrices.MAX_BYTES) {
                    "The saved price library would exceed 1 MB. Clear imported prices or choose a smaller dataset."
                }
                writeAtomic(priceFile(), encoded)
                readLibrary()
            }
        }

    suspend fun clear(): PriceLibrary =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                directory
                    .listFiles()
                    ?.filter { it.name.startsWith("barcode-") }
                    ?.forEach { AtomicFile(it).delete() }
                priceFile().delete()
                readLibrary()
            }
        }

    suspend fun lookup(input: String, refresh: Boolean = false): ProductLookup =
        withContext(Dispatchers.IO) {
            val code = validatedBarcode(input)
            mutex.withLock {
                val cached = readProduct(code)
                if (!refresh && cached != null) {
                    val old =
                        Instant.parse(cached.fetchedAt)
                            .isBefore(Instant.now().minusSeconds(30L * 86400))
                    return@withLock ProductLookup(
                        cached,
                        true,
                        if (old)
                            "Saved product details are over 30 days old. Refresh to check for updates."
                        else null,
                    )
                }
                val now = android.os.SystemClock.elapsedRealtime()
                while (requestTimes.firstOrNull()?.let { now - it >= 60_000 } == true) requestTimes
                    .removeFirst()
                require(requestTimes.size < 15) {
                    "Lookup limit reached. Wait a minute before trying another barcode."
                }
                requestTimes.addLast(now)
                try {
                    val text = productSource.fetch(code)
                    val product =
                        parseBarcodeProduct(text, code, Instant.now().toString())
                            ?: throw ProductNotFound()
                    currentCoroutineContext().ensureActive()
                    val json = buildJsonObject {
                        put("fetched_at", product.fetchedAt)
                        put(
                            "product",
                            buildJsonObject {
                                put("code", code)
                                put("product_name", product.name)
                                put("brands", product.brand)
                                put("quantity", product.packSize)
                            },
                        )
                    }
                    writeAtomic(productFile(code), json.toString())
                    ProductLookup(product, false)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: IOException) {
                    if (cached != null && e !is ProductNotFound)
                        ProductLookup(
                            cached,
                            true,
                            "Could not refresh. Showing previously saved product details.",
                        )
                    else throw e
                }
            }
        }

    private fun readProduct(code: String): BarcodeProduct? =
        try {
            val json = productFile(code).openRead().bufferedReader().use { it.readText() }
            val date =
                Json.parseToJsonElement(json)
                    .jsonObject
                    .getValue("fetched_at")
                    .jsonPrimitive
                    .content
            Instant.parse(date)
            parseBarcodeProduct(json, code, date)
        } catch (_: Exception) {
            null
        }

    private fun writeAtomic(file: AtomicFile, text: String) {
        val output = file.startWrite()
        try {
            output.write(text.toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
    }
}

internal class OpenFoodFactsSource : BarcodeProductSource {
    override suspend fun fetch(code: String): String {
        val connection =
            URL(
                    "https://world.openfoodfacts.org/api/v3/product/$code?fields=code,product_name,product_name_en,brands,quantity&cc=jm&lc=en"
                )
                .openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty(
                "User-Agent",
                "YardMoney/${BuildConfig.VERSION_NAME} (https://github.com/geo-afk/YardMoney)",
            )
            currentCoroutineContext().ensureActive()
            when (connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> throw ProductNotFound()
                429 -> throw IOException("The product service is busy. Try again in a minute.")
                HttpURLConnection.HTTP_OK -> Unit
                else ->
                    throw IOException(
                        "The product service is unavailable. Try again later or add the item manually."
                    )
            }
            return connection.inputStream
                .use { it.readBytesBounded(256_000).toString(Charsets.UTF_8) }
                .also { currentCoroutineContext().ensureActive() }
        } finally {
            connection.disconnect()
        }
    }
}

private fun java.io.InputStream.readBytesBounded(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(output.size() + n <= limit) { "The file or response is too large." }
        output.write(buffer, 0, n)
    }
    return output.toByteArray()
}

private class ProductNotFound :
    IOException(
        "No product details were found for this barcode. Jamaican coverage varies; add the item manually."
    )

package jm.yardmoney.data

import android.content.ContextWrapper
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.UUID
import jm.yardmoney.core.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class ReferenceDataRepositoryTest {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext
    private val directory =
        File(base.cacheDir, "reference-test-${UUID.randomUUID()}").apply { mkdirs() }
    private val context =
        object : ContextWrapper(base) {
            override fun getNoBackupFilesDir(): File = directory
        }

    @After
    fun clean() {
        directory.deleteRecursively()
    }

    private val code = "3017620422003"

    private fun product() =
        """{"product":{"code":"$code","product_name":"Spread","brands":"Brand","quantity":"400g"}}"""

    @Test
    fun bundledSurveyHasVerifiedStorePricesAndExactPackageGroups() = runBlocking {
        val library = ReferenceDataRepository(context).library()
        assertEquals(30, library.prices.size)
        assertEquals(10, library.prices.map { it.productKey }.distinct().size)
        val tuna = library.prices.filter { it.product.startsWith("Tuna") }
        assertEquals(setOf(19780L, 19652L), tuna.map { it.priceMinor }.toSet())
        assertTrue(tuna.all { it.packSize == "142g" && it.observedDate == "2026-09-03" })
        assertEquals(0, library.importedCount)
    }

    @Test
    fun lookupPersistsAcrossRepositoryRecreationAndFallsBackWhenOffline() = runBlocking {
        var calls = 0
        val first =
            ReferenceDataRepository(
                context,
                BarcodeProductSource {
                    calls++
                    product()
                },
            )
        assertFalse(first.lookup(code).cached)
        assertEquals(1, calls)
        val offline =
            ReferenceDataRepository(context, BarcodeProductSource { throw IOException("Offline") })
        assertTrue(offline.lookup(code).cached)
        val fallback = offline.lookup(code, refresh = true)
        assertTrue(fallback.cached)
        assertNotNull(fallback.message)
        assertEquals("Spread", fallback.product.name)
        offline.clear()
        try {
            offline.lookup(code)
            fail("Cleared barcode cache was still available offline")
        } catch (_: IOException) {}
    }

    @Test
    fun missingProductsAndBadBarcodesNeverBecomeInventedCacheEntries() = runBlocking {
        var calls = 0
        val repository =
            ReferenceDataRepository(
                context,
                BarcodeProductSource {
                    calls++
                    """{"status":"failure"}"""
                },
            )
        try {
            repository.lookup("3017620422004")
            fail("Bad check digit accepted")
        } catch (_: IllegalArgumentException) {}
        assertEquals(0, calls)
        try {
            repository.lookup(code)
            fail("Missing product accepted")
        } catch (_: IOException) {}
        assertFalse(File(directory, "reference-data/barcode-$code.json").exists())
    }

    @Test
    fun csvPreviewDoesNotWriteAndConfirmedImportIsIdempotentAndClearable() = runBlocking {
        val repository = ReferenceDataRepository(context)
        val seed = repository.library().prices.first()
        val imported = seed.copy(store = "Imported store", priceMinor = 12345)
        val file =
            File(directory, "input.csv").apply {
                writeText(ReferencePrices.write(listOf(imported)))
            }
        val rows = repository.preview(Uri.fromFile(file))
        assertEquals(30, repository.library().prices.size)
        assertEquals(31, repository.import(rows).prices.size)
        val reopened = ReferenceDataRepository(context)
        assertEquals(31, reopened.import(rows).prices.size)
        assertEquals(1, reopened.library().importedCount)
        val cleared = reopened.clear()
        assertEquals(30, cleared.prices.size)
        assertEquals(0, cleared.importedCount)
    }

    @Test
    fun malformedImportKeepsTheExistingLibraryAndLookupLimitIsBounded() = runBlocking {
        val repository = ReferenceDataRepository(context, BarcodeProductSource { product() })
        val file = File(directory, "bad.csv").apply { writeText("name,price\nSomething,20") }
        try {
            repository.preview(Uri.fromFile(file))
            fail("Bad format accepted")
        } catch (_: IllegalArgumentException) {}
        assertEquals(30, repository.library().prices.size)
        repeat(15) { repository.lookup(code, refresh = true) }
        try {
            repository.lookup(code, refresh = true)
            fail("Rate limit not enforced")
        } catch (_: IllegalArgumentException) {}
        assertTrue(repository.lookup(code).cached)
    }

    @Test
    fun oversizedMergedLibraryDoesNotReplaceThePreviousImport() = runBlocking {
        val repository = ReferenceDataRepository(context)
        val seed = repository.library().prices.first()
        val first =
            (1..500).map {
                seed.copy(store = "Store $it", sourceUrl = "https://example.org/" + "x".repeat(900))
            }
        val second =
            (501..1000).map {
                seed.copy(store = "Store $it", sourceUrl = "https://example.org/" + "x".repeat(900))
            }
        assertTrue(
            ReferencePrices.write(first + second).toByteArray().size > ReferencePrices.MAX_BYTES
        )
        repository.import(first)
        try {
            repository.import(second)
            fail("Oversized saved library accepted")
        } catch (_: IllegalArgumentException) {}
        assertEquals(500, repository.library().importedCount)
    }
}

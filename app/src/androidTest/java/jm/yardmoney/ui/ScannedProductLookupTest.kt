package jm.yardmoney.ui

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.Instant
import jm.yardmoney.core.ProductScanSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class ScannedProductLookupTest {
    @Test
    fun acceptedScanLoadsCachedProductWithoutRequiringTypedInput() = runBlocking {
        val app =
            InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
                as Application
        val code = "3017620422003"
        val file = File(app.noBackupFilesDir, "reference-data/barcode-$code.json")
        val previous = if (file.exists()) file.readBytes() else null
        file.parentFile!!.mkdirs()
        file.writeText(
            """{"fetched_at":"${Instant.now()}","product":{"code":"$code","product_name":"Scanned spread","brands":"Fixture","quantity":"400g"}}"""
        )
        val store = ViewModelStore()
        try {
            val model =
                withContext(Dispatchers.Main) {
                    ViewModelProvider(
                        store,
                        viewModelFactory {
                            initializer { ReferenceDataViewModel(app, SavedStateHandle()) }
                        },
                    )[ReferenceDataViewModel::class.java]
                }
            val session = ProductScanSession()
            val detected = session.accept(listOf(code))!!
            withContext(Dispatchers.Main) { model.acceptScan(detected) }
            val result =
                withTimeout(10_000) {
                    model.state.first { !it.busy && (it.lookup != null || it.error != null) }
                }
            assertNull(result.error)
            assertEquals(code, model.barcode.value)
            assertEquals("Scanned spread", result.lookup!!.product.name)
            assertTrue(result.lookup.cached)
            assertNull(session.accept(listOf(code)))
        } finally {
            withContext(Dispatchers.Main) { store.clear() }
            if (previous == null) file.delete() else file.writeBytes(previous)
        }
    }
}

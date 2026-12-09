package jm.yardmoney.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import jm.yardmoney.core.ReferencePrice
import jm.yardmoney.core.ReferencePrices
import jm.yardmoney.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal data class ReferenceDataState(
    val library: PriceLibrary? = null,
    val preview: List<ReferencePrice>? = null,
    val lookup: ProductLookup? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

internal class ReferenceDataViewModel(
    application: Application,
    private val saved: SavedStateHandle,
) : AndroidViewModel(application) {
    private val repository = ReferenceDataRepository(application)
    private val mutable = MutableStateFlow(ReferenceDataState())
    val state = mutable.asStateFlow()
    val barcode = saved.getStateFlow("referenceBarcode", "")

    fun setBarcode(value: String) {
        if (mutable.value.busy) return
        saved["referenceBarcode"] = value.take(30)
        mutable.update { it.copy(lookup = null, error = null, message = null) }
    }

    fun load() {
        if (mutable.value.library != null) return
        run {
            val library = repository.library()
            mutable.update { it.copy(library = library) }
        }
    }

    fun lookup(refresh: Boolean = false) {
        if (mutable.value.busy) return
        val requested = barcode.value
        mutable.update { it.copy(lookup = null) }
        run {
            val result = repository.lookup(requested, refresh)
            mutable.update { it.copy(lookup = result) }
        }
    }

    fun acceptScan(code: String) {
        if (mutable.value.busy) return
        setBarcode(code)
        lookup()
    }

    fun preview(uri: Uri) = run {
        val rows = repository.preview(uri)
        mutable.update { it.copy(preview = rows) }
    }

    fun dismissPreview() {
        mutable.update { it.copy(preview = null) }
    }

    fun confirmImport() {
        val rows = mutable.value.preview ?: return
        run {
            val library = repository.import(rows)
            mutable.update {
                it.copy(
                    library = library,
                    preview = null,
                    message =
                        "${rows.size} price observations imported. Your balances are unchanged.",
                )
            }
        }
    }

    fun clear() = run {
        val library = repository.clear()
        mutable.update {
            it.copy(
                library = library,
                lookup = null,
                message =
                    "Imported prices and saved barcode details cleared. The bundled survey remains available.",
            )
        }
    }

    fun template(uri: Uri) = run {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            getApplication<Application>()
                .contentResolver
                .openOutputStream(uri, "wt")
                ?.bufferedWriter()
                ?.use {
                    it.write(ReferencePrices.write(emptyList()))
                } ?: error("Could not save the CSV template.")
        }
        mutable.update {
            it.copy(
                message = "CSV template saved. Fill in the required fields, then import to preview."
            )
        }
    }

    private fun run(block: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, error = null, message = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update {
                    it.copy(
                        error =
                            if (
                                e is java.net.UnknownHostException ||
                                    e is java.net.SocketTimeoutException
                            )
                                "Could not connect. Saved products and the price guide work offline. Try again or add an item manually."
                            else e.message?.take(400) ?: "Could not load reference data. Try again."
                    )
                }
            } finally {
                mutable.update { it.copy(busy = false) }
            }
        }
    }
}

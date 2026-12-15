package jm.yardmoney.ui

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import jm.yardmoney.core.*

/** File contents stay in memory only, across rotation and lock/unlock. No raw file is saved. */
internal class StatementImportViewModel : ViewModel() {
    var document by mutableStateOf<StatementDocument?>(null)
    var sourceUri by mutableStateOf<String?>(null)
    var account by mutableStateOf("")
    var mapping by mutableStateOf(StatementMapping())
    var stage by mutableStateOf("mapping")
    var rows by mutableStateOf<List<StatementRow>>(emptyList())
    var selected by mutableStateOf<Set<Int>>(emptySet())
    var loading by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var allowDuplicates by mutableStateOf(false)
    var batch by mutableStateOf<String?>(null)
    var imported by mutableIntStateOf(0)
    var progress by mutableStateOf(0 to 0)
    /** What a scanned page's running balance came to, when this import came from a scan. */
    var balance by mutableStateOf<BalanceCheck?>(null)
    var scanNotes by mutableStateOf<List<String>>(emptyList())
    /** How an ambiguous numeric date on a scanned page is read. */
    var dayFirst by mutableStateOf(true)
    /** Photographed statement pages waiting to be read, in the order they were taken. */
    var pages by mutableStateOf<List<String>>(emptyList())
    fun clear() {
        document = null; sourceUri = null; account = ""; mapping = StatementMapping()
        stage = "mapping"; rows = emptyList(); selected = emptySet(); loading = false
        notice = null; allowDuplicates = false; batch = null; imported = 0; progress = 0 to 0
        balance = null; scanNotes = emptyList(); dayFirst = true; pages = emptyList()
    }
}

package jm.yardmoney.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate
import jm.yardmoney.core.*
import jm.yardmoney.data.*

@Composable
internal fun ReferenceDataPage(
    back: () -> Unit,
    add: (ShoppingItem) -> Unit,
    manual: () -> Unit,
    hasDraft: Boolean,
) {
    val model: ReferenceDataViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val barcode by model.barcode.collectAsStateWithLifecycle()
    var scanning by rememberSaveable { mutableStateOf(false) }
    var manualBarcode by rememberSaveable { mutableStateOf(false) }
    val importFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(model::preview)
        }
    val template =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri
            ->
            uri?.let(model::template)
        }
    LaunchedEffect(model) { model.load() }
    ReferenceDataContent(
        state,
        barcode,
        model::setBarcode,
        model::lookup,
        back,
        add,
        manual,
        hasDraft,
        {
            importFile.launch(
                arrayOf(
                    "text/*",
                    "application/csv",
                    "application/vnd.ms-excel",
                    "application/octet-stream",
                )
            )
        },
        { template.launch("yardmoney-price-template.csv") },
        model::confirmImport,
        model::dismissPreview,
        model::clear,
        model::load,
        showManualBarcode = manualBarcode,
        enterBarcode = { manualBarcode = true },
        scan = {
            manualBarcode = false
            scanning = true
        },
    )
    if (scanning)
        BarcodeCamera(
            onDismiss = { scanning = false },
            onManual = {
                scanning = false
                manualBarcode = true
            },
            onDetected = { code ->
                scanning = false
                model.acceptScan(code)
            },
        )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReferenceDataContent(
    state: ReferenceDataState,
    barcode: String,
    setBarcode: (String) -> Unit,
    lookup: (Boolean) -> Unit,
    back: () -> Unit,
    add: (ShoppingItem) -> Unit,
    manual: () -> Unit,
    hasDraft: Boolean,
    importFile: () -> Unit,
    template: () -> Unit,
    confirmImport: () -> Unit,
    dismissPreview: () -> Unit,
    clear: () -> Unit,
    retry: () -> Unit,
    today: LocalDate = LocalDate.now(),
    showManualBarcode: Boolean = false,
    enterBarcode: () -> Unit = {},
    scan: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var clearDialog by rememberSaveable { mutableStateOf(false) }
    val prices = state.library?.prices.orEmpty()
    val groups =
        remember(prices, query) {
            val words = normalizedShopName(query).split(' ').filter { it.isNotBlank() }
            prices
                .filter { price ->
                    words.all {
                        it in normalizedShopName("${price.label} ${price.store} ${price.area}")
                    }
                }
                .groupBy { it.productKey }
                .toSortedMap()
        }
    LazyColumn(
        Modifier.widthIn(max = 840.dp).fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ShopHeading("Price guide", back) }
        item {
            Text(
                "Dated store prices and product details for your next shop.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                listOf("Prices", "Barcode", "Sources").forEachIndexed { index, label ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(label, maxLines = 1, softWrap = false) },
                    )
                }
            }
        }
        if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        state.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
        state.message?.let { message -> item { Text(message) } }
        state.library?.warning?.let { warning ->
            item { Text(warning, color = MaterialTheme.colorScheme.error) }
        }
        when (tab) {
            0 -> {
                item {
                    MoneyCard {
                        Text(
                            "Jamaican grocery prices",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "CAC sample · 10 products at 3 Corporate Area stores\nSurveyed September 2–3, 2026"
                        )
                        Text(
                            "Tax included where applicable. Prices may have changed.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "${shopCount(prices.size, "observation")} · ${state.library?.importedCount ?: 0} imported",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (state.library == null && !state.busy)
                            TextButton(retry) { Text("Load price guide") }
                        OutlinedButton(
                            importFile,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.FileUpload, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Import price CSV")
                        }
                        TextButton(template, enabled = !state.busy) { Text("Save CSV template") }
                        Text(
                            "For newer prices, fill in the CSV template. Convert PDFs and other formats first.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        query,
                        { query = it.take(160) },
                        label = { Text("Search product, brand, store or area") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                if (groups.isEmpty() && state.library != null)
                    item { Text("No matching observations. Try a different product or store.") }
                items(groups.entries.toList(), key = { it.key }) { (_, observations) ->
                    ReferencePriceCard(observations, today, !state.busy, hasDraft) {
                        add(referenceShoppingItem(it))
                    }
                }
            }
            1 -> {
                item {
                    MoneyCard {
                        Text(
                            "Scan a product",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "Point your camera at a package barcode to find its name, brand and size. Coverage varies; prices are not included."
                        )
                        Button(
                            scan,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Default.QrCodeScanner, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Scan barcode")
                        }
                        if (showManualBarcode) {
                            OutlinedTextField(
                                barcode,
                                setBarcode,
                                label = { Text("Product barcode") },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                            Button(
                                { lookup(false) },
                                enabled = !state.busy && barcode.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Look up barcode")
                            }
                        } else {
                            if (barcode.isNotBlank())
                                Text(
                                    "Barcode: $barcode",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            TextButton(enterBarcode, enabled = !state.busy) {
                                Text("Enter barcode instead")
                            }
                        }
                        Text(
                            "After scanning, lookup sends the barcode to Open Food Facts. Images and financial records stay on this device. Saved results work offline.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(manual, enabled = !state.busy) { Text("Enter item manually") }
                    }
                }
                state.lookup?.let { result ->
                    item {
                        MoneyCard {
                            Text(result.product.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                listOf(result.product.brand, result.product.packSize)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                    .ifBlank { "Brand and pack size not supplied" }
                            )
                            Text(
                                "${if (result.cached) "Saved on this device" else "Retrieved online"} · ${readableDate(result.product.fetchedAt.take(10))}"
                            )
                            result.message?.let { Text(it) }
                            Text(
                                "Check the package before adding. Product details do not establish a matching store price.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Button(
                                { add(barcodeShoppingItem(result.product)) },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    if (hasDraft) "Add product to current draft"
                                    else "Start list with this product"
                                )
                            }
                            TextButton({ lookup(true) }, enabled = !state.busy) {
                                Text("Refresh product online")
                            }
                            ReferenceLink(
                                "View product on Open Food Facts",
                                result.product.sourceUrl,
                            )
                        }
                    }
                }
                item {
                    MoneyCard {
                        Text(
                            "Open Food Facts attribution",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Product database: Open Food Facts contributors, ODbL. Individual contents: Database Contents License. Product details are community supplied and may be incomplete.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        ReferenceLink(
                            "Data licenses and reuse terms",
                            "https://world.openfoodfacts.org/terms-of-use",
                        )
                    }
                }
            }
            2 -> {
                item {
                    MoneyCard {
                        Text(
                            "Official reference sources",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "These links open the publisher’s site. Exchange rates, inflation and utility tariffs are not automatically imported or used to calculate your balance."
                        )
                        ReferenceLink(
                            "CAC grocery surveys and price enquiries",
                            "https://cac.gov.jm/portal/",
                        )
                        ReferenceLink(
                            "STATIN monthly inflation",
                            "https://new.statinja.gov.jm/CPI.aspx",
                        )
                        ReferenceLink(
                            "Bank of Jamaica exchange rates",
                            "https://boj.org.jm/market/foreign-exchange/",
                        )
                        ReferenceLink(
                            "NWC water and sewerage rates",
                            "https://pay.nwcjamaica.com/rate.php",
                        )
                        ReferenceLink("JPS fuel rates", "https://www.jpsco.com/fuel-rates/")
                        Text(
                            "Open Prices is a separate community price database. Jamaican coverage has not been verified; its prices are not included in this guide.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        ReferenceLink("Explore Open Prices", "https://prices.openfoodfacts.org/")
                    }
                }
                item {
                    MoneyCard {
                        Text(
                            "Manage saved reference data",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            "Clear imported prices and cached barcode results. This keeps the bundled CAC survey and your saved shopping lists."
                        )
                        OutlinedButton({ clearDialog = true }, enabled = !state.busy) {
                            Text("Clear saved reference data")
                        }
                    }
                }
            }
        }
    }
    state.preview?.let { preview ->
        AlertDialog(
            onDismissRequest = { if (!state.busy) dismissPreview() },
            title = { Text("Import these prices?") },
            text = {
                Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "${preview.size} observations · ${preview.map { it.productKey }.distinct().size} products · ${preview.map { it.store to it.area }.distinct().size} stores"
                    )
                    Text(
                        "Observed ${preview.minOf { it.observedDate }} to ${preview.maxOf { it.observedDate }}"
                    )
                    Text(
                        "${preview.count { it.isOld(today) }} observations are over 30 days old. Check their sources before using an estimate."
                    )
                    Text(
                        "Matching observations replace the same product/store/date/source entry. Other observations are kept. No transactions are created."
                    )
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(confirmImport, enabled = !state.busy) { Text("Import prices") }
            },
            dismissButton = {
                TextButton(dismissPreview, enabled = !state.busy) { Text("Cancel") }
            },
        )
    }
    if (clearDialog)
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text("Clear saved reference data?") },
            text = {
                Text(
                    "Imported prices and saved barcode details will be removed. Your financial records and lists are kept."
                )
            },
            confirmButton = {
                TextButton(
                    {
                        clearDialog = false
                        clear()
                    },
                    enabled = !state.busy,
                ) {
                    Text("Clear reference data")
                }
            },
            dismissButton = { TextButton({ clearDialog = false }) { Text("Cancel") } },
        )
}

@Composable
private fun ReferencePriceCard(
    observations: List<ReferencePrice>,
    today: LocalDate,
    enabled: Boolean,
    hasDraft: Boolean,
    use: (ReferencePrice) -> Unit,
) {
    var expanded by rememberSaveable(observations.first().productKey) { mutableStateOf(false) }
    // Keep dated history in storage; comparisons show only each store's latest observation.
    val latest =
        observations
            .groupBy { it.store to it.area }
            .values
            .map { rows -> rows.maxBy { it.observedDate } }
            .sortedBy { it.priceMinor }
    MoneyCard {
        Text(observations.first().label, style = MaterialTheme.typography.titleMedium)
        val low = latest.minOf { it.priceMinor }
        val high = latest.maxOf { it.priceMinor }
        Text(
            "${Money.format(low)}${if (low == high) "" else " – ${Money.format(high)}"} · ${shopCount(latest.size, "surveyed store")}"
        )
        if (latest.any { it.isOld(today) })
            Text(
                "Includes prices over 30 days old",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        TextButton({ expanded = !expanded }) {
            Text(if (expanded) "Hide store prices" else "Compare store prices")
        }
        if (expanded)
            latest.forEach { price ->
                HorizontalDivider()
                Text("${price.store} · ${price.area}", style = MaterialTheme.typography.titleSmall)
                Text("${Money.format(price.priceMinor)} per ${price.packSize}")
                Text(
                    "${price.source} · observed ${readableDate(price.observedDate)}${if (price.isOld(today)) " · over 30 days old" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                )
                ReferenceLink("View price source", price.sourceUrl)
                OutlinedButton(
                    { use(price) },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (hasDraft) "Add estimate to current draft"
                        else "Start list with this estimate"
                    )
                }
            }
    }
}

internal fun referenceShoppingItem(price: ReferencePrice) =
    ShoppingItem(
        FinanceRepository.id(),
        "",
        price.label.take(120),
        "1",
        null,
        price.priceMinor,
        false,
        category = if (price.product.contains("bleach", true)) "Household" else "Groceries",
        note =
            "Estimate: ${price.store}, ${price.area}; ${price.source}; observed ${price.observedDate}; pack ${price.packSize}. ${price.sourceUrl}"
                .take(500),
    )

internal fun barcodeShoppingItem(product: BarcodeProduct) =
    ShoppingItem(
        FinanceRepository.id(),
        "",
        product.label,
        "1",
        null,
        null,
        false,
        category = "Groceries",
        note =
            "Open Food Facts contributors (ODbL); barcode ${product.barcode}; retrieved ${product.fetchedAt.take(10)}. ${product.sourceUrl}"
                .take(500),
    )

@Composable
private fun ReferenceLink(label: String, url: String) {
    val handler = LocalUriHandler.current
    var failed by remember { mutableStateOf(false) }
    TextButton({ failed = runCatching { handler.openUri(url) }.isFailure }) { Text(label) }
    if (failed)
        Text(
            "Could not open the source. Enable a browser and try again.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
}

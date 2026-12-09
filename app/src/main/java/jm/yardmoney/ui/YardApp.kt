package jm.yardmoney.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import jm.yardmoney.AppModel
import jm.yardmoney.Prefs
import jm.yardmoney.core.*
import jm.yardmoney.data.*
import jm.yardmoney.navigationPrefs
import jm.yardmoney.sharedCapture

@Composable
fun YardApp(
    model: AppModel = viewModel(),
    pendingCapture: Intent? = null,
    captureConsumed: (Intent) -> Unit = {},
) {
    val data by model.snapshot.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    // Delegated State cannot be smart-cast; read once so the branches below are null-safe.
    val current: FinanceSnapshot? = data
    val message: String? = error
    YardTheme {
        CompositionLocalProvider(LocalSaving provides busy) {
            Surface(Modifier.fillMaxSize()) {
                when {
                    current == null ->
                        Column(
                            Modifier.safeDrawingPadding().padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Text(
                                "YardMoney",
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (message == null) LoadingBudget()
                            else DataUnavailable(model, message)
                        }
                    current.ledger.profile == null -> SetupPage(model, busy)
                    else -> MainPages(model, current, busy, pendingCapture, captureConsumed)
                }
                if (message != null && current != null)
                    AlertDialog(
                        onDismissRequest = { model.error.value = null },
                        icon = { Icon(Icons.Default.ErrorOutline, null) },
                        title = { Text("Please check this") },
                        text = { Text(message) },
                        confirmButton = {
                            TextButton(
                                onClick = { model.error.value = null },
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Text("OK")
                            }
                        },
                    )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainPages(
    model: AppModel,
    data: FinanceSnapshot,
    busy: Boolean,
    pendingCapture: Intent?,
    captureConsumed: (Intent) -> Unit,
) {
    val navigationTabs = rememberNavigationTabs()
    var tab by rememberSaveable { mutableStateOf("Home") }
    var planTab by rememberSaveable { mutableStateOf("Overview") }
    var planJump by rememberSaveable { mutableStateOf(0) }
    // Back from another tab returns to Home before leaving the app. Registered first, so the
    // shopping page's own handlers (declared later) take priority while they are active.
    BackHandler(enabled = tab != "Home") { tab = "Home" }
    var cashOut by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var draftId by rememberSaveable { mutableStateOf<String?>(null) }
    var payCommitId by rememberSaveable { mutableStateOf<String?>(null) }
    var quickDraftValues by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    val quickAddState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var returnToQuickAdd by rememberSaveable { mutableStateOf(false) }
    var alertText by rememberSaveable { mutableStateOf("") }
    var statementUri by rememberSaveable { mutableStateOf<String?>(null) }
    var txKind by rememberSaveable { mutableStateOf("EXPENSE") }
    var camera by remember { mutableStateOf(false) }
    var cropUri by rememberSaveable { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
            if (uri != null) cropUri = uri.toString()
        }
    val scanProgress by model.scanProgress.collectAsStateWithLifecycle()
    val prefs = LocalContext.current.navigationPrefs()
    var selectedAccount by rememberSaveable {
        mutableStateOf(prefs.getString(Prefs.ACCOUNT_SCOPE, null))
    }
    val scope = selectedAccount?.takeIf { id -> data.ledger.accounts.any { it.account.id == id } }
    val view = remember(data, scope) { scopedFinance(data, scope) }
    fun selectAccount(id: String?) {
        selectedAccount = id
        prefs.edit { putString(Prefs.ACCOUNT_SCOPE, id) }
    }
    val today = model.repo.today
    // New shares wait until the current editor is closed, preserving an unfinished record.
    LaunchedEffect(pendingCapture, form, quickAdd, camera, cropUri, draftId, busy) {
        if (
            pendingCapture != null &&
                form == null &&
                !quickAdd &&
                !camera &&
                cropUri == null &&
                draftId == null &&
                !busy
        ) {
            try {
                val capture = sharedCapture(pendingCapture)
                when (capture?.type) {
                    "text" -> {
                        alertText = capture.text.orEmpty()
                        form = "paste"
                    }
                    "image" -> cropUri = capture.uri.toString()
                    "csv" -> {
                        statementUri = capture.uri.toString()
                        form = "statementImport"
                    }
                }
            } catch (e: Exception) {
                model.error.value = jm.yardmoney.userMessage(e)
            } finally {
                captureConsumed(pendingCapture)
            }
        }
    }
    // Transition content may retain a callback while a database snapshot changes.
    val latestData by rememberUpdatedState(data)
    val safe =
        remember(view, today) {
            safe(view, today)
        }
    val snack = rememberSuccessSnackbar(model.success)
    scanProgress?.let { progress ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Reading receipt") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(progress)
                }
            },
            confirmButton = {},
        )
    }
    val expanded =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 600.dp }
    HomeDesignTheme(enabled = tab in listOf("Home", "Activity", "Plan")) {
        Scaffold(
            snackbarHost = { SnackbarHost(snack) },
            topBar = {
                if (tab in listOf("Home", "Activity", "Plan"))
                    HomeHeader(
                        data.ledger.accounts,
                        scope,
                        busy,
                        ::selectAccount,
                        { tab = "Accounts" },
                        title = tab,
                    )
                else
                    Column {
                        CenterAlignedTopAppBar(
                            modifier = Modifier,
                            windowInsets =
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                                ),
                            title = {
                                Text(
                                    (if (tab == "Home") "YardMoney" else tab) +
                                        if (expanded && scope != null)
                                            " · " + view.ledger.accounts.first().account.name
                                        else "",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            },
                            actions = {
                                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
                            },
                        )
                        if (!expanded)
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                IdentityPicker(
                                    "Viewing",
                                    scope ?: "",
                                    listOf(
                                        IdentityOption(
                                            "",
                                            "All accounts",
                                            "Combined view",
                                            MoneyIdentity(Icons.Default.Wallet, 0xFF00865A),
                                        )
                                    ) +
                                        data.ledger.accounts.map {
                                            IdentityOption(
                                                it.account.id,
                                                it.account.name,
                                                Money.format(it.balanceMinor),
                                                accountIdentity(it.account),
                                            )
                                        },
                                    Modifier.weight(1f),
                                ) {
                                    selectAccount(it.takeIf { it.isNotBlank() })
                                }
                                IconButton(onClick = { tab = "Accounts" }) {
                                    Icon(Icons.Default.AccountBalanceWallet, "Account details")
                                }
                            }
                    }
            },
            bottomBar = {
                if (!expanded)
                    MoneyNavigation(
                        if (quickAdd) "Quick Add" else tab,
                        { tab = it },
                        { quickAdd = true },
                        addEnabled = !busy,
                        tabs = navigationTabs,
                    )
            },
        ) { inset ->
            Row(Modifier.padding(inset)) {
                if (expanded)
                    NavigationRail(
                        // Short landscape windows still expose every destination by scrolling the
                        // rail.
                        modifier =
                            Modifier.width(
                                    (96.dp * LocalDensity.current.fontScale).coerceIn(
                                        112.dp,
                                        192.dp,
                                    )
                                )
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        navigationTabs
                            .mapNotNull { name -> allMoneyDestinations.find { it.label == name } }
                            .forEach { destination ->
                                val label = destination.label
                                NavigationWithoutTapEffects {
                                    val interaction = remember { MutableInteractionSource() }
                                    val focused by interaction.collectIsFocusedAsState()
                                    NavigationRailItem(
                                        interactionSource = interaction,
                                        colors =
                                            NavigationRailItemDefaults.colors(
                                                selectedIconColor =
                                                    MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedTextColor =
                                                    MaterialTheme.colorScheme.primary,
                                                indicatorColor =
                                                    androidx.compose.ui.graphics.Color.Transparent,
                                                unselectedIconColor =
                                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor =
                                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                        selected = tab == label,
                                        onClick = {
                                            if (label == "Quick Add") quickAdd = true
                                            else tab = label
                                        },
                                        enabled = label != "Quick Add" || !busy,
                                        icon = {
                                            NavigationSelectionIcon(
                                                tab == label,
                                                destination.filled,
                                                destination.outlined,
                                                focused,
                                            )
                                        },
                                        label = { NavigationSelectionLabel(label, tab == label) },
                                    )
                                }
                            }
                        IconButton(onClick = { tab = "Accounts" }) {
                            Icon(Icons.Default.AccountBalanceWallet, "Account details")
                        }
                    }
                MenuTransition(destination = tab, modifier = Modifier.weight(1f)) { destination ->
                    fun openPage(route: String) {
                        when {
                            route == "settings" -> tab = "Settings"
                            route == "accounts" -> tab = "Accounts"
                            route == "activity" -> tab = "Activity"
                            route.startsWith("pay:") -> {
                                cashOut = false
                                payCommitId = route.substringAfter(':')
                                val commitment =
                                    latestData.ledger.commitments
                                        .firstOrNull { it.commitment.id == payCommitId }
                                        ?.commitment
                                if (commitment == null) {
                                    form = "missingRecord"
                                    payCommitId = null
                                    return
                                }
                                quickDraftValues = null
                                txKind = if (commitment.kind == "SAVINGS") "TRANSFER" else "EXPENSE"
                                form = "transaction"
                            }
                            route.startsWith("saveToSavings:") -> {
                                payCommitId = null
                                cashOut = false
                                txKind = "TRANSFER"
                                val source = latestData.ledger.accounts.firstOrNull { it.account.id == scope && it.account.kind != "SAVINGS" }
                                    ?: latestData.ledger.accounts.firstOrNull { it.account.kind != "SAVINGS" }
                                quickDraftValues = QuickAddDraft(Money.input(route.substringAfter(':').toLong()), "Move to savings", "Savings", "SAVINGS", source?.account?.id.orEmpty(), today.toString()).savedValues()
                                form = if(latestData.ledger.accounts.none { it.account.kind == "SAVINGS" }) "account" else "transaction"
                            }
                            route == "plan" -> tab = "Plan"
                            route == "transfer" || route == "cashOut" -> {
                                payCommitId = null
                                txKind = "TRANSFER"
                                quickDraftValues = null
                                cashOut = route == "cashOut"
                                form =
                                    if (
                                        cashOut &&
                                            (latestData.ledger.accounts.none {
                                                it.account.kind == "CASH"
                                            } ||
                                                latestData.ledger.accounts.none {
                                                    it.account.kind != "CASH"
                                                })
                                    )
                                        "account"
                                    else "transaction"
                            }
                            route.startsWith("repeat:") -> {
                                val tx =
                                    latestData.ledger.transactions.firstOrNull {
                                        it.id == route.substringAfter(':')
                                    }
                                if (tx != null) {
                                    payCommitId = null
                                    txKind = "EXPENSE"
                                    cashOut = false
                                    quickDraftValues =
                                        QuickAddDraft(
                                                Money.input(tx.amountMinor),
                                                tx.description,
                                                tx.category,
                                                tx.bucket,
                                                scope
                                                    ?: latestData.accountEntries
                                                        .firstOrNull { it.transactionId == tx.id }
                                                        ?.accountId
                                                        .orEmpty(),
                                                today.toString(),
                                            )
                                            .savedValues()
                                    form = "transaction"
                                }
                            }
                            route == "transaction" -> {
                                cashOut = false
                                payCommitId = null
                                txKind = "EXPENSE"
                                quickDraftValues = null
                                form = route
                            }
                            route == "statementImport" -> {
                                statementUri = null
                                form = route
                            }
                            else -> form = route
                        }
                    }
                    key(scope, destination) {
                        when (destination) {
                            "Home" -> DashboardPage(view, model.repo.today, scope, ::openPage)
                            "Activity" ->
                                ActivityPage(view, model.repo.today, ::openPage) { draftId = it }
                            "Plan" -> key(planJump) {
                                PlanPage(view, model.repo.today, scope, ::openPage, planTab) { gross, frequency, actual ->
                                    model.act { model.repo.saveIncome(gross, frequency, actual) }
                                }
                            }
                            "Accounts" ->
                                AccountsPage(
                                    view,
                                    model.repo.today,
                                    scope,
                                    ::openPage,
                                    ::selectAccount,
                                )
                            "Shop" -> ShoppingPage(model, view, safe, busy, snack)
                            "Insights" -> Page { ReportsPanel(model, view) }
                            "Search" -> SearchPage(view, ::openPage)
                            else -> SettingsPage(model, view) { openPage(it) }
                        }
                    }
                }
            }
        }
    }

    fun saveMerchantRule(pattern: String, category: String, bucket: String, account: String?) {
        model.act(successMessage = "Category rule saved") {
            val existing =
                data.categoryRules.firstOrNull {
                    it.pattern.equals(pattern.trim(), true) &&
                        it.matchType == "EXACT" &&
                        it.accountId == account
                }
            model.repo.saveCategoryRule(
                CategoryRule(
                    existing?.id ?: FinanceRepository.id(),
                    pattern,
                    "EXACT",
                    category,
                    bucket,
                    account,
                    existing?.createdAt ?: System.currentTimeMillis(),
                )
            )
        }
    }
    if (quickAdd)
        quickAddState.SaveableStateProvider("quickAdd") {
            QuickAddSheet(
                model,
                view,
                data.categoryRules.map { it.suggestion() },
                busy,
                dismiss = {
                    quickAdd = false
                    quickDraftValues = null
                    quickAddState.removeState("quickAdd")
                },
                resumedDraft = quickDraftValues?.let(QuickAddDraft::fromSaved),
                edit = { draft ->
                    returnToQuickAdd = true
                    quickDraftValues = draft.savedValues()
                    quickAdd = false
                    txKind = "EXPENSE"
                    payCommitId = null
                    form = "transaction"
                },
                action = { action ->
                    quickAdd = false
                    quickDraftValues = null
                    returnToQuickAdd = false
                    quickAddState.removeState("quickAdd")
                    when (action) {
                        QuickAddAction.PASTE -> {
                            alertText = ""
                            form = "paste"
                        }
                        QuickAddAction.SCAN -> form = "scan"
                        QuickAddAction.INCOME,
                        QuickAddAction.TRANSFER -> {
                            cashOut = false
                            txKind = action.name
                            payCommitId = null
                            form = "transaction"
                        }
                    }
                },
                saveRule = ::saveMerchantRule,
            )
        }

    if (form == "statementImport")
        StatementImportSheet(model, data, statementUri, busy) {
            statementUri = null
            form = null
        }

    if (form == "paste")
        AlertCaptureSheet(alertText, data, today, close = { form = null }) { kind, draft ->
            quickDraftValues = draft.savedValues()
            cashOut = false
            txKind = kind
            payCommitId = null
            form = "transaction"
        }

    if (form == "scan")
        AlertDialog(
            onDismissRequest = { form = null },
            title = { Text("Capture a receipt") },
            text = {
                Text(
                    "Use a flat receipt in good light. Every result stays a draft until you check it. You can also record a manual expense."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        form = null
                        camera = true
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Camera")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        form = null
                        picker.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Import photo")
                }
            },
        )
    if (camera)
        ReceiptCamera(
            onDismiss = { camera = false },
            onPhoto = { uri ->
                camera = false
                cropUri = uri.toString()
            },
        )
    cropUri?.let { uri ->
        ReceiptCrop(model, Uri.parse(uri), { cropUri = null }) { prepared ->
            cropUri = null
            model.importReceipt(prepared) { draftId = it }
        }
    }
    if (draftId != null)
        data.receipt.drafts
            .find { it.id == draftId }
            ?.let {
                ReceiptReview(
                    model,
                    data,
                    it,
                    busy,
                    close = { draftId = null },
                    rescanned = { newId -> draftId = newId },
                    initialAccountId = scope,
                )
            }
    if (form == "transaction") {
        val payable = data.ledger.commitments.find { it.commitment.id == payCommitId }?.commitment
        // A cancelled bill must not re-open as an unrelated expense after state restoration.
        if (payCommitId != null && payable == null)
            MissingRecordNotice {
                form = null
                payCommitId = null
            }
        else
            TransactionForm(
                model,
                data,
                txKind,
                payable,
                busy,
                initialAccountId = scope,
                cashOut = cashOut && txKind == "TRANSFER",
                initialDraft = quickDraftValues?.let(QuickAddDraft::fromSaved),
                rules = data.categoryRules.map { it.suggestion() },
                saveRule = ::saveMerchantRule,
                returnDraft =
                    if (returnToQuickAdd)
                        ({ draft ->
                            quickDraftValues = draft.savedValues()
                            form = null
                            payCommitId = null
                            quickAdd = true
                            returnToQuickAdd = false
                        })
                    else null,
            ) {
                quickDraftValues = null
                returnToQuickAdd = false
                quickAddState.removeState("quickAdd")
                form = null
                payCommitId = null
            }
    }
    MainForms(model, data, scope, busy, form) {
        if(it == "planIncome" || it == "planRecurring") {
            planTab = if(it == "planIncome") "Income" else "Recurring"
            planJump++
            tab = "Plan"
            form = null
        } else form = it
    }
}

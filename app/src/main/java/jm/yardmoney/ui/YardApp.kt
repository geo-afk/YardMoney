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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
                    // The app's type faces reach the pages and every sheet and form opened over them.
                    else ->
                        HomeDesignTheme {
                            MainPages(model, current, busy, pendingCapture, captureConsumed)
                        }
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
    var payLiabilityId by rememberSaveable { mutableStateOf<String?>(null) }
    var quickDraftValues by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    val quickAddState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var returnToQuickAdd by rememberSaveable { mutableStateOf(false) }
    var alertText by rememberSaveable { mutableStateOf("") }
    var statementUri by rememberSaveable { mutableStateOf<String?>(null) }
    // Whether the statement was shared as a page to scan, and whether to open on the camera.
    var statementScan by rememberSaveable { mutableStateOf(false) }
    var statementCamera by rememberSaveable { mutableStateOf(false) }
    // A shared photo could be a receipt or a statement page, so the app asks which.
    var sharedPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var txKind by rememberSaveable { mutableStateOf("EXPENSE") }
    // Set when a record was chosen from the Record sheet: one kind, from or to one account.
    var txFixed by rememberSaveable { mutableStateOf(false) }
    var txAccount by rememberSaveable { mutableStateOf<String?>(null) }
    var txDestination by rememberSaveable { mutableStateOf<String?>(null) }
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
    val scopeKind = scope?.let { id -> data.ledger.accounts.find { it.account.id == id }?.account?.kind }
    // The bar for the chosen account. Everyday accounts and "All accounts" keep the bar the person
    // set up; every other kind gets its own five slots, renamed to suit it.
    fun barFor(kind: String?) = accountBar(kind, navigationTabs)
    val (barTabs, barTitles) = barFor(scopeKind)
    fun selectAccount(id: String?) {
        // Switching keeps the slot: on a bank account's Plan, choosing a loan lands on its Payoff.
        val before = barFor(scopeKind).first
        val after = barFor(id?.let { chosen -> data.ledger.accounts.find { it.account.id == chosen }?.account?.kind }).first
        tab = tabAfterSwitch(tab, before, after)
        selectedAccount = id
        prefs.edit { putString(Prefs.ACCOUNT_SCOPE, id) }
    }
    val today = model.repo.today
    // New shares wait until the current editor is closed, preserving an unfinished record.
    LaunchedEffect(pendingCapture, form, quickAdd, camera, cropUri, draftId, busy, sharedPhoto) {
        if (
            pendingCapture != null &&
                form == null &&
                sharedPhoto == null &&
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
                    "image" -> sharedPhoto = capture.uri.toString()
                    "csv",
                    "pdf" -> {
                        statementUri = capture.uri.toString()
                        statementScan = capture.type == "pdf"
                        statementCamera = false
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
    fun openPage(route: String) {
        txFixed = false
        txAccount = null
        txDestination = null
        when {
            route == "settings" -> tab = "Settings"
            route == "record" -> form = "record"
            route.startsWith("record:") -> {
                // "record:EXPENSE" or "record:EXPENSE:Bills", the last part a category to start with.
                val kind = route.substringAfter(':').substringBefore(':')
                val presetCategory = route.substringAfter(':').substringAfter(':', "")
                val scoped =
                    latestData.ledger.accounts.firstOrNull {
                        it.account.id == scope
                    }
                val everyday =
                    latestData.ledger.accounts
                        .filter {
                            it.account.id != scope &&
                                canFundBudget(it.account.kind)
                        }
                        .sortedByDescending { it.account.included }
                        .firstOrNull()
                        ?.account
                        ?.id
                cashOut = false
                payCommitId = null
                quickDraftValues = null
                txFixed = true
                when {
                    // Money put into a savings-type account comes from an
                    // everyday one, so it is a transfer that lands here.
                    kind == "DEPOSIT" -> {
                        txKind = "TRANSFER"
                        txAccount = everyday
                        txDestination = scope
                    }
                    // Premiums and claims move through an everyday account.
                    scoped?.account?.kind == "INSURANCE" &&
                        kind in setOf("EXPENSE", "INCOME") -> {
                        txKind = kind
                        txAccount = everyday
                    }
                    else -> txKind = kind
                }
                if (presetCategory.isNotEmpty())
                    quickDraftValues =
                        QuickAddDraft(
                                "",
                                "",
                                presetCategory,
                                "NEEDS",
                                (txAccount ?: scope).orEmpty(),
                                today.toString(),
                            )
                            .savedValues()
                form = "transaction"
            }
            // Money taken from an emergency fund goes back to everyday money, with its reason kept
            // as the record's category: "emergencyUse" asks why, "emergencyUse:<reason>" records.
            route == "emergencyUse" -> form = "emergencyUse"
            route.startsWith("emergencyUse:") -> {
                val reason = route.substringAfter(':').takeIf { it in emergencyReasons } ?: "Other"
                val everyday =
                    latestData.ledger.accounts
                        .filter { it.account.id != scope && canFundBudget(it.account.kind) }
                        .sortedByDescending {
                            it.account.id == latestData.ledger.profile?.incomeAccountId
                        }
                        .firstOrNull()
                if (scope == null || everyday == null) {
                    form = if (everyday == null) "account:CURRENT" else "missingRecord"
                    return
                }
                cashOut = false
                payCommitId = null
                txFixed = true
                txKind = "TRANSFER"
                txAccount = scope
                txDestination = everyday.account.id
                quickDraftValues =
                    QuickAddDraft("", "Emergency: $reason", reason, "NEEDS", scope, today.toString())
                        .savedValues()
                form = "transaction"
            }
            // A correction to one account's balance, from that account's settings.
            route.startsWith("adjust:") -> {
                val accountId = route.substringAfter(':')
                if (latestData.ledger.accounts.none { it.account.id == accountId }) {
                    form = "missingRecord"
                    return
                }
                cashOut = false
                payCommitId = null
                quickDraftValues = null
                txFixed = true
                txKind = "ADJUSTMENT"
                txAccount = accountId
                form = "transaction"
            }
            // Adding cash: from a bank account, or cash someone handed over.
            route == "addCash" -> form = "addCash"
            route == "addCash:bank" -> {
                cashOut = false
                payCommitId = null
                quickDraftValues = null
                val bank =
                    latestData.ledger.accounts
                        .filter {
                            it.account.id != scope &&
                                it.account.kind != "CASH" &&
                                canFundBudget(it.account.kind)
                        }
                        .sortedByDescending {
                            it.account.id == latestData.ledger.profile?.incomeAccountId
                        }
                        .firstOrNull()
                if (bank == null) {
                    form = "account:CURRENT"
                    return
                }
                txFixed = true
                txKind = "TRANSFER"
                txAccount = bank.account.id
                txDestination = scope
                form = "transaction"
            }
            route == "addCash:given" -> {
                cashOut = false
                payCommitId = null
                txFixed = true
                txKind = "INCOME"
                txAccount = scope
                quickDraftValues =
                    QuickAddDraft(
                            "",
                            "Cash received",
                            "Cash received",
                            "NEEDS",
                            scope.orEmpty(),
                            today.toString(),
                        )
                        .savedValues()
                form = "transaction"
            }
            route.startsWith("tab:") -> tab = route.substringAfter(':')
            route == "income" -> {
                cashOut = false
                payCommitId = null
                txKind = "INCOME"
                quickDraftValues = null
                form = "transaction"
            }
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
                // A payment against something with a balance behind it is split
                // between its interest and the debt, so it gets its own sheet.
                val liability =
                    paymentDestinationAccountId(latestData, commitment)?.let { id ->
                        latestData.ledger.accounts.firstOrNull {
                            it.account.id == id && isLiabilityKind(it.account.kind)
                        }
                    }
                if (liability != null) {
                    payLiabilityId = liability.account.id
                    form = "payLiability"
                    return
                }
                payLiabilityId = null
                txKind = if (commitment.kind == "SAVINGS") "TRANSFER" else "EXPENSE"
                form = "transaction"
            }
            // Paying a loan or card with nothing reserved for it.
            route.startsWith("payLiability:") -> {
                cashOut = false
                payCommitId = null
                quickDraftValues = null
                val accountId = route.substringAfter(':')
                if (
                    latestData.ledger.accounts.none {
                        it.account.id == accountId &&
                            isLiabilityKind(it.account.kind)
                    }
                ) {
                    form = "missingRecord"
                    return
                }
                payLiabilityId = accountId
                form = "payLiability"
            }
            // Taking a hand: money leaves the pardna for an account you spend from. The payout prompt
            // adds where it goes and how much: "pardnaDraw:<pardna>:<destination>:<amount>".
            route.startsWith("pardnaDraw:") -> {
                val parts = route.substringAfter(':').split(':')
                val accountId = parts[0]
                val payoutTo = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
                val payoutMinor = parts.getOrNull(2)?.toLongOrNull()?.takeIf { it > 0 }
                val plan =
                    latestData.accountTypes.pardna(accountId)?.plan()?.takeIf {
                        runCatching { PardnaMath.validate(it) }.isSuccess
                    }
                if (plan == null) {
                    form = "missingRecord"
                    return
                }
                payCommitId = null
                cashOut = false
                txKind = "TRANSFER"
                txDestination = payoutTo
                quickDraftValues =
                    QuickAddDraft(
                            Money.input(payoutMinor ?: PardnaMath.drawMinor(plan)),
                            "Pardna hand",
                            "Pardna",
                            "SAVINGS",
                            accountId,
                            today.toString(),
                        )
                        .savedValues()
                form = "transaction"
            }
            // One bank account's savings share into one savings account:
            // "saveFrom:<bank>:<savings>:<amount>".
            route.startsWith("saveFrom:") -> {
                val (from, to, amount) =
                    route.substringAfter(':').split(':').let {
                        Triple(it.getOrNull(0), it.getOrNull(1), it.getOrNull(2)?.toLongOrNull())
                    }
                val accounts = latestData.ledger.accounts.map { it.account.id }.toSet()
                if (from !in accounts || to !in accounts || from == to || amount == null || amount <= 0) {
                    form = "missingRecord"
                    return
                }
                payCommitId = null
                cashOut = false
                txFixed = true
                txKind = "TRANSFER"
                txAccount = from
                txDestination = to
                quickDraftValues =
                    QuickAddDraft(
                            Money.input(amount),
                            "Move to savings",
                            "Savings",
                            "SAVINGS",
                            from.orEmpty(),
                            today.toString(),
                        )
                        .savedValues()
                form = "transaction"
            }
            route.startsWith("saveToSavings:") -> {
                payCommitId = null
                cashOut = false
                txKind = "TRANSFER"
                val source =
                    latestData.ledger.accounts.firstOrNull {
                        it.account.id == scope && it.account.kind != "SAVINGS"
                    }
                        ?: latestData.ledger.accounts.firstOrNull {
                            it.account.kind != "SAVINGS"
                        }
                quickDraftValues =
                    QuickAddDraft(
                            Money.input(route.substringAfter(':').toLong()),
                            "Move to savings",
                            "Savings",
                            "SAVINGS",
                            source?.account?.id.orEmpty(),
                            today.toString(),
                        )
                        .savedValues()
                form =
                    if (
                        latestData.ledger.accounts.none {
                            it.account.kind == "SAVINGS"
                        }
                    )
                        "account:SAVINGS"
                    else "transaction"
            }
            route == "quickAdd" -> quickAdd = true
            route == "plan" -> tab = "Plan"
            route in setOf("Insights", "Shop", "Search") -> tab = route
            route == "transfer" || route == "cashOut" || route.startsWith("cashOut:") -> {
                payCommitId = null
                txKind = "TRANSFER"
                quickDraftValues = null
                cashOut = route.startsWith("cashOut")
                // From a cash account's home the cash comes into that account, from a bank.
                txDestination = route.substringAfter("cashOut:", "").ifEmpty { null }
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
                        if (latestData.ledger.accounts.none { it.account.kind == "CASH" })
                            "account:CASH"
                        else "account:CURRENT"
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
            route == "statementImport" || route == "statementScan" -> {
                statementUri = null
                statementScan = false
                statementCamera = route == "statementScan"
                form = "statementImport"
            }
            else -> form = route
        }
    }
    val expanded =
        with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 600.dp }
    // One header on every tab; colours and type come from the theme around MainPages.
    run {
        Scaffold(
            snackbarHost = { SnackbarHost(snack) },
            topBar = {
                HomeHeader(
                    data.ledger.accounts,
                    scope,
                    busy,
                    ::selectAccount,
                    { tab = "Accounts" },
                    title = barTitles[tab] ?: if (tab == "SavingFor") "Saving for" else tab,
                    // Every tab except More shows figures for the chosen account, so the picker
                    // stays visible wherever the scope applies.
                    showPicker = tab != "More",
                )
            },
            bottomBar = {
                if (!expanded)
                    MoneyNavigation(tab, { tab = it }, tabs = barTabs, titles = barTitles)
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
                        barTabs
                            .mapNotNull { name -> navigationDestination(name) }
                            .forEach { destination ->
                                val label = destination.label
                                val title = barTitles[label] ?: label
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
                                        onClick = { tab = label },
                                        icon = {
                                            NavigationSelectionIcon(
                                                tab == label,
                                                destination.filled,
                                                destination.outlined,
                                                focused,
                                            )
                                        },
                                        label = { NavigationSelectionLabel(title, tab == label) },
                                    )
                                }
                            }
                        if ("Accounts" !in barTabs)
                            IconButton(onClick = { tab = "Accounts" }) {
                                Icon(Icons.Default.AccountBalanceWallet, "Account details")
                            }
                    }
                MenuTransition(destination = tab, modifier = Modifier.weight(1f)) { destination ->
                    key(scope, destination) {
                        when (destination) {
                            "Home" ->
                                if (scopeKind != null && hasAccountHome(scopeKind))
                                    AccountHome(data, view, model.repo.today, ::openPage)
                                else DashboardPage(view, model.repo.today, scope, ::openPage)
                            "Activity" ->
                                ActivityPage(view, model.repo.today, ::openPage, { draftId = it }, scope)
                            "Plan" ->
                                key(planJump) {
                                    PlanPage(view, model.repo.today, scope, ::openPage, planTab) {
                                        gross,
                                        frequency,
                                        actual ->
                                        model.act {
                                            model.repo.saveIncome(gross, frequency, actual)
                                        }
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
                            in accountToolDestinations.map { it.label } ->
                                AccountToolPage(destination, data, view, scope, model.repo.today, ::openPage)
                            // Settings are the whole app's, so they see every account.
                            else -> SettingsPage(model, data) { openPage(it) }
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
        StatementImportSheet(
            model,
            data,
            statementUri,
            busy,
            initialIsScan = statementScan,
            initialAccount = scope,
            startCamera = statementCamera,
        ) {
            statementUri = null
            statementScan = false
            statementCamera = false
            form = null
        }

    sharedPhoto?.let { photo ->
        AlertDialog(
            onDismissRequest = { sharedPhoto = null },
            title = { Text("What is this photo?") },
            text = {
                Text(
                    "A receipt is one purchase, read item by item. A statement page is many records, checked against its running balance."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        sharedPhoto = null
                        cropUri = photo
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Receipt")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        sharedPhoto = null
                        statementUri = photo
                        statementScan = true
                        statementCamera = false
                        form = "statementImport"
                    },
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Statement page")
                }
            },
        )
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
    if (form == "payLiability") {
        val liability =
            data.ledger.accounts.firstOrNull {
                it.account.id == payLiabilityId && isLiabilityKind(it.account.kind)
            }
        val payable = data.ledger.commitments.find { it.commitment.id == payCommitId }?.commitment
        // A cancelled bill or a deleted account must not re-open as an unrelated payment.
        if (liability == null || (payCommitId != null && payable == null))
            MissingRecordNotice {
                form = null
                payCommitId = null
                payLiabilityId = null
            }
        else
            LiabilityPaymentSheet(model, data, liability, payable, busy, scope) {
                form = null
                payCommitId = null
                payLiabilityId = null
            }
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
                initialAccountId = txAccount ?: scope,
                cashOut = cashOut && txKind == "TRANSFER",
                fixedKind = txFixed,
                initialDestinationId = txDestination,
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
                txFixed = false
                txAccount = null
                txDestination = null
            }
    }
    if (form == "record")
        RecordSheet(
            latestData,
            scope,
            model.repo.today,
            close = { form = null },
            switchAccount = { id ->
                selectAccount(id)
                // The sheet stays open on the newly chosen account.
                form = "record"
            },
        ) { route ->
            form = null
            openPage(route)
        }
    if (form == "addCash")
        AddCashSheet(close = { form = null }) { route ->
            form = null
            openPage(route)
        }
    if (form == "emergencyUse")
        EmergencyReasonSheet(close = { form = null }) { reason ->
            form = null
            openPage("emergencyUse:$reason")
        }
    form?.takeIf { it.startsWith("fileClaim:") }?.let { route ->
        FileClaimSheet(model, data, route.substringAfter(':'), busy) { form = null }
    }
    form?.takeIf { it.startsWith("claim:") }?.let { route ->
        ClaimSheet(model, data, route.substringAfter(':'), busy) { form = null }
    }
    form?.takeIf { it.startsWith("cashStatement:") }?.let { route ->
        AccountStatementSheet(model, data, route.substringAfter(':')) { form = null }
    }
    MainForms(model, data, scope, busy, form) {
        if (it == "planIncome" || it == "planRecurring") {
            planTab = if (it == "planIncome") "Income" else "Recurring"
            planJump++
            tab = "Plan"
            form = null
        } else if (it?.startsWith("adjust:") == true) {
            // Fixing a balance opens the record form, which is MainPages' to show.
            form = null
            openPage(it)
        } else form = it
    }
}

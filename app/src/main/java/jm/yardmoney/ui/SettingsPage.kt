package jm.yardmoney.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import jm.yardmoney.AppModel
import jm.yardmoney.Prefs
import jm.yardmoney.appearancePrefs
import jm.yardmoney.core.Money
import jm.yardmoney.data.FinanceSnapshot
import jm.yardmoney.data.Profile

@Composable
internal fun SettingsPage(model: AppModel, data: FinanceSnapshot, open: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val inBar = rememberNavigationTabs()
    Page {
        MoreShortcuts(
            buildList {
                if ("Insights" !in inBar)
                    add(
                        MoreShortcut(
                            "Insights",
                            "Spending, income and goals",
                            Icons.Default.Insights,
                            "Insights",
                        )
                    )
                if ("Shop" !in inBar)
                    add(
                        MoreShortcut(
                            "Shop",
                            "Lists, prices and receipts",
                            Icons.Default.ShoppingCart,
                            "Shop",
                        )
                    )
                if ("Accounts" !in inBar)
                    add(
                        MoreShortcut(
                            "Accounts",
                            "Balances, add or edit",
                            Icons.Default.AccountBalanceWallet,
                            "accounts",
                        )
                    )
                add(
                    MoreShortcut(
                        "Scan a receipt",
                        "Camera or image",
                        Icons.AutoMirrored.Filled.ReceiptLong,
                        "scan",
                    )
                )
                if ("Search" !in inBar)
                    add(MoreShortcut("Search", "Find any record", Icons.Default.Search, "Search"))
            },
            open,
        )
        SectionHeading("Settings")
        data.ledger.profile?.let { profile ->
            DropdownField(
                "Spending period",
                profile.spendingPeriod,
                linkedMapOf(
                    "DAILY" to "Daily",
                    "WEEKLY" to "Weekly",
                    "MONTHLY" to "Monthly",
                    "YEARLY" to "Yearly",
                ),
            ) { period ->
                model.act { model.repo.setSpendingPeriod(period) }
            }
        }
        fun toggle(title: String) {
            expanded = if (expanded == title) null else title
        }
        data.ledger.profile?.let { profile ->
            SettingsGroup(
                "Profile",
                profile.name.ifBlank { "Your name and pay details" },
                Icons.Default.Person,
                expanded == "Profile",
                { toggle("Profile") },
            ) {
                ProfileSummary(profile)
                IncomeAccountChoice(model, data, profile)
                FilledTonalButton(
                    onClick = { open("profile") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(Icons.Default.Edit, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Edit profile")
                }
            }
        }
        SettingsGroup(
            "Appearance",
            "Theme, corners, spacing and animation",
            Icons.Default.Palette,
            expanded == "Appearance",
            { toggle("Appearance") },
        ) {
            AppearancePanel()
        }
        SettingsGroup(
            "Category rules",
            "Merchant shortcuts for faster recording",
            Icons.Default.Category,
            expanded == "Category rules",
            { toggle("Category rules") },
        ) {
            InfoNote(
                "Your choices are saved only on this device and included in encrypted backups."
            )
            FilledTonalButton(
                onClick = { open("categoryRules") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Manage category rules")
            }
        }
        SettingsGroup(
            "Navigation",
            "Choose your shortcuts",
            Icons.Default.Apps,
            expanded == "Navigation",
            { toggle("Navigation") },
        ) {
            NavigationPreferences()
            CashRecurringSetting()
            FilledTonalButton(
                onClick = { open("quickAdd") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Default.Bolt, null)
                Spacer(Modifier.width(8.dp))
                Text("Quick add")
            }
            InfoNote(
                "Quick add reads a whole record from one line, such as \"1200 groceries cash\". " +
                    "It is on Home's actions and here."
            )
        }
        SettingsGroup(
            "Receipt layout",
            "How saved receipts look",
            Icons.AutoMirrored.Filled.ReceiptLong,
            expanded == "Receipt layout",
            { toggle("Receipt layout") },
        ) {
            ReceiptSettings()
            InfoNote("Saved receipts and unfinished scans are in Shop.")
        }
        SettingsGroup(
            "Notifications",
            "Private reminders for upcoming bills",
            Icons.Default.Notifications,
            expanded == "Notifications",
            { toggle("Notifications") },
        ) {
            ReminderSetting()
        }
        SettingsGroup(
            "Security & privacy",
            "App lock and on-device protection",
            Icons.Default.Lock,
            expanded == "Security & privacy",
            { toggle("Security & privacy") },
        ) {
            AppLockSetting()
            InfoNote(
                "Your database is encrypted on this device. New receipt scans retain extracted text without storing the photo. Receipt recognition and barcode decoding run on this device. Barcode camera frames are not saved or uploaded. Optional product lookups send the scanned or entered barcode to Open Food Facts and save product details on this device. Financial records are not sent. No YardMoney usage tracking, bank connections or account required."
            )
            InfoNote(
                "Scanning uses Google's ML Kit. Review its privacy information alongside YardMoney's notices."
            )
            var linkFailed by remember { mutableStateOf(false) }
            TextButton(
                onClick = {
                    // Throws when no browser is installed or enabled; explain instead of crashing.
                    linkFailed =
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(
                                        "https://developers.google.com/ml-kit/android-data-disclosure"
                                    ),
                                )
                            )
                        }
                            .isFailure
                },
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Receipt-scanning privacy information")
            }
            if (linkFailed)
                Text(
                    "No web browser is available. Search for \"ML Kit data disclosure\" on another device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
        }
        SettingsGroup(
            "Bring in records",
            "Scan or import a bank statement",
            Icons.Default.Description,
            expanded == "Bring in records",
            { toggle("Bring in records") },
        ) {
            InfoNote(
                "Photograph the pages, or choose a PDF or CSV your bank gave you. Every row is checked " +
                    "and shown to you before anything is added. Activity and Home have the same button."
            )
            FilledTonalButton(
                onClick = { open("statementImport") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(Icons.Default.Description, null)
                Spacer(Modifier.width(8.dp))
                Text("Import or scan a statement")
            }
        }
        SettingsGroup(
            "Backup & data",
            "Encrypted backup, export and deletion",
            Icons.Default.Backup,
            expanded == "Backup & data",
            { toggle("Backup & data") },
        ) {
            BackupPanel(model)
            DataControls(model)
        }
        SettingsGroup(
            "About YardMoney",
            "Version and account availability",
            Icons.Default.Info,
            expanded == "About YardMoney",
            { toggle("About YardMoney") },
        ) {
            Text(
                "YardMoney · ${jm.yardmoney.BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.titleMedium,
            )
            InfoNote(
                "Optional accounts and cloud backup are planned for the first public release. This pilot supports encrypted file backups; no remote account is connected."
            )
        }
    }
}

@Composable
internal fun SettingsGroup(
    title: String,
    summary: String,
    icon: ImageVector,
    expanded: Boolean,
    toggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = LocalMotion.current
    val rotation by
        animateFloatAsState(
            if (expanded) 180f else 0f,
            animationSpec = motion.floatSpec(),
            label = "Settings chevron",
        )
    Card(
        Modifier.fillMaxWidth().animateContentSize(tween(motion.duration())),
        shape = RoundedCornerShape(28.dp),
        colors =
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Surface(
            onClick = toggle,
            color =
                if (expanded) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor =
                if (expanded) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier.fillMaxWidth().semantics {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                },
        ) {
            Row(
                Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(24.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(summary, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Default.ExpandMore, null, Modifier.rotate(rotation))
            }
        }
        AnimatedVisibility(
            expanded,
            enter = fadeIn(tween(motion.duration())) + expandVertically(tween(motion.duration())),
            exit = fadeOut(tween(motion.duration())) + shrinkVertically(tween(motion.duration())),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(LocalLayoutSpacing.current),
                content = content,
            )
        }
    }
}

/**
 * Where pay lands. Every account is offered, a bank account added a minute ago included, since the
 * list is read from the accounts as they are now. The choice is the account income starts in.
 */
@Composable
private fun IncomeAccountChoice(model: AppModel, data: FinanceSnapshot, profile: Profile) {
    val options =
        linkedMapOf("" to "Not chosen") +
            data.ledger.accounts.associate {
                it.account.id to "${it.account.name} · ${accountKindLabel(it.account.kind)}"
            }
    val chosen = profile.incomeAccountId?.takeIf { it in options } ?: ""
    DropdownField("Where your income goes", chosen, options) { id ->
        if (id != chosen) model.act { model.repo.setIncomeAccount(id.ifEmpty { null }) }
    }
    Text(
        if (chosen.isEmpty()) "Choose the account your pay lands in. New income starts there."
        else "New income starts in this account. You can still pick another when you record it.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A cash account's Plan shows only Overview unless this is on. */
@Composable
private fun CashRecurringSetting() {
    val context = LocalContext.current
    var shown by remember {
        mutableStateOf(context.appearancePrefs().getBoolean(Prefs.CASH_RECURRING, false))
    }
    Tick("Show Recurring on cash accounts", shown) { value ->
        shown = value
        context.appearancePrefs().edit().putBoolean(Prefs.CASH_RECURRING, value).apply()
    }
    Text(
        "Off, a cash account's Plan shows only its Overview. Turn this on to plan regular cash " +
            "payments there too.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ProfileSummary(profile: Profile) {
    val rows = buildList {
        add("Name" to profile.name.ifBlank { "Not set" })
        add(
            "Take-home pay" to
                if (profile.typicalNetMinor == 0L) "Not set"
                else Money.format(profile.typicalNetMinor)
        )
        add("Paid" to (payFrequencyLabels[profile.frequency] ?: profile.frequency))
        if (profile.frequency == "MONTHLY") add("Pay day" to profile.anchorDay.toString())
        if (profile.frequency == "TWICE_MONTHLY")
            add("Pay days" to "${profile.anchorDay} and ${profile.secondDay}")
        add("Next payday" to profile.nextPayday)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { (label, value) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(value, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

internal data class MoreShortcut(
    val title: String,
    val detail: String,
    val icon: ImageVector,
    val route: String,
)

/** Pages that are not in the bottom bar, one tap away instead of buried in settings. */
@Composable
private fun MoreShortcuts(shortcuts: List<MoreShortcut>, open: (String) -> Unit) {
    SectionHeading("Go to")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val columns = if (maxWidth / scale >= 300.dp && scale <= 1.3f) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            shortcuts.chunked(columns).forEach { row ->
                Row(
                    Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { shortcut ->
                        Surface(
                            onClick = { open(shortcut.route) },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        ) {
                            Column(
                                Modifier.padding(16.dp).heightIn(min = 48.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(shortcut.icon, null, tint = MaterialTheme.colorScheme.primary)
                                Text(shortcut.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    shortcut.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

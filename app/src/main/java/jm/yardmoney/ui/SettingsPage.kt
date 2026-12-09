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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import jm.yardmoney.AppModel
import jm.yardmoney.core.Money
import jm.yardmoney.data.FinanceSnapshot
import jm.yardmoney.data.Profile

@Composable
internal fun SettingsPage(model: AppModel, data: FinanceSnapshot, open: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    Page {
        SectionHeading("Settings")
        data.ledger.profile?.let { profile ->
            DropdownField("Spending period", profile.spendingPeriod, linkedMapOf("DAILY" to "Daily", "WEEKLY" to "Weekly", "MONTHLY" to "Monthly", "YEARLY" to "Yearly")) { period ->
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
            "Accounts",
            "Individual accounts or one combined view",
            Icons.Default.AccountBalanceWallet,
            expanded == "Accounts",
            { toggle("Accounts") },
        ) {
            FilledTonalButton(onClick = { open("accounts") }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.AccountBalanceWallet, null)
                Spacer(Modifier.width(8.dp))
                Text("Open accounts overview")
            }
            data.ledger.accounts.forEach { entry ->
                Record(
                    entry.account.name,
                    "${accountKindLabel(entry.account.kind)} · ${if (entry.account.included) "Spendable" else "Protected"} · Tap to edit",
                    Money.format(entry.balanceMinor),
                ) {
                    open("editAccount:${entry.account.id}")
                }
            }
            FilledTonalButton(
                onClick = { open("account") },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(Icons.Default.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Add account")
            }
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
        }
        SettingsGroup(
            "Receipts",
            "Scan, import and review purchases",
            Icons.AutoMirrored.Filled.ReceiptLong,
            expanded == "Receipts",
            { toggle("Receipts") },
        ) {
            ReceiptSettings()
            InfoNote("Scans stay private drafts until you review and confirm them.")
            FilledTonalButton(
                onClick = { open("scan") },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(Icons.Default.DocumentScanner, null)
                Spacer(Modifier.width(8.dp))
                Text("Scan or import receipt")
            }
            InfoNote("Open Activity for saved receipts and unfinished drafts.")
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
            Icons.Default.Shield,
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
            "Backup & data",
            "Encrypted backup, export and deletion",
            Icons.Default.Backup,
            expanded == "Backup & data",
            { toggle("Backup & data") },
        ) {
            BackupPanel(model)
            OutlinedButton(
                onClick = { open("statementImport") },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Import transactions")
            }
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

@Composable
private fun ProfileSummary(profile: Profile) {
    val rows =
        buildList {
            add("Name" to profile.name.ifBlank { "Not set" })
            add(
                "Take-home pay" to
                    if (profile.typicalNetMinor == 0L) "Not set" else Money.format(profile.typicalNetMinor)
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

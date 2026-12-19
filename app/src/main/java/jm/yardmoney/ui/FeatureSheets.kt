package jm.yardmoney.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jm.yardmoney.AppModel
import jm.yardmoney.core.Money
import jm.yardmoney.data.ClaimStatus
import jm.yardmoney.data.FinanceSnapshot

/*
 * Small sheets for the emergency fund and insurance claims: why money left the fund, filing a
 * claim, and moving a claim on until it is paid.
 */

/** Why money is coming out of the emergency fund. The reason is kept with the record. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmergencyReasonSheet(close: () -> Unit, choose: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = close) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Used for an emergency",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = PlanDisplayFont,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "What was it for? The reason is saved with the record.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            emergencyReasons.forEach { reason ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier =
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { choose(reason) },
                ) {
                    Text(
                        reason,
                        Modifier.padding(horizontal = 16.dp, vertical = 14.dp).heightIn(min = 24.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

/** A new claim on an insurance account: which policy, when it was filed and how much. */
@Composable
internal fun FileClaimSheet(
    model: AppModel,
    data: FinanceSnapshot,
    accountId: String,
    busy: Boolean,
    close: () -> Unit,
) {
    val account = data.ledger.accounts.find { it.account.id == accountId }?.account
    if (account == null) {
        MissingRecordNotice(close)
        return
    }
    val policies = data.accountTypes.policies(accountId)
    var policy by rememberSaveable { mutableStateOf(policies.singleOrNull()?.id.orEmpty()) }
    var filed by rememberSaveable { mutableStateOf(model.repo.today.toString()) }
    var amount by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    val amountMinor = runCatching { Money.positive(amount) }.getOrNull()
    val date = runCatching { LocalDate.parse(filed) }.getOrNull()
    MoneyEntrySheet(
        "File a claim",
        "Save claim",
        busy,
        amountMinor != null && amountMinor > 0 && date != null,
        {
            model.act(close, successMessage = "Claim saved") {
                model.repo.fileClaim(accountId, policy.ifEmpty { null }, date!!, amountMinor!!, notes)
            }
        },
        close,
        dirty = amount.isNotBlank() || notes.isNotBlank(),
    ) {
        MoneyEntrySection("Claim") {
            if (policies.isNotEmpty())
                DropdownField(
                    "Policy",
                    policy,
                    linkedMapOf("" to "Not one policy") +
                        policies.associate { it.id to "${it.insurer} · ${it.policyNumber}" },
                ) {
                    policy = it
                }
            Field("Filed on (YYYY-MM-DD)", filed) { filed = it }
            MoneyField("Amount claimed (J$)", amount) { amount = it }
            Field("Notes", notes) { notes = it.take(500) }
            Text(
                "Mark it approved, denied or paid as the insurer answers. Paying it records the payout.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** One claim: approve or deny it, or record the payout, which marks it paid. */
@Composable
internal fun ClaimSheet(
    model: AppModel,
    data: FinanceSnapshot,
    claimId: String,
    busy: Boolean,
    close: () -> Unit,
) {
    val claim = data.accountTypes.claims.find { it.id == claimId }
    if (claim == null) {
        MissingRecordNotice(close)
        return
    }
    val everyday = data.ledger.accounts.filter { canFundBudget(it.account.kind) }
    var deposit by rememberSaveable {
        mutableStateOf(
            (everyday.firstOrNull { it.account.id == data.ledger.profile?.incomeAccountId } ?: everyday.firstOrNull())
                ?.account
                ?.id
                .orEmpty()
        )
    }
    var amount by rememberSaveable { mutableStateOf(Money.input(claim.amountMinor)) }
    var paidOn by rememberSaveable { mutableStateOf(model.repo.today.toString()) }
    val amountMinor = runCatching { Money.positive(amount) }.getOrNull()
    val date = runCatching { LocalDate.parse(paidOn) }.getOrNull()
    val canPay = ClaimStatus.PAID in ClaimStatus.next(claim.status)
    MoneyEntrySheet(
        "Claim · ${ClaimStatus.label(claim.status)}",
        "Mark paid",
        busy,
        canPay && deposit.isNotEmpty() && amountMinor != null && amountMinor > 0 && date != null,
        {
            model.act(close, successMessage = "Claim paid") {
                model.repo.markClaimPaid(claimId, deposit, amountMinor!!, date!!)
            }
        },
        close,
        dirty = false,
        keyValue = claimId,
    ) {
        MoneyEntrySection("Claim") {
            Text(
                "${Money.format(claim.amountMinor)} claimed on ${readableDate(claim.filedDate)}",
                style = MaterialTheme.typography.bodyLarge,
            )
            if (claim.notes.isNotBlank())
                Text(claim.notes, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClaimStatus.next(claim.status)
                    .filter { it != ClaimStatus.PAID }
                    .forEach { status ->
                        OutlinedButton(
                            onClick = { model.act(close) { model.repo.setClaimStatus(claimId, status) } },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (status == ClaimStatus.APPROVED) "Approved" else "Denied")
                        }
                    }
            }
        }
        if (canPay)
            MoneyEntrySection("Record the payout") {
                if (everyday.isEmpty())
                    Text("Add a bank account or cash to receive the payout.")
                else
                    DropdownField(
                        "Paid into",
                        deposit,
                        everyday.associate { it.account.id to it.account.name },
                    ) {
                        deposit = it
                    }
                MoneyField("Amount paid (J$)", amount) { amount = it }
                Field("Paid on (YYYY-MM-DD)", paidOn) { paidOn = it }
            }
        MoneyEntrySection("Remove") {
            Text(
                "Removing a claim keeps any payout already recorded.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(
                onClick = { model.act(close) { model.repo.deleteClaim(claimId) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Remove claim")
            }
        }
    }
}

/** The claims on an insurance account, for its home and Policies page. */
@Composable
internal fun ClaimsSection(data: FinanceSnapshot, accountId: String, open: (String) -> Unit) {
    val rows = remember(data, accountId) { claimRows(data, accountId) }
    HomePanel {
        HomeSectionTitle("Claims", if (rows.isEmpty()) "None yet" else "${rows.count { it.open }} open")
        if (rows.isEmpty())
            Text(
                "File a claim to track it from filing until it is paid.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        rows.forEach { row ->
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { open("claim:${row.claim.id}") },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${ClaimStatus.label(row.claim.status)} · filed ${readableDate(row.claim.filedDate)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "Claimed ${Money.format(row.claim.amountMinor)}" +
                            (row.paidMinor?.let { " · paid ${Money.format(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        OutlinedButton(
            onClick = { open("fileClaim:$accountId") },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text("File a claim")
        }
    }
}

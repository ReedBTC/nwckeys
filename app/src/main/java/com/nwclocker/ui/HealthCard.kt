package com.nwclocker.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nwclocker.nwc.Figures
import com.nwclocker.nwc.HealthRecord
import com.nwclocker.nwc.HealthStatus
import com.nwclocker.vault.StoredConnection
import com.nwclocker.vault.Vault

/**
 * The last check's result, the balance and budget it read, and the button to check again.
 * The figures are decrypted only while this card is on screen.
 */
@Composable
fun HealthCard(connection: StoredConnection, vault: Vault, checking: Boolean, onCheck: () -> Unit) {
    var figures by remember { mutableStateOf<Figures?>(null) }
    LaunchedEffect(connection.id, connection.figures) {
        figures = vault.readFigures(connection.id)
    }
    val record = connection.lastCheck

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Health", style = MaterialTheme.typography.titleSmall)
            if (record == null) {
                Text("Not checked yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(record.status.label(), style = MaterialTheme.typography.titleMedium, color = statusColor(record.status))
                Text(
                    "Checked " + ago(record.checkedAtMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(record.status.explanation(), style = MaterialTheme.typography.bodyMedium)
                if (record.relayRefused) {
                    Text(
                        "The relay refused the request, so the wallet never saw it.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            figures?.let { shown ->
                Field("Balance", balanceLine(shown))
                Field("Budget", budgetLine(shown))
                shown.walletAlias?.let { Field("The wallet calls itself", it) }
                Text(
                    "As of " + ago(shown.readAtMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            record?.takeIf { it.methods.isNotEmpty() }?.let { methodsField(it) }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onCheck, enabled = !checking) { Text(if (checking) "Checking…" else "Check now") }
                if (checking) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
    }
}

@Composable
private fun methodsField(record: HealthRecord) {
    Field("This connection may use", record.methods.joinToString(", "))
}

@Composable
private fun Field(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun statusColor(status: HealthStatus): Color = when (status) {
    HealthStatus.WORKING, HealthStatus.LIMITED -> MaterialTheme.colorScheme.primary
    HealthStatus.REVOKED -> MaterialTheme.colorScheme.error
    HealthStatus.NO_ANSWER, HealthStatus.RELAY_UNREACHABLE -> MaterialTheme.colorScheme.onSurface
}

fun ago(atMs: Long): String {
    val now = System.currentTimeMillis()
    if (now - atMs < DateUtils.MINUTE_IN_MILLIS) return "just now"
    return DateUtils.getRelativeTimeSpanString(atMs, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

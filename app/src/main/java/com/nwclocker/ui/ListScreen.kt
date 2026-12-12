package com.nwclocker.ui

import com.nwclocker.nwc.Figures
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nwclocker.vault.StoredConnection
import com.nwclocker.vault.VaultState
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    connections: List<StoredConnection>,
    vaultState: VaultState,
    checking: Set<String>,
    onCheckAll: () -> Unit,
    readFigures: suspend (String) -> Figures?,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onLock: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("NWC Locker") },
                actions = {
                    if (connections.isNotEmpty()) {
                        TextButton(onClick = onCheckAll, enabled = checking.isEmpty()) { Text("Check all") }
                    }
                    TextButton(onClick = onSettings) { Text("Settings") }
                    TextButton(onClick = onLock) { Text("Lock") }
                },
            )
        },
        floatingActionButton = {
            if (vaultState == VaultState.READY) {
                ExtendedFloatingActionButton(onClick = onAdd) { Text("Add connection") }
            }
        },
    ) { padding ->
        when {
            vaultState == VaultState.LOADING -> Unit

            vaultState == VaultState.FILE_UNREADABLE -> Notice(
                padding,
                "The saved list of connections can't be read. Nothing has been changed or deleted.",
            )

            vaultState == VaultState.FILE_FROM_NEWER_VERSION -> Notice(
                padding,
                "The saved list of connections was written by a newer version of NWC Locker. " +
                    "Update the app to open it. Nothing has been changed or deleted.",
            )

            vaultState == VaultState.FILE_FROM_OLDER_VERSION -> Notice(
                padding,
                "The saved list of connections is from an older test version. Start over from Settings.",
            )

            connections.isEmpty() -> Notice(
                padding,
                "No connections yet.\n\nCopy a connection string from your wallet, then tap " +
                    "“Add connection”.",
            )

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(connections, key = { it.id }) { connection ->
                    ConnectionCard(
                        connection,
                        checking = connection.id in checking,
                        readFigures = readFigures,
                        onOpen = { onOpen(connection.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionCard(
    connection: StoredConnection,
    checking: Boolean,
    readFigures: suspend (String) -> Figures?,
    onOpen: () -> Unit,
) {
    // Decrypted only while the list is on screen and the app is unlocked (decision 13).
    var figures by remember { mutableStateOf<Figures?>(null) }
    LaunchedEffect(connection.id, connection.figures) { figures = readFigures(connection.id) }

    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                connection.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val labels = listOf(connection.walletLabel, connection.purpose).filter { it.isNotBlank() }
            if (labels.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    labels.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            val check = connection.lastCheck
            when {
                checking -> Text("Checking…", style = MaterialTheme.typography.bodyMedium)
                check == null -> Text(
                    "Not checked yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Text(
                    check.status.label() + " · checked " + ago(check.checkedAtMs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = statusColor(check.status),
                )
            }
            figures?.let(::budgetSummary)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (connection.usedIn.isNotEmpty()) {
                Text(
                    "Used in: " + connection.usedIn.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Relay: " + connection.relays.joinToString(", ") { relayHost(it) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Added " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(connection.addedAtMs)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun relayHost(relayUrl: String): String =
    relayUrl.removePrefix("wss://").substringBefore('/').substringBefore('?')

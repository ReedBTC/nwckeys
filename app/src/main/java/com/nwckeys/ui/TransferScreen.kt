package com.nwckeys.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nwckeys.nwc.Transfer
import com.nwckeys.vault.ExportResult
import com.nwckeys.vault.Vault
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Move to another phone (decision 22): every connection as a short run of QR codes, for
 * NWC Keys on the other phone to scan from its Add screen. Behind a fresh PIN or fingerprint
 * every time, whatever the grace period. The codes are drawn in the main window, so the
 * cover MainActivity puts up when the window loses focus hides them from the recent-apps
 * view; they are dropped when the app leaves the screen and after [TRANSFER_SECONDS].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferScreen(
    vault: Vault,
    reAuth: ReAuth,
    onLeave: (() -> Unit) -> (() -> Unit),
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var codes by remember { mutableStateOf<List<QrMatrix>?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var secondsLeft by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val remove = onLeave {
            codes = null
        }
        onDispose(remove)
    }
    LaunchedEffect(codes) {
        if (codes == null) return@LaunchedEffect
        secondsLeft = TRANSFER_SECONDS
        while (secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
        codes = null
    }

    fun show() {
        error = null
        reAuth.requireFresh("Confirm it's you to show every connection as QR codes") {
            scope.launch {
                when (val result = vault.exportAll()) {
                    is ExportResult.Ready -> {
                        if (result.items.isEmpty()) {
                            error = "There are no connections to move."
                            return@launch
                        }
                        val matrices = Transfer.encode(result.items)?.map { QrCodes.encode(it, dense = true) }
                        if (matrices == null || matrices.any { it == null }) {
                            error = "There are too many connections, or they are too long, to show as QR codes."
                        } else {
                            index = 0
                            codes = matrices.filterNotNull()
                        }
                    }
                    ExportResult.Locked -> error = "NWC Keys locked. Unlock and try again."
                    ExportResult.Unreadable -> error = "A saved connection couldn't be read, so nothing is shown."
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Move to another phone") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val shown = codes
            if (shown == null) {
                Text(
                    "On the other phone, install NWC Keys, set it up, tap Add connection and then " +
                        "Scan a QR code. Then show the codes here and let it scan each one, in any order.",
                )
                Text(
                    "The codes carry every connection and its labels, unencrypted. Anyone who can see " +
                        "or photograph them can use every connection up to its budget, so do this in private. " +
                        "Nothing is removed from this phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = ::show, modifier = Modifier.fillMaxWidth()) { Text("Show the codes") }
            } else {
                Text(
                    "Code ${index + 1} of ${shown.size}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(Color.White),
                ) {
                    QrImage(shown[index], Modifier.fillMaxWidth().aspectRatio(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { index-- }, enabled = index > 0) { Text("Previous") }
                    Button(onClick = { index++ }, enabled = index < shown.size - 1) { Text("Next") }
                }
                Text(
                    "Hides in $secondsLeft s",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { codes = null }) { Text("Done") }
            }
        }
    }
}

const val TRANSFER_SECONDS = 120

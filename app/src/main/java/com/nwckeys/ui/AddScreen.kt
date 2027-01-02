package com.nwckeys.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nwckeys.lock.LockController
import com.nwckeys.nwc.ConnectionStringParser
import com.nwckeys.nwc.ParseProblem
import com.nwckeys.nwc.ParseResult
import com.nwckeys.nwc.ParsedConnection
import com.nwckeys.vault.AddResult
import com.nwckeys.vault.Vault
import com.nwckeys.vault.ImportResult
import com.nwckeys.nwc.Transfer
import com.nwckeys.nwc.TransferItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Holds what the Add screen is working on. The pasted connection lives only here, in
 * memory, until it is saved; it is discarded when the screen closes or the app locks.
 */
private class AddFlow(
    private val vault: Vault,
    private val scope: CoroutineScope,
    private val clearClipboard: () -> Unit,
    private val onDone: () -> Unit,
    private val onSaved: (id: String) -> Unit,
    private val onImported: (ids: List<String>) -> Unit,
) {
    var parsed by mutableStateOf<ParsedConnection?>(null)
    var problem by mutableStateOf<ParseProblem?>(null)

    /** What has been pasted into the field, shown as dots. Emptied as soon as it is read. */
    var typed by mutableStateOf("")
    var name by mutableStateOf("")
    var purpose by mutableStateOf("")
    var walletLabel by mutableStateOf("")
    var clearAfterSaving by mutableStateOf(true)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var scanning by mutableStateOf(false)
    var cameraNote by mutableStateOf<String?>(null)

    /** A transfer from another phone (decision 22): the codes so far, then what they carried. */
    private val assembler = Transfer.Assembler()
    var transferNote by mutableStateOf<String?>(null)
    var transferItems by mutableStateOf<List<TransferItem>?>(null)
    var transferBad by mutableIntStateOf(0)
    var importedNote by mutableStateOf<String?>(null)

    /** One scanned transfer code. True once the camera can stop. */
    fun readPart(text: String): Boolean {
        error = null
        problem = null
        return when (val step = assembler.add(text)) {
            is Transfer.Step.Progress -> {
                transferNote = "Read code ${step.have} of ${step.total}. Point the camera at the next one."
                false
            }
            Transfer.Step.Repeat -> false
            is Transfer.Step.StartedOver -> {
                transferNote = "The other phone's codes changed, so this starts over: read code 1 of ${step.total}. " +
                    "Point the camera at the next one."
                false
            }
            Transfer.Step.Unreadable -> {
                assembler.clear()
                transferNote = "That transfer couldn't be read. Show the codes again on the other phone and rescan."
                false
            }
            is Transfer.Step.Complete -> {
                scanning = false
                transferNote = null
                transferBad = step.bad
                transferItems = step.items
                true
            }
        }
    }

    fun restartTransfer() {
        assembler.clear()
        transferItems = null
        transferNote = null
        transferBad = 0
    }

    fun importAll() {
        val items = transferItems ?: return
        busy = true
        error = null
        scope.launch {
            when (val result = vault.addAll(items)) {
                is ImportResult.Done -> {
                    transferItems = null
                    busy = false
                    val added = result.added.size
                    importedNote = buildString {
                        append(if (added == 1) "Added 1 connection." else "Added $added connections.")
                        if (result.skipped > 0) append(" ${result.skipped} ${if (result.skipped == 1) "was" else "were"} already here.")
                        if (added > 0) append(" Each is being checked now.")
                    }
                    onImported(result.added)
                }
                ImportResult.Locked -> fail("NWC Keys locked before it could save. Unlock and scan again.")
                ImportResult.Failed -> fail("Could not save. Nothing was stored.")
            }
        }
    }

    fun read(text: String?) {
        error = null
        when (val result = ConnectionStringParser.parse(text.orEmpty())) {
            is ParseResult.Ok -> {
                parsed = result.connection
                problem = null
                typed = ""
            }

            is ParseResult.Invalid -> {
                parsed = null
                problem = result.problem
            }
        }
    }

    fun save() {
        val connection = parsed ?: return
        busy = true
        error = null
        scope.launch {
            when (val result = vault.add(connection, name, purpose, walletLabel)) {
                is AddResult.Saved -> {
                    if (clearAfterSaving) clearClipboard()
                    onSaved(result.id)
                }

                AddResult.Locked -> fail("NWC Keys locked before it could save. Unlock and try again.")
                AddResult.InvalidName -> fail("Give it a name of up to ${Vault.MAX_NAME} characters.")
                AddResult.Failed -> fail("Could not save. Nothing was stored.")
            }
        }
    }

    private fun fail(message: String) {
        busy = false
        error = message
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddScreen(
    vault: Vault,
    lock: LockController,
    onDone: () -> Unit,
    /** Called once a connection is stored, with its id; the caller checks it straight away. */
    onSaved: (id: String) -> Unit,
    /** Called once a transfer is stored, with the new ids; the caller checks them too. */
    onImported: (ids: List<String>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flow = remember {
        AddFlow(
            vault = vault,
            scope = scope,
            clearClipboard = { clipboard(context)?.clearPrimaryClip() },
            onDone = onDone,
            onSaved = onSaved,
            onImported = onImported,
        )
    }
    // Leaving the app turns the camera off; it never runs while the app is out of sight.
    DisposableEffect(Unit) {
        val remove = lock.onLeave { flow.scanning = false }
        onDispose {
            remove()
            lock.systemDialogUp = false
        }
    }
    // Android's permission question is a window over the app, not leaving it (MainActivity).
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        lock.systemDialogUp = false
        if (granted) {
            flow.cameraNote = null
            flow.scanning = true
        } else {
            val activity = context as? Activity
            val canAskAgain = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
            flow.cameraNote = if (canAskAgain) {
                "NWC Keys needs the camera to read a QR code. Pasting works without it."
            } else {
                "The camera is turned off for NWC Keys. To scan, allow it in the phone's Settings, under Apps, " +
                    "NWC Keys, Permissions. Pasting works without it."
            }
        }
    }
    fun startScan() {
        flow.cameraNote = null
        if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            flow.scanning = true
        } else {
            lock.systemDialogUp = true
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add connection") },
                actions = { TextButton(onClick = onDone) { Text("Cancel") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (flow.importedNote != null) {
                Text(flow.importedNote.orEmpty())
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            } else if (flow.transferItems != null) {
                TransferSummary(flow.transferItems.orEmpty(), flow.transferBad)
                flow.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = { flow.importAll() },
                    enabled = !flow.busy && flow.transferItems.orEmpty().isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val n = flow.transferItems.orEmpty().size
                    Text(if (n == 1) "Add 1 connection" else "Add $n connections")
                }
                OutlinedButton(onClick = { flow.restartTransfer() }, enabled = !flow.busy) { Text("Start again") }
            } else if (flow.parsed == null) {
                Text(
                    "In your wallet, create or open a connection and copy its connection string. " +
                        "Then paste it below, let NWC Keys read it from the clipboard, or scan the " +
                        "wallet's QR code. It is shown as dots and kept away from the keyboard's " +
                        "suggestions and history. To bring everything over from another phone, open " +
                        "Settings there, choose Move to another phone, and scan its codes here.",
                )
                // A password-style field: the keyboard is told not to learn from it, suggest for
                // it, or show it. Nobody types one of these by hand; this is a second way to paste.
                OutlinedTextField(
                    value = flow.typed,
                    onValueChange = { flow.typed = it.take(ConnectionStringParser.MAX_LENGTH + 1) },
                    label = { Text("Paste the connection string here") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { flow.read(flow.typed) }),
                    trailingIcon = {
                        TextButton(onClick = { flow.read(flow.typed) }, enabled = flow.typed.isNotBlank() && !flow.busy) {
                            Text("Use")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { flow.read(readClipboard(context)) }, enabled = !flow.busy) {
                    Text("Read it from the clipboard")
                }
                if (flow.scanning) {
                    Text(flow.transferNote ?: "Point the camera at the wallet's connection QR code, or the other phone's transfer codes.")
                    QrScanner(
                        onFound = { text ->
                            if (Transfer.isPart(text)) {
                                flow.readPart(text)
                            } else {
                                flow.scanning = false
                                // Nothing was copied, so there is no clipboard to clear afterwards.
                                flow.clearAfterSaving = false
                                flow.read(text)
                                true
                            }
                        },
                        onFailed = {
                            flow.scanning = false
                            flow.cameraNote = "The camera couldn't be started. Pasting still works."
                        },
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    )
                    OutlinedButton(onClick = { flow.scanning = false }) { Text("Stop scanning") }
                } else {
                    OutlinedButton(onClick = ::startScan, enabled = !flow.busy) { Text("Scan a QR code") }
                }
                flow.cameraNote?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                OutlinedButton(
                    onClick = {
                        flow.parsed = null
                        flow.problem = null
                    },
                    enabled = !flow.busy,
                ) { Text("Use a different one") }
            }

            flow.problem?.let { problem ->
                Text(problem.message(), color = MaterialTheme.colorScheme.error)
            }

            flow.parsed?.let { connection ->
                ParsedSummary(connection)

                OutlinedTextField(
                    value = flow.name,
                    onValueChange = { flow.name = it.take(Vault.MAX_NAME) },
                    label = { Text("Name") },
                    supportingText = { Text("For example: Nostr zaps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = flow.walletLabel,
                    onValueChange = { flow.walletLabel = it.take(Vault.MAX_NAME) },
                    label = { Text("Wallet (optional)") },
                    supportingText = { Text("Which wallet issued it, for example: Alby Hub") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = flow.purpose,
                    onValueChange = { flow.purpose = it.take(Vault.MAX_PURPOSE) },
                    label = { Text("Purpose or notes (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = flow.clearAfterSaving, onCheckedChange = { flow.clearAfterSaving = it })
                    Text("Clear the clipboard after saving")
                }

                flow.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                Button(
                    onClick = { flow.save() },
                    enabled = !flow.busy && flow.name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save") }
            }
        }
    }
}

@Composable
private fun TransferSummary(items: List<TransferItem>, bad: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (items.size == 1) "1 connection from the other phone" else "${items.size} connections from the other phone",
                style = MaterialTheme.typography.titleSmall,
            )
            items.forEach { Text("• " + it.name.ifBlank { "Unnamed" }) }
            if (bad > 0) {
                Text(
                    "$bad more could not be read and will be left out.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "Connections already on this phone are skipped. Secrets: present, hidden.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ParsedSummary(connection: ParsedConnection) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Connection found", style = MaterialTheme.typography.titleSmall)
            Text("Relay: " + connection.relays.joinToString(", ") { relayHost(it) })
            Text("Wallet key: " + connection.walletPubkey.take(8) + "…" + connection.walletPubkey.takeLast(8))
            connection.lud16?.let { Text("Lightning address: $it") }
            Text("Secret: present, hidden")
        }
    }
}

private fun clipboard(context: Context): ClipboardManager? = context.getSystemService(ClipboardManager::class.java)

private fun readClipboard(context: Context): String? {
    val clip = clipboard(context)?.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

package com.nwckeys.vault

import com.nwckeys.nwc.CheckTarget
import com.nwckeys.nwc.ConnectionStringParser
import com.nwckeys.nwc.Figures
import com.nwckeys.nwc.HealthRecord
import com.nwckeys.nwc.ParseResult
import com.nwckeys.nwc.ParsedConnection
import com.nwckeys.nwc.Reading
import com.nwckeys.nwc.SecretText
import com.nwckeys.nwc.TransferItem
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

enum class VaultState { LOADING, READY, FILE_UNREADABLE, FILE_FROM_NEWER_VERSION, FILE_FROM_OLDER_VERSION }

sealed interface AddResult {
    data class Saved(val id: String) : AddResult

    data object Locked : AddResult

    data object InvalidName : AddResult

    data object Failed : AddResult
}

sealed interface ExportResult {
    class Ready(val items: List<TransferItem>) : ExportResult

    data object Locked : ExportResult

    data object Unreadable : ExportResult
}

sealed interface ImportResult {
    /** [added] ids were stored; [skipped] were already here. */
    class Done(val added: List<String>, val skipped: Int) : ImportResult

    data object Locked : ImportResult

    data object Failed : ImportResult
}

sealed interface EditResult {
    data object Done : EditResult

    data object InvalidName : EditResult

    data object InvalidLabel : EditResult

    data object NotFound : EditResult

    data object Failed : EditResult
}

sealed interface CheckInput {
    class Ready(val target: CheckTarget) : CheckInput

    data object Locked : CheckInput

    data object Unreadable : CheckInput

    data object NotFound : CheckInput
}

sealed interface RevealResult {
    class Revealed(val text: SecretText) : RevealResult

    data object Locked : RevealResult

    data object Unreadable : RevealResult

    data object NotFound : RevealResult
}

/**
 * The inventory of saved connections. The list of names and labels is always available;
 * the secrets inside it are only ever handled through [cipher], which works only while
 * the app is unlocked.
 */
class Vault(
    private val store: ConnectionStore,
    private val cipher: SecretCipher,
    private val nowMs: () -> Long,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Receives plain facts for the log (counts and outcomes), never anything from a connection. */
    private val note: (event: String, facts: List<Pair<String, Any?>>) -> Unit = { _, _ -> },
) {
    private val mutex = Mutex()
    private val _connections = MutableStateFlow<List<StoredConnection>>(emptyList())
    private val _state = MutableStateFlow(VaultState.LOADING)

    val connections: StateFlow<List<StoredConnection>> = _connections
    val state: StateFlow<VaultState> = _state

    suspend fun load() = withContext(io) {
        mutex.withLock {
            try {
                _connections.value = store.load().connections
                _state.value = VaultState.READY
                note("vault_loaded", listOf("count" to _connections.value.size))
            } catch (e: UnreadableVaultFileException) {
                _state.value = VaultState.FILE_UNREADABLE
            } catch (e: NewerVaultFileException) {
                _state.value = VaultState.FILE_FROM_NEWER_VERSION
            } catch (e: OlderVaultFileException) {
                _state.value = VaultState.FILE_FROM_OLDER_VERSION
            }
        }
    }

    suspend fun add(
        parsed: ParsedConnection,
        name: String,
        purpose: String,
        walletLabel: String,
    ): AddResult = withContext(io) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > MAX_NAME) return@withContext AddResult.InvalidName
        mutex.withLock {
            if (_state.value != VaultState.READY) return@withLock AddResult.Failed
            val id = newId()
            val plain = parsed.original.reveal().toByteArray(Charsets.UTF_8)
            var readBack: ByteArray? = null
            try {
                val sealed = cipher.seal(plain, id)
                // Prove the stored form can be read back before telling anyone it is saved.
                readBack = cipher.open(sealed, id)
                if (!readBack.contentEquals(plain)) return@withLock AddResult.Failed
                val entry = StoredConnection(
                    id = id,
                    name = cleanName,
                    purpose = purpose.trim().take(MAX_PURPOSE),
                    walletLabel = walletLabel.trim().take(MAX_NAME),
                    walletPubkey = parsed.walletPubkey,
                    relays = parsed.relays,
                    lud16 = parsed.lud16,
                    addedAtMs = nowMs(),
                    sealed = sealed,
                )
                val updated = _connections.value + entry
                store.save(VaultFile(connections = updated))
                _connections.value = updated
                note("connection_saved", listOf("count" to updated.size))
                AddResult.Saved(id)
            } catch (e: VaultLockedException) {
                AddResult.Locked
            } catch (e: UnreadableSecretException) {
                AddResult.Failed
            } catch (e: IOException) {
                AddResult.Failed
            } finally {
                plain.fill(0)
                readBack?.fill(0)
            }
        }
    }

    /**
     * Decrypts every connection, with its words, for the phone-to-phone transfer (decision 22).
     * The caller has just run a fresh PIN or fingerprint check and shows the result as QR
     * codes only; nothing here is kept.
     */
    suspend fun exportAll(): ExportResult = withContext(io) {
        mutex.withLock {
            try {
                val items = _connections.value.map { entry ->
                    val plain = cipher.open(entry.sealed, entry.id)
                    val text = String(plain, Charsets.UTF_8)
                    plain.fill(0)
                    TransferItem(SecretText(text), entry.name, entry.purpose, entry.walletLabel, entry.usedIn)
                }
                note("transfer_out", listOf("count" to items.size))
                ExportResult.Ready(items)
            } catch (e: VaultLockedException) {
                ExportResult.Locked
            } catch (e: UnreadableSecretException) {
                ExportResult.Unreadable
            }
        }
    }

    /**
     * Stores the connections scanned from another phone in one write. A connection already
     * here (the same wallet key and secret) is skipped, so scanning a transfer twice adds
     * nothing. Names and labels are held to the same limits as typed ones.
     */
    suspend fun addAll(items: List<TransferItem>): ImportResult = withContext(io) {
        mutex.withLock {
            if (_state.value != VaultState.READY) return@withLock ImportResult.Failed
            val plains = ArrayList<ByteArray>()
            try {
                val seen = HashSet<String>()
                for (entry in _connections.value) {
                    val plain = try {
                        cipher.open(entry.sealed, entry.id).also(plains::add)
                    } catch (e: UnreadableSecretException) {
                        continue // A damaged entry cannot match anything; it does not stop the rest.
                    }
                    identity(String(plain, Charsets.UTF_8))?.let(seen::add)
                }
                val added = ArrayList<StoredConnection>()
                var skipped = 0
                for (item in items) {
                    val parsed = (ConnectionStringParser.parse(item.connection.reveal()) as? ParseResult.Ok)?.connection
                    if (parsed == null) {
                        skipped++
                        continue
                    }
                    if (!seen.add(parsed.walletPubkey + ":" + parsed.secret.reveal())) {
                        skipped++
                        continue
                    }
                    val id = newId()
                    val plain = parsed.original.reveal().toByteArray(Charsets.UTF_8).also(plains::add)
                    val sealed = cipher.seal(plain, id)
                    val readBack = cipher.open(sealed, id).also(plains::add)
                    if (!readBack.contentEquals(plain)) return@withLock ImportResult.Failed
                    val name = item.name.trim().take(MAX_NAME).ifEmpty { "Imported connection" }
                    added += StoredConnection(
                        id = id,
                        name = name,
                        purpose = item.purpose.trim().take(MAX_PURPOSE),
                        walletLabel = item.walletLabel.trim().take(MAX_NAME),
                        walletPubkey = parsed.walletPubkey,
                        relays = parsed.relays,
                        lud16 = parsed.lud16,
                        usedIn = item.usedIn.map { it.trim().take(MAX_LABEL) }.filter { it.isNotEmpty() }.distinct().take(MAX_USED_IN),
                        addedAtMs = nowMs(),
                        sealed = sealed,
                    )
                }
                if (added.isNotEmpty()) {
                    val updated = _connections.value + added
                    store.save(VaultFile(connections = updated))
                    _connections.value = updated
                }
                note("transfer_in", listOf("added" to added.size, "skipped" to skipped))
                ImportResult.Done(added.map { it.id }, skipped)
            } catch (e: VaultLockedException) {
                ImportResult.Locked
            } catch (e: UnreadableSecretException) {
                ImportResult.Failed
            } catch (e: IOException) {
                ImportResult.Failed
            } finally {
                plains.forEach { it.fill(0) }
            }
        }
    }

    private fun identity(connection: String): String? =
        (ConnectionStringParser.parse(connection) as? ParseResult.Ok)?.connection?.let { it.walletPubkey + ":" + it.secret.reveal() }

    /** Changes the words around a connection. The secret is not touched. */
    suspend fun edit(id: String, name: String, purpose: String, walletLabel: String): EditResult = withContext(io) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > MAX_NAME) return@withContext EditResult.InvalidName
        change(id) { it.copy(name = cleanName, purpose = purpose.trim().take(MAX_PURPOSE), walletLabel = walletLabel.trim().take(MAX_NAME)) }
    }

    /** Replaces the "used in" list: where the user has pasted this connection. */
    suspend fun setUsedIn(id: String, labels: List<String>): EditResult = withContext(io) {
        val clean = labels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.size > MAX_USED_IN || clean.any { it.length > MAX_LABEL }) return@withContext EditResult.InvalidLabel
        change(id) { it.copy(usedIn = clean) }
    }

    private suspend fun change(id: String, update: (StoredConnection) -> StoredConnection): EditResult =
        mutex.withLock {
            if (_state.value != VaultState.READY) return@withLock EditResult.Failed
            val index = _connections.value.indexOfFirst { it.id == id }
            if (index < 0) return@withLock EditResult.NotFound
            val updated = _connections.value.toMutableList().also { it[index] = update(it[index]) }
            try {
                store.save(VaultFile(connections = updated))
                _connections.value = updated
                EditResult.Done
            } catch (e: IOException) {
                EditResult.Failed
            }
        }

    /** Decrypts one connection string. The caller shows or copies it and then lets it go. */
    suspend fun reveal(id: String): RevealResult = withContext(io) {
        mutex.withLock {
            val entry = _connections.value.firstOrNull { it.id == id } ?: return@withLock RevealResult.NotFound
            try {
                val plain = cipher.open(entry.sealed, entry.id)
                val text = String(plain, Charsets.UTF_8)
                plain.fill(0)
                note("revealed", emptyList())
                RevealResult.Revealed(SecretText(text))
            } catch (e: VaultLockedException) {
                RevealResult.Locked
            } catch (e: UnreadableSecretException) {
                RevealResult.Unreadable
            }
        }
    }

    /**
     * Decrypts one connection for a health check. Unlike [reveal] it needs no fresh
     * fingerprint or PIN: the secret signs the check's requests and is never shown or copied.
     */
    suspend fun openForCheck(id: String): CheckInput = withContext(io) {
        mutex.withLock {
            val entry = _connections.value.firstOrNull { it.id == id } ?: return@withLock CheckInput.NotFound
            try {
                val plain = cipher.open(entry.sealed, entry.id)
                val text = String(plain, Charsets.UTF_8)
                plain.fill(0)
                when (val parsed = ConnectionStringParser.parse(text)) {
                    is ParseResult.Ok -> CheckInput.Ready(
                        CheckTarget(parsed.connection.walletPubkey, parsed.connection.relays, parsed.connection.secret),
                    )
                    is ParseResult.Invalid -> CheckInput.Unreadable
                }
            } catch (e: VaultLockedException) {
                CheckInput.Locked
            } catch (e: UnreadableSecretException) {
                CheckInput.Unreadable
            }
        }
    }

    /**
     * Stores a check's outcome. The status goes in the clear; [figures], when the check read
     * any, are sealed under the vault key. A check that read none keeps the last figures.
     */
    suspend fun recordCheck(id: String, record: HealthRecord, figures: Figures?): EditResult = withContext(io) {
        val merged = figures?.let { keepLastKnown(it, readFigures(id)) }
        val sealed = try {
            merged?.let { cipher.seal(figuresJson.encodeToString(Figures.serializer(), it).toByteArray(Charsets.UTF_8), figuresContext(id)) }
        } catch (e: VaultLockedException) {
            return@withContext EditResult.Failed
        }
        change(id) { it.copy(lastCheck = record, figures = sealed ?: it.figures) }
    }

    /** The last balance and budget read for this connection, or null when there are none or the app is locked. */
    suspend fun readFigures(id: String): Figures? = withContext(io) {
        val entry = _connections.value.firstOrNull { it.id == id } ?: return@withContext null
        val blob = entry.figures ?: return@withContext null
        try {
            val plain = cipher.open(blob, figuresContext(id))
            try {
                figuresJson.decodeFromString(Figures.serializer(), String(plain, Charsets.UTF_8))
            } finally {
                plain.fill(0)
            }
        } catch (e: VaultLockedException) {
            null
        } catch (e: UnreadableSecretException) {
            null
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun figuresContext(id: String) = "$id/figures"

    /**
     * A figure the wallet did not answer this time keeps its last known value, so one quiet
     * reply does not wipe a good reading. "As of" then shows the older time, never a fresher one.
     */
    private fun keepLastKnown(new: Figures, old: Figures?): Figures {
        if (old == null) return new
        var out = new
        var asOf = new.readAtMs
        if (new.balance == Reading.NO_ANSWER && old.balance == Reading.SHOWN) {
            out = out.copy(balance = old.balance, balanceMsat = old.balanceMsat)
            asOf = minOf(asOf, old.readAtMs)
        }
        if (new.budget == Reading.NO_ANSWER && old.budget == Reading.SHOWN) {
            out = out.copy(
                budget = old.budget,
                budgetUsedMsat = old.budgetUsedMsat,
                budgetTotalMsat = old.budgetTotalMsat,
                budgetRenewsAt = old.budgetRenewsAt,
                budgetPeriod = old.budgetPeriod,
            )
            asOf = minOf(asOf, old.readAtMs)
        }
        return out.copy(readAtMs = asOf)
    }

    /** Removes the entry from this app only. It does not revoke anything at the wallet. */
    suspend fun delete(id: String): Boolean = withContext(io) {
        mutex.withLock {
            if (_state.value != VaultState.READY) return@withLock false
            val updated = _connections.value.filterNot { it.id == id }
            if (updated.size == _connections.value.size) return@withLock false
            try {
                store.save(VaultFile(connections = updated))
                _connections.value = updated
                note("connection_deleted", listOf("count" to updated.size))
                true
            } catch (e: IOException) {
                false
            }
        }
    }

    /** Deletes every connection and the file. Used when starting over. */
    suspend fun wipe(): Boolean = withContext(io) {
        mutex.withLock {
            val gone = store.delete()
            if (gone) {
                _connections.value = emptyList()
                _state.value = VaultState.READY
                note("vault_wiped", emptyList())
            }
            gone
        }
    }

    companion object {
        private val figuresJson = Json { ignoreUnknownKeys = true }
        const val MAX_NAME = 60
        const val MAX_PURPOSE = 200
        const val MAX_LABEL = 40
        const val MAX_USED_IN = 30
    }
}

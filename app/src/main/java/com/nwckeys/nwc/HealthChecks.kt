package com.nwckeys.nwc

import com.nwckeys.vault.CheckInput
import com.nwckeys.vault.Vault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Runs health checks when the user asks for them, and once for a connection just saved
 * (decision 21); never in the background or on a schedule. Locking the app
 * cancels every check in progress through [cancelAll], and a cancelled check stores
 * nothing.
 */
class HealthChecks(
    private val vault: Vault,
    private val check: WalletCheck,
    parent: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
    /** Receives plain facts for the log (statuses and counts), never anything from a connection. */
    private val note: (event: String, facts: List<Pair<String, Any?>>) -> Unit = { _, _ -> },
) {
    private val jobs = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + jobs + io)
    private val limit = Semaphore(AT_ONCE)
    private val _running = MutableStateFlow<Set<String>>(emptySet())

    /** The connections being checked right now. */
    val running: StateFlow<Set<String>> = _running

    fun check(id: String) {
        if (!claim(id)) return
        scope.launch { runOne(id) }
    }

    fun checkAll() {
        val ids = vault.connections.value.map { it.id }.filter(::claim)
        note("check_all", listOf("count" to ids.size))
        for (id in ids) scope.launch { runOne(id) }
    }

    fun cancelAll() {
        jobs.cancelChildren()
        _running.value = emptySet()
    }

    private fun claim(id: String): Boolean {
        var claimed = false
        _running.update { current ->
            claimed = id !in current
            if (claimed) current + id else current
        }
        return claimed
    }

    private suspend fun runOne(id: String) {
        try {
            limit.withPermit {
                val target = when (val input = vault.openForCheck(id)) {
                    is CheckInput.Ready -> input.target
                    else -> return@withPermit
                }
                val outcome = try {
                    check.run(target)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A backstop: an error's message can quote what it failed on, which may be
                    // decrypted wallet text, so it must not reach the crash log. Only its type is
                    // noted, and nothing is stored.
                    note("check_failed", listOf("kind" to e::class.simpleName))
                    return@withPermit
                }
                vault.recordCheck(id, outcome.record, outcome.figures)
                note("check_done", listOf("status" to outcome.record.status, "figures" to (outcome.figures != null)))
            }
        } finally {
            _running.update { it - id }
        }
    }

    companion object {
        const val AT_ONCE = 3
    }
}

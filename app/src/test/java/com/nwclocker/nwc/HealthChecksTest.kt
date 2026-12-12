package com.nwclocker.nwc

import com.nwclocker.vault.AddResult
import com.nwclocker.vault.ConnectionStore
import com.nwclocker.vault.SessionCipher
import com.nwclocker.vault.Vault
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcMethod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HealthChecksTest {
    @get:Rule val folder = TemporaryFolder()

    private val key = ByteArray(32) { it.toByte() }

    private val notes = java.util.Collections.synchronizedList(mutableListOf<String>())

    private fun setUp(wallet: FakeWallet, relay: RelayDialer, scope: CoroutineScope): Pair<Vault, HealthChecks> = runBlocking {
        val vault = Vault(ConnectionStore(File(folder.root, "vault.json")), SessionCipher({ key }), nowMs = { 1L })
        vault.load()
        val target = wallet.connection()
        val text = "nostr+walletconnect://${target.walletPubkey}?relay=wss%3A%2F%2Frelay.test&secret=${target.secret.reveal()}"
        val parsed = (ConnectionStringParser.parse(text) as ParseResult.Ok).connection
        assertTrue(vault.add(parsed, "Test", "", "") is AddResult.Saved)
        val check = WalletCheck(relay, nowMs = { 2L }, infoWaitMs = 1_000, answerWaitMs = 30_000)
        vault to HealthChecks(vault, check, scope, note = { event, facts -> notes += "$event $facts" })
    }

    @Test fun checkingStoresTheResult() = runBlocking {
        val wallet = FakeWallet()
        val relay = FakeRelay(wallet)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (vault, checks) = setUp(wallet, relay, scope)
        val id = vault.connections.value.single().id
        checks.check(id)
        withTimeout(10_000) { while (vault.connections.value.single().lastCheck == null) delay(20) }
        assertEquals(HealthStatus.WORKING, vault.connections.value.single().lastCheck?.status)
        assertEquals(21_000_000L, vault.readFigures(id)?.balanceMsat)
        withTimeout(5_000) { while (checks.running.value.isNotEmpty()) delay(20) }
        scope.cancel()
        relay.shutdown()
    }

    @Test fun lockingStopsACheckAndStoresNothing() = runBlocking {
        val wallet = FakeWallet(behaviour = mapOf(NwcMethod.GET_INFO to Behaviour.Silent))
        val relay = FakeRelay(wallet)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (vault, checks) = setUp(wallet, relay, scope)
        val id = vault.connections.value.single().id
        checks.check(id)
        withTimeout(10_000) { while (NwcMethod.GET_INFO !in wallet.asked) delay(20) }
        assertEquals(setOf(id), checks.running.value)
        checks.cancelAll()
        assertTrue(checks.running.value.isEmpty())
        delay(500)
        assertNull(vault.connections.value.single().lastCheck)
        scope.cancel()
        relay.shutdown()
    }

    @Test fun anUnexpectedErrorStoresNothingAndNeverRepeatsItsMessage() = runBlocking {
        val wallet = FakeWallet()
        val broken = RelayDialer { throw IllegalStateException("decrypted text that must not be logged") }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (vault, checks) = setUp(wallet, broken, scope)
        checks.check(vault.connections.value.single().id)
        withTimeout(5_000) { while (notes.none { it.startsWith("check_failed") }) delay(20) }
        withTimeout(5_000) { while (checks.running.value.isNotEmpty()) delay(20) }
        assertNull(vault.connections.value.single().lastCheck)
        assertTrue(notes.toString(), notes.none { "decrypted" in it })
        assertTrue(scope.coroutineContext[kotlinx.coroutines.Job]!!.isActive)
        scope.cancel()
    }
}

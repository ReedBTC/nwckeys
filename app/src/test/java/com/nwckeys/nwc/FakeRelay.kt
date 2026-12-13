package com.nwckeys.nwc

import com.vitorpamplona.quartz.nip01Core.core.Event
import com.vitorpamplona.quartz.nip01Core.crypto.KeyPair
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.CloseCmd
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.Command
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.EventCmd
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.ReqCmd
import com.vitorpamplona.quartz.nip01Core.relay.filters.Filter
import com.vitorpamplona.quartz.nip01Core.signers.NostrSignerInternal
import com.vitorpamplona.quartz.nip47WalletConnect.Nip47Server
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcInfoEvent
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcRequestEvent
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcResponseEvent
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcErrorCode
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcMethod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import java.util.Collections

/** How the fake wallet answers one method. */
sealed interface Behaviour {
    data object Answer : Behaviour

    data class Refuse(val code: NwcErrorCode) : Behaviour

    data object Silent : Behaviour
}

/**
 * A wallet that exists only in memory, built from Quartz's own wallet-side code, behind a
 * relay that exists only in memory. Nothing leaves the test. Its connection string is made
 * up on the spot and controls no money.
 */
class FakeWallet(
    val methods: List<String> = listOf(NwcMethod.GET_INFO, NwcMethod.GET_BALANCE, NwcMethod.GET_BUDGET),
    val encryption: List<String>? = listOf("nip44_v2", "nip04"),
    val publishesInfo: Boolean = true,
    val behaviour: Map<String, Behaviour> = emptyMap(),
    val balanceMsat: Long = 21_000_000,
    /** null: answer get_budget with an empty result (no budget set). */
    val budget: LongArray? = longArrayOf(1_000_000, 100_000_000),
    /** What the wallet calls itself in get_info, and when its budget renews (unix seconds). */
    val alias: String = "Fake wallet",
    val renewsAt: Long = 1_900_000_000,
    /** Sign answers with a different key, as a forger would. */
    val forgeSigner: Boolean = false,
    /** Answer a different request than the one asked. */
    val wrongRequest: Boolean = false,
    /** Refuse the request at the encryption step when it arrives NIP-44 encrypted. */
    val refusesNip44Requests: Boolean = false,
) {
    val keys = NostrSignerInternal(KeyPair())
    private val forger = NostrSignerInternal(KeyPair())
    val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** A made-up connection for this wallet: a fresh random secret every time. */
    fun connection(relays: List<String> = listOf(RELAY)): CheckTarget {
        val secret = KeyPair().privKey!!.joinToString("") { "%02x".format(it) }
        return CheckTarget(keys.pubKey, relays, SecretText(secret))
    }

    suspend fun infoEvent(): NwcInfoEvent = keys.sign(server(false).buildInfoEvent())

    private fun server(nip44: Boolean) = Nip47Server(
        signer = if (forgeSigner) forger else keys,
        capabilities = methods,
        useNip44 = nip44,
        encryptionSchemes = encryption,
    )

    /** The wallet's answer to [request], or null when it stays silent. */
    suspend fun answer(request: NwcRequestEvent): NwcResponseEvent? {
        val nip44 = request.encryptionScheme() == "nip44_v2"
        if (nip44 && refusesNip44Requests) {
            return Nip47Server(keys, methods, useNip44 = false).buildResponse(
                com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcErrorResponse(
                    NwcMethod.GET_INFO,
                    com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcError(NwcErrorCode.UNSUPPORTED_ENCRYPTION, "nip04 only"),
                ),
                request,
            )
        }
        val method = Nip47Server(keys, methods, useNip44 = nip44).parseRequest(request).method ?: return null
        asked += method
        val target = if (wrongRequest) {
            NwcRequestEvent.createRequest(
                com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetInfoMethod.create(),
                keys.pubKey,
                NostrSignerInternal(KeyPair()),
            )
        } else {
            request
        }
        val server = server(nip44)
        return when (val rule = behaviour[method] ?: Behaviour.Answer) {
            Behaviour.Silent -> null
            is Behaviour.Refuse -> server.respondError(request, rule.code, "refused", resultType = method)
            Behaviour.Answer -> when (method) {
                NwcMethod.GET_INFO -> server.respondGetInfo(target, alias = alias, methods = methods)
                NwcMethod.GET_BALANCE -> server.respondGetBalance(target, balanceMsat)
                NwcMethod.GET_BUDGET -> if (budget == null) {
                    server.respondGetBudget(target)
                } else {
                    server.respondGetBudget(target, budget[0], budget[1], renewsAt, "monthly")
                }
                else -> server.respondError(request, NwcErrorCode.NOT_IMPLEMENTED, "no", resultType = method)
            }
        }
    }

    companion object {
        const val RELAY = "wss://relay.test"
    }
}

/**
 * An in-memory relay. It stores the wallet's info event, passes requests to the wallet and
 * routes answers to matching subscriptions, or, when [deliverEverything], to every open
 * subscription, as a careless or hostile relay might.
 */
class FakeRelay(
    private val wallet: FakeWallet,
    private val unreachable: Set<String> = emptySet(),
    private val refusesEvents: Boolean = false,
    private val deliverEverything: Boolean = false,
    /** Relays that accept everything but never pass anything to the wallet. */
    private val deaf: Set<String> = emptySet(),
) : RelayDialer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val opened: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override suspend fun open(url: String): RelayLink? {
        if (url in unreachable) return null
        opened += url
        val info = if (wallet.publishesInfo) wallet.infoEvent() else null
        return Link(url, info)
    }

    fun shutdown() = scope.cancel()

    private inner class Link(private val url: String, private val info: NwcInfoEvent?) : RelayLink {
        private val out = Channel<String>(Channel.UNLIMITED)
        private val subs = Collections.synchronizedMap(mutableMapOf<String, List<Filter>>())
        override val incoming: ReceiveChannel<String> = out

        override fun send(text: String): Boolean {
            when (val command = Command.fromJson(text)) {
                is ReqCmd -> {
                    subs[command.subId] = command.filters
                    if (info != null && command.filters.any { matches(it, info) }) {
                        out.trySend("""["EVENT","${command.subId}",${info.toJson()}]""")
                    }
                    out.trySend("""["EOSE","${command.subId}"]""")
                }
                is CloseCmd -> subs.remove(command.subId)
                is EventCmd -> {
                    val event = command.event
                    if (refusesEvents) {
                        out.trySend("""["OK","${event.id}",false,"blocked: not here"]""")
                        return true
                    }
                    out.trySend("""["OK","${event.id}",true,""]""")
                    if (url in deaf || event !is NwcRequestEvent) return true
                    scope.launch {
                        val answer = wallet.answer(event) ?: return@launch
                        val targets = synchronized(subs) {
                            subs.filter { (_, filters) -> deliverEverything || filters.any { matches(it, answer) } }.keys.toList()
                        }
                        for (sub in targets) out.trySend("""["EVENT","$sub",${answer.toJson()}]""")
                    }
                }
                else -> Unit
            }
            return true
        }

        override fun close() {
            out.close()
        }
    }

    private fun matches(filter: Filter, event: Event): Boolean {
        if (filter.kinds != null && event.kind !in filter.kinds!!) return false
        if (filter.authors != null && event.pubKey !in filter.authors!!) return false
        val wantedIds = filter.tags?.get("e")
        if (wantedIds != null && event.tags.none { it.size > 1 && it[0] == "e" && it[1] in wantedIds }) return false
        return true
    }
}

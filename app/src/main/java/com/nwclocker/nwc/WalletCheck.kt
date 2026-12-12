package com.nwclocker.nwc

import com.vitorpamplona.quartz.nip01Core.crypto.KeyPair
import com.vitorpamplona.quartz.nip01Core.crypto.verify
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.ClosedMessage
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.EoseMessage
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.EventMessage
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.Message
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.OkMessage
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.CloseCmd
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.EventCmd
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.ReqCmd
import com.vitorpamplona.quartz.nip01Core.relay.filters.Filter
import com.vitorpamplona.quartz.nip01Core.signers.NostrSignerInternal
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcInfoEvent
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcRequestEvent
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcResponseEvent
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetBalanceMethod
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetBalanceSuccessResponse
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetBudgetMethod
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetBudgetSuccessResponse
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetInfoMethod
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetInfoSuccessResponse
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.IErrorResponseLike
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcErrorCode
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcErrorResponse
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcMethod
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.Request
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.Response
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks a wallet the read-only questions, and nothing else: the wallet's info event, then
 * `get_info`, `get_balance` and `get_budget`, each only if the answer before allows it.
 * Quartz builds, signs, encrypts and checks every message; this class decides what to ask
 * and what the answers mean.
 *
 * A reply counts only if it is a response event signed by the wallet named in the
 * connection string, addressed to this connection's key, and answering the exact request
 * sent. Anything else on the relay is ignored, so a relay can delay or drop a reply but
 * cannot forge one.
 */
class WalletCheck(
    private val dialer: RelayDialer,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val infoWaitMs: Long = 8_000,
    private val answerWaitMs: Long = 15_000,
) {
    suspend fun run(target: CheckTarget): CheckOutcome {
        val checkedAt = nowMs()
        val secretBytes = hexToBytes(target.secret.reveal())
        try {
            val signer = NostrSignerInternal(KeyPair(secretBytes))
            var best: CheckOutcome? = null
            for (relay in target.relays.take(MAX_RELAYS_TRIED)) {
                val link = dialer.open(relay) ?: continue
                val outcome = try {
                    Session(link, signer, target.walletPubkey.lowercase(), checkedAt).run()
                } finally {
                    link.close()
                }
                // Silence on one relay says nothing; another of the wallet's relays may answer.
                if (outcome.record.status != HealthStatus.NO_ANSWER) return outcome
                best = outcome
            }
            return best ?: CheckOutcome(HealthRecord(HealthStatus.RELAY_UNREACHABLE, checkedAt), null)
        } finally {
            secretBytes.fill(0)
        }
    }

    private sealed interface Answer {
        class Replied(val response: Response) : Answer

        class Refused(val code: NwcErrorCode?) : Answer

        data object Silence : Answer
    }

    private inner class Session(
        private val link: RelayLink,
        private val signer: NostrSignerInternal,
        private val wallet: String,
        private val checkedAt: Long,
    ) {
        private var subscriptions = 0
        private var relayRefused = false

        suspend fun run(): CheckOutcome {
            val info = fetchInfo()
            var nip44 = info?.encryptionSchemes()?.contains(NIP44) == true
            var answer = ask(GetInfoMethod.create(), nip44)
            if (nip44 && answer is Answer.Refused && answer.code == NwcErrorCode.UNSUPPORTED_ENCRYPTION) {
                nip44 = false
                answer = ask(GetInfoMethod.create(), nip44)
            }
            val encryption = if (nip44) NIP44 else NIP04

            val reply = when (answer) {
                Answer.Silence -> return outcome(HealthStatus.NO_ANSWER, encryption)
                is Answer.Refused -> {
                    val dead = answer.code == NwcErrorCode.UNAUTHORIZED || answer.code == NwcErrorCode.EXPIRED
                    return outcome(if (dead) HealthStatus.REVOKED else HealthStatus.LIMITED, encryption)
                }
                is Answer.Replied -> answer.response as? GetInfoSuccessResponse
                    ?: return outcome(HealthStatus.LIMITED, encryption)
            }

            val methods = reply.result?.methods ?: info?.capabilities() ?: emptyList()
            var figures = Figures(readAtMs = checkedAt, walletAlias = reply.result?.alias?.take(80), balance = Reading.NOT_PERMITTED, budget = Reading.NOT_OFFERED)

            if (NwcMethod.GET_BALANCE in methods) {
                figures = when (val balance = ask(GetBalanceMethod.create(), nip44)) {
                    Answer.Silence -> figures.copy(balance = Reading.NO_ANSWER)
                    is Answer.Refused -> figures.copy(balance = refusedReading(balance.code))
                    is Answer.Replied -> {
                        val msat = (balance.response as? GetBalanceSuccessResponse)?.result?.balance
                        if (msat == null || msat < 0) figures.copy(balance = Reading.NOT_OFFERED) else figures.copy(balance = Reading.SHOWN, balanceMsat = msat)
                    }
                }
            }

            if (NwcMethod.GET_BUDGET in methods) {
                figures = when (val budget = ask(GetBudgetMethod.create(), nip44)) {
                    Answer.Silence -> figures.copy(budget = Reading.NO_ANSWER)
                    is Answer.Refused -> figures.copy(budget = refusedReading(budget.code))
                    is Answer.Replied -> {
                        val result = (budget.response as? GetBudgetSuccessResponse)?.result
                        val total = result?.total_budget
                        // NWC-13: an empty answer means no budget is set, which is not a budget of zero.
                        if (result == null || total == null) {
                            figures.copy(budget = Reading.NONE_SET)
                        } else {
                            figures.copy(
                                budget = Reading.SHOWN,
                                budgetUsedMsat = result.used_budget,
                                budgetTotalMsat = total,
                                budgetRenewsAt = result.renews_at,
                                budgetPeriod = result.renewal_period?.take(16),
                            )
                        }
                    }
                }
            }

            return CheckOutcome(
                HealthRecord(HealthStatus.WORKING, checkedAt, methods.map { it.take(40) }.take(40), encryption, relayRefused),
                figures,
            )
        }

        private fun outcome(status: HealthStatus, encryption: String) =
            CheckOutcome(HealthRecord(status, checkedAt, encryption = encryption, relayRefused = relayRefused), null)

        private fun refusedReading(code: NwcErrorCode?) = when (code) {
            NwcErrorCode.RESTRICTED, NwcErrorCode.UNAUTHORIZED -> Reading.NOT_PERMITTED
            else -> Reading.NOT_OFFERED
        }

        /** The wallet's newest info event (kind 13194), or null if the relay has none. */
        private suspend fun fetchInfo(): NwcInfoEvent? {
            val sub = "info"
            link.send(ReqCmd(sub, listOf(Filter(kinds = listOf(NwcInfoEvent.KIND), authors = listOf(wallet), limit = 1))).toJson())
            var newest: NwcInfoEvent? = null
            withTimeoutOrNull(infoWaitMs) {
                while (true) {
                    val text = link.incoming.receiveCatching().getOrNull() ?: break
                    when (val message = parse(text)) {
                        is EventMessage -> {
                            val event = message.event
                            if (message.subId == sub && event is NwcInfoEvent && event.pubKey == wallet && event.verify()) {
                                if (newest == null || event.createdAt > newest!!.createdAt) newest = event
                            }
                        }
                        is EoseMessage -> if (message.subId == sub) break
                        is ClosedMessage -> if (message.subId == sub) break
                        else -> Unit
                    }
                }
            }
            link.send(CloseCmd(sub).toJson())
            return newest
        }

        /** Sends one request and waits for the wallet's signed answer to exactly that request. */
        private suspend fun ask(request: Request, nip44: Boolean): Answer {
            val event = NwcRequestEvent.createRequest(request, wallet, signer, useNip44 = nip44)
            val sub = "r${++subscriptions}"
            val filter = Filter(
                kinds = listOf(NwcResponseEvent.KIND),
                authors = listOf(wallet),
                tags = mapOf("e" to listOf(event.id)),
            )
            // Listen first, then ask, so a fast answer cannot arrive before the subscription.
            if (!link.send(ReqCmd(sub, listOf(filter)).toJson())) return Answer.Silence
            if (!link.send(EventCmd(event).toJson())) return Answer.Silence
            val response = withTimeoutOrNull(answerWaitMs) { awaitResponse(sub, event.id) }
            link.send(CloseCmd(sub).toJson())
            return when {
                response == null -> Answer.Silence
                response is NwcErrorResponse -> Answer.Refused(response.error?.code)
                response is IErrorResponseLike -> Answer.Refused(null)
                else -> Answer.Replied(response)
            }
        }

        private suspend fun awaitResponse(sub: String, requestId: String): Response? {
            while (true) {
                val text = link.incoming.receiveCatching().getOrNull() ?: return null
                when (val message = parse(text)) {
                    is EventMessage -> {
                        val event = message.event
                        if (message.subId != sub || event !is NwcResponseEvent) continue
                        if (event.pubKey != wallet || event.requestId() != requestId) continue
                        if (event.requestAuthor() != signer.pubKey || !event.verify()) continue
                        try {
                            return event.decrypt(signer)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            continue // Not readable with this connection's key: not an answer.
                        }
                    }
                    is OkMessage -> if (message.eventId == requestId && !message.success) {
                        relayRefused = true
                        return null
                    }
                    is ClosedMessage -> if (message.subId == sub) {
                        relayRefused = true
                        return null
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun parse(text: String): Message? = try {
        if (text.length > MAX_MESSAGE_CHARS) null else Message.fromJson(text)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        const val NIP44 = "nip44_v2"
        const val NIP04 = "nip04"
        const val MAX_RELAYS_TRIED = 3
        const val MAX_MESSAGE_CHARS = 256 * 1024

        private fun hexToBytes(hex: String): ByteArray {
            require(hex.length == 64)
            return ByteArray(32) { index -> hex.substring(index * 2, index * 2 + 2).toInt(16).toByte() }
        }
    }
}

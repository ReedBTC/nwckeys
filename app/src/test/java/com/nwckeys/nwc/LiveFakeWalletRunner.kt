package com.nwckeys.nwc

import com.vitorpamplona.quartz.nip01Core.core.Event
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.EventMessage
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.Message
import com.vitorpamplona.quartz.nip01Core.relay.commands.toClient.OkMessage
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.EventCmd
import com.vitorpamplona.quartz.nip01Core.relay.commands.toRelay.ReqCmd
import com.vitorpamplona.quartz.nip01Core.relay.filters.Filter
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcRequestEvent
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Not a test: a fake wallet for checking the release build end to end on the emulator. It
 * runs on the build box, talks to a public relay with a throwaway key, and answers
 * read-only questions for one made-up connection that controls no money. Skipped unless
 * NWCKEYS_FAKE_WALLET_RELAY is set. It writes the made-up connection string to the file
 * named by NWCKEYS_FAKE_WALLET_OUT and stays up for NWCKEYS_FAKE_WALLET_SECONDS.
 *
 * NWCKEYS_FAKE_WALLET_PROFILES runs several wallets at once, for screenshots: entries split
 * by `;`, each `balance:used:total:alias` in sats, with `-:-` for "no budget set". Budgets
 * renew on the first of next month. One connection string per line, in the same order.
 */
class LiveFakeWalletRunner {
    @Test fun runAFakeWalletOnARealRelay() {
        val relay = System.getenv("NWCKEYS_FAKE_WALLET_RELAY")
        assumeTrue(relay != null)
        val out = File(System.getenv("NWCKEYS_FAKE_WALLET_OUT")!!)
        val seconds = System.getenv("NWCKEYS_FAKE_WALLET_SECONDS")?.toLong() ?: 600
        val profiles = System.getenv("NWCKEYS_FAKE_WALLET_PROFILES")?.split(";")?.filter { it.isNotBlank() }
        val wallets = profiles?.map { p ->
            val (balance, used, total, alias) = p.split(":")
            val firstOfNextMonth = java.time.LocalDate.now(java.time.ZoneOffset.UTC).withDayOfMonth(1).plusMonths(1)
                .atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
            FakeWallet(
                alias = alias,
                renewsAt = firstOfNextMonth,
                balanceMsat = balance.toLong() * 1000,
                budget = if (used == "-") null else longArrayOf(used.toLong() * 1000, total.toLong() * 1000),
            )
        } ?: listOf(FakeWallet())
        out.writeText(
            wallets.joinToString("\n") { wallet ->
                val target = wallet.connection(listOf(relay!!))
                "nostr+walletconnect://${target.walletPubkey}?relay=${URLEncoder.encode(relay, "UTF-8")}&secret=${target.secret.reveal()}"
            },
        )
        val opened = CountDownLatch(1)
        val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
        lateinit var socket: WebSocket
        socket = client.newWebSocket(
            Request.Builder().url(relay).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) = opened.countDown()

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val message = try { Message.fromJson(text) } catch (e: Exception) { return }
                    if (message is OkMessage) File(out.path + ".log").appendText("relay ok=${message.success} ${message.message}\n")
                    val event = (message as? EventMessage)?.event as? NwcRequestEvent ?: return
                    val wallet = wallets.firstOrNull { event.tags.any { t -> t.size > 1 && t[0] == "p" && t[1] == it.keys.pubKey } } ?: return
                    runBlocking {
                        // Public relays throttle a key that publishes several events a second.
                        kotlinx.coroutines.delay(1_500)
                        val answer = try { wallet.answer(event) } catch (e: Exception) { null } ?: return@runBlocking
                        socket.send(EventCmd(answer as Event).toJson())
                        File(out.path + ".log").appendText("answered ${wallet.asked.lastOrNull()}\n")
                    }
                }
            },
        )
        check(opened.await(15, TimeUnit.SECONDS)) { "relay unreachable" }
        for (wallet in wallets) runBlocking { socket.send(EventCmd(wallet.infoEvent()).toJson()); kotlinx.coroutines.delay(1_500) }
        socket.send(
            ReqCmd(
                "requests",
                listOf(Filter(kinds = listOf(NwcRequestEvent.KIND), tags = mapOf("p" to wallets.map { it.keys.pubKey }), since = System.currentTimeMillis() / 1000 - 5)),
            ).toJson(),
        )
        Thread.sleep(seconds * 1000)
        socket.close(1000, null)
    }
}

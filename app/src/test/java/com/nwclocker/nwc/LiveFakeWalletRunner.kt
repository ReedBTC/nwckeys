package com.nwclocker.nwc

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
 * NWCLOCKER_FAKE_WALLET_RELAY is set. It writes the made-up connection string to the file
 * named by NWCLOCKER_FAKE_WALLET_OUT and stays up for NWCLOCKER_FAKE_WALLET_SECONDS.
 */
class LiveFakeWalletRunner {
    @Test fun runAFakeWalletOnARealRelay() {
        val relay = System.getenv("NWCLOCKER_FAKE_WALLET_RELAY")
        assumeTrue(relay != null)
        val out = File(System.getenv("NWCLOCKER_FAKE_WALLET_OUT")!!)
        val seconds = System.getenv("NWCLOCKER_FAKE_WALLET_SECONDS")?.toLong() ?: 600
        val wallet = FakeWallet()
        val target = wallet.connection(listOf(relay!!))
        out.writeText(
            "nostr+walletconnect://${target.walletPubkey}?relay=${URLEncoder.encode(relay, "UTF-8")}&secret=${target.secret.reveal()}",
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
        runBlocking { socket.send(EventCmd(wallet.infoEvent()).toJson()) }
        socket.send(
            ReqCmd(
                "requests",
                listOf(Filter(kinds = listOf(NwcRequestEvent.KIND), tags = mapOf("p" to listOf(wallet.keys.pubKey)), since = System.currentTimeMillis() / 1000 - 5)),
            ).toJson(),
        )
        Thread.sleep(seconds * 1000)
        socket.close(1000, null)
    }
}

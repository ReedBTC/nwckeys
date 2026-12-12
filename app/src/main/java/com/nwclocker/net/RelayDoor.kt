package com.nwclocker.net

import com.nwclocker.nwc.RelayDialer
import com.nwclocker.nwc.RelayLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/**
 * The one door to the network. A build check fails if network code appears in any other
 * file. It opens websockets to `wss://` relay addresses only, and is only ever handed
 * relays read from a stored connection string. No cookies, no cache, no redirects, no
 * retries, and nothing but text frames from the relay.
 */
class RelayDoor(private val client: OkHttpClient = defaultClient()) : RelayDialer {

    override suspend fun open(url: String): RelayLink? {
        if (!url.startsWith("wss://")) return null
        val request = try {
            okhttp3.Request.Builder().url(url).build()
        } catch (e: IllegalArgumentException) {
            return null
        }
        val incoming = Channel<String>(capacity = QUEUE)
        val opened = CompletableDeferred<Boolean>()
        val socket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened.complete(true)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.length <= MAX_FRAME_CHARS) incoming.trySend(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    incoming.close()
                    webSocket.close(NORMAL_CLOSURE, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    incoming.close()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    opened.complete(false)
                    incoming.close()
                }
            },
        )
        val ok = withTimeoutOrNull(DIAL_MS) { opened.await() } ?: false
        if (!ok) {
            socket.cancel()
            return null
        }
        return object : RelayLink {
            override fun send(text: String): Boolean = socket.send(text)

            override val incoming: ReceiveChannel<String> = incoming

            override fun close() {
                if (!socket.close(NORMAL_CLOSURE, null)) socket.cancel()
                incoming.close()
            }
        }
    }

    companion object {
        const val DIAL_MS = 10_000L
        private const val QUEUE = 256
        private const val MAX_FRAME_CHARS = 256 * 1024
        private const val NORMAL_CLOSURE = 1000

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(DIAL_MS, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }
}

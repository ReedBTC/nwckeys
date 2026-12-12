package com.nwclocker.nwc

import kotlinx.coroutines.channels.ReceiveChannel

/** One open connection to one relay, carrying Nostr messages as text. */
interface RelayLink {
    /** Sends one message. False when the connection has gone. */
    fun send(text: String): Boolean

    /** Messages from the relay, in order. Closed when the connection drops. */
    val incoming: ReceiveChannel<String>

    fun close()
}

/**
 * Opens connections to relays. The app's only implementation is `RelayDoor`, the one file
 * allowed to touch the network; tests use a fake relay instead.
 */
fun interface RelayDialer {
    /** A connection to [url], or null when it cannot be reached. */
    suspend fun open(url: String): RelayLink?
}

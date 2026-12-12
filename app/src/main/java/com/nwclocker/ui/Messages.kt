package com.nwclocker.ui

import com.nwclocker.nwc.Figures
import com.nwclocker.nwc.HealthStatus
import com.nwclocker.nwc.ParseProblem
import com.nwclocker.nwc.Reading
import com.nwclocker.vault.KeyRing
import com.nwclocker.vault.KeyStorage
import com.nwclocker.vault.PinResult
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/** What the user is told when a pasted connection is rejected. None of these repeat the input. */
fun ParseProblem.message(): String = when (this) {
    ParseProblem.EMPTY ->
        "Nothing to read. Copy the connection string in your wallet first."
    ParseProblem.TOO_LONG ->
        "That is too long to be a wallet connection."
    ParseProblem.HAS_WHITESPACE ->
        "That has spaces or line breaks in it. Copy the whole connection string again, as one piece."
    ParseProblem.BAD_CHARACTERS ->
        "That contains characters a wallet connection never has. Copy it again from your wallet."
    ParseProblem.NOT_A_CONNECTION ->
        "That isn't a wallet connection. One starts with nostr+walletconnect://"
    ParseProblem.BAD_WALLET_KEY ->
        "The wallet's key in that connection isn't valid. Copy it again from your wallet."
    ParseProblem.BAD_ENCODING ->
        "Part of that connection is garbled. Copy it again from your wallet."
    ParseProblem.NO_RELAY ->
        "That connection doesn't name a relay, so there would be no way to reach the wallet."
    ParseProblem.TOO_MANY_RELAYS ->
        "That connection lists more relays than NWC Locker accepts."
    ParseProblem.INSECURE_RELAY ->
        "That connection uses an unencrypted relay (ws://). NWC Locker only accepts encrypted relays (wss://)."
    ParseProblem.BAD_RELAY ->
        "The relay address in that connection isn't valid."
    ParseProblem.NO_SECRET ->
        "That connection has no secret in it."
    ParseProblem.REPEATED_SECRET ->
        "That connection has more than one secret in it, which a wallet should never produce."
    ParseProblem.BAD_SECRET ->
        "The secret in that connection isn't valid. Copy it again from your wallet."
}

/** What the user is told after a PIN that did not open the vault. Never mentions the digits. */
fun PinResult.message(): String? = when (this) {
    PinResult.Accepted -> null
    is PinResult.Wrong -> {
        val left = KeyRing.FREE_TRIES - failures
        when {
            waitMs > 0 -> "Wrong PIN. Try again in ${formatWait(waitMs)}."
            left > 1 -> "Wrong PIN. $left more tries before NWC Locker makes you wait."
            left == 1 -> "Wrong PIN. One more try before NWC Locker makes you wait."
            else -> "Wrong PIN."
        }
    }
    is PinResult.Wait -> "Too many wrong PINs. Try again in ${formatWait(remainingMs)}."
    PinResult.NotSetUp -> "No PIN has been set yet."
    PinResult.KeyLost ->
        "This phone's secure chip no longer has NWC Locker's key, so the saved connections can't be " +
            "opened again. The only way forward is to start over."
    PinResult.Failed -> "Could not check the PIN. Try again."
}

fun formatWait(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return when {
        seconds >= 3600 -> "about an hour"
        seconds >= 90 -> "${(seconds + 59) / 60} minutes"
        seconds > 60 -> "about a minute"
        seconds == 1L -> "1 second"
        else -> "$seconds seconds"
    }
}

fun keyStorageLine(storage: KeyStorage): String = when (storage) {
    KeyStorage.STRONGBOX -> "The vault key is tied to this phone's dedicated security chip."
    KeyStorage.TRUSTED_ENVIRONMENT -> "The vault key is tied to this phone's secure hardware."
    KeyStorage.SOFTWARE -> "Warning: this phone has no secure hardware, so the vault key is tied to it in software only."
    KeyStorage.UNKNOWN, KeyStorage.NOT_CREATED -> ""
}

/** The status as one or two words, for the list and the detail screen. */
fun HealthStatus.label(): String = when (this) {
    HealthStatus.WORKING -> "Working"
    HealthStatus.LIMITED -> "Working (limited)"
    HealthStatus.REVOKED -> "Revoked"
    HealthStatus.NO_ANSWER -> "No answer"
    HealthStatus.RELAY_UNREACHABLE -> "Relay unreachable"
}

/** What the status does and does not prove. Silence is never described as revoked. */
fun HealthStatus.explanation(): String = when (this) {
    HealthStatus.WORKING -> "The wallet answered. This secret works."
    HealthStatus.LIMITED ->
        "The wallet answered but would not tell this connection its details. The secret is still recognised."
    HealthStatus.REVOKED ->
        "The wallet itself said this key no longer has a wallet connected. Apps using it will fail."
    HealthStatus.NO_ANSWER ->
        "The relay was reached but the wallet said nothing. The wallet may be offline, or the connection " +
            "may have been revoked; from outside the two look the same."
    HealthStatus.RELAY_UNREACHABLE ->
        "None of this connection's relays could be reached, so this check says nothing about the secret."
}

/** Whole satoshis, rounded down, with digit grouping. Wallets report millisatoshis. */
fun formatSats(msat: Long): String = NumberFormat.getIntegerInstance().format(msat / 1000) + " sats"

fun balanceLine(figures: Figures): String = when (figures.balance) {
    Reading.SHOWN -> formatSats(figures.balanceMsat ?: 0)
    Reading.NOT_PERMITTED -> "Not permitted for this connection"
    Reading.NOT_OFFERED, Reading.NONE_SET -> "The wallet doesn't report it"
    Reading.NO_ANSWER -> "No answer"
}

fun budgetLine(figures: Figures, withReset: Boolean = true): String = when (figures.budget) {
    Reading.SHOWN -> {
        val used = formatSats(figures.budgetUsedMsat ?: 0).removeSuffix(" sats")
        val total = formatSats(figures.budgetTotalMsat ?: 0)
        val period = when (figures.budgetPeriod) {
            "daily" -> " today"
            "weekly" -> " this week"
            "monthly" -> " this month"
            "yearly" -> " this year"
            else -> ""
        }
        val renews = figures.budgetRenewsAt?.takeIf { withReset }?.let {
            ". Resets " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it * 1000))
        }.orEmpty()
        "$used of $total used$period$renews"
    }
    Reading.NONE_SET -> "No budget is set for this connection"
    Reading.NOT_PERMITTED -> "Not permitted for this connection"
    Reading.NOT_OFFERED -> "The wallet doesn't report a budget"
    Reading.NO_ANSWER -> "No answer"
}

/** The budget in a few words for the list, or null when there is nothing worth showing there. */
fun budgetSummary(figures: Figures): String? = when (figures.budget) {
    Reading.SHOWN -> "Budget: " + budgetLine(figures, withReset = false)
    Reading.NONE_SET -> "No budget set"
    Reading.NOT_OFFERED, Reading.NOT_PERMITTED -> "Budget not reported by the wallet"
    Reading.NO_ANSWER -> null
}

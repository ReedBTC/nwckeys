package com.nwclocker.nwc

import kotlinx.serialization.Serializable

/**
 * What a check says about a connection. Only a reply signed by the wallet can make a
 * connection Working, Limited or Revoked; silence is never read as Revoked.
 */
@Serializable
enum class HealthStatus {
    /** The wallet answered the question. The secret works. */
    WORKING,

    /** The wallet signed a refusal ("not permitted", "not supported"): the secret is alive. */
    LIMITED,

    /** The wallet itself signed a reply saying this key has no wallet connected, or has expired. */
    REVOKED,

    /** The relay was reached but the wallet said nothing. Revoked and offline look the same. */
    NO_ANSWER,

    /** None of the connection's relays could be reached. Says nothing about the secret. */
    RELAY_UNREACHABLE,
}

/**
 * The outcome of the last check, stored in the clear with the connection's other public
 * details. Nothing here comes from the secret, and nothing here is a balance or a budget.
 */
@Serializable
data class HealthRecord(
    val status: HealthStatus,
    val checkedAtMs: Long,
    /** The methods the wallet says this connection may use, when it answered. */
    val methods: List<String> = emptyList(),
    /** The encryption used for the check: "nip44_v2" or "nip04". */
    val encryption: String? = null,
    /** The relay answered our request with a refusal, so the wallet never saw it. */
    val relayRefused: Boolean = false,
)

/** How one figure came out of a check. */
@Serializable
enum class Reading {
    /** The wallet gave the figure. */
    SHOWN,

    /** The wallet does not allow this connection to see it. */
    NOT_PERMITTED,

    /** The wallet does not offer it for this connection. */
    NOT_OFFERED,

    /** The budget question was answered, and no budget is set for this connection. */
    NONE_SET,

    /** The question was asked and the wallet did not answer in time. */
    NO_ANSWER,
}

/**
 * The balance and the budget, as of [readAtMs]. Private: stored only encrypted under the
 * vault key (decision 13). Amounts are millisatoshis, as the wallet sends them.
 */
@Serializable
data class Figures(
    val readAtMs: Long,
    val walletAlias: String? = null,
    val balance: Reading,
    val balanceMsat: Long? = null,
    val budget: Reading,
    val budgetUsedMsat: Long? = null,
    val budgetTotalMsat: Long? = null,
    /** Unix seconds of the next reset, when the budget renews. */
    val budgetRenewsAt: Long? = null,
    /** daily, weekly, monthly, yearly or never. */
    val budgetPeriod: String? = null,
)

/** What a check needs. Built from the decrypted connection string and dropped afterwards. */
class CheckTarget(
    val walletPubkey: String,
    val relays: List<String>,
    val secret: SecretText,
)

class CheckOutcome(val record: HealthRecord, val figures: Figures?)

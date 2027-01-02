package com.nwckeys.nwc

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.zip.CRC32
import kotlin.random.Random

/**
 * One connection as it travels from one phone to another (decision 22): the connection
 * string and the words the user put around it. Health results stay behind; the new phone
 * checks for itself.
 */
class TransferItem(
    val connection: SecretText,
    val name: String,
    val purpose: String,
    val walletLabel: String,
    val usedIn: List<String>,
) {
    override fun toString(): String = "TransferItem([secret])"
}

/**
 * The phone-to-phone transfer format, the way two-factor apps move their accounts: every
 * connection, in plain text, split across a few QR codes that the other phone scans in
 * turn. Nothing is encrypted; the codes are protected by being shown briefly, on the
 * owner's own screen. Pure Kotlin, so it is tested without a phone.
 *
 * Each code is `NWCKEYS-TRANSFER:1:<set>:<index>:<total>:<crc>:<chunk>`. `set` is a random
 * id shared by the codes of one transfer, `crc` the CRC32 of the whole payload, and the
 * payload (a JSON list) is pure ASCII, so no QR reader can misread its characters.
 */
object Transfer {
    const val PREFIX = "NWCKEYS-TRANSFER:1:"

    /** Characters of payload per code: small enough that a phone reads the code off another phone's screen. */
    const val CHUNK = 900

    /** More codes than this is not a transfer this app made. */
    const val MAX_PARTS = 40

    @Serializable
    private class Wire(
        @SerialName("c") val connection: String,
        @SerialName("n") val name: String = "",
        @SerialName("p") val purpose: String = "",
        @SerialName("w") val walletLabel: String = "",
        @SerialName("u") val usedIn: List<String> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun isPart(text: String): Boolean = text.startsWith(PREFIX)

    /** The texts of the QR codes that carry [items], in order. Empty when there is nothing to send. */
    fun encode(items: List<TransferItem>, random: Random = Random.Default): List<String> {
        if (items.isEmpty()) return emptyList()
        val wire = items.map { Wire(it.connection.reveal(), it.name, it.purpose, it.walletLabel, it.usedIn) }
        val payload = asciiOnly(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Wire.serializer()), wire))
        val chunks = payload.chunked(CHUNK)
        require(chunks.size <= MAX_PARTS) { "too many connections for one transfer" }
        val set = random.nextLong().toULong().toString(16).padStart(16, '0')
        val crc = crc(payload)
        return chunks.mapIndexed { i, chunk -> "$PREFIX$set:${i + 1}:${chunks.size}:$crc:$chunk" }
    }

    /** JSON allows any character as \uXXXX, so everything past plain ASCII is written that way. */
    private fun asciiOnly(text: String): String = buildString(text.length) {
        for (ch in text) {
            if (ch.code in 0x20..0x7e) append(ch) else append("\\u").append(ch.code.toString(16).padStart(4, '0'))
        }
    }

    private fun crc(text: String): String =
        CRC32().apply { update(text.toByteArray(Charsets.US_ASCII)) }.value.toString(16).padStart(8, '0')

    /** What scanning one more code did. */
    sealed interface Step {
        /** A new part of the current transfer. */
        data class Progress(val have: Int, val total: Int) : Step

        /** A code already scanned; nothing changed. */
        data object Repeat : Step

        /** A code from a different transfer than the one begun; it was ignored. */
        data object OtherSet : Step

        /** Not a transfer code this version can read. */
        data object Unreadable : Step

        /** Every part is in. [items] passed the connection-string parser; [bad] did not. */
        class Complete(val items: List<TransferItem>, val bad: Int) : Step
    }

    /**
     * Puts the codes of one transfer back together, in any order. Holds the parts in memory
     * only; [clear] drops them (the Add screen does so when the app leaves the screen).
     */
    class Assembler {
        private var set: String? = null
        private var total = 0
        private var crc = ""
        private val parts = HashMap<Int, String>()

        val have: Int get() = parts.size
        val expected: Int get() = total

        fun clear() {
            set = null
            total = 0
            crc = ""
            parts.clear()
        }

        fun add(text: String): Step {
            if (!isPart(text)) return Step.Unreadable
            val fields = text.removePrefix(PREFIX).split(':', limit = 5)
            if (fields.size != 5) return Step.Unreadable
            val (partSet, indexText, totalText, partCrc, chunk) = fields
            val index = indexText.toIntOrNull() ?: return Step.Unreadable
            val count = totalText.toIntOrNull() ?: return Step.Unreadable
            if (count !in 1..MAX_PARTS || index !in 1..count || chunk.length > CHUNK) return Step.Unreadable
            if (set == null) {
                set = partSet
                total = count
                crc = partCrc
            } else if (partSet != set || count != total || partCrc != crc) {
                return Step.OtherSet
            }
            if (index in parts) return Step.Repeat
            parts[index] = chunk
            if (parts.size < total) return Step.Progress(parts.size, total)
            val payload = (1..total).joinToString("") { parts.getValue(it) }
            if (crc(payload) != crc) {
                clear()
                return Step.Unreadable
            }
            val wire = try {
                json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Wire.serializer()), payload)
            } catch (e: SerializationException) {
                clear()
                return Step.Unreadable
            } catch (e: IllegalArgumentException) {
                clear()
                return Step.Unreadable
            }
            val items = ArrayList<TransferItem>()
            var bad = 0
            for (w in wire) {
                // Every connection goes through the same parser as a pasted one.
                when (val parsed = ConnectionStringParser.parse(w.connection)) {
                    is ParseResult.Ok -> items += TransferItem(parsed.connection.original, w.name, w.purpose, w.walletLabel, w.usedIn)
                    is ParseResult.Invalid -> bad++
                }
            }
            clear()
            return Step.Complete(items, bad)
        }
    }
}

package com.nwckeys.nwc

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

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
 * Each code is `NWCKEYS-TRANSFER:1:<index>:<total>:<crc>:<chunk>`. The payload is the JSON
 * list, compressed and written in base64url, so it is pure ASCII and no QR reader can
 * misread its characters; `crc` is the CRC32 of that payload. The same connections always
 * make the same codes, so showing them again after a timeout lets a half-finished scan
 * carry on.
 */
object Transfer {
    const val PREFIX = "NWCKEYS-TRANSFER:1:"

    /**
     * Characters of payload per code: a version-16 code or smaller, which a phone camera
     * reads off another phone's screen (a full-size version 22 did not, in simulation).
     */
    const val CHUNK = 480

    /** More codes than this is not a transfer this app made. */
    const val MAX_PARTS = 99

    /** A payload that inflates past this is not one this app made. */
    private const val MAX_JSON = 1 shl 20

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

    /**
     * The texts of the QR codes that carry [items], in order. Empty when there is nothing to
     * send, null when there is too much for one transfer.
     */
    fun encode(items: List<TransferItem>): List<String>? {
        if (items.isEmpty()) return emptyList()
        val wire = items.map { Wire(it.connection.reveal(), it.name, it.purpose, it.walletLabel, it.usedIn) }
        val text = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Wire.serializer()), wire)
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(deflate(text.toByteArray(Charsets.UTF_8)))
        val chunks = payload.chunked(CHUNK)
        if (chunks.size > MAX_PARTS) return null
        val crc = crc(payload)
        return chunks.mapIndexed { i, chunk -> "$PREFIX${i + 1}:${chunks.size}:$crc:$chunk" }
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    /** Null if it is not a deflate stream or grows past [MAX_JSON]. */
    private fun inflate(bytes: ByteArray): ByteArray? {
        val inflater = Inflater()
        try {
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) return null
                out.write(buffer, 0, n)
                if (out.size() > MAX_JSON) return null
            }
            return out.toByteArray()
        } catch (e: DataFormatException) {
            return null
        } finally {
            inflater.end()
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

        /**
         * A code from a different transfer than the one begun (the connections on the other
         * phone changed): what was scanned so far is dropped and this one starts afresh.
         */
        data class StartedOver(val total: Int) : Step

        /** Not a transfer code this version can read. */
        data object Unreadable : Step

        /** Every part is in. [items] passed the connection-string parser; [bad] did not. */
        class Complete(val items: List<TransferItem>, val bad: Int) : Step
    }

    /**
     * Puts the codes of one transfer back together, in any order. Holds the parts in memory
     * only, until the transfer is complete, [clear] is called, or the Add screen closes
     * (which it does when the app locks).
     */
    class Assembler {
        private var total = 0
        private var crc = ""
        private val parts = HashMap<Int, String>()

        val have: Int get() = parts.size
        val expected: Int get() = total

        fun clear() {
            total = 0
            crc = ""
            parts.clear()
        }

        fun add(text: String): Step {
            if (!isPart(text)) return Step.Unreadable
            val fields = text.removePrefix(PREFIX).split(':', limit = 4)
            if (fields.size != 4) return Step.Unreadable
            val (indexText, totalText, partCrc, chunk) = fields
            val index = indexText.toIntOrNull() ?: return Step.Unreadable
            val count = totalText.toIntOrNull() ?: return Step.Unreadable
            if (count !in 1..MAX_PARTS || index !in 1..count || chunk.length > CHUNK) return Step.Unreadable
            var startedOver = false
            if (total != 0 && (count != total || partCrc != crc)) {
                clear()
                startedOver = true
            }
            if (total == 0) {
                total = count
                crc = partCrc
            }
            if (index in parts) return Step.Repeat
            parts[index] = chunk
            if (parts.size < total) return if (startedOver) Step.StartedOver(total) else Step.Progress(parts.size, total)
            val payload = (1..total).joinToString("") { parts.getValue(it) }
            if (crc(payload) != crc) {
                clear()
                return Step.Unreadable
            }
            val wire = try {
                val bytes = inflate(Base64.getUrlDecoder().decode(payload))
                if (bytes == null) {
                    clear()
                    return Step.Unreadable
                }
                json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Wire.serializer()), String(bytes, Charsets.UTF_8))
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

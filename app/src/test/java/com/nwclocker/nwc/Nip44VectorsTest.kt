package com.nwclocker.nwc

import com.vitorpamplona.quartz.nip01Core.crypto.KeyPair
import com.vitorpamplona.quartz.nip44Encryption.Nip44v2
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.MessageDigest

/**
 * Runs the published NIP-44 version 2 test vectors (github.com/paulmillr/nip44) against the
 * pinned Quartz release. The file's SHA-256 is the one the NIP-44 spec publishes, so a
 * changed or truncated copy fails here before any vector runs.
 */
class Nip44VectorsTest {
    private val raw = javaClass.classLoader!!.getResourceAsStream("nip44.vectors.json")!!.readBytes()
    private val v2 = Json.parseToJsonElement(String(raw, Charsets.UTF_8)).jsonObject["v2"]!!.jsonObject
    private val nip44 = Nip44v2()

    private fun JsonObject.str(key: String) = this[key]!!.jsonPrimitive.content
    private fun section(kind: String, name: String) = v2[kind]!!.jsonObject[name]!!.jsonArray.map { it.jsonObject }
    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun pubOf(secret: String) = KeyPair(hex(secret)).pubKey

    @Test fun theVectorFileIsThePublishedOne() {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
        assertEquals("269ed0f69e4c192512cc779e78c555090cebc7c785b609e338a62afc3ce25040", digest)
    }

    @Test fun conversationKeys() {
        val cases = section("valid", "get_conversation_key")
        assertTrue(cases.size > 10)
        for (case in cases) {
            val key = nip44.computeConversationKey(hex(case.str("sec1")), hex(case.str("pub2")))
            assertArrayEquals(case.str("pub2"), hex(case.str("conversation_key")), key)
        }
    }

    @Test fun paddedLengths() {
        for (pair in v2["valid"]!!.jsonObject["calc_padded_len"]!!.jsonArray) {
            val (length, padded) = pair.jsonArray.map { it.jsonPrimitive.long }
            assertEquals(padded, nip44.calcPaddedLen(length))
        }
    }

    @Test fun encryptAndDecrypt() {
        val cases = section("valid", "encrypt_decrypt")
        assertTrue(cases.isNotEmpty())
        for (case in cases) {
            val key = nip44.computeConversationKey(hex(case.str("sec1")), pubOf(case.str("sec2")))
            assertArrayEquals(hex(case.str("conversation_key")), key)
            val payload = nip44.encryptWithNonce(case.str("plaintext"), key, hex(case.str("nonce"))).encodePayload()
            assertEquals(case.str("payload"), payload)
            assertEquals(case.str("plaintext"), nip44.decrypt(payload, key))
        }
    }

    @Test fun invalidPayloadsAreRefused() {
        val cases = section("invalid", "decrypt")
        assertTrue(cases.isNotEmpty())
        for (case in cases) {
            try {
                nip44.decrypt(case.str("payload"), hex(case.str("conversation_key")))
                fail("accepted an invalid payload: ${case.str("note")}")
            } catch (expected: Exception) {
                // Refused, as it must be.
            }
        }
    }

    @Test fun invalidKeysAreRefused() {
        for (case in section("invalid", "get_conversation_key")) {
            try {
                nip44.computeConversationKey(hex(case.str("sec1")), hex(case.str("pub2")))
                fail("accepted an invalid key: ${case.str("note")}")
            } catch (expected: Exception) {
                // Refused, as it must be.
            }
        }
    }
}

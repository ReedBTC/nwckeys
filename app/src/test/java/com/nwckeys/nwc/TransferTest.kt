package com.nwckeys.nwc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import org.junit.Assert.assertNull

class TransferTest {
    // Made up: no wallet has these keys or secrets.
    // Random-looking like real keys, so the compression is measured honestly.
    private fun hex(seed: Int) = Random(seed).nextBytes(32).joinToString("") { "%02x".format(it) }
    private fun madeUp(n: Int) = "nostr+walletconnect://" + hex(n) +
        "?relay=wss%3A%2F%2Frelay.example.com&secret=" + hex(10_000 + n) + "&lud16=nobody%40example.com"

    private fun item(n: Int, name: String = "Connection $n") =
        TransferItem(SecretText(madeUp(n)), name, "Purpose $n", "Wallet $n", listOf("App A", "App B"))

    private fun assemble(codes: List<String>): Transfer.Step.Complete {
        val assembler = Transfer.Assembler()
        var last: Transfer.Step? = null
        for (code in codes) last = assembler.add(code)
        return last as Transfer.Step.Complete
    }

    @Test fun manyConnectionsRoundTripInAnyOrder() {
        val items = (1..12).map { item(it) }
        val codes = Transfer.encode(items)!!
        assertTrue(codes.size > 1)
        val done = assemble(codes.shuffled(Random(2)))
        assertEquals(0, done.bad)
        assertEquals(items.map { it.connection.reveal() }, done.items.map { it.connection.reveal() })
        assertEquals(items.map { it.name }, done.items.map { it.name })
        assertEquals("Wallet 7", done.items[6].walletLabel)
        assertEquals(listOf("App A", "App B"), done.items[0].usedIn)
    }

    @Test fun everyCodeIsPlainAsciiAndWithinItsSize() {
        val codes = Transfer.encode(listOf(item(1, "Zaps ⚡ für Café"), item(2, "ünïcødé 🎙")))!!
        for (code in codes) {
            assertTrue(code.all { it.code in 0x20..0x7e })
            assertTrue(code.startsWith(Transfer.PREFIX))
            assertTrue(code.length <= Transfer.PREFIX.length + 20 + Transfer.CHUNK)
        }
        assertEquals(listOf("Zaps ⚡ für Café", "ünïcødé 🎙"), assemble(codes).items.map { it.name })
    }

    @Test fun repeatsAreIgnoredAndShowingTheCodesAgainCarriesOn() {
        val items = (1..8).map { item(it) }
        val codes = Transfer.encode(items)!!
        // The 2-minute timer ran out and the codes were shown again: they are the same codes.
        assertEquals(codes, Transfer.encode(items))
        val assembler = Transfer.Assembler()
        assertEquals(Transfer.Step.Progress(1, codes.size), assembler.add(codes[0]))
        assertEquals(Transfer.Step.Repeat, assembler.add(codes[0]))
        var last: Transfer.Step? = null
        for (code in codes.drop(1)) last = assembler.add(code)
        assertEquals(8, (last as Transfer.Step.Complete).items.size)
    }

    @Test fun codesFromChangedConnectionsStartOver() {
        val before = Transfer.encode((1..8).map { item(it) })!!
        val after = Transfer.encode((1..9).map { item(it) })!!
        val assembler = Transfer.Assembler()
        assembler.add(before[0])
        assertEquals(Transfer.Step.StartedOver(after.size), assembler.add(after[1]))
        assertEquals(1, assembler.have)
        var last: Transfer.Step? = null
        for (code in after) last = assembler.add(code)
        assertEquals(9, (last as Transfer.Step.Complete).items.size)
    }

    @Test fun howManyConnectionsACodeCarries() {
        // Typical: one relay, a Lightning address, a short name and one or two "used in" labels.
        for (n in listOf(1, 3, 10)) {
            val codes = Transfer.encode((1..n).map { item(it) })!!
            println("$n connections: ${codes.size} codes")
        }
        assertTrue(Transfer.encode((1..10).map { item(it) })!!.size <= 7)
        assertNull(Transfer.encode((1..2000).map { item(it % 250 + 1, java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID()) }))
    }

    @Test fun aDamagedTransferIsRefusedWhole() {
        val codes = Transfer.encode((1..8).map { item(it) })!!.toMutableList()
        val first = codes[0]
        codes[0] = first.dropLast(2) + (if (first[first.length - 2] == 'A') "BA" else "AA")
        val assembler = Transfer.Assembler()
        var last: Transfer.Step? = null
        for (code in codes) last = assembler.add(code)
        assertEquals(Transfer.Step.Unreadable, last)
        assertEquals(0, assembler.have)
    }

    @Test fun aConnectionThatDoesNotParseIsCountedAndLeftOut() {
        val bad = TransferItem(SecretText("nostr+walletconnect://nothex?relay=x"), "Bad", "", "", emptyList())
        val done = assemble(Transfer.encode(listOf(item(1), bad))!!)
        assertEquals(1, done.items.size)
        assertEquals(1, done.bad)
    }

    @Test fun otherTextIsNotATransfer() {
        val assembler = Transfer.Assembler()
        assertEquals(Transfer.Step.Unreadable, assembler.add(madeUp(1)))
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "1:0:0:abc"))
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "5:3:0:abc"))
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "1:999:0:abc"))
        // One code whose payload is not compressed JSON.
        val crc = java.util.zip.CRC32().apply { update("abc".toByteArray()) }.value.toString(16).padStart(8, '0')
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "1:1:$crc:abc"))
        assertEquals(emptyList<String>(), Transfer.encode(emptyList()))
    }

    @Test fun anItemNeverPrintsItsSecret() {
        assertTrue(!item(1).toString().contains("walletconnect"))
    }
}

package com.nwckeys.nwc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TransferTest {
    // Made up: no wallet has these keys or secrets.
    private fun madeUp(n: Int) = "nostr+walletconnect://" + "%02x".format(n).repeat(32) +
        "?relay=wss%3A%2F%2Frelay.example.com&relay=wss%3A%2F%2Fnos.lol&secret=" + "%02x".format(200 - n).repeat(32) +
        "&lud16=nobody%40example.com"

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
        val codes = Transfer.encode(items, Random(1))
        assertTrue(codes.size > 1)
        val done = assemble(codes.shuffled(Random(2)))
        assertEquals(0, done.bad)
        assertEquals(items.map { it.connection.reveal() }, done.items.map { it.connection.reveal() })
        assertEquals(items.map { it.name }, done.items.map { it.name })
        assertEquals("Wallet 7", done.items[6].walletLabel)
        assertEquals(listOf("App A", "App B"), done.items[0].usedIn)
    }

    @Test fun everyCodeIsPlainAsciiAndWithinItsSize() {
        val codes = Transfer.encode(listOf(item(1, "Zaps ⚡ für Café"), item(2, "ünïcødé 🎙")), Random(3))
        for (code in codes) {
            assertTrue(code.all { it.code in 0x20..0x7e })
            assertTrue(code.startsWith(Transfer.PREFIX))
            assertTrue(code.length <= Transfer.PREFIX.length + 40 + Transfer.CHUNK)
        }
        assertEquals(listOf("Zaps ⚡ für Café", "ünïcødé 🎙"), assemble(codes).items.map { it.name })
    }

    @Test fun repeatsAndOtherTransfersAreIgnored() {
        val codes = Transfer.encode((1..8).map { item(it) }, Random(4))
        val other = Transfer.encode((1..8).map { item(it) }, Random(5))
        val assembler = Transfer.Assembler()
        assertEquals(Transfer.Step.Progress(1, codes.size), assembler.add(codes[0]))
        assertEquals(Transfer.Step.Repeat, assembler.add(codes[0]))
        assertEquals(Transfer.Step.OtherSet, assembler.add(other[1]))
        var last: Transfer.Step? = null
        for (code in codes.drop(1)) last = assembler.add(code)
        assertEquals(8, (last as Transfer.Step.Complete).items.size)
    }

    @Test fun aDamagedTransferIsRefusedWhole() {
        val codes = Transfer.encode((1..8).map { item(it) }, Random(6)).toMutableList()
        val first = codes[0]
        codes[0] = first.dropLast(1) + (if (first.last() == 'a') 'b' else 'a')
        val assembler = Transfer.Assembler()
        var last: Transfer.Step? = null
        for (code in codes) last = assembler.add(code)
        assertEquals(Transfer.Step.Unreadable, last)
        assertEquals(0, assembler.have)
    }

    @Test fun aConnectionThatDoesNotParseIsCountedAndLeftOut() {
        val bad = TransferItem(SecretText("nostr+walletconnect://nothex?relay=x"), "Bad", "", "", emptyList())
        val done = assemble(Transfer.encode(listOf(item(1), bad), Random(7)))
        assertEquals(1, done.items.size)
        assertEquals(1, done.bad)
    }

    @Test fun otherTextIsNotATransfer() {
        val assembler = Transfer.Assembler()
        assertEquals(Transfer.Step.Unreadable, assembler.add(madeUp(1)))
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "x:1:0:0:abc"))
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "x:5:3:0:abc"))
        assertEquals(Transfer.Step.Unreadable, assembler.add(Transfer.PREFIX + "x:1:999:0:abc"))
        assertEquals(emptyList<String>(), Transfer.encode(emptyList()))
    }

    @Test fun anItemNeverPrintsItsSecret() {
        assertTrue(!item(1).toString().contains("walletconnect"))
    }
}

package com.nwckeys.vault

import com.nwckeys.nwc.ConnectionStringParser
import com.nwckeys.nwc.Figures
import com.nwckeys.nwc.HealthRecord
import com.nwckeys.nwc.HealthStatus
import com.nwckeys.nwc.Reading
import com.nwckeys.nwc.ParseResult
import com.nwckeys.nwc.ParsedConnection
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Every connection string in this file is made up. */
class VaultTest {
    @get:Rule val folder = TemporaryFolder()

    private val secret = "a1".repeat(32)
    private val text = "nostr+walletconnect://${"b".repeat(64)}?relay=wss%3A%2F%2Frelay.example.com&secret=$secret"
    private val parsed: ParsedConnection = (ConnectionStringParser.parse(text) as ParseResult.Ok).connection

    /** The real session cipher with a key this test controls; null means the app is locked. */
    private var key: ByteArray? = ByteArray(32) { it.toByte() }
    private val cipher = SessionCipher(key = { key })
    private val scope = TestScope()
    private lateinit var file: File

    private fun vault(): Vault {
        if (!::file.isInitialized) file = File(folder.root, "vault.json")
        var counter = 0
        return Vault(
            store = ConnectionStore(file),
            cipher = cipher,
            nowMs = { 1_760_000_000_000 },
            newId = { "id-${++counter}-${System.nanoTime()}" },
            io = StandardTestDispatcher(scope.testScheduler),
        )
    }

    @Test fun startsEmpty() = scope.runTest {
        val vault = vault()
        vault.load()
        assertEquals(VaultState.READY, vault.state.value)
        assertEquals(emptyList<StoredConnection>(), vault.connections.value)
    }

    @Test fun savesAConnectionAndFindsItAgainAfterARestart() = scope.runTest {
        val first = vault()
        first.load()
        val result = first.add(parsed, "  Nostr zaps ", " Zapping ", " Alby Hub ")
        assertTrue(result is AddResult.Saved)

        val second = vault()
        second.load()
        val saved = second.connections.value.single()
        assertEquals("Nostr zaps", saved.name)
        assertEquals("Zapping", saved.purpose)
        assertEquals("Alby Hub", saved.walletLabel)
        assertEquals("b".repeat(64), saved.walletPubkey)
        assertEquals(listOf("wss://relay.example.com"), saved.relays)
        assertEquals(1_760_000_000_000, saved.addedAtMs)
        // What comes back out of the vault is exactly what went in.
        assertEquals(text, String(cipher.open(saved.sealed, saved.id)))
    }

    @Test fun theFileOnDiskNeverContainsTheSecretOrTheConnectionString() = scope.runTest {
        val vault = vault()
        vault.load()
        vault.add(parsed, "Podcasting", "", "")
        val onDisk = file.readText()
        assertFalse(onDisk.contains(secret))
        assertFalse(onDisk.contains("walletconnect"))
        assertFalse(onDisk.contains("secret="))
        assertTrue(onDisk.contains("Podcasting"))
    }

    @Test fun rejectsAMissingOrOversizedName() = scope.runTest {
        val vault = vault()
        vault.load()
        assertEquals(AddResult.InvalidName, vault.add(parsed, "   ", "", ""))
        assertEquals(AddResult.InvalidName, vault.add(parsed, "x".repeat(Vault.MAX_NAME + 1), "", ""))
        assertEquals(0, vault.connections.value.size)
    }

    @Test fun refusesToSaveWhileLocked() = scope.runTest {
        val vault = vault()
        vault.load()
        key = null
        assertEquals(AddResult.Locked, vault.add(parsed, "Zaps", "", ""))
        assertEquals(0, vault.connections.value.size)
        assertFalse(file.exists())
    }

    @Test fun revealsExactlyWhatWasSavedAndOnlyWhileUnlocked() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        val revealed = vault.reveal(id) as RevealResult.Revealed
        assertEquals(text, revealed.text.reveal())
        assertEquals("[secret]", revealed.text.toString())
        assertEquals(RevealResult.NotFound, vault.reveal("no-such-id"))
        key = null
        assertEquals(RevealResult.Locked, vault.reveal(id))
        key = ByteArray(32) { 99 }
        assertEquals(RevealResult.Unreadable, vault.reveal(id))
    }

    @Test fun editsTheWordsAroundAConnectionWithoutTouchingTheSecret() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        val before = vault.connections.value.single().sealed
        assertEquals(EditResult.Done, vault.edit(id, " Nostr zaps ", "all the clients", "Alby Hub"))
        assertEquals(EditResult.InvalidName, vault.edit(id, " ", "", ""))
        assertEquals(EditResult.NotFound, vault.edit("no-such-id", "x", "", ""))

        val reloaded = vault()
        reloaded.load()
        val saved = reloaded.connections.value.single()
        assertEquals("Nostr zaps", saved.name)
        assertEquals("all the clients", saved.purpose)
        assertEquals("Alby Hub", saved.walletLabel)
        assertEquals(before, saved.sealed)
    }

    @Test fun keepsTheUsedInListTidy() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        assertEquals(EditResult.Done, vault.setUsedIn(id, listOf(" Amethyst ", "", "Primal", "Amethyst")))
        assertEquals(listOf("Amethyst", "Primal"), vault.connections.value.single().usedIn)
        assertEquals(EditResult.InvalidLabel, vault.setUsedIn(id, listOf("x".repeat(Vault.MAX_LABEL + 1))))
        assertEquals(EditResult.InvalidLabel, vault.setUsedIn(id, List(Vault.MAX_USED_IN + 1) { "app $it" }))
        assertEquals(EditResult.Done, vault.setUsedIn(id, emptyList()))

        val reloaded = vault()
        reloaded.load()
        assertEquals(emptyList<String>(), reloaded.connections.value.single().usedIn)
    }

    @Test fun aFileFromTheMilestoneOneTestBuildIsReportedAndCanBeWiped() = scope.runTest {
        file = File(folder.root, "vault.json")
        val older = """{"version":1,"connections":[]}"""
        file.writeText(older)
        val vault = vault()
        vault.load()
        assertEquals(VaultState.FILE_FROM_OLDER_VERSION, vault.state.value)
        assertEquals(AddResult.Failed, vault.add(parsed, "Zaps", "", ""))
        assertEquals(older, file.readText())
        assertTrue(vault.wipe())
        assertFalse(file.exists())
        assertEquals(VaultState.READY, vault.state.value)
        assertTrue(vault.add(parsed, "Zaps", "", "") is AddResult.Saved)
    }

    @Test fun deletesOnlyTheChosenConnection() = scope.runTest {
        val vault = vault()
        vault.load()
        vault.add(parsed, "One", "", "")
        vault.add(parsed, "Two", "", "")
        val one = vault.connections.value.first { it.name == "One" }
        assertTrue(vault.delete(one.id))
        assertFalse(vault.delete("no-such-id"))

        val reloaded = vault()
        reloaded.load()
        assertEquals(listOf("Two"), reloaded.connections.value.map { it.name })
    }

    @Test fun aDamagedFileIsReportedAndLeftAlone() = scope.runTest {
        file = File(folder.root, "vault.json")
        file.writeText("{ this is not the file we wrote")
        val vault = vault()
        vault.load()
        assertEquals(VaultState.FILE_UNREADABLE, vault.state.value)
        assertEquals(AddResult.Failed, vault.add(parsed, "Zaps", "", ""))
        assertEquals("{ this is not the file we wrote", file.readText())
    }

    @Test fun aFileFromANewerVersionIsReportedAndLeftAlone() = scope.runTest {
        file = File(folder.root, "vault.json")
        val newer = """{"version":99,"connections":[],"somethingNew":true}"""
        file.writeText(newer)
        val vault = vault()
        vault.load()
        assertEquals(VaultState.FILE_FROM_NEWER_VERSION, vault.state.value)
        assertFalse(vault.delete("anything"))
        assertEquals(newer, file.readText())
    }

    @Test fun savingLeavesNoTemporaryFileBehind() = scope.runTest {
        val vault = vault()
        vault.load()
        vault.add(parsed, "Zaps", "", "")
        assertEquals(listOf("vault.json"), folder.root.list()!!.toList())
    }

    private val figures = Figures(
        readAtMs = 5,
        walletAlias = "Wallet",
        balance = Reading.SHOWN,
        balanceMsat = 123_456_789,
        budget = Reading.SHOWN,
        budgetUsedMsat = 1_000,
        budgetTotalMsat = 987_654_321,
        budgetPeriod = "monthly",
    )

    @Test fun aCheckIsStoredWithItsFiguresEncrypted() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        val record = HealthRecord(HealthStatus.WORKING, 7, listOf("get_info", "get_balance"), "nip44_v2")
        assertEquals(EditResult.Done, vault.recordCheck(id, record, figures))

        val reopened = vault()
        reopened.load()
        assertEquals(record, reopened.connections.value.single().lastCheck)
        assertEquals(figures, reopened.readFigures(id))
        // The status is public; the figures are not readable in the file.
        val onDisk = file.readText()
        assertTrue(onDisk.contains("WORKING"))
        for (secretFigure in listOf("123456789", "987654321", "monthly", "Wallet\"")) {
            assertFalse(secretFigure, onDisk.contains(secretFigure))
        }
    }

    @Test fun figuresAreUnreadableWhileLocked() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        vault.recordCheck(id, HealthRecord(HealthStatus.WORKING, 7), figures)
        key = null
        assertNull(vault.readFigures(id))
        // And a check that finishes after locking cannot store new figures.
        assertEquals(EditResult.Failed, vault.recordCheck(id, HealthRecord(HealthStatus.WORKING, 8), figures))
    }

    @Test fun aCheckWithoutFiguresKeepsTheLastOnes() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        vault.recordCheck(id, HealthRecord(HealthStatus.WORKING, 7), figures)
        vault.recordCheck(id, HealthRecord(HealthStatus.NO_ANSWER, 9), null)
        assertEquals(HealthStatus.NO_ANSWER, vault.connections.value.single().lastCheck?.status)
        assertEquals(figures, vault.readFigures(id))
    }

    @Test fun figuresMovedToAnotherConnectionCannotBeRead() = scope.runTest {
        val vault = vault()
        vault.load()
        val first = (vault.add(parsed, "One", "", "") as AddResult.Saved).id
        val second = (vault.add(parsed, "Two", "", "") as AddResult.Saved).id
        vault.recordCheck(first, HealthRecord(HealthStatus.WORKING, 7), figures)
        val sealed = vault.connections.value.first { it.id == first }.figures!!
        val tampered = vault.connections.value.map { if (it.id == second) it.copy(figures = sealed) else it }
        ConnectionStore(file).save(VaultFile(connections = tampered))
        val reopened = vault()
        reopened.load()
        assertNull(reopened.readFigures(second))
    }

    @Test fun aCheckReadsTheSecretWithoutRevealingIt() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        val input = vault.openForCheck(id) as CheckInput.Ready
        assertEquals(secret, input.target.secret.reveal())
        assertEquals(listOf("wss://relay.example.com"), input.target.relays)
        key = null
        assertEquals(CheckInput.Locked, vault.openForCheck(id))
    }

    @Test fun aFigureTheWalletDidNotAnswerKeepsItsLastValue() = scope.runTest {
        val vault = vault()
        vault.load()
        val id = (vault.add(parsed, "Zaps", "", "") as AddResult.Saved).id
        vault.recordCheck(id, HealthRecord(HealthStatus.WORKING, 7), figures)
        val quietBudget = figures.copy(readAtMs = 50, balanceMsat = 5_000, budget = Reading.NO_ANSWER, budgetTotalMsat = null)
        vault.recordCheck(id, HealthRecord(HealthStatus.WORKING, 50), quietBudget)
        val kept = vault.readFigures(id)!!
        assertEquals(5_000L, kept.balanceMsat)
        assertEquals(Reading.SHOWN, kept.budget)
        assertEquals(987_654_321L, kept.budgetTotalMsat)
        assertEquals(5L, kept.readAtMs)
    }

    private fun transferItem(connection: String, name: String) =
        com.nwckeys.nwc.TransferItem(com.nwckeys.nwc.SecretText(connection), name, "notes", "Alby Hub", listOf("Damus", "Fountain"))

    @Test fun exportsEveryConnectionWithItsWordsAndOnlyWhileUnlocked() = scope.runTest {
        val vault = vault()
        vault.load()
        vault.add(parsed, "Zaps", "Zapping", "Alby Hub")
        vault.setUsedIn(vault.connections.value.single().id, listOf("Damus"))
        val ready = vault.exportAll() as ExportResult.Ready
        val item = ready.items.single()
        assertEquals(text, item.connection.reveal())
        assertEquals("Zaps", item.name)
        assertEquals(listOf("Damus"), item.usedIn)
        key = null
        assertEquals(ExportResult.Locked, vault.exportAll())
    }

    @Test fun importAddsNewConnectionsAndSkipsOnesAlreadyHere() = scope.runTest {
        val vault = vault()
        vault.load()
        vault.add(parsed, "Zaps", "", "")
        val other = text.replace(secret, "c3".repeat(32))
        val result = vault.addAll(
            listOf(transferItem(text, "Same as saved"), transferItem(other, "New one"), transferItem(other, "New one twice")),
        ) as ImportResult.Done
        assertEquals(1, result.added.size)
        assertEquals(2, result.skipped)
        val saved = vault.connections.value.last()
        assertEquals("New one", saved.name)
        assertEquals(listOf("Damus", "Fountain"), saved.usedIn)
        assertEquals(other, String(cipher.open(saved.sealed, saved.id)))
        // Scanning the same transfer again adds nothing.
        val again = vault.addAll(listOf(transferItem(other, "New one"))) as ImportResult.Done
        assertEquals(0, again.added.size)
        assertEquals(2, vault.connections.value.size)
        // And it survives a restart.
        val reopened = vault()
        reopened.load()
        assertEquals(2, reopened.connections.value.size)
    }

    @Test fun importHoldsNamesToTheUsualLimitsAndRefusesWhileLocked() = scope.runTest {
        val vault = vault()
        vault.load()
        val result = vault.addAll(listOf(transferItem(text, "x".repeat(500)), transferItem(text.replace(secret, "d4".repeat(32)), "  "))) as ImportResult.Done
        assertEquals(2, result.added.size)
        assertEquals(Vault.MAX_NAME, vault.connections.value[0].name.length)
        assertEquals("Imported connection", vault.connections.value[1].name)
        key = null
        assertEquals(ImportResult.Locked, vault.addAll(listOf(transferItem(text.replace(secret, "e5".repeat(32)), "x"))))
        assertEquals(2, vault.connections.value.size)
    }
}

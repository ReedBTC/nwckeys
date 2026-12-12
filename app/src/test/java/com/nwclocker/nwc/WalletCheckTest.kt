package com.nwclocker.nwc

import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcErrorCode
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.NwcMethod
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletCheckTest {
    private val readOnly = setOf(NwcMethod.GET_INFO, NwcMethod.GET_BALANCE, NwcMethod.GET_BUDGET)

    private fun check(
        wallet: FakeWallet,
        relay: FakeRelay = FakeRelay(wallet),
        relays: List<String> = listOf(FakeWallet.RELAY),
    ): CheckOutcome = runBlocking {
        try {
            WalletCheck(relay, nowMs = { 1_000L }, infoWaitMs = 1_000, answerWaitMs = 1_500).run(wallet.connection(relays))
        } finally {
            relay.shutdown()
            // Whatever happens, the wallet is only ever asked read-only questions.
            assertTrue(wallet.asked.toString(), readOnly.containsAll(wallet.asked))
        }
    }

    @Test fun aWorkingConnectionGivesItsBalanceAndBudget() {
        val outcome = check(FakeWallet())
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals("nip44_v2", outcome.record.encryption)
        assertEquals(1_000L, outcome.record.checkedAtMs)
        assertTrue(outcome.record.methods.contains(NwcMethod.GET_BALANCE))
        val figures = outcome.figures!!
        assertEquals(Reading.SHOWN, figures.balance)
        assertEquals(21_000_000L, figures.balanceMsat)
        assertEquals(Reading.SHOWN, figures.budget)
        assertEquals(1_000_000L, figures.budgetUsedMsat)
        assertEquals(100_000_000L, figures.budgetTotalMsat)
        assertEquals("monthly", figures.budgetPeriod)
        assertEquals("Fake wallet", figures.walletAlias)
    }

    @Test fun anEmptyBudgetAnswerMeansNoBudgetIsSet() {
        val figures = check(FakeWallet(budget = null)).figures!!
        assertEquals(Reading.NONE_SET, figures.budget)
        assertNull(figures.budgetTotalMsat)
    }

    @Test fun aBudgetOfZeroIsABudget() {
        val figures = check(FakeWallet(budget = longArrayOf(0, 0))).figures!!
        assertEquals(Reading.SHOWN, figures.budget)
        assertEquals(0L, figures.budgetTotalMsat)
    }

    @Test fun withoutAnInfoEventItFallsBackToNip04() {
        val outcome = check(FakeWallet(publishesInfo = false))
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals("nip04", outcome.record.encryption)
    }

    @Test fun aWalletWithoutNip44IsAskedInNip04() {
        val outcome = check(FakeWallet(encryption = listOf("nip04")))
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals("nip04", outcome.record.encryption)
    }

    @Test fun aRefusedEncryptionIsRetriedOnceInNip04() {
        val outcome = check(FakeWallet(refusesNip44Requests = true))
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals("nip04", outcome.record.encryption)
    }

    @Test fun methodsTheConnectionMayNotUseAreNeverAsked() {
        val wallet = FakeWallet(methods = listOf(NwcMethod.GET_INFO))
        val outcome = check(wallet)
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals(listOf(NwcMethod.GET_INFO), wallet.asked)
        assertEquals(Reading.NOT_PERMITTED, outcome.figures!!.balance)
        assertEquals(Reading.NOT_OFFERED, outcome.figures!!.budget)
    }

    @Test fun aWalletThatRefusesTheBalanceIsStillWorking() {
        val outcome = check(FakeWallet(behaviour = mapOf(NwcMethod.GET_BALANCE to Behaviour.Refuse(NwcErrorCode.RESTRICTED))))
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals(Reading.NOT_PERMITTED, outcome.figures!!.balance)
    }

    @Test fun aSignedUnauthorizedMeansRevoked() {
        val outcome = check(FakeWallet(behaviour = mapOf(NwcMethod.GET_INFO to Behaviour.Refuse(NwcErrorCode.UNAUTHORIZED))))
        assertEquals(HealthStatus.REVOKED, outcome.record.status)
        assertNull(outcome.figures)
    }

    @Test fun aSignedRestrictedMeansAliveButLimited() {
        val outcome = check(FakeWallet(behaviour = mapOf(NwcMethod.GET_INFO to Behaviour.Refuse(NwcErrorCode.RESTRICTED))))
        assertEquals(HealthStatus.LIMITED, outcome.record.status)
    }

    @Test fun silenceIsNoAnswerAndNeverRevoked() {
        val outcome = check(FakeWallet(behaviour = mapOf(NwcMethod.GET_INFO to Behaviour.Silent)))
        assertEquals(HealthStatus.NO_ANSWER, outcome.record.status)
        assertNull(outcome.figures)
    }

    @Test fun anUnreachableRelayIsReportedAsSuch() {
        val wallet = FakeWallet()
        val outcome = check(wallet, FakeRelay(wallet, unreachable = setOf(FakeWallet.RELAY)))
        assertEquals(HealthStatus.RELAY_UNREACHABLE, outcome.record.status)
    }

    @Test fun aForgedAnswerIsIgnored() {
        val wallet = FakeWallet(forgeSigner = true)
        val outcome = check(wallet, FakeRelay(wallet, deliverEverything = true))
        assertEquals(HealthStatus.NO_ANSWER, outcome.record.status)
    }

    @Test fun anAnswerToADifferentRequestIsIgnored() {
        val wallet = FakeWallet(wrongRequest = true)
        val outcome = check(wallet, FakeRelay(wallet, deliverEverything = true))
        assertEquals(HealthStatus.NO_ANSWER, outcome.record.status)
    }

    @Test fun aRelayThatRefusesTheRequestIsNoted() {
        val wallet = FakeWallet()
        val outcome = check(wallet, FakeRelay(wallet, refusesEvents = true))
        assertEquals(HealthStatus.NO_ANSWER, outcome.record.status)
        assertTrue(outcome.record.relayRefused)
    }

    @Test fun anotherRelayIsTriedWhenTheFirstIsSilent() {
        val wallet = FakeWallet()
        val relay = FakeRelay(wallet, deaf = setOf("wss://deaf.test"))
        val outcome = check(wallet, relay, relays = listOf("wss://deaf.test", FakeWallet.RELAY))
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertEquals(listOf("wss://deaf.test", FakeWallet.RELAY), relay.opened)
    }

    @Test fun anUnreachableFirstRelayFallsThroughToTheNext() {
        val wallet = FakeWallet()
        val relay = FakeRelay(wallet, unreachable = setOf("wss://down.test"))
        val outcome = check(wallet, relay, relays = listOf("wss://down.test", FakeWallet.RELAY))
        assertEquals(HealthStatus.WORKING, outcome.record.status)
        assertNotNull(outcome.figures)
        assertFalse(outcome.record.relayRefused)
    }
}

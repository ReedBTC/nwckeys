package com.nwclocker.nwc

import com.vitorpamplona.quartz.nip01Core.core.Event
import com.vitorpamplona.quartz.nip01Core.crypto.KeyPair
import com.vitorpamplona.quartz.nip01Core.crypto.verify
import com.vitorpamplona.quartz.nip01Core.signers.NostrSignerInternal
import com.vitorpamplona.quartz.nip47WalletConnect.events.NwcRequestEvent
import com.vitorpamplona.quartz.nip47WalletConnect.rpc.GetInfoMethod
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class QuartzSmokeTest {
    @Test fun signsAndVerifiesARequest() = runBlocking {
        val client = NostrSignerInternal(KeyPair())
        val wallet = NostrSignerInternal(KeyPair())
        val event = NwcRequestEvent.createRequest(GetInfoMethod.create(), wallet.pubKey, client, useNip44 = true)
        assertTrue(event.verify())
        val back = Event.fromJson(event.toJson())
        assertTrue(back is NwcRequestEvent)
    }
}

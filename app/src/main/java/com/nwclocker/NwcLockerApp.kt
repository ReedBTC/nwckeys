package com.nwclocker

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.nwclocker.core.SafeLog
import com.nwclocker.core.SecretClipboard
import com.nwclocker.lock.LockController
import com.nwclocker.net.RelayDoor
import com.nwclocker.nwc.HealthChecks
import com.nwclocker.nwc.WalletCheck
import com.nwclocker.vault.ConnectionStore
import com.nwclocker.vault.KeyAuth
import com.nwclocker.vault.KeyRing
import com.nwclocker.vault.KeyRingStore
import com.nwclocker.vault.KeystoreCipher
import com.nwclocker.vault.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class NwcLockerApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

/** The app's long-lived parts, created once and wired together by hand. */
class AppGraph(app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // noBackupFilesDir is never included in any Android backup, whatever the manifest says.
    private val dataDir: File = app.noBackupFilesDir

    val keyRing = KeyRing(
        store = KeyRingStore(File(dataDir, "keyring.json")),
        device = KeystoreCipher(KeystoreCipher.DEVICE_ALIAS, KeyAuth.None),
        biometric = KeystoreCipher(
            KeystoreCipher.BIOMETRIC_ALIAS,
            KeyAuth.Biometric(KeystoreCipher.BIOMETRIC_WINDOW_SECONDS),
        ),
        elapsedMs = { SystemClock.elapsedRealtime() },
        note = { event, facts -> SafeLog.event(event, *facts.toTypedArray()) },
    )

    // Locking forgets the vault key and stops every health check in progress.
    val lock = LockController(nowMs = { SystemClock.elapsedRealtime() }, onLocked = { keyRing.lock(); checks.cancelAll() })

    val vault = Vault(
        store = ConnectionStore(File(dataDir, "vault.json")),
        cipher = keyRing.cipher,
        nowMs = { System.currentTimeMillis() },
        note = { event, facts -> SafeLog.event(event, *facts.toTypedArray()) },
    )

    val checks = HealthChecks(
        vault = vault,
        check = WalletCheck(RelayDoor()),
        parent = scope,
        note = { event, facts -> SafeLog.event(event, *facts.toTypedArray()) },
    )

    val clipboard = SecretClipboard(app, Handler(Looper.getMainLooper())) { SafeLog.event(it) }

    init {
        scope.launch {
            keyRing.load()
            vault.load()
        }
    }

    /** Deletes everything: the connections, the key ring, and every hardware key, including Milestone 1's. */
    suspend fun startFresh() {
        lock.lock()
        vault.wipe()
        keyRing.wipe()
        KeystoreCipher(KeystoreCipher.OLD_ALIAS, KeyAuth.None).destroyKey()
        keyRing.load()
        vault.load()
    }
}

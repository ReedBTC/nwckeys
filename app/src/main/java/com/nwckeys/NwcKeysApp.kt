package com.nwckeys

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.nwckeys.core.SafeLog
import com.nwckeys.core.SecretClipboard
import com.nwckeys.lock.LockController
import com.nwckeys.net.RelayDoor
import com.nwckeys.nwc.HealthChecks
import com.nwckeys.nwc.WalletCheck
import com.nwckeys.vault.ConnectionStore
import com.nwckeys.vault.KeyAuth
import com.nwckeys.vault.KeyRing
import com.nwckeys.vault.KeyRingStore
import com.nwckeys.vault.KeystoreCipher
import com.nwckeys.vault.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class NwcKeysApp : Application() {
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
    val lock = LockController(
        nowMs = { SystemClock.elapsedRealtime() },
        graceMs = { keyRing.graceMinutes.value * 60_000L },
        onLocked = { keyRing.lock(); checks.cancelAll() },
    )

    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { lock.expireIfOverdue() }

    /**
     * The app left the screen. Inside the grace period the vault key is kept until the
     * period ends, and a timer locks the app then even if it never comes back. A timer
     * held up while Android has the app frozen is late, never early, and the return to
     * the screen checks again.
     */
    fun appLeft() {
        main.removeCallbacks(expire)
        val left = lock.left()
        if (left > 0) main.postDelayed(expire, left + 50)
    }

    fun appReturned() {
        main.removeCallbacks(expire)
        lock.returned()
    }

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

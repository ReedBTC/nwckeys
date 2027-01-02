package com.nwckeys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Rules about the app's own source that must hold in every build. These read the files
 * under src/main, so breaking a rule fails the build rather than waiting for a review.
 */
class SourceRulesTest {
    private val main = File("src/main").also { check(it.isDirectory) { "run from the app module" } }
    private val sources = main.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.toList()
    private val manifest = File(main, "AndroidManifest.xml").readText()

    private fun offenders(pattern: Regex, except: Set<String> = emptySet()): List<String> =
        sources.filter { it.name !in except }.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (pattern.containsMatchIn(line)) "${file.name}:${index + 1}" else null
            }
        }

    @Test fun thereIsSourceToCheck() {
        assertTrue(sources.size >= 10)
    }

    @Test fun onlyTheSafeLogWritesLogLines() {
        val direct = Regex("""android\.util\.Log|\bLog\.[a-z]+\(|\bprintln\(|\bprint\(|printStackTrace|System\.(out|err)|\bTimber\b""")
        assertEquals(emptyList<String>(), offenders(direct, except = setOf("SafeLog.kt")))
    }

    @Test fun nothingInTheAppCanAskAWalletToMoveMoney() {
        val spending = Regex(
            """pay_?invoice|pay_?keysend|make_?invoice|hold_?invoice|make_?offer|multi_?pay|sign_?message|""" +
                """create_?connection|PayMethod|ReceiveMethod|"pay"|"receive"""",
            RegexOption.IGNORE_CASE,
        )
        assertEquals(emptyList<String>(), offenders(spending))
    }

    @Test fun theNetworkHasOneDoor() {
        // Milestone 3 replaced the no-network rule with this one. Only RelayDoor.kt may open a
        // connection, and it only accepts wss:// relay addresses.
        val networking = Regex("""java\.net\.(Socket|URL\b|HttpURLConnection)|okhttp|WebSocket|javax\.net|HttpClient|newCall\(""")
        assertEquals(emptyList<String>(), offenders(networking, except = setOf("RelayDoor.kt")))
        val door = sources.single { it.name == "RelayDoor.kt" }.readText()
        assertTrue(door.contains("""if (!url.startsWith("wss://")) return null"""))
        assertTrue(door.contains("followRedirects(false)"))
        // No unencrypted traffic, whatever a library might try.
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))
    }

    @Test fun theOnlyPermissionsAreTheFingerprintPromptTheInternetAndTheCamera() {
        val permissions = Regex("""<uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf("android.permission.USE_BIOMETRIC", "android.permission.INTERNET", "android.permission.CAMERA"),
            permissions,
        )
        // A phone without a camera can still install the app.
        assertTrue(manifest.contains("""<uses-feature android:name="android.hardware.camera.any" android:required="false" />"""))
    }

    @Test fun theCameraOnlyReadsQrCodes() {
        // One file runs the camera, and it can only look at frames: nothing in the app can take
        // a photo, record video or save a frame. One file uses the QR library.
        assertEquals(emptyList<String>(), offenders(Regex("""androidx\.camera"""), except = setOf("QrScanner.kt")))
        assertEquals(emptyList<String>(), offenders(Regex("""ImageCapture|VideoCapture|Recorder|takePicture|MediaStore|android\.hardware\.Camera\b|camera2\.CameraDevice""")))
        assertEquals(emptyList<String>(), offenders(Regex("""com\.google\.zxing"""), except = setOf("QrCodes.kt")))
        // A scanned code goes through the same parser as a pasted one.
        val add = sources.single { it.name == "AddScreen.kt" }.readText()
        assertTrue(add.contains("""flow.clearAfterSaving = false
                                flow.read(text)"""))
        // Transfer codes go through the same parser too, one connection at a time.
        val transfer = sources.single { it.name == "Transfer.kt" }.readText()
        assertTrue(transfer.contains("when (val parsed = ConnectionStringParser.parse(w.connection))"))
        // Changing the grace setting always ends the current period.
        val root = sources.single { it.name == "AppRoot.kt" }.readText()
        assertTrue(root.contains("onGraceChanged = graph.lock::graceSettingChanged"))
    }

    @Test fun leavingTheAppDropsWhatIsShownAndTheGracePeriodIsTheOnlySkip() {
        // Whatever the grace period, a revealed secret, a QR code and the camera go the moment
        // the app leaves the screen.
        val detail = sources.single { it.name == "DetailScreen.kt" }.readText()
        assertTrue(detail.contains("""val remove = onLeave {
            revealed = null
            qr = null
        }"""))
        val add = sources.single { it.name == "AddScreen.kt" }.readText()
        assertTrue(add.contains("lock.onLeave { flow.scanning = false }"))
        // The QR dialog is its own window, above the focus cover, so it blanks itself.
        val qr = sources.single { it.name == "QrDialog.kt" }.readText()
        assertTrue(qr.contains("if (focused) QrImage("))
        // The only way past the fresh check is the grace period, and only ReAuth decides it.
        // Moving every connection to another phone always asks, grace period or not, and its
        // codes go when the app leaves the screen.
        val move = sources.single { it.name == "TransferScreen.kt" }.readText()
        assertTrue(move.contains("reAuth.requireFresh("))
        assertFalse(move.contains("reAuth.require("))
        assertTrue(move.contains("""val remove = onLeave {
            codes = null
        }"""))
        assertEquals(emptyList<String>(), offenders(Regex("""exportAll\("""), except = setOf("Vault.kt", "TransferScreen.kt")))
        val reAuth = sources.single { it.name == "ReAuth.kt" }.readText()
        assertTrue(reAuth.contains("if (lock.withinGrace())"))
        assertEquals(emptyList<String>(), offenders(Regex("""withinGrace\(\)"""), except = setOf("ReAuth.kt", "LockController.kt")))
        // The activity hands leaving to the lock controller rather than deciding itself.
        val activity = sources.single { it.name == "MainActivity.kt" }.readText()
        assertTrue(activity.contains("graph.appLeft()"))
        assertTrue(activity.contains("graph.appReturned()"))
    }

    @Test fun theWalletIsOnlyEverAskedTheThreeReadOnlyQuestions() {
        // One door to the wallet: the only requests the app can build are get_info, get_balance
        // and get_budget, and nothing but WalletCheck builds a request at all.
        val built = Regex("""\b([A-Z][A-Za-z]*Method)\.create\(""")
        val kinds = sources.flatMap { file -> built.findAll(file.readText()).map { it.groupValues[1] }.toList() }.toSet()
        assertEquals(setOf("GetInfoMethod", "GetBalanceMethod", "GetBudgetMethod"), kinds)
        assertEquals(emptyList<String>(), offenders(Regex("""createRequest"""), except = setOf("WalletCheck.kt")))
        assertEquals(emptyList<String>(), offenders(Regex("""Nip47Client|buildRequest|Nip47Server""")))
    }

    @Test fun backupsAndDeviceTransferAreOff() {
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:fullBackupContent="false""""))
        assertTrue(manifest.contains("""android:dataExtractionRules="@xml/data_extraction_rules""""))
        val rules = File(main, "res/xml/data_extraction_rules.xml").readText()
        assertFalse(rules.contains("<include"))
        for (section in listOf("cloud-backup", "device-transfer")) {
            val body = rules.substringAfter("<$section>").substringBefore("</$section>")
            for (domain in listOf("root", "file", "database", "sharedpref", "external")) {
                assertTrue("$section must exclude $domain", body.contains("""<exclude domain="$domain""""))
            }
        }
    }

    @Test fun onlyTheLauncherScreenIsOpenToOtherApps() {
        assertEquals(1, Regex("""android:exported="true"""").findAll(manifest).count())
        for (component in listOf("<service", "<receiver", "<provider", "<activity-alias")) {
            assertFalse(manifest.contains(component))
        }
        // No way for another app or a link to hand the app a connection string.
        assertFalse(manifest.contains("android.intent.action.VIEW"))
        assertFalse(manifest.contains("<data "))
    }

    @Test fun onlyTheVaultTouchesCryptography() {
        // One door to the crypto: the two hardware-backed ciphers, the session cipher and the
        // key ring. Nothing elsewhere derives, wraps or holds a key.
        val crypto = Regex("""javax\.crypto|java\.security\.(SecureRandom|KeyStore)|PBKDF2|AES/GCM|KeyGenParameterSpec""")
        assertEquals(
            emptyList<String>(),
            offenders(crypto, except = setOf("KeystoreCipher.kt", "SessionCipher.kt", "KeyRing.kt")),
        )
    }

    @Test fun thePinNeverPassesThroughAKeyboardOrALogLine() {
        // The PIN is typed on the app's own pad, never into a text field a keyboard app can see.
        val pinScreens = sources.filter { it.name in setOf("PinPad.kt", "LockScreen.kt", "SetupScreen.kt", "ReAuth.kt") }
        assertEquals(4, pinScreens.size)
        for (file in pinScreens) {
            assertFalse("${file.name} must not use a text field", file.readText().contains("TextField"))
        }
        // No log line or note is ever given a PIN, a key or a secret as a fact.
        val logged = Regex("""(note|event)\(.*\b(pin|key|secret|digits|plain)\b\s*(to|,)""", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), offenders(logged))
    }

    @Test fun thePasteFieldIsAPasswordField() {
        val add = sources.single { it.name == "AddScreen.kt" }.readText()
        assertTrue(add.contains("PasswordVisualTransformation()"))
        assertTrue(add.contains("KeyboardType.Password"))
        assertTrue(add.contains("autoCorrectEnabled = false"))
    }

    @Test fun theRevealedSecretCannotBeCopiedByLongPress() {
        // A selectable secret could be copied through Android's own menu, with no sensitive
        // flag and no timed clear. Only public fields may sit inside a SelectionContainer.
        val detail = sources.single { it.name == "DetailScreen.kt" }.readText()
        val revealBlock = detail.substringAfter("val shown = revealed").substringBefore("Row(")
        assertFalse(revealBlock.contains("SelectionContainer"))
    }

    @Test fun onlyTheSecretClipboardPutsASecretOnTheClipboard() {
        assertEquals(emptyList<String>(), offenders(Regex("""setPrimaryClip\("""), except = setOf("SecretClipboard.kt")))
        val clipboard = sources.single { it.name == "SecretClipboard.kt" }.readText()
        assertTrue(clipboard.contains("EXTRA_IS_SENSITIVE"))
        assertTrue(clipboard.contains("clearPrimaryClip()"))
    }

    @Test fun lockingForgetsTheVaultKeyAndThePhonesOwnPinIsNeverAccepted() {
        val app = sources.single { it.name == "NwcKeysApp.kt" }.readText()
        assertTrue(app.contains("onLocked = { keyRing.lock(); checks.cancelAll() }"))
        assertEquals(emptyList<String>(), offenders(Regex("""DEVICE_CREDENTIAL""")))
    }

    @Test fun screenshotsAreBlockedForTheWholeWindow() {
        val activity = sources.single { it.name == "MainActivity.kt" }.readText()
        assertTrue(activity.contains("FLAG_SECURE"))
        // The recent-apps view shows the live screen before the app pauses; the cover hides it.
        assertTrue(activity.contains("covered = !hasFocus"))
    }

    @Test fun theVaultFileLivesWhereBackupsNeverLook() {
        val app = sources.single { it.name == "NwcKeysApp.kt" }.readText()
        assertTrue(app.contains("noBackupFilesDir"))
        assertEquals(emptyList<String>(), offenders(Regex("""getSharedPreferences|\bfilesDir\b|externalCacheDir|getExternalFilesDir""")))
    }
}

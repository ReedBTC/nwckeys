# NWC Keys — Dependencies

This file is the record: every library in the app, its exact pinned version,
and why it is there. Nothing is added without a line here. Updated for 1.1,
2026-12-30: **two libraries were added, ZXing and CameraX**, for QR codes
(decision 20 in `PLAN.md`); "What ZXing and CameraX bring" below says what came
with them. Before that, updated at
Milestone 3, 2026-12-12: **two libraries were added, Quartz and OkHttp**, for
the health checks; the table below and "What Quartz and OkHttp bring" say what
came with them. At Milestone 2 (2026-10-11) no library was added. The PIN stretching
(PBKDF2-HMAC-SHA256) and the AES-GCM that wraps the vault key come from
Android's own cryptography provider, the same place the hardware key store is
driven from. The two icons the screens need (back, close) are drawn in the app
rather than pulled from Google's icon library, which no longer arrives with
Compose Material 3 by itself.

## Libraries that ship inside the app

**As of 1.1 the app declares nine libraries.** These are the versions in
the build.

| Library | Version | Who maintains it | Why it is needed |
|---|---|---|---|
| Kotlin standard library | 2.4.20 | JetBrains | The language the app is written in |
| Kotlin coroutines | 1.11.0 | JetBrains | Doing storage and (later) network work without freezing the screen |
| Kotlin serialization (JSON) | 1.11.0 | JetBrains | Reading and writing the stored inventory file |
| Jetpack Compose: UI and Material 3 | BOM 2026.09.00 | Google | The screens |
| Activity Compose | 1.13.0 | Google | Connects the screens to the app window |
| Quartz (`quartz-android`) | 2.15.1 | Vitor Pamplona and the Amethyst contributors | All Nostr and wallet-connect work: keys, Schnorr signatures, NIP-44 and NIP-04 encryption, Nostr messages, NWC requests and replies. Decision 12 in `PLAN.md` |
| ZXing core (`com.google.zxing:core`) | 3.6.0 | The ZXing project (open source, started at Google) | Drawing a connection as a QR code and reading one from a camera frame. Plain Java, no network, no Android parts. Used only in `QrCodes.kt` |
| CameraX (`camera-camera2`, `camera-lifecycle`) | 1.7.0 | Google | Running the camera for scanning: the picture on screen and one frame at a time for ZXing. Used only in `QrScanner.kt`; nothing can take a photo or record (enforced by `SourceRulesTest`) |
| OkHttp | 5.5.1 | Block (Square) | The websocket to a relay. Quartz already depends on it; it is declared directly because `RelayDoor.kt`, the app's one door to the network, uses it, so its version is pinned here rather than left to Quartz |

No library is used for encryption at rest or for the unlock prompt. Both are
parts of Android itself (Android Keystore and the system biometric prompt).

**What those five bring with them.** Asking for Compose pulls in 66 separate
pieces in total: about 55 small AndroidX modules from Google (Compose's own
parts, lifecycle, core, window and similar), the JetBrains libraries above, and
three tiny annotation-only libraries (JetBrains annotations, JSpecify, and an
empty Guava placeholder). Everything is published by Google or JetBrains. The
full list can be printed with
`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`.

Planned in the Milestone 0 draft and then **not needed**:

| Library | Why it was dropped |
|---|---|
| AndroidX Biometric | It exists to smooth over Android versions older than 11. With Android 11 as the minimum, the phone's own prompt does everything directly |
| DataStore | The inventory is one small file. Writing a temporary file and swapping it in gives the same crash safety with no library |
| Core KTX, Lifecycle (declared directly) | Not used directly; they still arrive as part of Compose |

**What Quartz and OkHttp bring.** The total went from 66 pieces to 120. The new
ones that are not from Google or JetBrains:

| Piece | Version | From | What it does here |
|---|---|---|---|
| `crypto`, `crypto-android` | 2.1.0 | Vitor Pamplona | NIP-44's ChaCha20 and HMAC, and NIP-04's AES, in plain Kotlin. **The youngest piece in the app**: started 2026-10-20, most commits written with an AI assistant. It passes the published Wycheproof and NIST test vectors, and the official NIP-44 vectors pass against it in this project's own tests (`Nip44VectorsTest`) |
| `secp256k1-kmp` and its `jni-android` part | 0.24.0 | ACINQ | Schnorr signatures and key agreement, a wrapper around Bitcoin Core's libsecp256k1. The same library ACINQ's Phoenix wallet uses |
| `kmp-negentropy` | v1.2.1 | Vitor Pamplona | A relay sync protocol Quartz supports. NWC Keys never calls it; it is shipped only because Quartz declares it |
| `okhttp-android`, `okhttp-coroutines`, `okio` | 5.5.1, 5.5.1, 3.18.1 | Block (Square) | Parts of OkHttp |

Plus JetBrains' immutable collections and CBOR serialization, which Quartz uses.
The release build's code shrinker removes code the app never calls; the whole
installed app is 2.5 MB.

**Merged-manifest check.** The final Android manifest, after every library has
added its own entries, asks for two system permissions, the fingerprint prompt
and the internet, plus one that AndroidX declares for the app itself
(`DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, signature-only, present since
Milestone 1), which lets no other app in. The only other addition compared with Milestone 2 is a
start-up hook from OkHttp that runs inside the app and is not reachable by
other apps.

**What ZXing and CameraX bring.** The total went from 120 pieces to 140. ZXing
brings nothing else. CameraX's 19 are all from Google or JetBrains: CameraX's
own parts (`camera-core`, `camera-camera2-pipe`, `camera-common`,
`featurecombinationquery`), AndroidX helpers (`concurrent-futures-ktx`,
`core-backported-fixes`, `exifinterface`, `lifecycle-livedata` and its core,
`tracing`), Google's Dagger (wiring inside CameraX), JetBrains' atomicfu, and
annotation-only pieces (`auto-value-annotations`, `javax.inject`,
`jakarta.inject-api`). CameraX's ready-made viewfinder (`camera-view`) was
tried and dropped: it adds 23 more, including CameraX's video recording, a
media muxer, AppCompat and Guava, none of which a scan-only app should carry.
The screen shows the camera through a plain Android SurfaceView instead. The
release APK went from 12.95 MB to 14.7 MB. In the merged manifest, CameraX adds
one service of its own (`MetadataHolderService`, not exported, so no other app
can reach it), and the app now asks for a third permission, the camera.

## Checksums for every dependency

Since Milestone 5 (2026-12-12), `gradle/verification-metadata.xml` records the
SHA-256 of all 444 libraries and build tools the build uses (411 at 1.0; regenerated on purpose for 1.1). Gradle refuses to
build if a download does not match; tested by corrupting Quartz's entry, which
stopped the build with "This can indicate that a dependency has been
compromised". Changing any version therefore needs the file regenerated, on
purpose, in the same change.

**Re-checked 2026-12-12.** Quartz 2.15.1 and OkHttp 5.5.1 are the newest
releases. secp256k1-kmp has 0.25.0 and 0.26.0 (build changes, an updated
upstream snapshot, and a new function the app does not use) and crypto-kmp has
2.1.1 and 2.1.2 (publishing changes only). Neither fixes a security problem, so
the versions tested together are kept.

## Used only to build and test, never shipped in the app

| Tool | Version | Why |
|---|---|---|
| Java (Eclipse Temurin JDK) | 21.0.12.1+1 | Runs the build |
| Gradle (via the checksum-verified wrapper) | 9.8.0 | The build system |
| Android Gradle Plugin | 9.4.1 | Builds Android apps |
| Kotlin compiler, with the Compose and serialization plugins | 2.4.20 | Compiles the app |
| Android command-line tools | 23.0 | Installs and manages the SDK pieces below |
| Android platform tools (`adb`) | 37.0.1 | Talks to the emulator and the test phone |
| Android SDK platform, build tools | 37.0 r2, 36.0.0 | The Android libraries the app is built against, and the packaging tools |
| Android emulator, with the Android 16 (API 36) Google APIs image r7 | 37.2.12 | Running the app and the encryption tests on the build box |
| JUnit | 4.13.2 | The automated tests |
| Kotlin coroutines test | 1.11.0 | Testing code that works in the background |
| secp256k1-kmp, JVM part (`secp256k1-kmp-jni-jvm`) | 0.24.0 | Lets Quartz's signing run in the tests on the build box rather than a phone |
| The official NIP-44 test vectors (`nip44.vectors.json`, from paulmillr/nip44) | SHA-256 `269ed0f6…ce25040` | The test checks the file's hash against the one published in the NIP-44 spec, then runs every vector through Quartz |
| AndroidX Test runner, JUnit extension | 1.7.0, 1.3.0 | Running tests on a phone or emulator |
| zsp, Zapstore's publishing tool (`zsp-2.2.0-linux-amd64` from github.com/zapstore/zsp) | 2.2.0, SHA-256 `b5bb71a9…bac7bb8` | Checks the APK and publishes the Zapstore listing. Installed in `~/.local/bin`, checked against the digest GitHub lists for the release file. Reed runs the publishing himself; it never ships in the app |

The Milestone 3 plan listed OkHttp's MockWebServer as the fake relay in the
tests. It was not needed: the fake relay is a few dozen lines in the tests
themselves (`FakeRelay.kt`), and the fake wallet is Quartz's own wallet-side
code, so the tests exercise the same message format a real wallet produces.

## Considered and not used

| Library | Why not |
|---|---|
| nostr-sdk (`org.nostrdevkit`, formerly rust-nostr) 0.45.1 | The fallback if Quartz fails its checks. Self-described alpha; its wallet-connect helper has no `get_budget`; compiled Rust with its own networking. Full reasoning in `PLAN.md` |
| Jetpack Security (`security-crypto`) | Deprecated by Google in 2025 in favour of using Android Keystore directly |
| Tink | A good library, but with the hardware key store doing the encryption there is nothing left for it to do |
| Room (database) | A few dozen records do not need a database |
| A navigation library, a dependency-injection framework | Six screens do not need them |
| Any analytics, crash reporting or ads library | Ruled out by the project's requirements |
| A QR / camera library | Out of scope for the first version |
| Compose Material icons | Would add a library for two icons; they are drawn in `AppIcons.kt` instead |
| A password-hashing library (Argon2, BouncyCastle) | PBKDF2 is built into Android; the round count is measured on each phone to take about 0.4 s |

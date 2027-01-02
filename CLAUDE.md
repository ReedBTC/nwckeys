# NWC Keys — Claude Code Notes

An Android app that stores, organizes and health-checks **Nostr Wallet Connect
(NIP-47) connection strings** from any wallet, in one encrypted place on the
phone. It is an inventory and health tool, not a wallet. It was called NWC Ring,
then on 2026-12-12 briefly Umber and NWC Locker (decisions 11 and 16), and
settled on **NWC Keys** the same day (decision 17 in `PLAN.md`; domain
nwckeys.com). The repo is ReedBTC/nwckeys, but the folder on this box is still
`~/nwcring`. The release key is in `~/.config/nwckeys/` (decision 18).

**1.2.0 (move to another phone by QR codes; decision 22) is on branch
`transfer-1.2`, built 2027-01-02, awaiting Reed's two-phone test. 1.1.0 is
commit `0577e92` on main; its APK is in `~/nwckeys-builds/`.**
**1.1.0 (QR codes both ways, grace period, a check on save; decisions 19 to 21) built
2026-12-30, awaiting Reed's test on the Pixel and his say-so to release.**
**Status: 1.0.0 released on 2026-12-14**, on GitHub
(github.com/ReedBTC/nwckeys/releases/tag/v1.0.0) and Zapstore
(zapstore.dev/apps/com.nwckeys, listed under Reed's npub with the C1 proof that
the signing key is his). Reed published both himself; Zapstore now picks up
each new GitHub release automatically. A new release therefore means: bump
`versionCode`/`versionName`, add a CHANGELOG section, build, and give Reed a
draft GitHub release to publish. Milestone 4 (rotation helper) was skipped
(decision 15) and is the obvious candidate for a later version.
Decisions are in the table at the top of `PLAN.md`. The package name is
`com.nwckeys`.

**No real connection string ever goes into a chat, a test, a fixture or this
box.** Wallet tests here run against a fake wallet and fake relay; real
connections exist only in the app on Reed's phone.

The idea the app exists for: one connection per *purpose* ("Nostr zaps",
"Podcasting"), pasted into every app that serves that purpose, each with its own
wallet-side budget. That leaves two problems, and they are the product:
**inventory** (which secrets exist, with what permissions and budgets) and
**rotation** (revoking a shared secret means re-pasting a new one everywhere it
was used, and remembering where that was).

## Working with Reed

- **Reed owns the project and does not review code.** He knows Bitcoin,
  Lightning and Nostr well at the user and protocol level. Every explanation,
  decision record and test result must stand on its own in plain English.
  Explain the tradeoff, not the protocol basics.
- **Plan first, per milestone.** Propose the plan in plain English and wait for
  his approval before writing that milestone's code.
- **He discounts praise and trusts pushback.** If a plan, a requirement or this
  file is wrong or out of date, say so directly.
- **Commit and push freely.** Reed lifted ask-before-push for this repo on
  2026-10-05 ("for now"); nothing deploys from it. Publishing a release is a
  different thing and still needs his say-so.
- **End a turn by naming whose move it is.** Commands for him are one per block,
  on a single line, with what each should print.
- **Open decisions are his.** Raise them when they become relevant, never decide
  silently. Settled ones are recorded in `PLAN.md`. Still open: the
  distribution channel after GitHub Releases, and the later-phase features.

## Hard lines

If one of these turns out to be infeasible, stop and explain before working
around it.

- **The app never calls a method that moves or requests money**: `pay_invoice`,
  `pay_keysend`, `make_invoice`, `pay`, `receive`, hold invoices, offers. Read
  only: the info event, `get_info`, `get_balance`, and `get_budget` where a
  wallet offers it.
- **No hand-rolled cryptography.** Established, maintained libraries for
  secp256k1, Schnorr, NIP-44 and NIP-04.
- **Secrets at rest** are encrypted under a key held in Android Keystore
  (hardware-backed where available). Non-secret metadata may live in normal app
  storage.
- **Unlock** by the app's own PIN (decision 9, 2026-10-08) or a fingerprint
  shortcut; the phone's PIN or pattern is never accepted. Again before revealing,
  copying or showing a secret as a QR code, and that check re-opens a locked
  copy of the vault key. Moving every connection to another phone (decision
  22) asks every time, grace period or not. **Grace period** (decision 19, 2026-12-30): for the
  minutes set in Settings (Off, 1, 5 default, 15) after a check passes, that
  check is skipped and leaving the app does not lock it; only `ReAuth` and
  `LockController` decide this. Whatever is shown is dropped the moment the app
  leaves the screen, in every case. When the period ends, or with it Off: lock
  on backgrounding and after 60 s idle. Locking wipes the key.
- **Secrets are hidden by default**, shown only after an explicit tap plus
  re-authentication. `FLAG_SECURE` on every screen that can show one.
- **Clipboard**: copied secrets are flagged sensitive (Android 13+) and cleared
  after a short delay.
- **Backups**: app data is excluded from cloud backup and device-to-device
  transfer.
- **Logging**: never a secret, a full connection string or a decrypted payload.
  A test or lint check enforces it.
- **Network**: websocket connections to the relays named in the user's own
  connection strings, and nothing else. No accounts, sync, servers, analytics,
  crash reporting or ads.
- **Dependencies**: few, pinned, and every one listed in `DEPENDENCIES.md` with
  its version and the reason it is there.

## Scope

In the MVP: app lock; add by pasting a connection string (parse, validate,
reject malformed input with a clear message); per-connection name, purpose,
wallet label, relays, wallet pubkey, encrypted secret, "used in" labels, date
added, last health result; list and detail screens; wallet queries; health check
per connection and "check all"; copy-out with the protections above; the
rotation helper; delete.

QR codes both ways were added in 1.1 (decision 20): the camera permission is
the app's only runtime permission, the camera lives in `QrScanner.kt` only and
never takes a photo or video, ZXing in `QrCodes.kt` only.

Moving to another phone was added in 1.2 (decision 22): QR codes of every
connection, unencrypted, behind `ReAuth.requireFresh` (never the grace
period); `Transfer.kt` is the format. Reed ruled out a backup file.

Not in the MVP unless Reed asks: wallet auto-identification, deep
links to wallet pages, a backup file.

Milestones: **M0** the three planning docs → **M1** skeleton, app lock,
encrypted storage, add/list/delete with parsing → **M2** detail screen, labels,
"used in", copy-out protections → **M3** NWC queries and health checks → ~~**M4**
rotation helper~~ (skipped, decision 15) → **M5** hardening and first release. After each one Reed gets a plain-English
summary (what works, what changed, what deviated from the plan) and step-by-step
install instructions that assume he has never sideloaded an APK. A leak-hunting
review goes into `SECURITY_REVIEW.md` at M5, and ideally after M2.

## Layout and the three chokepoints

`app/src/main/java/com/nwckeys/`: `nwc/` the connection string parser (pure
Kotlin) and the health checks (`WalletCheck`, `HealthChecks`), `net/RelayDoor.kt`
the only file that opens a network connection, `vault/` storage, the key ring and the three ciphers, `lock/` the lock
state and the fingerprint prompt, `ui/` the Compose screens, `core/` the log and
the clipboard.

The vault key: `KeyRing` holds it in memory while unlocked and on disk in two
locked copies (PIN-stretched then device-key-wrapped; fingerprint-key-wrapped).
`SessionCipher` encrypts connections under it. `KeystoreCipher(alias, KeyAuth)`
is the hardware wrapper for both copies. PBKDF2 rounds are calibrated per phone
at set-up (`KeyRing.calibrateIterations`) and stored in `keyring.json`.

`SourceRulesTest` (a unit test that reads `src/main`) is the enforcement. It
fails the build if: anything but `SafeLog.kt` writes a log line; a payment or
invoice method name appears anywhere, comments included; the manifest gains a
permission, an exported component or a link handler; backups are switched on;
crypto appears outside the three cipher files; a PIN screen uses a text field;
the paste field stops being a password field; the manifest asks for any
permission beyond the fingerprint prompt, the internet and the camera; the
camera or ZXing appears outside their one file, or anything could take a photo
or video; a screen stops dropping what it shows on leaving; the move to
another phone stops asking fresh; anything but `SecretClipboard.kt`
writes the clipboard; the revealed secret becomes selectable; the phone's
device credential is ever allowed as an authenticator.
**When Milestone 3 adds networking, replace its no-network rule with the
one-door rule in the same change, never just delete it.**

- `SecretText` wraps anything that must not print. Parser errors are an enum and
  carry none of the input.
- The fingerprint key works for 10 seconds after a fingerprint
  (`KeystoreCipher.BIOMETRIC_WINDOW_SECONDS`): the prompt comes first, then the
  key ring call, and `BiometricResult.NeedsFingerprint` means prompt again once.
  The device key needs no authentication. The PIN path needs no window at all.
- `ReAuth` is the one place that runs the fresh check before reveal or copy.
- The app locks in `onPause`, not `onStop`: `onStop` lags by seconds. The system
  prompt does not pause the activity; `Authenticator.inProgress` covers the case
  where it might.

## Build and test

```
export JAVA_HOME=$(ls -d ~/.jdks/jdk-21* | head -1) ANDROID_HOME=~/android-sdk
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

- The release key and its password are in `~/.config/nwckeys/` (never in the
  repo, never printed). Without them a release build is unsigned.
- **Only release builds go on Reed's phone.** Debug builds allow screenshots and
  `run-as`, and install beside the real app as `com.nwckeys.debug`.
- **Two devices are usually attached** (the Pixel and the emulator): every adb
  call needs `-s emulator-5554` or `-s 26201JEGR08803`. Never install a debug or
  test APK on the Pixel. Another project's emulator (`onlyboosts-api36`) is
  sometimes running too and serials are handed out first come, first served:
  boot this one with `-avd nwcring-api36` and check `adb -s <serial> emu avd
  name` before trusting `emulator-5554` (on 2026-12-13 the OnlyBoosts session
  reached this AVD by mistake; it was cleaned up).
- The emulator AVD has PIN 1234 and one enrolled fingerprint (`adb -s
  emulator-5554 emu finger touch 1` touches the sensor). After a boot, unlock it
  once (wake, menu, type 1234, enter) or apps refuse to start ("not encryption
  aware"). The fingerprint device test needs `-e fingerprintEnrolled true` and
  no fingerprint touched in the previous 10 seconds.
- `tools/ui.sh` drives the emulator's screens by text (`uiautomator dump` plus
  `input tap`): `dump`, `tap "Text"`, `pin 123456`, `shot name`. Text with `&`
  must be single-quoted for the device shell, and spaces typed with `input
  text` are `%s`.
- `LiveFakeWalletRunner` is not a test either: with `NWCKEYS_FAKE_WALLET_RELAY`
  (a `wss://` relay) and `NWCKEYS_FAKE_WALLET_OUT` (a scratch file) set, it runs a
  fake wallet with a throwaway key on that relay and writes a made-up
  connection string for it. Seed that onto the emulator's clipboard to test a
  check end to end. It pauses 1.5 s before each reply because public relays
  throttle fast publishers; on 2026-12-12 nos.lol worked and relay.damus.io
  rate-limited, then refused this box. `NWCKEYS_FAKE_WALLET_PROFILES` runs
  several at once (`balance:used:total:alias;...`); that is how the
  screenshots in `docs/screenshots/` were made on 2026-12-13.
- `SeedClipboardTest` is not a test: it puts made-up text on the emulator's
  clipboard so the add screen can be driven by hand.
- Stop the emulator and run `./gradlew --stop` when finished.

## Protocol facts, checked against the specs on 2026-10-04 and again on 2026-12-12

The NIP-47 core has not changed since 2026-08-01. The extensions repo has.

- **NIP-47 was cut down to a core on 2026-08-01** (nips #2419). The core is
  three event kinds (info 13194, request 23194, response 23195) and five
  commands: `pay_invoice`, `make_invoice`, `lookup_invoice`, `get_balance`,
  `get_info`. Everything else is a numbered extension in
  `github.com/nostr-wallet-connect/nwc` (02 notifications, 03 hold invoices,
  04 keysend, 05 transaction history, 06 metadata, 07 deep links, 08
  client-initiated connections, 09 payment lookup, 12 BOLT12, 321 BIP-321).
- **`get_budget` is extension NWC-13, merged 2026-10-20** (nwc PR #7), still
  marked `draft` `optional`. A wallet that supports it lists it in the info
  event and in `get_info`'s `methods`, and should list `13` in `extensions`.
  An empty `result` means no budget is configured, which is different from a
  budget of zero. Amounts are millisatoshis. `NOT_IMPLEMENTED` and
  `RESTRICTED` are normal answers. "This wallet doesn't report a budget" is a
  normal state in the UI, not an error.
- **A client-side revoke is proposed, not merged:** `logout` (nwc PR #13,
  opened 2026-11-04, "NWC-XX"). The client asks the wallet to revoke the
  connection that signs the request. It is not read-only, so it is outside the
  hard lines until Reed decides otherwise (a Milestone 4 question).
- **Encryption** is negotiated from the info event's `encryption` tag
  (`nip44_v2 nip04`, space-separated). No tag means NIP-04 only. The request
  carries its own `encryption` tag. Prefer NIP-44.
- **The URI**: `nostr+walletconnect://<wallet pubkey>?relay=…&secret=<64 hex>`;
  `relay` may repeat and is percent-encoded; `lud16` is optional.
- **What a health check can and cannot prove.** Any signed response from the
  wallet, an error included, proves the secret is still recognised:
  `RESTRICTED` means alive but not permitted to do that. `UNAUTHORIZED` ("this
  public key has no wallet connected") is the spec's answer for a dead secret.
  **Silence proves nothing**: a revoked secret and an offline wallet can look
  the same from the outside. Never report silence as "revoked".
- **No client-side revoke exists in any merged spec** (see `logout` above), and
  nothing in the protocol says which apps hold a secret. Revocation happens in
  the wallet; "used in" is a list the user keeps.

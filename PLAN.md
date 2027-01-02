# NWC Keys — Plan

**Milestones 1 to 3 are done and tried on Reed's Pixel 6a (the last on
2026-12-12). Milestone 4 is skipped for the first release (decision 15);
Milestone 5, hardening and the first public release, is next.** Versions and library facts below were looked up on 2026-10-04.

## Decisions

Settled by Reed on 2026-10-05.

| # | Decision | Outcome |
|---|---|---|
| 1 | Which Nostr library | **Quartz**, pinned to one release. See "The Nostr library" below |
| 2 | Oldest Android version supported | **Android 11.** Reed's phones are a Pixel 6a (the test phone) and a Pixel 8 (daily), both far newer |
| 3 | Package name | **`com.nwcring.app`**, named for the project rather than for Reed. Replaced by decision 11. Background below |
| 4 | License | **MIT** |
| 5 | Backup | **No backup of secrets.** An export of the inventory only (names, wallets, "used in", no secrets) comes later |
| 6 | How test builds reach the phone | **Installed straight onto the Pixel 6a over USB from this box.** GitHub Releases from Milestone 5, which is how the Pixel 8 and everyone else gets it |
| 7 | The signing key | Created on this box at Milestone 1, stored outside the repo. Reed keeps an offline copy and its password; exact steps come with the key. The key itself was replaced by decision 18 |
| 8 | Emulator and test phone | **Both.** The emulator runs the automated tests unattended. The Pixel 6a is the real thing: a real secure chip and a real fingerprint sensor |
| 9 | How the app unlocks | **NWC Keys gets its own PIN, set on first open**, with fingerprint as a shortcut. Decided 2026-10-08 after trying Milestone 1 on the phone: using the phone's own unlock as the app's unlock is not what wallet-type apps do, and whoever has the phone PIN should not automatically have this app too. Design in Milestone 2 below |
| 10 | How a connection string gets in | **A paste-into text field as well as the paste button.** Decided 2026-10-08. The field is treated like a password field so the keyboard does not learn from it. Goes into Milestone 2 |
| 11 | Name and package | Replaced by decision 16. **The app is renamed Umber, package `app.umberapp`.** Decided 2026-12-12. Reed found "NWC Ring" a poor name. Umber is an earth pigment; it rhymes with Amber, the Nostr signer, and is one of the two ram gods of Fillory in Lev Grossman's *The Magicians*. The domain is `umberapp.app`, and the package is that domain written backwards. The icon keeps its shield with a raw-umber outline (#9C7B52). Changing the package makes the renamed app a new install on any phone; nothing was published, so nothing else is lost |
| 12 | Which Quartz release | **2.15.1** (2026-11-04), the newest, in place of 1.16.0. Decided 2026-12-12 on my recommendation; reasoning in "Milestone 3: the plan" |
| 13 | Balance and budget figures | **Stored, encrypted under the vault key** with the connection, so the last known figures show after unlocking without a fresh check. Decided 2026-12-12: Reed wants to see them, and has never known what they are |
| 14 | A "most likely disconnected" hint when a wallet goes silent | **Not built.** Decided 2026-12-12 after the Alby Hub revoke test showed silence, not `UNAUTHORIZED`. Reed: people will read "No answer" on a connection they deleted correctly; the hint adds little |
| 15 | Milestone 4, the rotation helper | **Skipped for the first release.** Decided 2026-12-12. Reed: a nice-to-have, not a need; NWC Keys is infrastructure and should ship. The `logout` question goes with it. Can return as a later feature |
| 16 | Name and package, again | Replaced by decision 17. **The app is renamed NWC Locker, package `com.nwclocker`**, replacing decision 11 before anything was published. Decided 2026-12-12. Reed went off Umber; he wanted a name that says what the app does (a place that holds keys) without "vault", which sounds hard to get into. The domain is `nwclocker.com`, written **NWCLocker.com** in public so it does not read as "NW Clocker". The shield icon with the raw-umber outline stays. This is the last free rename: the package is fixed from the first public release |
| 17 | Name and package, final | **The app is NWC Keys, package `com.nwckeys`**, replacing decision 16 before anything was published. Decided 2026-12-12. Reed worried "NWC Locker" could read as something that locks your connections (Android has a whole category of "app lockers"). The secret in a connection string really is a key (a Nostr private key made for that one connection), so the name is literally accurate. Known catch: in Nostr "keys" often means your nsec, so the description must say these are wallet-connection keys. Domain `nwckeys.com`. Icon unchanged. The package is fixed from the first public release |
| 18 | The signing key, replaced | **A new release key, `CN=Reed`, used for NWC Keys only**, in `~/.config/nwckeys/` (`release.p12`, `signing.properties`). Decided 2026-12-13, before anything was published. Reed noticed the Milestone 1 key was filed under the old name; its certificate also said `CN=NWC Ring`, which anyone inspecting the APK would see forever. One key per app, as Google Play does by default: a leak then reaches one app, not all of them. OnlyBoosts has its own. The old key in `~/.config/nwcring/` signed only test builds; Reed may delete it once the new one is backed up. Cost: NWC Keys on the Pixel had to be uninstalled and reinstalled once |
| 19 | Fewer PIN and fingerprint prompts | **A grace period after each successful PIN or fingerprint: 5 minutes by default, with Off, 1, 5 and 15 minutes in Settings.** Decided 2026-12-30. Reed: the 1.0 lock asked so often that fingerprint was all but mandatory, and he wants time to "get in there, do their business, and get out". Inside the grace period a reveal, copy or QR code needs no new check, and leaving the app and coming back does not lock it; each check that passes starts the period again. Whatever is shown (a revealed string, a QR code, the camera) is still dropped the moment the app leaves the screen, and the window cover still blanks the recent-apps view. The vault key stays in memory until the period ends, then a timer locks the app even if it never comes back. After the period the 1.0 rules return: leaving locks at once, and the app locks after 60 seconds without a touch (so an untouched app locks as the period ends, and one in use a minute after the last touch, never mid-task). Changing the setting ends the current period, so switching Off to 15 never skips the next check. A QR code blanks itself whenever its window loses focus, which covers the recent-apps view. Off is exactly the 1.0 behaviour. A 1.0 key ring file reads as 5 minutes. **Cost:** for those minutes, someone holding the unlocked phone can open the app and see or copy any connection without the PIN. This loosens two 1.0 hard lines (lock on leaving; a fresh check before every reveal or copy), now rewritten in `CLAUDE.md` |
| 20 | QR codes, both ways | **Show any connection as a QR code, and scan one to add a connection**, for 1.1. Decided 2026-12-30; Reed approved the camera permission and the two libraries. Showing uses the same fresh check as Reveal, is black on white with screenshots blocked, and closes after 30 seconds or when the app leaves the screen. Scanning runs inside the app with Google's CameraX and the ZXing QR library; the camera is asked for the first time Scan is tapped, never at install, and pasting works without it. A scanned code goes through the same parser as a pasted one. Ruled out: Google's built-in scanner (runs in Google Play services, absent on phones without Google) and handing off to another scanner app (the secret would pass through it, possibly into its history). CameraX's ready-made viewfinder (`camera-view`) was dropped during the work because it brings CameraX's video recording, a media muxer and Guava; a 40-line SurfaceView does the same job. `SourceRulesTest` allows the camera permission and nothing more, keeps the camera in one file, and forbids any photo, video or saved frame. This reverses the 1.0 scope line that left QR scanning out |
| 21 | A check right after saving | **Saving a new connection, scanned or pasted, runs one health check on it at once**, for 1.1. Decided 2026-12-31 after Reed's first scan on the Pixel: Alby showed "Waiting for app to connect" until he tapped Check, because a wallet marks a connection connected when its first signed request arrives. The check is the ordinary read-only one, to the connection's own relays; the only change is that saving now contacts the relay without a second tap. Still no background or scheduled checks |
| 22 | Moving to another phone (1.2) | **Every connection shown as a short run of QR codes, scanned by NWC Keys on the other phone**, the way two-factor apps move their accounts. Decided 2027-01-02, replacing the encrypted backup file agreed on 2026-12-31 and 2027-01-01, which Reed dropped entirely ("forget all about this encrypted file, backups"): no file, no password, no password manager. Settings, Move to another phone, asks for a fresh PIN or fingerprint every time (the grace period never skips it). The codes carry each connection string with its name, purpose, wallet label and "used in" list, unencrypted, compressed and written as plain ASCII, at most a version-16 code each (about three connections a code; 10 connections make 3 codes), read from near-1080p camera frames; health results stay behind. They show in the main window, so the focus cover hides them from recent apps, drop when the app leaves the screen, and hide after 2 minutes. The same connections always make the same codes, so re-showing them lets a half-finished scan carry on, and changed codes start the scan over. The other phone scans them from Add connection in any order; every string goes through the usual parser, connections already there (same wallet key and secret) are skipped, everything is saved in one write, and each new one gets the decision-21 check. It moves connections; it is not a backup, and a lost phone still starts empty. Moves one hard line on purpose: secrets can leave in bulk, on screen |

Defaults in force unless Reed objects: auto-lock after 60 seconds idle and
immediately when the app leaves the screen; clipboard cleared 60 seconds after
a copy; relay addresses that are not encrypted (`ws://`) are refused.

**Wallets to test against at Milestone 3:** Alby Hub, Minibits, Primal.

### The package name

A package name is the app's permanent ID on Android, written like a web address
backwards. Almost nobody sees it: it shows in the phone's "App info" screen and
in app-store web links. Android uses it to tell apps apart, so two apps with the
same ID cannot both be installed, and an app can never change its ID without
becoming a different app to every phone that has it.

The convention is to build it from a web domain you own, which guarantees nobody
else picks the same one. Neither `reedbtc.com` nor `nwcring.com` is registered
by anyone (checked 2026-10-05), so both options below are equally "unowned"
today.

Reed first chose `com.nwcring.app`: it names the project, the same way the OnlyBoosts
license does, and stays true if the project is ever handed to someone else.
Registering `nwcring.com` would make the name properly his; the app works the
same either way.

It can still be changed freely until the first public release. It was, on
2026-12-12: decision 11 renamed the app Umber, with the package `app.umberapp`,
built from `umberapp.app`; later that day decision 16 renamed it NWC Locker,
package `com.nwclocker`, and decision 17 settled on NWC Keys, package
`com.nwckeys`, built from `nwckeys.com`.

## The stack, in plain terms

- **Kotlin and Jetpack Compose.** The standard way to write an Android app
  today. One app, one window, about six screens.
- **Android Keystore** for the encryption key. This is the phone's own secure
  hardware; the key is created inside it and cannot be copied out.
- **Quartz** for everything Nostr: keys, signing, the two encryption schemes,
  talking to relays, and the wallet-connect message formats.
- **No accounts, no server, no analytics, no crash reporting.** The only
  permission the app asks for is internet access.

The full list with versions is in `DEPENDENCIES.md`.

## The Nostr library

The brief suggested the Rust library's Kotlin bindings. I checked both
candidates and recommend the other one.

**Quartz** is the Nostr library inside Amethyst, the long-established Android
Nostr client. Release 1.16.0, 2026-09-17, MIT.

- For: it already knows the things this app is about. It has `get_budget`, the
  full list of wallet error codes (including the one that means "revoked"), and
  it reads the wallet's info event including the encryption and extensions
  tags. All of that is in the release we would pin, which already reflects the
  August change to the spec.
- For: it is Kotlin all the way down, so the exact code that handles a secret
  can be read and reviewed.
- Against: **it is a whole-Nostr library and it drags a tail with it**: 19
  libraries arrive with it, including a database engine, a JSON library and,
  oddly, a chess library. Unused code is stripped out of the finished app, but
  each one is still a supplier we are trusting.
- Against: its message encryption (NIP-44) is its own Kotlin code rather than a
  widely shared crypto library. Signing, the part that matters most, uses the
  same core Bitcoin library as everything else (libsecp256k1, via ACINQ's
  binding, the Phoenix wallet team).
- Against: it moves fast, and much of the recent work on its wallet-connect code
  is AI-written commits made after the last release. We pin one release and
  read the changes before ever moving to a newer one.

**nostr-sdk** (formerly rust-nostr, now published as `org.nostrdevkit`).
Release 0.45.1, 2026-08-19, MIT.

- For: one library instead of 19, with the cryptography in widely used Rust
  code.
- Against: its own README says "ALPHA state … the API will change in breaking
  ways".
- Against: its wallet-connect helper has **no `get_budget`** and no way to send
  a custom request, so the budget feature would be our own hand-assembled
  message handling on top of it. More of our code in the sensitive path, not
  less.
- Against: it is a compiled Rust blob with its own networking, outside
  Android's. Harder to inspect, and the "one library" is hundreds of Rust
  packages inside.

**Why Quartz:** for a tool whose whole job is to ask wallets read-only questions
and interpret the answers precisely, the library that already speaks that
dialect is the safer choice, and its long tail is a cost that can be measured
and listed. Whichever is chosen, our own tests run the published NIP-44 test
vectors against it, and it sits behind a wrapper (below) so it can be swapped.

One thing we write ourselves either way: **the connection string parser.**
Quartz's keeps only the first relay when a string lists several. Parsing is not
cryptography, and the brief already asks for it to be tested against hostile
input.

## Encryption at rest: a change from the brief

The brief suggested Google's Tink library "or the current recommended
equivalent". Google deprecated its own wrapper library (Jetpack Security) in
mid-2025 with the instruction to use "existing platform APIs and direct use of
Android Keystore". The plan follows that: **the phone's built-in Keystore
directly, no extra library.**

- Each connection string is encrypted by a key that exists only inside the
  phone's secure hardware (the stronger "StrongBox" chip where the phone has
  one).
- The hardware will only use the key shortly after you authenticate with
  fingerprint, face or PIN. So the lock is enforced by the hardware, not just by
  a screen the app draws.
- The hardware chooses the random values encryption needs, so there is nothing
  cryptographic for our code to get wrong.
- The whole original connection string is stored encrypted and handed back
  byte-for-byte on copy. Names, purposes, relays, the wallet's public key and
  "used in" lists are stored unencrypted in the app's private storage.

Consequences, also in the threat model: a new phone starts empty, and removing
your screen lock entirely destroys the vault.

Secure hardware behaves a little differently between phone makers, so
Milestone 1 starts by proving this works on the emulator and on your phone
before anything is built on top of it.

## How the app is put together

Five parts, each with one job:

| Part | Job |
|---|---|
| Screens | What you see: lock, list, detail, add, rotate |
| Vault | Encrypts, stores and decrypts connections. The only part that touches the hardware key |
| Lock | Decides when the app is locked, and asks for fingerprint or PIN |
| Wallet queries | Asks wallets the read-only questions and turns replies into a health status |
| Clipboard | Copies a secret out, flags it sensitive, clears it later |

Three chokepoints, each backed by an automated check that fails the build if
bypassed:

1. **One door to the wallet.** The rest of the app can ask only four things:
   read the info event, `get_info`, `get_balance`, `get_budget`. Payment and
   invoice calls exist in the library but are unreachable from the app, and the
   check scans for them by name.
2. **One door to the network.** Connections are opened in one place, only to
   relays taken from a stored connection string.
3. **One door to the log.** Nothing else may write a log line, and that one
   place refuses secrets and connection strings.

## Building, testing and getting it onto your phone

- **Builds happen on this box**, with the tools described below.
- **Automated tests** run on this box: the parser against malformed and hostile
  strings, the health-status logic, and the three build checks above.
- **Real wallets are never used from this box.** Wallet tests here run against
  a fake wallet and a fake relay that exist only inside the test suite. **Do not
  paste a real connection string into a chat with me, ever.** Real connections
  only go into the app on your phone.
- **The emulator** is a pretend Android phone running on this box with no
  screen. The encryption tests the brief asks for can only run on Android,
  because the secure key store does not exist anywhere else, and the emulator
  lets them run unattended. It also lets me see the screens I build.
- **The Pixel 6a, plugged into this box,** is where builds get installed and
  where the real secure chip and fingerprint sensor get exercised. It runs in
  developer mode for this. **While it does, keep only small-budget connections
  on it.** The Pixel 8 gets the app the normal way at Milestone 5 and never
  needs developer mode.
- **You test on the Pixel 6a** after each milestone, with written steps.

## Milestones

Each ends with a plain-English summary, the test results, anything that differed
from this plan, and install steps. No milestone starts without your go-ahead.

| | What gets built | What you can do at the end |
|---|---|---|
| **M1** | Build tools, the app skeleton, the lock, the encrypted vault, add by pasting, list, delete | Install it, unlock with fingerprint, paste a connection, see it listed, delete it |
| **M2** | The app's own PIN with fingerprint shortcut, the paste-into field, the detail screen, names and labels, "used in" lists, reveal and copy with all the clipboard and screen protections, the real icon | Set a PIN, organise connections, copy one out and paste it into another app |
| | *Leak review #1, written up in `SECURITY_REVIEW.md`* | |
| **M3** | Wallet queries and health checks, one at a time and "check all" | See supported methods, balance, budget where the wallet offers it, and an honest status for each connection |
| **M4** | ~~Rotation helper~~ Skipped for the first release (decision 15) | |
| **M5** | Hardening, leak review #2, README, first public release | Use it for real |

## The build setup on this box

Installed 2026-10-05, all under Reed's home directory, nothing system-wide:
Java 21 in `~/.jdks`, the Android tools in `~/android-sdk` (about 6 GB), and one
virtual Pixel 6 running Android 16. The emulator was started without a screen,
booted in under a minute, and shut down again. It reports a hardware key store
and a fingerprint sensor, which the tests can trigger on command.

Reed added himself to the `kvm` group for this (`sudo usermod -aG kvm reed`;
undo with `sudo gpasswd -d reed kvm`).

Google's installer accepted the Android SDK license on Reed's behalf as part of
installing. Its usage analytics are off.

## Things this plan cannot promise yet

- **How each wallet behaves after a revoke.** The spec says a dead secret gets
  an "unauthorized" reply. Whether your wallets send that or just go silent
  decides how often you see "Revoked" versus "No answer". Measured at M3.
- **Whether the clipboard reliably clears while the app is in the background.**
  Android permits it in principle. Tested on your phone at M2.
- **`get_budget` coverage.** It became extension NWC-13 on 2026-10-20, still
  marked draft and optional. Which wallets answer it is measured at M3.
- **Exact tool versions.** The versions in `DEPENDENCIES.md` are what was
  current on 2026-10-04 and get confirmed when the first build runs.

## Milestone 1: what was built, and where it differs from this plan

Built: the app skeleton, the lock, the encrypted vault, add by pasting, the
list, delete. 62 automated tests run on the build box and 2 more run against the
real Android key store on the emulator; all pass. The release build was run on
the emulator end to end.

Differences from the plan above, all in the direction of less:

- **The unlock prompt is Android's own, with no library.** The plan listed
  Google's Biometric library; with Android 11 as the minimum it adds nothing.
- **No DataStore library.** The inventory is one file, written to a temporary
  file and swapped in.
- **The app had no network permission at all** until Milestone 3, enforced by a
  build check. Milestone 3 replaced that check with the one-door rule.
- **The hardware window is 30 seconds.** The secure hardware uses the key only
  within 30 seconds of a fingerprint, face or PIN check. In practice: unlocking
  the app, then taking longer than that to paste and name a connection, means
  one more fingerprint touch when saving.
- **Locking happens the instant the app leaves the screen.** The first version
  waited for Android's "stopped" signal, which on the emulator arrived a second
  or two late, long enough to switch away and back and find the app still open.
  Testing caught it; it now locks on the earlier "paused" signal.
- **Debug builds allow screenshots; release builds never do.** That is how the
  screens get checked during development. Only release builds go on a phone.
- **Built against Android 17 libraries, behaving as an Android 16 app.** The
  newest Compose requires the former; the latter matches what the emulator
  runs. The Pixel 6a turned out to run Android 16 too (security patch April
  2026, checked 2026-10-08), so this needs no change.

Found and fixed by the automatic code checker before it could matter: on
Android 11 and 12 the code that recognises "the hardware wants a fresh unlock"
referred to something that only exists from Android 13.

## Milestone 2: the plan

Proposed 2026-10-09, approved by Reed on 2026-10-10. What was built, and where
it differs, is in the section after this one.

### 1. The app's own PIN (decision 9)

**What you will see.** The first time the app opens it asks you to choose a
PIN of six or more digits and type it again. If the phone has a fingerprint
enrolled, a switch offers "Unlock with fingerprint too", on by default. From
then on the lock screen is a number pad with a fingerprint button. Unlocking,
and the re-check before revealing or copying a secret, take either one. The
phone's own PIN or pattern is never accepted as a substitute. Auto-lock stays
as it is: sixty seconds idle, and the instant the app leaves the screen.

**What changes underneath.** Today each connection is encrypted straight under
a hardware key that only works for thirty seconds after a phone unlock. In
Milestone 2 the connections are encrypted under a random vault key, and that
vault key is kept in two locked copies:

- Copy A is locked by a key stretched from your PIN (PBKDF2 with HMAC-SHA256,
  built into Android, a random salt and a high iteration count), and then
  locked again by a hardware key that needs no fingerprint. The second lock
  means the app's files are useless off the phone even to someone who knows
  the PIN.
- Copy B exists only while the fingerprint switch is on. It is locked by a
  hardware key that the chip will use only right after a fingerprint, with no
  fallback to the phone's PIN. Enrolling a new fingerprint makes Android
  destroy that key, which is correct: the app then asks for the PIN once and
  quietly makes a fresh copy B.

Changing the PIN re-locks copy A only. Turning the fingerprint switch off
deletes copy B and its hardware key. The thirty-second window disappears for
the PIN path, so a slow paste-and-name no longer costs a second prompt; it
remains for the fingerprint path, where it is invisible in practice.

**Wrong PIN.** Five misses are free. After that each miss doubles a wait,
starting at thirty seconds and capped at an hour, and the wait survives
closing the app. No wipe-after-N-tries, because that only punishes the owner.

**Forgotten PIN.** There is no recovery and the lock screen says so. A "Start
over" button, behind a confirmation, wipes the vault. The right follow-up is a
revoke at each wallet, and the screen says that too.

**What this does and does not defend against.** It stops someone who knows
your phone PIN from walking into this app. It does not stop someone who has
rooted your unlocked phone: with the hardware key available to them, a
six-digit PIN can be guessed by machine in hours. That is the same position
Phoenix and Zeus are in, and it is bounded by the wallet-side budgets. The
threat model gets a paragraph saying this.

**Existing data.** The Milestone 1 build on the Pixel 6a holds test entries
only. The Milestone 2 build recognises the old file format and offers to
start fresh rather than carrying a migration that nobody needs.

### 2. The paste-into field (decision 10)

The add screen gets a text field above the "Paste from clipboard" button. It
is a password-style field: the keyboard is told not to learn from it, not to
suggest for it, and not to show it in clipboard previews. Both routes feed the
same parser and the same error messages. Nothing typed or pasted there is
logged, and the existing build check keeps it that way.

### 3. The detail screen, labels and "used in"

Tapping a connection opens it. The screen shows the name, purpose, wallet
label, relays, the wallet's public key, the Lightning address if there was
one, the date added, and the "used in" list. Name, purpose and wallet label
are editable in place. "Used in" is a list of short labels you add and remove
one at a time ("Amethyst", "Fountain"); it is the memory the rotation helper
in Milestone 4 will turn into a checklist. The secret is shown as "present,
hidden" and nothing more. Delete moves here from the list.

### 4. Reveal and copy

Two buttons on the detail screen, each behind a fresh fingerprint-or-PIN
check every time, with no grace period:

- **Reveal** shows the full connection string for thirty seconds, then hides
  it again. The screen already refuses screenshots and recent-apps previews in
  release builds.
- **Copy** puts the string on the clipboard flagged sensitive, so Android 13
  and later hide it from the clipboard preview, and clears it sixty seconds
  later. Whether Android lets the app clear the clipboard while another app is
  in front is the thing the plan could not promise; it gets tested on the
  Pixel 6a and the result is written down here either way.

### 5. The icon

Idea 18 from the logo board, built from Reed's NWC.svg (edited 2026-10-08):
the orange card with the plug cut out and the purple corner, inside a white
shield, on #121212. It replaces the key-ring icon, with a single-colour
version for Android's themed icons.

### 6. Checks and the first leak review

- Unit tests: the two-copy vault key round-trips with a fake PIN and a fake
  chip; a wrong PIN opens nothing; the wait schedule; edits and "used in"
  changes survive a reload; the old file format is detected.
- On the emulator: the real chip with a real PIN and a real enrolled
  fingerprint, including "new fingerprint enrolled" invalidating copy B.
- The build-time rules keep their teeth: still no network permission, still
  one place that logs, still no payment method names, plus a new rule that
  the PIN never reaches the log.
- **Leak review #1** goes into `SECURITY_REVIEW.md` at the end of the
  milestone: clipboard, screenshots, the keyboard, crash output, backups,
  exported components, and the PIN handling.

### Defaults in force unless Reed objects

Six to sixteen digits, numbers only. Reveal lasts thirty seconds. Clipboard
clears after sixty. Re-check before every reveal or copy. Fingerprint
shortcut on by default where a fingerprint exists.

### What stays out

No wallet queries or health checks yet; those are Milestone 3, with the
network permission. No PIN change screen yet unless it falls out cheaply; the
workaround is "Start over". No export.

## Milestone 2: what was built, and where it differs from the plan

Built 2026-10-10 and 2026-10-11: the app's own PIN with the fingerprint
shortcut, the paste-into field, the detail screen with editing and "used in",
reveal and copy with their protections, Settings, "start over", the new icon,
and the first leak review (`SECURITY_REVIEW.md`). 84 automated tests run on the
build box and 3 against the real key store on the emulator; all pass. Every
screen and every path below was exercised on the emulator with the release
build, including fingerprint unlock with a fingerprint enrolled on the emulator.

Differences from the plan, and things learned:

- **The PIN stretching measures the phone instead of using a fixed count.** The
  plan said "a high iteration count". A fixed 310,000 rounds took over six
  seconds per check on the emulator the first time it ran. The app now times a
  short sample at set-up and picks a round count that takes about 0.4 seconds
  on that phone, never below 60,000. The count is stored with the file, so a
  later phone or a later version can use a different one without breaking old
  files. On the emulator it chose 60,000 to 125,000; the Pixel will choose its
  own.
- **The fingerprint step comes after the PIN, not beside it.** The phone's
  secure chip will only make the fingerprint copy of the vault key right after
  a fingerprint, so set-up asks for the PIN first, then offers the fingerprint
  with one touch of the sensor. The same applies when turning it on later in
  Settings. The plan's "switch on the first screen" would have needed two
  prompts in a row.
- **A Settings screen exists** (fingerprint on or off, where the key lives,
  start over, version). The plan had no home for the fingerprint switch.
- **Clipboard clearing from the background works**, measured on the Android 16
  emulator with the app behind another app: pasteable right after the copy,
  gone after the clear. One run on a busy emulator fired 49 seconds late, so the
  app also clears on its next return to the screen if the deadline has passed.
- **One leak found and fixed during the review:** the revealed connection
  string was selectable, so a long-press could copy it through Android's own
  menu with no sensitive flag and no timed clear. It is no longer selectable,
  and a build check keeps it that way.
- **"Start over" also exists on the lock screen** ("Forgot your PIN?") and on the
  screen that greets a Milestone 1 install, so a test phone with the old format
  gets a clean path to the new one. Tested by installing this build over the
  Milestone 1 build on the emulator.
- **No PIN change screen**, as the plan allowed. Start over is the workaround.
- **No new library.** The two icons the screens use are drawn in the app.

Still to be measured on the Pixel 6a: the round count the calibration picks,
how the real fingerprint sensor and secure chip behave, and the clipboard clear
on real hardware.

## Milestone 3: the plan

Approved by Reed on 2026-12-12, with decisions 12 and 13. At the end you can check one
connection or all of them and see, for each, an honest status, the methods it
is allowed, its balance, and its budget where the wallet reports one.

The Milestone 2 phone checks can run while this is built. Anything they turn up
is fixed first.

### What the spec check found (2026-12-12)

- **The NIP-47 core is unchanged** since it was cut down on 2026-08-01.
- **`get_budget` is now a merged extension, NWC-13** (2026-10-20), no longer
  only a proposal. It is still marked draft and optional. It settles two
  details this milestone needs: an empty answer means "no budget set", which
  is not the same as a budget of zero, and amounts are in millisatoshis.
- **A revoke method is proposed but not merged:** `logout` (NWC PR #13, opened
  2026-11-04) would let an app ask the wallet to revoke the connection it signs
  with. It would make rotation much better. It is not a read-only request, so
  it stays out of this milestone and is a question for you at Milestone 4.

### 1. Which Quartz release (decision 12: 2.15.1)

The plan pinned Quartz 1.16.0 (2026-09-17). Since then Quartz has published
about 30 releases and moved to version 2. The newest is 2.15.1 (2026-11-04).

| | 1.16.0 | 2.15.1 |
|---|---|---|
| Libraries it brings | 20 | 17. Jackson and the chess library are gone |
| Signing (the part that matters most) | ACINQ's libsecp256k1 | The same |
| Hashing used by NIP-44 | A small library at version 0.0.4 | A new library by Quartz's author, crypto-kmp, created 2026-10-20. Most of its commits are AI-written. It runs the standard published test vectors (Project Wycheproof, NIST), and on Android it hands most work to the phone's own crypto |
| `get_budget`, info event, encryption tags | Yes | Yes |

**Recommendation: 2.15.1.** Fewer suppliers, and the hashing moves from a
version-0.0.4 library to the phone's own implementation for most operations.
The cost is a seven-week-old crypto library in the NIP-44 path. Either way the
app's own tests run the published NIP-44 test vectors against the pinned
release, I read its wallet-connect code before pinning it, and later releases
are not taken without reading the changes.

### 2. One door to the network

- The app gains exactly one permission: internet access.
- One file opens network connections, and only to `wss://` relays taken from
  a stored connection string. Nothing else in the app can reach the network.
- In the same change, the build check that forbids networking is replaced by
  the one-door rule: it fails the build if network code appears anywhere but
  that file, or if the manifest gains any permission besides internet access.
- If Quartz needs a websocket library supplied, that is OkHttp (Square), and it
  goes into `DEPENDENCIES.md` with the rest.

### 3. The questions a check asks

In order, each only if the step before says it is allowed:

1. Read the wallet's info event from the connection's relays: which methods
   the wallet offers, which encryption it speaks, which extensions it supports.
2. `get_info`: which methods this connection may use.
3. `get_balance`.
4. `get_budget`, only if the wallet lists it.

NIP-44 is used when the wallet offers it, NIP-04 otherwise. Nothing else is
ever sent; the existing build check already fails on any payment or invoice
method name. A reply counts only if the wallet named in the connection string
signed it and it answers the exact request sent.

### 4. The statuses

The five in `THREAT_MODEL.md`, unchanged: Working; Working (limited); Revoked,
only when the wallet itself signs a reply saying so; No answer, after 15
seconds of silence; Relay unreachable. Silence is never shown as revoked.

### 5. What gets stored (decision 13: encrypted)

Stored in the clear, with the other non-secret details: the status, when it
was checked, the methods the connection may use, and the encryption in use.

**Stored encrypted under the vault key:** the balance and the budget figures,
with the time they were read. They show after unlocking without a fresh check,
labelled with their age. I had recommended not storing them; Reed chose to
store them encrypted, because seeing them is the point.

### 6. Checking one, checking all

- Checks run only when you tap. No background checks, no scheduled wake-ups.
  (Since 1.1, decision 21: also once, straight after a new connection is saved.)
- "Check all" runs up to three connections at a time. Connections that share a
  relay can be linked by that relay; `THREAT_MODEL.md` already says so.
- A check needs the app unlocked, since the secret signs each request, but no
  fresh PIN or fingerprint: the secret is used, never shown or copied.
- Locking cancels any check in progress and drops its unsaved results.

### 7. Tests

- **On this box:** a fake wallet and a fake relay drive every status, both
  encryption schemes, an empty budget versus a zero budget, and forged or
  mismatched replies, which must be ignored. Plus the NIP-44 test vectors.
- **On the emulator:** the release build checks a made-up connection belonging
  to a fake wallet that runs on this box and talks through a public relay. It
  controls no money.
- **On your Pixel (your part):** for Alby Hub, Minibits and Primal, make a
  tiny-budget connection, check it, revoke it in the wallet, and check again.
  What each wallet does after the revoke (Revoked, or No answer) is written
  down here. That measurement is the open question in "Things this plan cannot
  promise yet".

### 8. Documents

`DEPENDENCIES.md` gains Quartz and anything it brings, each with a reason.
`THREAT_MODEL.md` describes the network as built. `SECURITY_REVIEW.md` gets a
second pass over the new network path. `README.md` says what the app now does.

### What stays out

The rotation helper and the `logout` question (Milestone 4), background or
scheduled checks, notifications, QR scanning.


### As built (2026-12-12)

Built as planned, with these differences:

- **No MockWebServer.** The fake relay is written in the tests, and the fake
  wallet is Quartz's own wallet-side code (`Nip47Server`), so the tests send
  and receive the same messages a real wallet would.
- **One extra build rule.** Besides the one-door rule for the network, a build
  check fails if the app's code builds any wallet request other than get_info,
  get_balance and get_budget, or uses Quartz's general-purpose wallet client.
- **The end-to-end run** used a fake wallet on this box with a made-up key,
  through a public relay, against the release build on the emulator. On
  relay.damus.io the budget showed "No answer": the relay rate-limited the fake
  wallet's third reply within a second, which its log confirmed. With a pause
  before each reply, on nos.lol, everything came back: status, methods,
  balance, and "1,000 of 100,000 sats used this month" with its reset date.
- **Upgrade tested.** 0.2.0 with a saved connection, upgraded in place to
  0.3.0: the connection, its reveal and its PIN all carried over.
- **A quiet reply keeps the last good figure.** If a later check reads the
  balance but gets silence on the budget, the earlier budget stays, and "As
  of" shows the older time.
- **Tried on Reed's Pixel, 2026-12-12.** A real connection checked as Working.
  **Revoke measurement, Alby Hub:** after disconnecting the connection in Alby
  Hub, the check showed "No answer", not "Revoked": Alby Hub stays silent to a
  deleted connection rather than signing `UNAUTHORIZED`. So for Alby Hub users
  "Revoked" will rarely appear, and "No answer" is the normal sign of a
  disconnected secret. Minibits and Primal not yet measured.
- **Added after Reed's first look:** each list card shows the budget and the
  "used in" list under the status.

## Milestone 5: the plan

Written 2026-12-12 for Reed's approval. Milestone 4 is skipped (decision 15).
At the end, NWC Keys 1.0.0 is on GitHub Releases and on Zapstore, signed by
the same Android key as every test build, and listed under Reed's npub.

### 1. Hardening

- **Dependency checksums.** Gradle records the expected checksum of every
  library and build tool and refuses to build if one changes. This protects
  against a tampered download of Quartz, OkHttp or anything they bring.
- **Dependency re-check.** Look for security fixes in Quartz, OkHttp and
  secp256k1 since the pinned versions; update only for a real fix.
- **Version 1.0.0** (version code 100, leaving room for patch releases).

### 2. Final leak review (review 3)

The whole app as it will ship, plus what only a real phone shows, on the
Pixel 6a with the release build:

- read the phone's system log during a full walk-through (add, check, reveal,
  copy, lock) and confirm nothing from a connection appears;
- the recent-apps view and a screenshot attempt show nothing;
- the clipboard clears after 60 seconds;
- Android reports the app's data as excluded from backup.

Written up in `SECURITY_REVIEW.md`.

### 3. The signing key backup

The key in `~/.config/nwckeys/` (decision 18) is the only thing that can sign updates. If it
is lost, every installed copy is stranded. Reed makes one offline copy of the
key file and its password (an encrypted USB stick or his password manager);
the steps are written for him, and the password never passes through the chat.

**Done 2026-12-13** for the decision 18 key: Reed copied the key (as base64
text) and `signing.properties` into his password manager from his own
terminal; nothing passed through the chat.

### 4. Words and pictures

- README: what the app is, that its keys are wallet-connection keys and not an
  nsec, how to install from Zapstore or GitHub, and how to check a download.
- Zapstore listing: a short description and four or five screenshots, taken
  from the debug build on the emulator with made-up connections (the release
  build blocks screenshots).

### 5. GitHub release

`v1.0.0`: the signed APK, its SHA-256, the signing certificate fingerprint,
and plain release notes. **Needs Reed's go at the time.**

### 6. Zapstore

- Install `zsp`, Zapstore's publishing tool (pinned, listed in
  `DEPENDENCIES.md`), and add a `zapstore.yaml` to the repo.
- **Claim the app**: prove the Android key belongs to Reed's npub, by signing
  Zapstore's challenge with that key on this box.
- **Sign with Amber**: Reed gives `zsp` a `bunker://` link from Amber, so his
  npub signs the release events on his phone and his nsec never reaches this
  box. The link is stored outside the repo, like the signing password.
- Zapstore's relay may need to admit Reed's npub first; if `zsp` says so,
  Reed asks the Zapstore team.
- **Publishing is a Nostr event under Reed's name: needs his go at the time,
  approved on his signer.**

### 7. The domain

nwckeys.com (bought 2026-12-12) gets one Cloudflare redirect to the GitHub page,
switched to the Zapstore listing once it exists. No website. Done: it points to
zapstore.dev/apps/com.nwckeys since 2026-12-14.

### What stays out

Rotation (decision 15), the "likely disconnected" hint (decision 14), working
out which apps used a connection (a later idea, below), an earthy theme, F-Droid
and other stores.

### Later idea: which apps used a connection

Raised by Reed on 2026-12-12. Every app holding a connection signs with the
same secret, so the protocol itself cannot tell apps apart. The payment history
sometimes can: a podcast boost carries the app's name inside it, and a zap
carries the Nostr zap request. Reading the history needs `list_transactions`
(extension NWC-05), which is read-only but is not on the hard-line list today,
and the history is more sensitive than a balance. At best this would suggest
"used in" entries for Reed to confirm, never fill them in on its own.

### Version 1.1 (planned and approved 2026-12-30)

Reed asked for QR codes in both directions and fewer prompts. Both are
decisions 19 and 20 above.

### Later ideas raised after release (2026-12-14)

Reed, after moving his own connections in: "This is a nice app to have." None
of these is planned yet; each gets a plan before any code.

- **Reorder the list.** Move the connections used most to the top. Small: a
  stored order per connection and a drag handle or move up/down. No security
  questions.
- **Export.** Replaced by the phone-to-phone QR transfer (decision 22). A backup file was considered and dropped by Reed on 2027-01-02. Earlier note: save everything to a file kept elsewhere, encrypted or plain.
  This touches two hard lines (backups are off; secrets leave the app only by
  a fresh-auth copy), so it needs Reed's decision on the shape. Likely: an
  encrypted file under a passphrase he chooses (not the PIN), behind a fresh
  PIN or fingerprint check, plus a matching import; a plain export, if at all,
  of the labels and notes only, or with a loud warning, since a plain file of
  connection strings is every budget in one place.
- **A computer version, perhaps as a Start9 (StartOS) service.** A different
  platform and threat model (a home server, reached from a browser); a project
  of its own, not an update to this app.

## Where this plan departs from the brief

- `get_budget` is treated as optional and wallet-specific, because NIP-47 was
  cut down to a five-command core on 2026-08-01 and `get_budget` is not in it.
  Since 2026-10-20 it is extension NWC-13, still optional.
- A failed check is not treated as proof of revocation. A fifth status, "No
  answer", is added.
- Quartz instead of the Rust bindings.
- Android Keystore directly instead of Tink.
- Screenshot blocking on every screen instead of only the screens that show
  secrets.
- The whole connection string is stored encrypted, not only the secret, so that
  what you copy out is exactly what the wallet gave you.

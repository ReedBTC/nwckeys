# NWC Keys — Security Review

A record of the dedicated leak-hunting passes: reviews whose only question is
"how could a secret get out?". Written to be read without the code.

## Review 1: after Milestone 2, 2026-10-11

Scope: everything that exists at the end of Milestone 2. The app has no network
access yet, so relays and the wire are not in this review; they come at
Milestone 3 and the final review at Milestone 5.

### Where a secret exists, and what guards each place

| Place | Guard |
|---|---|
| On disk, `vault.json` | Each connection string encrypted (AES-256-GCM) under the vault key. Names, relays, wallet keys and labels are in the clear, by design. The file lives in a folder Android never backs up. |
| On disk, `keyring.json` | The vault key in two locked copies: under the stretched PIN then the phone's device key; and under the fingerprint key while that is on. Never the PIN, never the key in the clear. Verified by a test that reads the file. |
| In memory, unlocked | The vault key, wiped to zeros on lock, on leaving the screen, and after 60 seconds idle. |
| The PIN | Typed on the app's own pad, never a keyboard; held as characters and wiped after each check; never stored, logged or compared as text. |
| A pasted connection | In the password-style field until "Use" is tapped, then parsed and held in memory until saved or the screen closes. |
| A revealed connection | On screen for 30 seconds, not selectable, gone on lock. |
| The clipboard | Flagged sensitive; cleared after 60 seconds, or on the app's next return if that was late. |
| The log | One place writes it, and that place blocks anything that looks like a secret, a connection string or a long hex value. A build check fails if any other file logs. |

### Checked, and clean

- **Logs.** The build check (`SourceRulesTest`) fails if any file but `SafeLog.kt`
  logs, and if any log call is handed a value named like a PIN, key, secret or
  plaintext. The log lines produced during a full walk-through on the emulator
  were read: outcomes and counts only.
- **Crash output.** No exception in the app carries data: parser errors are an
  enum, cipher errors are typed and messageless, and `SecretText` prints as
  `[secret]`.
- **Screenshots, recordings, recent apps, casting.** The whole window is flagged
  secure in release builds, including the PIN dialog. The fingerprint prompt is
  the phone's own window.
- **Backups and device transfer.** Off in the manifest, with explicit exclusion
  rules, and the files sit in the no-backup folder. A build check enforces all
  three.
- **Exported components, links, intents.** Only the launcher activity is
  reachable from outside, and nothing accepts a link or a shared text. Enforced.
- **Notifications.** None.
- **Keyboard.** The connection string field is a password field (no learning,
  no suggestions, no preview); the PIN never touches a keyboard. Enforced.
- **Clipboard.** Only one file writes to it, with the sensitive flag and the
  timed clear; enforced. Clearing from the background was measured on the
  Android 16 emulator and works.
- **Debug builds.** They allow screenshots and `run-as`, so they install under a
  different name and never go on Reed's phone.
- **The old Milestone 1 key.** Starting over deletes it along with the new ones.

### Found and fixed in this review

1. **The revealed connection string could be copied by long-press.** It sat in a
   selectable text block, so Android's own Copy would have put it on the
   clipboard with no sensitive flag and no timed clear. Fixed: not selectable.
   A build check now fails if the revealed text is ever put back inside a
   selection container.

### Known and accepted, written down so they are not forgotten

- **A rooted, unlocked phone defeats the PIN in hours.** With the device key
  available, the only cost per guess is the stretching (about 0.4 s), so a
  six-digit PIN falls to a machine in hours. Longer PINs help tenfold per digit.
  Same position as Phoenix and Zeus; bounded by wallet budgets. In the threat
  model.
- **The wrong-PIN wait is enforced by the app, not the hardware.** Force-stop
  the app and move the clock forward and the wait is shorter. The stretching
  itself cannot be skipped.
- **The pasted string is a Java string until the screen closes.** The field
  needs one; it cannot be wiped the way the PIN digits are. It lives only while
  the Add screen is open.
- **The clipboard clear is unconditional.** Anything copied in the 60 seconds
  after a copy from NWC Keys goes with it.
- **Accessibility services and keyboards with clipboard history** can see what
  is on screen or pasted. Outside the app's control; in the threat model.
- **The emulator reports its key store as software.** Expected on an emulator;
  the Pixel 6a reports what it really has on the Settings screen.

### Not yet reviewed (at the time)

Everything that arrives with the network at Milestone 3. Covered in Review 2.

## Review 2: after Milestone 3, 2026-12-12

Scope: the health checks, which give the app network access for the first
time. The question is the same: how could a secret, or the balance and budget,
get out?

### What leaves the phone during a check

| Sent to | What | Readable by the relay? |
|---|---|---|
| The relay named in the connection | A request to subscribe to the wallet's info event (public) | Yes; it is public anyway |
| Same | Up to three requests, each signed with the connection's key and encrypted to the wallet: get_info, get_balance, get_budget | Only who sent it to whom, and when |
| Same | Subscriptions for the wallet's replies to those requests | Yes; they name the request ids |

The secret itself is never sent. It signs the requests and derives the
encryption key; neither reveals it.

### Where a secret or figure exists during and after a check

| Place | Guard |
|---|---|
| The secret, as bytes, during a check | Wiped to zeros when the check ends, however it ends |
| The secret, as text, while a check starts | Briefly a Java string (the same limitation as the pasted string, below) |
| A decrypted reply | In memory for the length of the check; never logged |
| The balance, budget and wallet name, on disk | Encrypted under the vault key, bound to the connection they belong to; a test moves one connection's figures onto another and confirms they will not open |
| The status, time, methods and encryption, on disk | In the clear, by design (decision 13) |

### Checked, and clean

- **One door.** A build check fails if any file but `RelayDoor.kt` uses
  networking, if that file stops refusing addresses that are not `wss://` or
  starts following redirects, or if the app stops forbidding unencrypted
  traffic.
- **Read-only.** A build check fails if the app's code builds any wallet
  request other than get_info, get_balance and get_budget, or uses Quartz's
  general wallet client. The existing check for payment and invoice method
  names, anywhere in the source, still runs. The fake wallet in the tests also
  asserts it was only ever asked those three.
- **Permissions after libraries.** The final manifest asks for the fingerprint
  prompt and the internet, nothing else. A build check enforces the list.
- **Forged or stray replies.** A reply counts only if it is signed by the
  wallet, answers this exact request, and was addressed to this connection's
  key. Tests feed forged replies and replies to other requests; both are
  ignored.
- **Locking.** Locking cancels every running check, and a cancelled check
  stores nothing (tested). A check that finishes in the moment after locking
  cannot store figures, because the vault key is gone (tested).
- **Logs.** Checks log only the status, whether figures were read, and counts.

### Found and fixed in this review

1. **An unexpected error during a check would have crashed the app, and the
   crash log could have quoted decrypted wallet text.** Error messages from
   JSON parsing quote the text they failed on, and Android writes a crash's
   message to the system log. The parsing and decryption steps already caught
   their errors; the gap was anything else. Fixed: a backstop around the whole
   check stores nothing, notes only the error's type, and the app carries on.
   Tested with an error whose message must not appear.

### Known and accepted

- **The relay learns when you check, from which IP, and which connections
  belong together** if they share a relay and you tap "Check all". In the
  threat model.
- **Code inside Quartz or OkHttp is trusted.** No build check can stop a
  library sending something on its own. Mitigated by pinned versions, a short
  list, and Quartz's place in Amethyst. In the threat model.
- **Quartz's cryptography package is young** (started 2026-10-20). It passes
  the official NIP-44 test vectors in this project's tests. In
  `DEPENDENCIES.md`.
- **The fingerprint or PIN is not asked again for a check**, only for reveal and
  copy. A check uses the secret but never shows it. Decided in the Milestone 3
  plan.

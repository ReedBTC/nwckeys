# NWC Keys

An Android app that keeps your **Nostr Wallet Connect (NIP-47) connection
strings** from any wallet in one encrypted place on your phone, so you can see
what you have, which apps each one is pasted into, and whether each one still
works.

It is an inventory and health tool. **It is not a wallet and it never spends.**

The keys it holds are wallet-connection keys: the secret inside each
`nostr+walletconnect://` string, which a wallet creates for one connection and
can revoke at any time. **They are not your Nostr identity key (nsec)**, and
NWC Keys never asks for one.

<p>
<img src="docs/screenshots/1-list.png" width="180" alt="The list of connections, each with its status, budget and the apps it is used in">
<img src="docs/screenshots/2-detail.png" width="180" alt="One connection: hidden secret, health check, balance and budget">
<img src="docs/screenshots/3-noanswer.png" width="180" alt="A connection whose wallet did not answer">
<img src="docs/screenshots/4-add.png" width="180" alt="Adding a connection from the clipboard">
<img src="docs/screenshots/5-lock.png" width="180" alt="The app's own PIN lock">
</p>

The screenshots show made-up connections to a test wallet.

## Purpose

Many people do not create one wallet connection per app. They create one per
*purpose* ("Nostr zaps", "Podcasting") and paste it into every app that serves
that purpose, each with its own budget in the wallet. That leaves two problems:

- **Inventory.** Secrets from several wallets, and no one place to see them.
- **Rotation.** Replacing a shared secret means pasting the new one into every
  app that had the old one, and remembering which apps those were.

NWC Keys keeps the inventory, and the "used in" list on each connection is the
list of places to paste a replacement.

## Features

- **Its own lock.** A PIN of its own (6 to 16 digits), with fingerprint as an
  optional shortcut; the phone's PIN or pattern is never accepted. After a PIN
  or fingerprint, the app doesn't ask again for 5 minutes, even if you switch
  apps and come back; Settings offers Off, 1, 5 or 15 minutes. Once that time
  is up it locks the moment it leaves the screen and after 60 seconds without a
  touch.
- **Encrypted storage.** Each connection string is encrypted under a vault key,
  and the vault key is itself locked by your PIN and by the phone's secure
  hardware.
- **Adding a connection.** Paste into a password-style field, read it from
  the clipboard, or scan the wallet's QR code. The camera is asked for only the
  first time you scan, and frames are read in memory and never saved. The string is checked before it is saved, and a malformed one
  is rejected with a plain message.
- **Organising.** A name, the wallet it came from, notes, and a "used in" list
  of the apps it was pasted into.
- **Reveal, copy and QR code.** Only after a fingerprint or PIN (or inside the
  grace period above). A revealed string or QR code hides again after 30
  seconds or when you leave the app; a copied one is flagged sensitive and the
  clipboard is cleared after 60.
- **Health checks.** Per connection or all at once when you tap, and once on
  its own straight after a connection is saved, so the wallet sees it connect. The
  app asks the wallet three read-only questions over the connection's own
  relay: its details (`get_info`), its balance (`get_balance`) and its budget
  (`get_budget`), each only if the connection is allowed to ask it. The status
  is reported honestly: a wallet that says nothing is shown as "No answer",
  never as "Revoked", because an offline wallet and a revoked connection look
  the same from outside.
- **Move to another phone.** Settings, Move to another phone shows every
  connection as a few QR codes, after a fresh fingerprint or PIN, the way
  two-factor apps move their accounts; NWC Keys on the new phone scans them
  from Add connection. The codes are unencrypted, so show them in private.
  There is no backup file.
- **No screenshots.** Screenshots, screen recording and the recent-apps preview
  show nothing.

## What It Never Does

- Pay, create invoices, or call any wallet method that moves or requests money.
- Use accounts, servers, cloud sync, analytics, crash reporting or ads.
- Talk to anything other than the relays written inside your own connection
  strings, and only over encrypted (`wss://`) connections.
- Back anything up. A new phone starts empty.

## The Risk

Putting every connection in one app makes that app worth attacking. The limit on
what a stolen connection can cost you is **the budget you set for it in your
wallet**, not anything this app does. A connection with no budget has no limit
short of the wallet's balance. Set budgets.

If you lose your phone, revoke your connections in your wallets and issue new
ones. If you forget your NWC Keys PIN, there is no recovery: you start over and
add your connections again. The full reasoning, including what the app does not
protect against, is in [`THREAT_MODEL.md`](THREAT_MODEL.md), and the three
reviews that hunted for leaks are in [`SECURITY_REVIEW.md`](SECURITY_REVIEW.md).

## Installation

NWC Keys needs Android 11 or newer.

**From Zapstore.** Search for NWC Keys in the [Zapstore](https://zapstore.dev)
app, or open [its page](https://zapstore.dev/apps/com.nwckeys), and install it. Zapstore checks the signature for you and offers updates.

**From GitHub.** Download the `.apk` file from the
[latest release](https://github.com/ReedBTC/nwckeys/releases/latest) on your
phone and open it. Android will ask you to allow installs from your browser or
file manager the first time; allow it for that one app. Updates are installed
the same way, over the top of the old version, and keep your connections.

## Checking a Download

Every release is signed with the same key. Its certificate fingerprint
(SHA-256) is:

```
3D:BE:E9:99:5E:33:51:26:EE:D5:52:09:4F:B0:21:D7:8E:E6:52:A6:03:7E:91:65:38:EF:B9:4E:AF:2F:BE:72
```

On a computer with the Android SDK, `apksigner verify --print-certs <file>.apk`
should print the same digest. On the phone, the
[AppVerifier](https://github.com/soupslurpr/AppVerifier) app shows it for an
installed app. Each GitHub release also lists the SHA-256 of the `.apk` file
itself. Android refuses to install an update signed by any other key.

## Building It Yourself

Needs JDK 21 and the Android SDK (platform 37).

```
./gradlew :app:testDebugUnitTest     # the tests that run anywhere
./gradlew :app:assembleDebug         # a debug build
./gradlew :app:assembleRelease       # unsigned unless you supply your own key
```

The encryption tests need a phone or emulator with a screen lock:
`./gradlew :app:connectedDebugAndroidTest`. Every dependency is pinned and
checked against a recorded checksum (`gradle/verification-metadata.xml`).

## Documents

- [`THREAT_MODEL.md`](THREAT_MODEL.md): what is protected, from whom, and what is left over.
- [`SECURITY_REVIEW.md`](SECURITY_REVIEW.md): the three leak-hunting reviews and what each found.
- [`PLAN.md`](PLAN.md): decisions, design, and the milestones.
- [`DEPENDENCIES.md`](DEPENDENCIES.md): every library in the app and why.

## License

MIT. See [`LICENSE`](LICENSE).

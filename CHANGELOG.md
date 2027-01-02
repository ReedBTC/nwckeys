# Changelog

## [1.2.0] - unreleased

### Added

- Move to another phone: Settings shows every connection, with its name,
  wallet, notes and "used in" list, as a few QR codes, and NWC Keys on the
  other phone scans them from Add connection, in any order. A fresh PIN or
  fingerprint is asked for every time. Connections already on the other phone
  are skipped, and each new one is checked once.

## [1.1.0] - 2026-12-30

### Added

- Scan a wallet's QR code to add a connection. The camera permission is asked
  for the first time Scan is tapped; pasting still works without it.
- Show any connection as a QR code, for another app to scan, behind the same
  check as Reveal. It hides after 30 seconds or when the app leaves the screen.
- A grace period after each PIN or fingerprint: no new check for a reveal,
  copy or QR code, and no lock on switching apps and coming back. 5 minutes by
  default; Off, 1, 5 or 15 minutes in Settings. Off keeps the 1.0 behaviour.
- Saving a new connection runs one health check on it straight away, so the
  wallet (Alby Hub, for one) shows it as connected without a second tap.

### Changed

- When the grace period ends, an app left untouched for a minute locks at
  once; one still in use locks a minute after the last touch, not mid-task.
- Changing the grace setting ends the current period, so the next reveal,
  copy or QR code asks again.

## [1.0.0] - 2026-12-13

The first public release.

### Added

- An app lock with its own PIN and an optional fingerprint shortcut. The app
  locks when it leaves the screen and after 60 seconds without a touch.
- Adding a connection by pasting or reading the clipboard, with a plain message
  for malformed input. Each connection string is encrypted at rest under a key
  held by the phone's secure hardware.
- A name, wallet, notes and "used in" list for each connection.
- Reveal and copy behind a fresh fingerprint or PIN check; a copied connection
  is flagged sensitive and cleared from the clipboard after 60 seconds.
- Health checks, one at a time or all at once: status, balance, budget and
  permitted methods, using only read-only wallet requests.
- Screenshots, screen recording and the recent-apps preview are blocked.

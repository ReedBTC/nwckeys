# Changelog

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

# Changelog

## 0.4.0

- Added the arrival pass. With `destination.pass` set, Wayport stores a signed pass in the transfer cookie `waystation:pass` before the transfer, so a server running Waystation's arrival guard admits the player. It fails closed: a missing, short, open or unreadable key file means no countdown and a plain message to the player, with the reason in the admin log.
- Tested: 22 bot checks against the released Waystation 0.7.2 (guard on, same made-up key) with Wayport on Paper 26.1.2, 26.2 and 26.3 and the guard on 26.3: arrival with the pass, refusal with no pass section, a wrong key, a wrong server name and a reused pass, and the fail-closed cases. Unit tests for the pass bytes (fixed vector, also checked against Waystation's own `TransferPass`) and the config.
- Not tested: a real game client carrying the cookie across a transfer; the pass on a destination other than Waystation 0.7.2.

## 0.3.0 and earlier

See the git history.

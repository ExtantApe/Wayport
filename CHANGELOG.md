# Changelog

## 0.4.0

- Added walk-in portals. `/wayport place` (looking at the ground) stands one up, `/wayport remove` and `/wayport list` manage them, and they are saved in `portals.yml`. A player with `wayport.use` walks in and stands still to start the countdown. Without it they get one plain line and nothing happens. A cancelled countdown doesn't restart until they step out and back in. The look is a ring of display entities with a slow particle drift and a label, with no block changed.
- The `/wayport` command is now admin-only (`wayport.admin`, default op). With no argument or `go` it still starts a countdown for the admin.

- Added the arrival pass. With `destination.pass` set, Wayport stores a signed pass in the transfer cookie `waystation:pass` before the transfer, so a server running Waystation's arrival guard admits the player. It fails closed: a missing, short, open or unreadable key file means no countdown and a plain message to the player, with the reason in the admin log.
- Tested: 22 bot checks against the released Waystation 0.7.2 (guard on, same made-up key) with Wayport on Paper 26.1.2, 26.2 and 26.3 and the guard on 26.3: arrival with the pass, refusal with no pass section, a wrong key, a wrong server name and a reused pass, and the fail-closed cases. Unit tests for the pass bytes (fixed vector, also checked against Waystation's own `TransferPass`) and the config.
- Portal tests: 33 bot checks on Paper 26.1.2, 26.2 and 26.3 (portal.mjs); the older suite (42 to 44 checks) and the 22 pass checks pass on all three too, with the unit tests for the portal's geometry, saving and the stand-still check. On 26.3 the bot is teleported into the portal instead of walking.
- Not tested: how the portal looks in a real game client; a real game client carrying the cookie across a transfer; the pass on a destination other than Waystation 0.7.2.

## 0.3.0 and earlier

See the git history.

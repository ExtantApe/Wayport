# Changelog

## Unreleased

- Shorter player messages, all now fit on one chat line with a 12-letter destination name. The return countdown's start line no longer names the destination (the action bar countdown still does). Refusals still say nothing changed, and cancel lines still say to stand still. Servers upgrading keep the wording already saved in their `config.yml`. Not built or tested yet: Mac builds are on hold. The bot suites' expected wording was updated but not run, and nothing was seen in a real game client.

## 0.5.1

- The built-in messages now use US spelling: "Traveling to" in the two portal countdown lines, and "Canceled" or "Return canceled" in the ten lines a stopped countdown sends. The comments in `config.yml`, one log line, the README and the docs follow.
- Config keys keep their names (`messages.cancelled-moved` and the rest), so no config needs editing and nothing is renamed.
- A server that already has a `plugins/Wayport/config.yml` keeps the text in it. Wayport writes the whole default file on first start, so an existing file still holds the old wording until an admin edits those lines or deletes them. The new defaults reach fresh installs and any message key a server's file doesn't have.
- The bot suites take `WAYPORT_TEST_PORT` to move their servers off the default ports.
- Tested: a new unit test, `SpellingTest`, scans every default message and the jar's `config.yml` and `paper-plugin.yml` (outside their keys) for six UK spellings. It failed against the 0.5.0 config and passes now. `./gradlew build` passed with 45 unit tests. The `portal` bot suite passed 33 of 33 checks and `api` 50 of 50 on Paper 26.3 (2026-11-26), both matching on the new wording as the bots received it.
- Not tested: the `acceptance` and `pass` suites, and Paper 26.1.2 and 26.2, were not rerun for this text-only change; `acceptance` matches on the new wording and was edited without being run. A real game client.

## 0.5.0

- Added an API for other plugins, `com.extantape.wayport.api.WayportApi`, registered with Bukkit's services manager (D301). `access(player)` and `mayUse(player)` say whether Wayport would let a player travel, and `send(player)` starts the same countdown a portal does. Every answer comes from the player's own `wayport.use` and Wayport's config: the caller's rights are never lent and no command is run. `apiVersion()` is 1. The README has a short guide and the javadoc is the contract.
- A refusal for permission or setup says nothing to the player, so a plugin that hides its way in gives nothing away. A closed way (pass key missing) still tells the player and logs the reason.
- **A permission taken away during the countdown now stops the trip.** At zero Wayport asks again whether the player holds the permission the countdown started under (`wayport.use` for portals and the API, `wayport.admin` for the command). If not, they stay and are told the way isn't open to them any more (`messages.no-longer-open`).
- **The server log no longer names players or the destination's address.** The transfer line, the closed-way line, the failed destination check and the startup line are now neutral, for example "Sending a player to the destination".
- Otherwise nothing changes for portals, the command or the config.
- Tested: The `test/api.mjs` bot suite passed 50 of 50 checks on Paper 26.1.2, 26.2 and 26.3 (2026-11-26), with the bots standing still. The older suites were rerun on this build on all three versions and passed: `acceptance` 44/44, 44/44 and 42/42 (26.1.2, 26.2, 26.3), `pass` 22/22, `portal` 33/33. The checks for the mid-countdown permission and for the log lines failed against the build from before those fixes (8 of 50 failed) and pass now. Unit tests for the access rule and the API's shape; `./gradlew build` also checks the API's javadoc.
- Not tested: a real game client; Wayport being disabled while a caller holds the API (Bukkit removes the service, and callers are told to look it up each time).

## 0.4.0

- Added walk-in portals. `/wayport place` (looking at the ground) stands one up, `/wayport remove` and `/wayport list` manage them, and they are saved in `portals.yml`. A player with `wayport.use` walks in and stands still to start the countdown. Without it they get one plain line and nothing happens. A canceled countdown doesn't restart until they step out and back in. The look is a ring of display entities with a slow particle drift and a label, with no block changed.
- The `/wayport` command is now admin-only (`wayport.admin`, default op). With no argument or `go` it still starts a countdown for the admin.

- Added the arrival pass. With `destination.pass` set, Wayport stores a signed pass in the transfer cookie `waystation:pass` before the transfer, so a server running Waystation's arrival guard admits the player. It fails closed: a missing, short, open or unreadable key file means no countdown and a plain message to the player, with the reason in the admin log.
- Tested: 22 bot checks against the released Waystation 0.7.2 (guard on, same made-up key) with Wayport on Paper 26.1.2, 26.2 and 26.3 and the guard on 26.3: arrival with the pass, refusal with no pass section, a wrong key, a wrong server name and a reused pass, and the fail-closed cases. Unit tests for the pass bytes (fixed vector, also checked against Waystation's own `TransferPass`) and the config.
- Portal tests: 33 bot checks on Paper 26.1.2, 26.2 and 26.3 (portal.mjs); the older suite (42 to 44 checks) and the 22 pass checks pass on all three too, with the unit tests for the portal's geometry, saving and the stand-still check. On 26.3 the bot is teleported into the portal instead of walking.
- Not tested: how the portal looks in a real game client; a real game client carrying the cookie across a transfer; the pass on a destination other than Waystation 0.7.2.

## 0.3.0 and earlier

See the git history.

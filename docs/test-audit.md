# Test audit

## 2026-11-26: US spelling in the built-in text (0.5.1, K818)

- Promise: what players and server owners read from the jar is in US spelling, and config keys keep their names.
- Covered: unit `SpellingTest` scans every default message, and `config.yml` and `paper-plugin.yml` outside their keys, for travell, cancell, colour, licence, behaviour and favour, and checks that the scan itself catches a UK word in a value and leaves a key alone. It failed against the 0.5.0 config. The `portal` and `api` bot suites match on the new countdown and cancel lines as a player receives them.
- Skipped: the README, CHANGELOG, docs and Java comments are not scanned by a test. They were searched by hand for this release, and a wrong spelling there reaches no player.
- Not rerun: `acceptance` and `pass`, and Paper 26.1.2 and 26.2. `acceptance` matches on the new wording, so its next run is the first proof of those lines.

## 2026-11-26: API for other plugins (0.5.0, D301)

- Promises (added after review): a right removed during a countdown stops the trip at zero; the server log never names a player or gives the destination's address.
- Promises: another plugin can ask whether a player may travel and start their trip; every answer comes from the player's own `wayport.use` and Wayport's config, never the caller's rights; a player a portal would turn away is turned away; refusals for permission or setup are silent; `send` checks the permission again; the countdown, cancels, destination check, pass and transfer are the portal's; the API is version 1 and found through Bukkit's services manager, typed or by name.
- Covered:
  - The access rule (all four cases), the API's shape (every deciding call takes the player and nothing else, names and return types that callers find by reflection, the enum names) and the implementation staying internal: unit `ApiTest`. The API's javadoc is checked by `./gradlew build`.
  - `test/api.mjs` (Paper 26.1.2, 26.2, 26.3), through the test-only `ApiCaller` plugin driven from the console: version 1 registered; a player without `wayport.use` is `NO_PERMISSION`, typed and by reflection, is refused by `send` though the console asked, is told nothing in chat or the action bar and is not transferred; an op is `ALLOWED`, asking changes nothing, `send` starts the portal-worded countdown, a second `send` is `ALREADY_COUNTING`, one transfer to the configured address, no command or other player named; a player given `wayport.use` only (no op, no `wayport.admin`) can't see the admin command, is allowed, is canceled by damage with no restart, and is transferred on a new `send`; a permission taken away after `access` makes `send` refuse silently; off the main thread the API refuses; destination down means told and not sent; pass key missing means `CLOSED`, told, logged, not sent; no destination means `NOT_SET_UP` even for an op, silently.
  - After the safety review (2026-11-26): a permission taken away mid-countdown means no transfer at zero and a plain line to the player, with a control that a new grant goes through; and Wayport's log lines name no player and give no destination address. Both are `test/api.mjs` checks that failed against the build from before the fixes (8 of 50 failed there) and pass after. The log lines are also unit tested (`ApiTest`).
  - This closes the gap skipped on 2026-11-24: a player with `wayport.use` but not `wayport.admin`.
- Gaps skipped: a real client (batched with the other real-client checks); Wayport disabled while a caller holds the API (Bukkit's own service removal, and the javadoc tells callers to look it up each time). The older suites were rerun on this build on Paper 26.1.2, 26.2 and 26.3 and passed: `acceptance` 44/44, 44/44 and 42/42, `pass` 22/22, `portal` 33/33.

## 2026-11-24: walk-in portals (0.4.0)

- Promises: a portal changes no block; players without `wayport.use` are told it isn't open and nothing happens; standing still in it starts the countdown with the pass; cancels behave as before and don't loop; portals survive a restart; the way closes if the key is missing; the command is admin-only; no message names another player.
- Covered:
  - Geometry, facing, saving and reading (including bad entries), id numbering: unit `PortalSpecTest`. Stand-still check: unit `StillTrackerTest`. Every portal message key present and none naming a player: unit `SettingsTest`.
  - `test/portal.mjs` (Paper 26.1.2, 26.2, 26.3, with Waystation 0.7.2 as the guarded server): place, entities and label standing, air left where it stands, list, save; a player without permission cannot see or use the command, is told once and nothing happens; admin walks in, countdown in the portal's wording with no command named; damage cancels and it doesn't restart until they step out and back in; the transfer carries the pass and the bot arrives on B; restart reloads the portal and it still works; missing key closes it with a logged reason; remove deletes the entities and the saved entry.
  - `test/acceptance.mjs` now checks `wayport.admin` for the command.
- Gaps skipped: how it looks in a real client, and walking through without stopping (covered by the unit test for the stand-still check; the bots would need real movement on 26.3); a player with `wayport.use` but not `wayport.admin` (needs a permissions plugin; the two checks are separate code paths and the admin one is covered).

## 2026-11-24: arrival pass (0.4.0, D283)

- Promises: with a `pass` section a guarded destination admits the player; a missing, short, open or unreadable key, or one lost mid-countdown, sends nobody and tells the player plainly; the key is never logged or printed; no `pass` section changes nothing.
- Covered:
  - Pass bytes: unit `PassTest` (fixed vector, layout parsed independently, nonce, key file checks), plus `scripts/verify-pass-against-waystation.sh`, which compiles Waystation's `TransferPass` and checks identical bytes and acceptance.
  - Config shape: unit `SettingsTest` (no section, complete, missing server, missing key file, a bare value).
  - Live: `test/pass.mjs` against Waystation 0.7.2: arrives with the pass; a reused pass, a different key, another server name and no pass section are each refused by B; missing, short and world-readable keys, and a key removed mid-countdown, each close the way with no transfer and a logged reason; a missing key at startup is logged and refuses; the key's bytes appear in neither log.
- Gaps skipped: a real client carrying the cookie (batched with the other real-client checks); the key-rotation flow across a restart, which follows from reading the file each time.

## 2026-11-22: routine self-audit (due), offline only

- Promises: one command, sends a player to the configured destination after a countdown; moving, damage, a harmful effect, a teleport, death or logging out cancels it; a destination that's down changes nothing; `wayport.use` defaults to ops only (kids first); an unset host is reported to ops and the console; command name and aliases from config; reloads and stops never leave a stuck countdown or a late transfer; clear messages and sounds.
- Covered:
  - The status ping (up, nothing listening, wrong service, closed early, too slow, unresolvable host): unit `StatusPingTest` (7 tests).
  - Config parsing, the shipped config not set up until a host is given, every message key present, tidy command names, check-address fallback, bad ports, empty messages: unit `SettingsTest`.
  - Head turns and tiny drift don't count as moving: unit `headTurnsAndTinyDriftAreNotMoving`; bot "repeated head turns don't cancel it".
  - Permission refusal, the access rule: bot "a player without wayport.use doesn't see the command", "a player without the permission is refused".
  - Every cancel path: bot checks for walking or a piston push, jumping, a mob, another player, fall damage, fire, poison, instant damage, a teleport, death and logging out, plus "a helpful effect (speed) doesn't cancel it".
  - Destination down before, during or at the end of the countdown, a wrong port and a wrong host, with inventory, position, health and effects unchanged: bot checks.
  - Not set up: bot "an empty host is logged at startup", "an op is told exactly what to fix".
  - Plugin reload, data pack reload, server stop and restart mid-countdown: bot checks.
  - Two-version transfer and the accepts-transfers=false control: bot two-server mode.
- Gaps added:
  - D226 cleanup: the harness killed its servers on a normal exit but left its temp folder (servers, primed libraries) behind, and an interrupted run (Ctrl-C, kill) skipped the cleanup. It now kills every server it started and removes the temp folder it made on any exit, including SIGINT, SIGTERM, SIGHUP and uncaught errors, and prints LEFTOVER if the folder is still there. A folder named in `WAYPORT_TEST_DIR` is the caller's and is kept. Checked offline 2026-11-22 by importing the harness and exiting normally and by SIGTERM: the folder was removed both times. No Minecraft server was started.
- Gaps skipped (and why):
  - Rerun 2026-11-23 on Paper 26.3 after the owner's go: 42 of 42, and the run left no folder or server behind (K701).
  - Geyser and Bedrock, and a real client transfer: listed under Known limits; batched with the other real-client checks.
  - Paper's own command registration and MiniMessage parsing: framework internals.

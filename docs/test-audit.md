# Test audit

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

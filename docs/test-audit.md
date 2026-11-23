# Test audit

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
  - The bot suite hasn't run since the 0.3.0 rename, and couldn't tonight (no throwaway servers on 2026-11-22). It's on the lead's list as a rerun, which also proves the new cleanup end to end.
  - Geyser and Bedrock, and a real client transfer: listed under Known limits; batched with the other real-client checks.
  - Paper's own command registration and MiniMessage parsing: framework internals.

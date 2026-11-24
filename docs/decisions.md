# Decisions

The owner's decisions about ReturnGate, with the date each was made. Server names and the command a particular server uses live in that server's private config, not here.

## From the design notes, before the build

- Host and port are in config.
- A 5-second countdown that movement or damage cancels, so the command can't be used to leave a fight.
- No other features: no teleports, homes or items on the sending server.
- If the destination is offline, say so and do nothing. Nothing else about the player changes.
- A permission allows it, given to the groups that should have it.
- Servers may run different versions. Each needs ViaVersion and ViaBackwards to accept the other's clients.
- Command names and aliases live in config, so the plugin holds no server names.

## 2026-11-07

- **Name:** ReturnGate, for the repo, folder, plugin name, `rootProject.name` and jar, with the package `com.extantape.returngate`.
- **Default command:** `/returngate`. A server's own command name goes in its private config.
- **What players see:** the destination's display name, set in config.
- **Test servers:** the Minecraft EULA is accepted for throwaway local test servers on 127.0.0.1.
- **Versions:** Minecraft 26.1 and up only, Java 25, `api-version` 26.1, tested on 26.1, 26.2 and 26.3. No 1.21.x support.
- **Paper only:** `paper-api` and `paper-plugin.yml`, not Spigot.
- **Done well, not just done:** what players see and hear should be clear and helpful. That led to the sound cues, cancel messages that say how to try again, and ops being told exactly what's wrong when it isn't set up.
- **One test server at a time:** the test suite runs on one server by default, with a fake status responder for the destination. The two-server mode stays available for proving a transfer between versions.
- **Kids come first:** the permission defaults to ops only, so nobody can leave a server with it until a group is given `returngate.use` on purpose.

## 2026-11-14

- **Name (2026-11-14, owner, D194):** renamed Wayport. It will become a single walk-through gate to another server, with no command, on BlueMap and under HouseRules, in a later release. The owner asked that no old names be kept.

## 2026-11-24

- **Arrival pass (owner, D283):** "Teach Wayport. The entire point of it is to have server to server portal connections that are on brand." Wayport writes the same signed transfer pass Waystation's fargate does, so a guarded server admits its players, and refuses to send anyone when a guarded destination's pass can't be made.
- **Walk-in portal (owner, 2026-11-24):** "Yeah cause we don't want them to use commands in game whenever possible". Players reach the other server by walking into a portal and standing still. The command is for admins (`wayport.admin`). The portal is display entities and particles only: no block changes, nothing breakable, nothing flashing.

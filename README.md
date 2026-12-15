# Wayport

A Paper plugin for server-to-server portals. Players walk into a portal, stand still for 5 seconds and are sent to another server, with no command to type. Moving or taking damage cancels it, so it can't be used to get out of a fight. Admins place and remove portals with `/wayport`.

**Status:** pre-release. 0.5.0 adds an API for other plugins (below): another plugin can ask whether a player may travel and start their trip, always with that player's own `wayport.use`. The `test/api.mjs` bot suite passed 50 of 50 checks on Paper 26.1.2, 26.2 and 26.3 (2026-11-26), with the bots standing still. The older suites were rerun on this build on all three versions and passed: `acceptance` 44/44, 44/44 and 42/42 (26.1.2, 26.2, 26.3), `pass` 22/22, `portal` 33/33. No real game client has used the API.

0.4.0 added the arrival pass and the walk-in portal. On Paper 26.1.2, 26.2 and 26.3 it passed the older bot suite (42 to 44 checks), 22 checks of the pass against the released Waystation 0.7.2 with its arrival guard on, and 33 checks of the portal. On 26.3 the bot is teleported into the portal because bots can't move there. No real game client has used it, so how the portal looks, and a real client carrying the pass cookie across a transfer, are unconfirmed.

Earlier results: It has passed a bot test suite on throwaway Paper 26.1.2, 26.2 and 26.3 servers, each tried as the sending server. The 0.3.0 rename changed only names, and the bot suite passed again under the new name on Paper 26.3 (42 of 42, 2026-11-23). No real game client has been transferred with it yet. See [Testing](#testing).

- Requires Paper 26.1 or newer and Java 25. It's a Paper plugin (`paper-plugin.yml`), built against the 26.1 API with no NMS. It doesn't run on 1.21.x or Spigot. [docs/26x-audit.md](docs/26x-audit.md) says which newer Paper APIs it uses and why. The owner's decisions about it are in [docs/decisions.md](docs/decisions.md).
- Uses the vanilla transfer packet. The destination server needs `accepts-transfers=true` in `server.properties`. The server running Wayport doesn't.
- Players keep their client version when they transfer. If the two servers are on different versions, each needs ViaVersion and ViaBackwards to accept the other's players.

## What it does

1. An admin looks at the ground and runs `/wayport place`. A portal stands there, facing them. `/wayport remove` takes the nearest one away and `/wayport list` shows them all. Portals are saved in `plugins/Wayport/portals.yml` and are rebuilt when their chunk loads, so they survive restarts.
2. A player walks into the portal. Walking through does nothing. They have to stop inside it. A line in chat says where it leads and that they should stand still to go.
3. After about a third of a second of standing still, a 5-second countdown starts. The seconds show in the action bar, with a soft tick each second that rises in pitch, so it can be followed by ear too.
4. The countdown cancels if the player moves more than 0.1 blocks, takes any damage, gets a harmful potion effect, is teleported, dies or logs out. The player hears a low note and reads why it stopped. A canceled countdown doesn't restart while they stay inside: they step out and back in and stand still to try again.
5. At zero Wayport checks that the player still holds `wayport.use`, so a permission taken away during the countdown keeps them here, and checks the destination again. If it's up, a chime plays and the player is transferred. If not, they're told it isn't reachable, that nothing has changed, and to try again in a minute.

Players without `wayport.use` can see the portal. If they step into it they get one plain line saying it isn't open to them yet, and nothing else happens.

There are no homes, teleports, items or player commands, and nothing about the player changes unless the transfer happens. No message to a player names another player.

## What a portal looks like

A tall oval ring of dark purple crying obsidian beads, with a thinner ring of pale sea lantern beads just inside it. Both are display entities lit at full brightness, so the portal reads at night and in caves. A slow drift of particles moves inward from the rim toward the middle: purple reverse portal motes, with an occasional pale spark. A label floats above it with the destination's name and "Stand still to travel". It's about 2.3 blocks wide, 3.4 tall and always upright, turned to face whoever placed it.

Nothing flashes, spins or pulses, and the particle rate is low. It's built from display entities and particles only, so it changes no block, can't be broken, and isn't saved in the world. `portals.particles: false` turns the particles off for a calmer or lighter portal. This look hasn't been seen in a real game client yet.

## For other plugins

A plugin that offers its own way in (a gate, a sign, a menu) asks Wayport instead of running its command. The API is one interface, `com.extantape.wayport.api.WayportApi`, registered with Bukkit's services manager while Wayport is enabled. Its javadoc is the full contract.

```java
WayportApi wayport = Bukkit.getServicesManager().load(WayportApi.class);
if (wayport == null || wayport.apiVersion() < 1) return;   // no Wayport, or one too old: offer nothing
if (wayport.mayUse(player)) showTheWayIn(player);           // ask as often as you like; it changes nothing
// later, once the player has stopped where you want them to wait:
WayportApi.SendResult result = wayport.send(player);        // STARTED means Wayport's countdown is running
```

- **The player's own rights.** `access`, `mayUse` and `send` are answered from the player's own `wayport.use` and Wayport's config. The caller's rights, the console's and an operator's are never lent, and no command is run for anyone. A player Wayport would turn away at a portal is turned away here.
- `access(player)` says why: `ALLOWED`, `NO_PERMISSION` or `NOT_SET_UP`. `mayUse(player)` is the yes or no.
- `send(player)` checks the permission again, then runs the same countdown a portal does, with the same cancels, destination check, arrival pass and transfer. It answers `STARTED`, `ALREADY_COUNTING`, `NO_PERMISSION`, `NOT_SET_UP` or `CLOSED` (the pass key is missing or unsafe). The player hears from Wayport only when a countdown starts or the way is closed. A refusal for permission or setup is silent, so a caller that hides its way in gives nothing away.
- Call it on the main thread. Treat a missing service, an older version or any answer you don't know as no.
- A Paper plugin that names these types lists Wayport under `dependencies.server` in its `paper-plugin.yml` with `join-classpath: true`. A plugin that would sooner not link against Wayport finds the service by the interface's name and calls it by reflection. Waycave does that for the gate in its start chamber.
- `apiVersion()` is 1. It goes up when something is added, and what an existing method means doesn't change. Everything outside `com.extantape.wayport.api` is internal.

## Carrying a pass to a guarded server

A server running Waystation's arrival guard admits a transferred player only with a signed, unused pass in the transfer cookie `waystation:pass`. Give the destination a `pass` section and Wayport stores that pass on the player just before the transfer. Wayport doesn't depend on Waystation: it writes the same version 1 pass (HMAC-SHA256, valid for 60 seconds, a random nonce each time).

```yaml
destination:
  host: "<destination host>"
  port: 25565
  pass:
    server: "<the guard's arrival-guard.name on the destination>"
    key-file: "Waystation/transfer.key"   # relative to plugins/, or an absolute path
```

- `key-file` points at the key both servers share: at least 32 random bytes, readable only by the server's user (`chmod 600`). Wayport reads it each time and never copies it into its config, logs or messages.
- **Fail closed.** With a `pass` section, a key that is missing, shorter than 32 bytes, readable by others or unreadable closes the way. Wayport starts no countdown, tells the player "The way to ... is closed right now. You're staying here, and nothing has changed. Let a server admin know." and logs the reason for admins, without the key. If the key goes away during a countdown, nobody is sent. A `pass` section that is incomplete is a config problem like an empty host.
- With no `pass` section nothing changes: no cookie is stored. A guarded destination will refuse those players.

## Works with

**Requires**

Requires nothing else.

**Required by**

Nothing requires it.

## Install

**Who can travel.** `wayport.use` is the only thing that decides who may leave through a portal or through another plugin's way in. Wayport doesn't consult Posse or any other grouping plugin. Give `wayport.use` only to the groups meant to travel, and leave it off kids' groups unless they are meant to reach the destination. It defaults to ops only.

**With Waycave.** Waycave 0.9.0 and Wayport 0.5.0 go in together: Waycave's gate to another server needs this API, and an older Wayport leaves that gate hidden.

**Logs.** Wayport's log lines never name a player or give the destination's address.

1. Put `Wayport-<version>.jar` in `plugins/` and start the server once.
2. In `plugins/Wayport/config.yml`, set `destination.host`, `destination.port` and `destination.name`.
3. Set `accepts-transfers=true` on the destination server.
4. Restart. Config changes only take effect after a restart.

Until `destination.host` is set, a portal tells players it isn't set up. Ops who step in or run the command are told exactly what's wrong and which file to fix, and the console says so at startup.

## Commands

All of them need `wayport.admin`, which operators have by default.

- `/wayport place` puts a portal where you are looking at the ground, within 8 blocks.
- `/wayport remove [id]` removes the nearest portal, or the one with that id.
- `/wayport list` lists every portal with its id, position and facing.
- `/wayport go` starts a countdown for you without a portal.

## Config

| Setting | Default | What it does |
| --- | --- | --- |
| `destination.name` | `<green>the other server</green>` | The name players see, in MiniMessage. |
| `destination.host`, `port` | empty, `25565` | The address the player's game connects to. |
| `destination.check-host`, `check-port` | empty, `0` | The address this server pings to see if the destination is up. Empty means the same as above. Set it if this server can't reach the destination by its public address. |
| `destination.check-timeout-ms` | `3000` | How long the ping waits. |
| `destination.pass.server`, `destination.pass.key-file` | none | Optional. See above. |
| `portals.max` | `20` | The most portals this server can have. |
| `portals.particles` | `true` | The drift of particles inside each portal. |
| `command.name` | `wayport` | The admin command. |
| `command.aliases` | none | Other names for it. |
| `countdown-seconds` | `5` | How long to stand still. |
| `sounds` | `true` | The tick, chime and cancel sounds. |
| `messages.*` | | Everything players see, in MiniMessage, with `<destination>`, `<seconds>`, `<command>` and `<problem>`. An empty message sends nothing. |

The namespaced form, `/wayport:<name>`, works too. That's Paper, not a second command.

## Permissions

| Permission | Default | Allows |
| --- | --- | --- |
| `wayport.use` | ops | Using the portals, and traveling through another plugin that asks Wayport's API. Give it to the groups that should have it. Players without it see the portals but are told they aren't open to them. |
| `wayport.admin` | ops | The `/wayport` command: `place`, `remove`, `list`, and `go` (start a countdown without a portal). Players without it don't see the command. |

## Known limits

- **A destination that refuses transfers:** the ping can't tell whether the destination has `accepts-transfers=true`. If it doesn't, the player is disconnected with an error instead of arriving. Set it before you install this.
- **Up isn't the same as joinable:** the check only proves a Minecraft server answers. A full server, a whitelist or a ban still turns the player away after they've left.
- **Bedrock players** through Geyser haven't been tested.
- **Older clients on 26.3:** with ViaVersion and ViaBackwards 5.12.2, Paper 26.3 kicked 1.21.11 and 26.1 test bots with "Invalid move player packet" as soon as they moved. That's between Paper and Via, not Wayport, but it may affect real older clients too. It hasn't been tried with a real client.
- **Vehicles:** riding anything that moves cancels the countdown, because the player moves.
- **One destination:** all portals on a server lead to the one destination in `config.yml`.
- **Portals need their chunk loaded:** a portal is rebuilt when someone comes near enough to load it, which is when it matters.
- **Standing in a wall:** a portal is only display entities, so it doesn't stop you walking through the space it stands in. Place it where there is room.

## Testing

`./gradlew build` runs the unit tests: the status ping against fake servers, config parsing, the movement check, and the pass (a fixed test vector, the byte layout and the key file checks). `scripts/verify-pass-against-waystation.sh <TransferPass.java>` compiles Waystation's own `TransferPass` from a copy of its source and checks that it makes the same bytes as Wayport and accepts them.

`test/api.mjs` proves the API with bots on one throwaway server (127.0.0.1:25745, with a fake status responder on 25746). A test-only plugin in `test/caller` makes one API call per console command, typed and by reflection, so every refusal comes from the player's rights and not the caller's. It covers a player without `wayport.use` (refused, told nothing, not sent), an op, a player given `wayport.use` and nothing else, a permission taken away between asking and sending, a second send during a countdown, damage canceling, the destination down, the pass key missing, a server with no destination, and a call off the main thread. Build the caller first with `./gradlew callerJar`. The bots stand still throughout, so it runs the same on 26.3.

`test/portal.mjs` runs the same two servers and proves the portal: placing, the look's entities, no block changed, a player without permission, walking in and standing still, canceling and re-entering, the transfer with the pass, a restart, the way closing when the key is missing, and removing. On Paper 26.1.2 and 26.2 the bot walks into the portal. On 26.3 bots can't move by themselves, so it is teleported into the portal's space and stands still there.

`test/pass.mjs` runs two throwaway servers (25740 and 25741): Wayport on one, the released Waystation with its arrival guard on the other, with a made-up key. It needs `WAYPORT_TEST_WAYSTATION_JAR`. A bot records the cookie Wayport stores and answers the guard's cookie request with it after the transfer.

`test/acceptance.mjs` runs mineflayer bots against one throwaway Paper server on 127.0.0.1:25617, with ViaVersion and ViaBackwards 5.12.2: 26.3 by default, or `WAYPORT_SOURCE=26.2` or `26.1.2`. Wayport sends players back to that same server, and a small fake status responder stands in for the destination's server list ping, so the destination can be made to look up or down. `WAYPORT_TWO_SERVERS=1` also runs a real destination on 25618 (26.2, or 26.3 when Wayport runs on an older version), to prove a transfer between versions. That needs two servers at once. Starting a server means accepting the Minecraft EULA, so you have to say so:

```sh
./gradlew clean build
cd test && npm install && cd ..
node test/fetch-jars.mjs /tmp/wayport-jars
WAYPORT_TEST_JARS=/tmp/wayport-jars WAYPORT_TEST_EULA=accept WAYPORT_TEST_JAVA=<path to Java 25> node test/acceptance.mjs
```

A bot can't follow a transfer by itself. It records the transfer packet, checks the host and port, then reconnects to the destination the way a client does after a transfer.

Version 0.1.0 passed the two-server suite on all three versions, transferring bots from 26.3 to 26.2, and from 26.2 and 26.1.2 to 26.3. Version 0.2.0 changed only what players see and hear, and was tested with one server.

**Passed on all three versions:** the transfer to the configured host and port, and the bot arriving after it; the action bar countdown and its sounds; the cancel message naming the configured command; one countdown however often the command is run; canceling for a mob, another player, fall damage, fire, poison and instant damage, a teleport, death and logging out, with no transfer afterwards; a helpful effect not canceling it; the destination offline, going down mid-countdown, a wrong host and a wrong port, each saying so once with inventory, position, health and effects unchanged; no permission; the console; an empty host, with ops told what to fix; command names and aliases from config; only the one command added; a plugin reload, a data pack reload and a server stop during a countdown.

**Only on 26.1.2 and 26.2:** walking, jumping and repeated head turns. On Paper 26.3 behind ViaVersion 5.12.2, a 1.21.11 or 26.1 bot is kicked for "Invalid move player packet" after its second movement packet, and a single one is never applied. So on 26.3 the bots stand still, and a piston moves the player for the movement test. Wayport checks position the same way on both versions. Whether a real older client has the same trouble on 26.3 is unknown.

**Mocked:** fall damage is applied with `/damage`, because a real fall means moving, which cancels first. In one-server runs the destination's status check is a fake responder, and the transfer goes back to the same server.

**Not tested yet:** a real game client end to end, whether the destination's resource pack replaces this server's cleanly after a transfer, whether the countdown and its sounds are easy to notice, and Bedrock players.

## License

GPL 3.0 only (GPL-3.0-only). Copyright (C) 2026 EXTANT APE. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Releases before this change were MIT and stay MIT.

### What this means for you

A plain summary, not the license itself. The LICENSE file is what counts.

- **Players and server owners:** use it for anything, free, including on a public or paid server. Running it for other people doesn't mean you have to share anything.
- **If you change it for yourself:** go ahead. Changes you keep to yourself stay yours.
- **If you share or sell a copy, changed or not:** give everyone who gets it the full source code under GPL 3.0, and keep the copyright and license notices.
- **If you build it into your own plugin and share that:** your whole plugin has to be GPL 3.0 too.
- **Businesses:** you can use it freely, but you can't ship a closed version.

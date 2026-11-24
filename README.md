# Wayport

A Paper plugin with one command that sends a player to another server after a 5-second countdown. Moving or taking damage cancels it, so it can't be used to get out of a fight.

**Status:** pre-release. 0.4.0 adds the arrival pass (below). It passed 22 bot checks against the released Waystation 0.7.2 with its arrival guard on, with Wayport on Paper 26.1.2, 26.2 and 26.3 and the guarded server on 26.3. No real game client has used it, so a real client carrying the cookie across a transfer is unconfirmed.

Earlier results: It has passed a bot test suite on throwaway Paper 26.1.2, 26.2 and 26.3 servers, each tried as the sending server. The 0.3.0 rename changed only names, and the bot suite passed again under the new name on Paper 26.3 (42 of 42, 2026-11-23). No real game client has been transferred with it yet. See [Testing](#testing).

- Requires Paper 26.1 or newer and Java 25. It's a Paper plugin (`paper-plugin.yml`), built against the 26.1 API with no NMS. It doesn't run on 1.21.x or Spigot. [docs/26x-audit.md](docs/26x-audit.md) says which newer Paper APIs it uses and why. The owner's decisions about it are in [docs/decisions.md](docs/decisions.md).
- Uses the vanilla transfer packet. The destination server needs `accepts-transfers=true` in `server.properties`. The server running Wayport doesn't.
- Players keep their client version when they transfer. If the two servers are on different versions, each needs ViaVersion and ViaBackwards to accept the other's players.

## What it does

1. A player runs the command. Wayport checks the destination is up and starts a 5-second countdown. The seconds show in the action bar, with a soft tick each second that rises in pitch, so it can be followed by ear too.
2. The countdown cancels if the player moves more than 0.1 blocks, takes any damage, gets a harmful potion effect, is teleported, dies or logs out. Turning your head doesn't count. The player hears a low note and reads why it stopped and how to try again: "Return cancelled: you moved. Stand still and run /wayport again."
3. At zero it checks the destination again. If it's up, a chime plays and the player is transferred. If not, they're told it isn't reachable, that nothing has changed, and to try again in a minute.

That's all it does. There are no homes, teleports, items or admin commands, and nothing about the player changes unless the transfer happens. Running the command again during a countdown doesn't start a second one.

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

## Install

1. Put `Wayport-<version>.jar` in `plugins/` and start the server once.
2. In `plugins/Wayport/config.yml`, set `destination.host`, `destination.port` and `destination.name`.
3. Set `accepts-transfers=true` on the destination server.
4. Restart. Config changes only take effect after a restart.

Until `destination.host` is set, the command tells players it isn't set up. Ops who run it are told exactly what's wrong and which file to fix, and the console says so at startup.

## Config

| Setting | Default | What it does |
| --- | --- | --- |
| `destination.name` | `<green>the other server</green>` | The name players see, in MiniMessage. |
| `destination.host`, `port` | empty, `25565` | The address the player's game connects to. |
| `destination.check-host`, `check-port` | empty, `0` | The address this server pings to see if the destination is up. Empty means the same as above. Set it if this server can't reach the destination by its public address. |
| `destination.check-timeout-ms` | `3000` | How long the ping waits. |
| `destination.pass.server`, `destination.pass.key-file` | none | Optional. See above. |
| `command.name` | `wayport` | The command. |
| `command.aliases` | none | Other names for it. |
| `countdown-seconds` | `5` | How long to stand still. |
| `sounds` | `true` | The tick, chime and cancel sounds. |
| `messages.*` | | Everything players see, in MiniMessage, with `<destination>`, `<seconds>`, `<command>` and `<problem>`. An empty message sends nothing. |

The namespaced form, `/wayport:<name>`, works too. That's Paper, not a second command.

## Permissions

| Permission | Default | Allows |
| --- | --- | --- |
| `wayport.use` | ops | Using the command. Give it to the groups that should have it. Players without it don't see the command. |

## Known limits

- **A destination that refuses transfers:** the ping can't tell whether the destination has `accepts-transfers=true`. If it doesn't, the player is disconnected with an error instead of arriving. Set it before you install this.
- **Up isn't the same as joinable:** the check only proves a Minecraft server answers. A full server, a whitelist or a ban still turns the player away after they've left.
- **Bedrock players** through Geyser haven't been tested.
- **Older clients on 26.3:** with ViaVersion and ViaBackwards 5.12.2, Paper 26.3 kicked 1.21.11 and 26.1 test bots with "Invalid move player packet" as soon as they moved. That's between Paper and Via, not Wayport, but it may affect real older clients too. It hasn't been tried with a real client.
- **Vehicles:** riding anything that moves cancels the countdown, because the player moves.

## Testing

`./gradlew build` runs the unit tests: the status ping against fake servers, config parsing, the movement check, and the pass (a fixed test vector, the byte layout and the key file checks). `scripts/verify-pass-against-waystation.sh <TransferPass.java>` compiles Waystation's own `TransferPass` from a copy of its source and checks that it makes the same bytes as Wayport and accepts them.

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

**Passed on all three versions:** the transfer to the configured host and port, and the bot arriving after it; the action bar countdown and its sounds; the cancel message naming the configured command; one countdown however often the command is run; cancelling for a mob, another player, fall damage, fire, poison and instant damage, a teleport, death and logging out, with no transfer afterwards; a helpful effect not cancelling it; the destination offline, going down mid-countdown, a wrong host and a wrong port, each saying so once with inventory, position, health and effects unchanged; no permission; the console; an empty host, with ops told what to fix; command names and aliases from config; only the one command added; a plugin reload, a data pack reload and a server stop during a countdown.

**Only on 26.1.2 and 26.2:** walking, jumping and repeated head turns. On Paper 26.3 behind ViaVersion 5.12.2, a 1.21.11 or 26.1 bot is kicked for "Invalid move player packet" after its second movement packet, and a single one is never applied. So on 26.3 the bots stand still, and a piston moves the player for the movement test. Wayport checks position the same way on both versions. Whether a real older client has the same trouble on 26.3 is unknown.

**Mocked:** fall damage is applied with `/damage`, because a real fall means moving, which cancels first. In one-server runs the destination's status check is a fake responder, and the transfer goes back to the same server.

**Not tested yet:** a real game client end to end, whether the destination's resource pack replaces this server's cleanly after a transfer, whether the countdown and its sounds are easy to notice, and Bedrock players.

## License

MIT. See [LICENSE](LICENSE).

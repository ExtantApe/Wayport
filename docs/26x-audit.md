# 26.x audit

ReturnGate targets Paper 26.1 and up, built with Java 25 against `paper-api` 26.1.2, with `api-version: '26.1'` in `paper-plugin.yml`. It doesn't support 1.21.x. This note says what uses newer Paper APIs and what stays as it is, and why. Checked against Paper's developer docs on 2026-11-07.

## Uses the current APIs

- **`paper-plugin.yml`:** a Paper plugin, not a Bukkit one, as the owner's standards require. Paper's docs still call it experimental. ReturnGate needs nothing from it beyond the name, main class and permission, and Paper plugins have no `commands:` section, which suits a command registered through Brigadier.
- **Commands:** registered with Brigadier through `JavaPlugin#registerCommand` and a `BasicCommand`, not a `commands:` section in `plugin.yml`. That's what lets the command name and aliases come from config. The command declares its permission, so players without it don't see it in tab completion at all.
- **Text:** every message is an Adventure component parsed from MiniMessage. Nothing uses legacy `§` colour codes.
- **Sounds:** Adventure `Sound`s by key, played to the player alone with `Sound.Emitter.self()`. No Bukkit `Sound` enum, whose constants shift between versions.
- **Transfer:** `Player#transfer(host, port)` sends the vanilla transfer packet. No NMS, no proxy and no plugin messaging channel.
- **Harmful effects:** `PotionEffectType#getCategory()` tells harmful effects from helpful ones, so a list of effect names isn't needed.
- **Java 25:** records for settings, pattern matching in `instanceof`, unnamed variables (`_`) for caught exceptions that are ignored on purpose.

## Stays as it is

- **The status ping:** Paper has no API for asking another server if it's up, so `StatusPing` speaks the server list protocol over a plain socket. It's small and has its own tests.
- **The countdown:** a Bukkit scheduler task per countdown, checking position each tick. Paper's newer schedulers are for Folia's regions. ReturnGate doesn't claim Folia support.
- **Display entities, dialogs, data components and registries:** nothing in ReturnGate uses items or shows anything beyond chat and the action bar, so none of these would make it simpler.

## Tested on

Paper 26.1.2, 26.2 and 26.3, each as the sending server, with bots. See the README's Testing section for what passed and what was mocked.

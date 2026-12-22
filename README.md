# MonthlyEnd

A Paper plugin that adds a second End to a Minecraft server: the **Monthly Reset End**, which wipes itself on the 1st of every month and comes back with a fresh dragon fight and fresh End cities. When a player walks into an End portal, a menu asks which End they want to visit before they're sent anywhere.

> [!WARNING]
> **We haven't tested this plugin with real players yet, and we don't recommend installing it anywhere except a test server.** So far it has only been run on a local test server with an automated bot player (see [tests](tests/README.md)). The Bedrock menu hasn't been tried at all. The plugin deletes a world folder every month, so a bug could cost players their items or builds. Back up your world before trying it, and wait for a release that says it's been tested.

> [!NOTE]
> This isn't meant to be a mainstream plugin. We built it for our own use on the [Informal Lounge LegacySMP server](https://informallounge.com/legacysmp), so features and priorities follow what our server needs. We saw no reason to keep it private, so you're welcome to use it, fork it, and change it however you like.

## Why we made it

LegacySMP's End has been played on for a long time. Players have flown tens of thousands of blocks out, most End cities near spawn have been looted, and the elytras are long gone. New players have little reason to go there, and the dragon fight only happens once. We didn't want to reset the original End, because people have built there.

So we kept the original End as it is and added a second one next to it that resets every month. Anyone who wants the dragon fight, elytras or End city loot goes to the Monthly Reset End. Anyone who wants to build somewhere permanent stays in the original.

We also wanted it to be easy for everyone, on Java and Bedrock (our server runs Geyser and Floodgate), without memorizing commands. That's why the choice is a menu that pops up at the portal, not a command.

## What players see

- **A menu at every End portal.** Walking into an End portal in the overworld opens a menu instead of teleporting right away:
  - **Permanent End:** the original End. Builds there stay forever.
  - **Monthly Reset End:** a fresh dragon fight and End cities every month. The menu shows how long until the next reset.
  - Java players get a chest-style menu. Bedrock players (through Floodgate) get a native form with two buttons.
  - Closing the menu cancels. Step out of the portal and back in to choose again.
- Both choices land on the usual obsidian platform at 100, 49, 0, just like vanilla.
- **Leaving.** The Monthly End's exit portal sends you to your bed or respawn anchor, or the world spawn, like vanilla.
- **No homes in the Monthly End.** `/sethome` and similar commands are blocked there, since the world is wiped every month.
- **Warnings.** Chat warnings go out 24 hours, 1 hour, 10 minutes and 1 minute before the reset.

## The monthly reset

- **When.** 05:00 on the 1st of every month, America/New_York time by default.
- **What happens.** Anyone inside is sent back first, then the world is deleted and recreated: a new dragon, a new egg, and End cities with their elytras again.
- **Missed resets.** If the server was off at reset time, the reset runs at the next startup, before the world loads.
- **Players who were offline inside.** Anyone who logged off in the Monthly End and comes back after a reset is sent to their bed or the world spawn, with a message saying why. Without this, Paper would place them in the overworld at their old End coordinates.
- **Same layout or a new one.** `seed-mode: keep` (the default) brings back the same islands and End cities every month, so players learn where the elytras are. `new` makes a new layout each month.

## Requirements

- Paper 26.3. It's built against `26.3.build.277-stable`. Other versions haven't been tried.
- Java 25, which Paper 26.3 already needs.
- Optional: [Floodgate](https://geysermc.org/wiki/floodgate/) for the Bedrock form. Without it, Bedrock players get the chest menu through Geyser.

## Installing (test servers only, for now)

1. **Back up the world.**
2. Download the jar from the [build artifacts](https://github.com/InformalLounge/legacysmp-monthly-end/actions) or build it yourself (below), put it in `plugins/`, and restart.
3. Check the startup log for `Loaded monthly_end (... dragon battle true)` and run `/monthlyend status`.
4. If you use a land-claim plugin, turn claims off in the `monthly_end` world, so nobody claims land that gets wiped.

## Configuration

`plugins/MonthlyEnd/config.yml`:

| Setting | Default | What it does |
|---|---|---|
| `world-name` | `monthly_end` | Name of the monthly End world |
| `timezone` | `America/New_York` | Time zone for the reset |
| `reset-hour` | `5` | Hour of the reset on the 1st (24-hour clock) |
| `seed-mode` | `keep` | `keep` = same layout every month, `new` = new layout each month |
| `warnings-minutes` | `[1440, 60, 10, 1]` | When to warn in chat before a reset |
| `blocked-commands` | `[sethome, esethome, createhome, ecreatehome]` | Commands blocked inside the monthly End |
| `text.*` | | Every message, menu title and button label |

## Commands

Players don't need any. For admins (permission `monthlyend.admin`, ops by default):

- `/monthlyend status`: the world, reset count, next reset, players inside
- `/monthlyend reset confirm`: reset the Monthly End now
- `/monthlyend reload`: reload the config (changing `world-name` needs a restart)

## How it works on Paper 26.x

These are things we found while building it. They matter if you change the code:

- **Where the world lives.** An extra world isn't a separate folder next to `world/` anymore. It lives inside the main world, at `world/dimensions/minecraft/monthly_end/`. The plugin only ever deletes that exact folder, and refuses if the path is anything else or belongs to a loaded world.
- **The world ID.** It's stored in `monthly_end/data/paper/metadata.dat` and only written when the world saves. The plugin saves right after creating the world, so a crash can't lose it.
- **Why offline players need handling.** Paper remembers each player's world by that ID. A reset makes a new world with a new ID, so on its own Paper would drop returning players into the overworld at their End coordinates. The plugin keeps its own list of who is in the Monthly End (`plugins/MonthlyEnd/visitors.yml`) and picks the spawn spot in `AsyncPlayerSpawnLocationEvent`.
- **The dragon fight.** An extra End world gets a working fight (dragon, exit portal, egg). A safety check removes any extra dragon if one ever appears.

## Building

```sh
mvn package          # needs Java 25; the jar ends up in target/
```

Every push builds the jar in GitHub Actions. Pushing a tag like `v0.1.0` publishes a release with the jar attached.

## License

[MIT](LICENSE)

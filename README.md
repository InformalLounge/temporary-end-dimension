# TemporaryEnd

A Paper plugin that adds a second End to a Minecraft server: a **Temporary End** that wipes itself on a schedule you choose and comes back with a fresh dragon fight and fresh End cities. When a player walks into an End portal, a menu asks which End they want to visit before they're sent anywhere. The normal End is never touched.

> [!WARNING]
> **We haven't tested this plugin with real players yet, and we don't recommend installing it anywhere except a test server.** So far it has only run on a local test server with an automated bot player (see [tests](tests/README.md)). The Bedrock menu hasn't been tried at all. The plugin deletes a world folder on every reset, so a bug could cost players their items or builds. Back up your world before trying it, and wait for a release that says it's been tested.

> [!NOTE]
> This isn't meant to be a mainstream plugin. We built it for our own use on the [Informal Lounge LegacySMP server](https://informallounge.com/legacysmp), so features and priorities follow what our server needs. We saw no reason to keep it private, so you're welcome to use it, fork it, and change it however you like.

## Why we made it

LegacySMP's End has been played on for a long time. Players have flown tens of thousands of blocks out, most End cities near spawn have been looted, and the elytras are long gone. New players have little reason to go there, and the dragon fight only happens once. We didn't want to reset the original End, because people have built there.

So we kept the original End as it is and added a second one next to it that resets every month. On LegacySMP it's called the Monthly Reset End and resets at 05:00 Eastern on the 1st (the config we use is [below](#our-config)). Anyone who wants the dragon fight, elytras or End city loot goes there. Anyone who wants to build somewhere permanent stays in the original.

We also wanted it to be easy for everyone, on Java and Bedrock (our server runs Geyser and Floodgate), without memorizing commands. That's why the choice is a menu that pops up at the portal, not a command.

## What players see

- **A menu at every End portal.** Walking into an End portal in the overworld opens a menu instead of teleporting right away:
  - **Permanent End:** the original End. Builds there stay forever.
  - **Temporary End:** a fresh dragon fight and End cities after every reset. The menu shows when the next reset is.
  - Java players get a chest-style menu. Bedrock players (through Floodgate) get a native form with two buttons.
  - Closing the menu cancels. Step out of the portal and back in to choose again.
- Both choices land on the usual obsidian platform at 100, 49, 0, just like vanilla.
- **Leaving.** The Temporary End's exit portal sends you to your bed or respawn anchor, or the world spawn, like vanilla.
- **No homes in the Temporary End.** `/sethome` and similar commands are blocked there, since the world gets wiped.
- **Warnings.** Chat warnings go out before each reset (24 hours, 1 hour, 10 minutes and 1 minute by default).
- Every name, label and message can be changed in the config.

## Resets

- **When.** Whatever schedule you set: every few hours, days, weeks or months from a starting date and time, or `never` for manual resets only (see [Configuration](#configuration)).
- **What happens.** Anyone inside is sent back first, then the world is deleted and recreated: a new dragon, a new egg, and End cities with their elytras again.
- **Missed resets.** If the server was off when a reset was due, the reset runs at the next startup, before the world loads.
- **Players who were offline inside.** Anyone who logged off in the Temporary End and comes back after a reset is sent to their bed or the world spawn, with a message saying why. Without this, Paper would place them in the overworld at their old End coordinates.
- **Changing the schedule never causes a reset.** The current world stays, and the next reset follows the new schedule.
- **Same layout or a new one.** `seed-mode: keep` (the default) brings back the same islands and End cities after every reset, so players learn where the elytras are. `new` makes a new layout each time.
- **By hand.** `/temporaryend reset confirm` resets it at any time.

## Requirements

- Paper 26.3. It's built against `26.3.build.277-stable`. Other versions haven't been tried.
- Java 25, which Paper 26.3 already needs.
- Optional: [Floodgate](https://geysermc.org/wiki/floodgate/) for the Bedrock form. Without it, Bedrock players get the chest menu through Geyser.

## Installing (test servers only, for now)

1. **Back up the world.**
2. Download the jar from the [build artifacts](https://github.com/InformalLounge/temporary-end-dimension/actions) or build it yourself (below), put it in `plugins/`, and restart.
3. Check the startup log for `Loaded temporary_end (... dragon battle true)` and the `Reset schedule:` line, then run `/temporaryend status`.
4. If you use a land-claim plugin, turn claims off in the `temporary_end` world, so nobody claims land that gets wiped.

## Configuration

`plugins/TemporaryEnd/config.yml`:

| Setting | Default | What it does |
|---|---|---|
| `world-name` | `temporary_end` | Name of the temporary End world |
| `reset.every` | `1 month` | How often it resets: a whole number and `minutes`, `hours`, `days`, `weeks` or `months`, or `never` |
| `reset.starting` | `2026-01-01 05:00` | The first reset (`YYYY-MM-DD HH:MM`, 24-hour clock); later ones follow every `reset.every` after it |
| `reset.timezone` | `America/New_York` | Time zone for `reset.starting` |
| `seed-mode` | `keep` | `keep` = same layout after every reset, `new` = new layout each time |
| `warnings-minutes` | `[1440, 60, 10, 1]` | When to warn in chat before a reset |
| `blocked-commands` | `[sethome, esethome, createhome, ecreatehome]` | Commands blocked inside the temporary End |
| `text.*` | | Every message, menu title and button label |

Some schedules:

| You want | `every` | `starting` |
|---|---|---|
| 05:00 on the 1st of every month | `1 month` | `2026-01-01 05:00` |
| Every Saturday at 05:00 | `1 week` | `2026-01-03 05:00` (a Saturday) |
| Every other Sunday at midnight | `2 weeks` | `2026-01-04 00:00` (a Sunday) |
| Once a season | `3 months` | `2026-03-01 05:00` |
| Every day at 06:00 | `1 day` | `2026-01-01 06:00` |
| Only when an admin says so | `never` | (ignored) |

Days, weeks and months keep the same local time when daylight saving changes. After editing the config, `/temporaryend reload` applies it without a restart (except `world-name`).

### Our config

What LegacySMP uses: monthly, 05:00 Eastern on the 1st, with the Temporary End named the Monthly Reset End.

```yaml
reset:
  every: 1 month
  starting: "2026-01-01 05:00"
  timezone: America/New_York
text:
  temporary-name: "Monthly Reset End"
  temporary-lore:
    - "Fresh dragon fight and End cities every month."
    - "Everything here is wiped on the 1st."
    - "Next reset: {time}."
  bedrock-content: "Pick a destination. The Monthly Reset End is wiped on the 1st of every month (next reset: {time})."
  resetting: "The Monthly Reset End is resetting right now. Try again in a moment."
  warning: "The Monthly Reset End resets in {time}. Anything left there will be wiped."
  reset-done: "The Monthly Reset End has been reset. A new dragon awaits!"
  evacuated: "The Monthly Reset End is resetting, so you were sent back."
  stale-login: "The Monthly Reset End was reset while you were away, so you were sent back."
  blocked-command: "You can't use that in the Monthly Reset End, because it is wiped every month."
```

## Commands

Players don't need any. For admins (permission `temporaryend.admin`, ops by default), also available as `/tempend`:

- `/temporaryend status`: the world, number of resets, players inside, the schedule and the next reset
- `/temporaryend reset confirm`: reset the Temporary End now
- `/temporaryend reload`: reload the config (changing `world-name` needs a restart)

## How it works on Paper 26.x

These are things we found while building it. They matter if you change the code:

- **Where the world lives.** An extra world isn't a separate folder next to `world/` anymore. It lives inside the main world, at `world/dimensions/minecraft/temporary_end/`. The plugin only ever deletes that exact folder, and refuses if the path is anything else or belongs to a loaded world.
- **The world ID.** It's stored in `temporary_end/data/paper/metadata.dat` and only written when the world saves. The plugin saves right after creating the world, so a crash can't lose it.
- **Why offline players need handling.** Paper remembers each player's world by that ID. A reset makes a new world with a new ID, so on its own Paper would drop returning players into the overworld at their End coordinates. The plugin keeps its own list of who is in the Temporary End (`plugins/TemporaryEnd/visitors.yml`) and picks the spawn spot in `AsyncPlayerSpawnLocationEvent`.
- **The dragon fight.** An extra End world gets a working fight (dragon, exit portal, egg). A safety check removes any extra dragon if one ever appears.

## Building

```sh
mvn package          # needs Java 25; the jar ends up in target/
```

Every push builds the jar in GitHub Actions. Pushing a tag like `v0.1.0` publishes a release with the jar attached.

## License

[MIT](LICENSE)

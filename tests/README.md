# Tests

## Schedule math

`schedule.jsh` checks the reset schedule on its own: monthly, weekly, daily across a daylight-saving change, every 6 hours, every 30 minutes, months that start on the 31st, a start date in the future, `never`, bad input, and 20,000 random points in time. It needs no server:

```sh
mvn package
jshell --class-path target/classes tests/schedule.jsh
```

## In game

`bot/test.js` is an end-to-end test: a [mineflayer](https://github.com/PrismarineJS/mineflayer) bot joins a throwaway Paper server, walks into an End portal, uses the menu and checks where it ends up. **Only run it against a test server.** It builds an End portal at 0, 100, 0 in the overworld, gives the bot op, and resets the temporary End several times.

### Setup

1. A Paper 26.3 server with `online-mode=false`, RCON on (`enable-rcon=true`, `rcon.port=25598`, `rcon.password=testonly`) and `server-port=25599`.
2. In `plugins/`: the TemporaryEnd jar, plus ViaVersion and ViaBackwards (mineflayer speaks 1.21.4, not 26.3).
3. `cd tests/bot && npm install && npm test`

Change the defaults with `MC_HOST`, `MC_PORT`, `RCON_HOST`, `RCON_PORT` and `RCON_PASSWORD`.

### What it checks

- The menu opens on entering an overworld End portal and shows both choices, while the player waits in the sealed waiting room.
- Each choice lands in the right End, on the obsidian platform.
- A dragon spawns in the temporary End, and `/sethome` is blocked there.
- The temporary End's exit portal and the vanilla End's exit both go back to the overworld.
- Closing the menu sends you back to the overworld with a message, and it doesn't reopen until you step into the portal again.
- A live reset sends players out with a message.
- Logging in after a reset sends you back with a message.

It doesn't cover Bedrock (the Floodgate form), the 60-second waiting-room timeout or a real 26.3 client. The Bedrock form was tested by hand on a copy of LegacySMP. Scheduled resets were checked by hand with `every: 2 minutes`; see the main README.

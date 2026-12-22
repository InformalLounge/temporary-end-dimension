# Tests

`bot/test.js` is an end-to-end test: a [mineflayer](https://github.com/PrismarineJS/mineflayer) bot joins a throwaway Paper server, walks into an End portal, uses the menu and checks where it ends up. **Only run it against a test server.** It builds an End portal at 0, 100, 0 in the overworld, gives the bot op, and resets the monthly End several times.

## Setup

1. A Paper 26.3 server with `online-mode=false`, RCON on (`enable-rcon=true`, `rcon.port=25598`, `rcon.password=testonly`) and `server-port=25599`.
2. In `plugins/`: the MonthlyEnd jar, plus ViaVersion and ViaBackwards (mineflayer speaks 1.21.4, not 26.3).
3. `cd tests/bot && npm install && npm test`

Change the defaults with `MC_HOST`, `MC_PORT`, `RCON_HOST`, `RCON_PORT` and `RCON_PASSWORD`.

## What it checks

The menu opens on entering an overworld End portal and shows both choices; each choice lands in the right End on the obsidian platform; a dragon spawns in the monthly End; `/sethome` is blocked there; the monthly End's exit portal and the vanilla End's exit both go back to the overworld; closing the menu cancels and it doesn't reopen until you step out; a live reset sends players out with a message; logging in after a reset sends you back with a message.

It doesn't cover Bedrock (the Floodgate form) or a real 26.3 client.

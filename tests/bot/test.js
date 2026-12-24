// End-to-end test of TemporaryEnd with a bot player. See tests/README.md.
// WARNING: builds an End portal at 0,100,0 in the overworld and resets the temporary End. Test servers only.
const mineflayer = require('mineflayer');
const { execFileSync } = require('child_process');
const RCON = __dirname + '/rcon.py';
const HOST = process.env.MC_HOST || '127.0.0.1';
const PORT = +(process.env.MC_PORT || 25599);
const rcon = (...cmds) => execFileSync('python3', ['-I', RCON, ...cmds]).toString().trim();
const sleep = ms => new Promise(r => setTimeout(r, ms));
const results = [];
const check = (name, ok, extra = '') => { results.push(`${ok ? 'PASS' : 'FAIL'}  ${name}${extra ? '  (' + extra + ')' : ''}`); console.log(results.at(-1)); };

function where() {
  const r = rcon('minecraft:execute in minecraft:temporary_end_waiting_room if entity @a[name=TestBot,x=-30000000,y=-512,z=-30000000,dx=60000000,dy=2000,dz=60000000]');
  if (r.includes('passed')) return 'waiting_room';
  const a = rcon('minecraft:execute in minecraft:temporary_end if entity @a[name=TestBot,x=-30000000,y=-512,z=-30000000,dx=60000000,dy=2000,dz=60000000]');
  const b = rcon('minecraft:execute in minecraft:the_end if entity @a[name=TestBot,x=-30000000,y=-512,z=-30000000,dx=60000000,dy=2000,dz=60000000]');
  const c = rcon('minecraft:execute in minecraft:overworld if entity @a[name=TestBot,x=-30000000,y=-512,z=-30000000,dx=60000000,dy=2000,dz=60000000]');
  if (a.includes('passed')) return 'temporary_end';
  if (b.includes('passed')) return 'the_end';
  if (c.includes('passed')) return 'overworld';
  return '?';
}

function connect() {
  return new Promise((res, rej) => {
    const bot = mineflayer.createBot({ host: HOST, port: PORT, username: 'TestBot', version: '1.21.4', auth: 'offline' });
    bot.chatLog = [];
    bot.on('messagestr', m => bot.chatLog.push(m));
    bot.once('spawn', () => res(bot));
    bot.once('error', rej);
    bot.once('kicked', r => rej(new Error('kicked ' + JSON.stringify(r))));
  });
}

const waitWindow = (bot, ms = 8000) => new Promise(res => {
  const t = setTimeout(() => res(null), ms);
  bot.once('windowOpen', w => { clearTimeout(t); res(w); });
});

function buildOverworldPortal() {
  rcon('minecraft:execute in minecraft:overworld run forceload add 0 0',
       'minecraft:execute in minecraft:overworld run fill -3 99 -3 5 99 5 minecraft:stone',
       'minecraft:execute in minecraft:overworld run fill -3 100 -3 5 104 5 minecraft:air',
       'minecraft:execute in minecraft:overworld run fill 0 100 0 2 100 2 minecraft:end_portal');
}
const jumpIn = () => rcon('minecraft:execute in minecraft:overworld run tp TestBot 1.5 102 1.5');
const standAside = () => rcon('minecraft:execute in minecraft:overworld run tp TestBot -2.5 100 -2.5');

(async () => {
  rcon('op TestBot', 'gamemode survival TestBot');
  let bot = await connect();
  await sleep(2000);
  rcon('gamemode survival TestBot', 'effect give TestBot minecraft:resistance 600 255 true');
  buildOverworldPortal();
  standAside(); await sleep(1500);

  // 1. menu appears, contents
  let wp = waitWindow(bot); jumpIn(); let w = await wp;
  check('menu opens on entering an overworld End portal', !!w, w && JSON.stringify(w.title).slice(0, 80));
  const name = s => { const it = w && w.slots[s]; if (!it) return null; return JSON.stringify(it.customName ?? it.nbt ?? it.name).slice(0, 400); };
  check('slot 11 = Permanent End', (name(11) || '').includes('Permanent End'), name(11));
  check('slot 15 = Temporary End', (name(15) || '').includes('Temporary End'), name(15));
  check('waits in the sealed waiting room while choosing', where() === 'waiting_room', where());

  // 2. pick temporary
  await bot.clickWindow(15, 0, 0); await sleep(3000);
  check('picking Temporary lands in temporary_end', where() === 'temporary_end', where());
  const pos = bot.entity.position;
  check('arrives on the obsidian platform near 100,49,0', Math.abs(pos.x - 100.5) < 2 && Math.abs(pos.z - 0.5) < 2 && pos.y > 47 && pos.y < 51, `${pos.x.toFixed(1)},${pos.y.toFixed(1)},${pos.z.toFixed(1)}`);
  await sleep(6000);
  const dragon = rcon('minecraft:execute in minecraft:temporary_end if entity @e[type=minecraft:ender_dragon,x=-500,y=-64,z=-500,dx=1000,dy=400,dz=1000]');
  check('ender dragon spawned in temporary_end', dragon.includes('passed'), dragon);

  // 3. blocked command
  bot.chatLog.length = 0; bot.chat('/sethome test'); await sleep(1500);
  check('/sethome blocked in temporary_end', bot.chatLog.some(m => m.includes("can't use that")), bot.chatLog.join(' | ').slice(0, 120));

  // 4. exit portal → overworld
  rcon(`minecraft:execute in minecraft:temporary_end run setblock ${Math.floor(pos.x)} ${Math.floor(pos.y)} ${Math.floor(pos.z)} minecraft:end_portal`);
  await sleep(3000);
  check('End portal inside temporary_end sends you to the overworld', where() === 'overworld', where());

  // 5. close without choosing → sent back out of the waiting room with a message, no reopen
  standAside(); await sleep(1500);
  wp = waitWindow(bot); jumpIn(); w = await wp;
  bot.chatLog.length = 0;
  bot.closeWindow(w); await sleep(1500);
  check('closing the menu cancels with a message', bot.chatLog.some(m => m.includes('Step into the portal again')), bot.chatLog.join(' | ').slice(0, 120));
  const again = await waitWindow(bot, 4000);
  check('closing the menu sends you back to the overworld, and the menu does not reopen', !again && where() === 'overworld', where());

  // 6. step out + back in → reopen → pick permanent
  standAside(); await sleep(1500);
  wp = waitWindow(bot); jumpIn(); w = await wp;
  check('menu reopens after stepping out and back in', !!w);
  await bot.clickWindow(11, 0, 0); await sleep(3000);
  check('picking Permanent lands in the vanilla the_end', where() === 'the_end', where());

  // 7. back to overworld via vanilla exit (portal block in the_end) and go to the temporary End for the reset test
  const p2 = bot.entity.position;
  rcon(`minecraft:execute in minecraft:the_end run setblock ${Math.floor(p2.x)} ${Math.floor(p2.y)} ${Math.floor(p2.z)} minecraft:end_portal`);
  await sleep(4000);
  check('vanilla End exit portal still goes to the overworld', where() === 'overworld', where());
  standAside(); await sleep(1500);
  wp = waitWindow(bot); jumpIn(); w = await wp; await bot.clickWindow(15, 0, 0); await sleep(3000);
  bot.chatLog.length = 0;
  rcon('temporaryend reset confirm'); await sleep(3000);
  check('reset with a player inside evacuates them to the overworld', where() === 'overworld', where());
  check('evacuated player is told why', bot.chatLog.some(m => m.includes('resetting')), bot.chatLog.join(' | ').slice(0, 160));

  // 8. stale login: be in the temporary End, log off, reset, log back in
  standAside(); await sleep(1500);
  wp = waitWindow(bot); jumpIn(); w = await wp; await bot.clickWindow(15, 0, 0); await sleep(3000);
  check('back in temporary_end before logging off', where() === 'temporary_end');
  bot.quit(); await sleep(3000);
  rcon('temporaryend reset confirm'); await sleep(2000);
  bot = await connect(); await sleep(3000);
  check('logging in after a reset puts you back in the overworld', where() === 'overworld', where());
  check('stale-login player is told why', bot.chatLog.some(m => m.includes('reset while you were away')), bot.chatLog.join(' | ').slice(0, 160));

  bot.quit();
  console.log('\n' + results.join('\n'));
  console.log(`\n${results.filter(r => r.startsWith('PASS')).length}/${results.length} passed`);
  process.exit(0);
})().catch(e => { console.error('ERROR', e); console.log(results.join('\n')); process.exit(1); });

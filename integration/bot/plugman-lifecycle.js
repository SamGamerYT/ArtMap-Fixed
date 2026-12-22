import assert from 'node:assert/strict';
import { Vec3 } from 'vec3';
import * as H from './probe.js';
import * as E from './easel.js';
import * as M from './menus.js';

const player = 'PlugManArtist';
const title = 'PlugManRuntime';
const watchdog = setTimeout(() => process.exit(2), 150000);
await H.connectRcon();
const bot = H.makeBot(player);

async function operate(command, expected) {
  assert.match(await H.rc('plugman ' + command + ' ArtMap'), expected);
}

try {
  await H.spawned(bot);
  bot.on('message', msg => console.log('[server]', msg.toString()));
  await H.rc('op ' + player, true);
  await H.rc('gamemode survival ' + player, true);
  const origin = new Vec3(104, bot.entity.position.floored().y, 104);
  await H.stage(bot, player, origin);
  await H.rc('give ' + player + ' diamond 7', true);
  const easel = await E.placeEasel(bot, player, origin);
  await H.rc(`tp ${player} ${origin.x + .5} ${origin.y} ${origin.z - .5} 180 0`, true);
  await H.sleep(800);
  await E.mountCanvasAndRide(bot, easel);
  // The stand is displaced 0.4 blocks toward the painter. Read its facing from the
  // observed position so a server that chose a different cardinal direction still tests the same cells.
  const localX = easel.position.x - Math.floor(easel.position.x);
  const localZ = easel.position.z - Math.floor(easel.position.z);
  const yawOffset = localZ < .2 ? 0 : localZ > .8 ? 180 : localX < .2 ? -90 : 90;
  const aim = yaw => ((yaw + yawOffset + 180) % 360 + 360) % 360 - 180;

  async function selectRedDye() {
    const red = bot.inventory.items().find(item => item.name === 'red_dye');
    assert(red, 'painting kit is missing red dye');
    await bot.equip(red, 'hand');
    await H.sleep(200);
  }

  await selectRedDye();
  bot.physicsEnabled = false;
  bot._client.write('look', {
    yaw: aim(-24.530533), pitch: -16.000542, onGround: false,
    flags: { onGround: false, hasHorizontalCollision: false },
  });
  bot.swingArm('right');
  await H.sleep(250);
  // Keep one session active and its artwork unsigned throughout this unload.
  assert(await H.isRiding(player));
  await operate('unload', /has been unloaded/);
  assert(await H.waitUntil(async () => !await H.isRiding(player)), 'unload left the player riding');
  assert.equal(await H.serverCount(player, 'diamond'), 7);
  const { x, y, z } = easel.position;
  const props = 'x=' + x + ',y=' + y + ',z=' + z + ',distance=..4';
  const testStands = 'execute if entity @e[type=armor_stand,' + props + ']';
  assert.match(await H.rc(testStands), /count: 1\b/i, 'temporary seat or marker survived, or easel disappeared');
  assert.match(await H.rc('data get entity @e[type=item_frame,limit=1,' + props + '] Item.id'), /filled_map/);
  console.log('PASS active unload restored inventory and removed temporary entities');

  await operate('load', /has been loaded/);
  bot.physicsEnabled = true;
  await H.rc('artmap give ' + player + ' paintbrush 1', true);
  for (let attempt = 0; attempt < 5 && !await H.isRiding(player); attempt++) {
    await E.interactAtEasel(bot, easel);
    await H.sleep(500);
  }
  assert(await H.isRiding(player), 'could not reenter the same easel with the existing connection');
  await H.waitUntil(() => bot.inventory.items().some(item => item.name === 'redstone_torch'));
  const brush = bot.inventory.items().find(item => item.name === 'redstone_torch');
  assert(brush, 'painting kit is missing the paintbrush');
  await bot.equip(brush, 'hand');
  const dialog = M.nextWindow(bot);
  bot.swingArm('right');
  assert.match((await dialog).type, /anvil/);
  await operate('reload', /has been reloaded/);
  assert(await H.waitUntil(() => !bot.currentWindow), 'reload left the save dialog open');
  assert(await H.waitUntil(async () => !await H.isRiding(player)), 'reload left the player riding');
  assert.equal(await H.serverCount(player, 'diamond'), 7);
  console.log('PASS active save dialog closed and inventory restored');

  const chat = H.recordChat(bot);
  for (let attempt = 0; attempt < 5 && !await H.isRiding(player); attempt++) {
    await E.interactAtEasel(bot, easel);
    await H.sleep(500);
  }
  assert(await H.isRiding(player), 'second reload left the easel unusable');
  await selectRedDye();
  bot.physicsEnabled = false;
  bot._client.write('look', {
    yaw: aim(22.199617), pitch: 11.34086, onGround: false,
    flags: { onGround: false, hasHorizontalCollision: false },
  });
  bot.swingArm('right');
  await H.sleep(400);
  bot.chat('/art save ' + title);
  await chat.waitFor(/Successfully saved 'PlugManRuntime'/);
  assert(await H.waitUntil(async () => !await H.isRiding(player)));
  bot.physicsEnabled = true;
  console.log('PASS painting saved from the same easel and client after reload');

  await M.openArtMenu(bot);
  await operate('reload', /has been reloaded/);
  assert(await H.waitUntil(() => !bot.currentWindow), 'reload left the help menu open');
  await H.rc('deop ' + player, true);
  const window = await M.openArtMenu(bot);
  assert(window, 'help menu unavailable after reload');
  await M.closeMenu(bot);
  chat.clear();
  bot.chat('/art give ' + player + ' easel');
  await chat.waitFor(/permission/i);
  await H.rc('op ' + player, true);
  console.log('PASS menu closes during reload and default access works while the admin command is denied');

  await H.rc('clear ' + player, true);
  bot.chat('/art preview ' + title);
  assert(await H.waitUntil(async () => await H.heldId(player) === 'filled_map'), 'preview did not start');
  await operate('reload', /has been reloaded/);
  assert(await H.waitUntil(async () => await H.heldId(player) === null), 'reload did not clear the temporary preview map');
  console.log('PASS active preview restored offhand during reload');
  clearTimeout(watchdog);
  await H.shutdown([bot], 0);
} catch (error) {
  console.error(error);
  clearTimeout(watchdog);
  await H.shutdown([bot], 1);
}

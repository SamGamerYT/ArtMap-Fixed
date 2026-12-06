// Real ProtocolLib field-layout/order regression. Golden cell centres come from the bundled factor-4
// fixture, rather than recomputing Cursor's formula in the client. run-local.py verifies persisted cells.
import { Vec3 } from 'vec3';
import * as H from './probe.js';
import * as E from './easel.js';

const watchdog = setTimeout(() => { console.error('rotation packet test timed out'); process.exit(2); }, 240000);
await H.connectRcon();
const bot = H.makeBot('RotationBot');
try {
  await H.spawned(bot);
  await H.rc('op RotationBot', true);
  await H.rc('gamemode survival RotationBot', true);
  await H.sleep(600);
  const p = bot.entity.position.floored();
  const origin = new Vec3(p.x, p.y, p.z);
  const faces = [
    { name: 'NORTH', offset: 0, x: .5, z: .5 },
    { name: 'SOUTH', offset: 180, x: .5, z: 3.5 },
    { name: 'WEST', offset: -90, x: -1.5, z: 1.5 },
    { name: 'EAST', offset: 90, x: 2.5, z: 1.5 },
  ];
  for (const face of faces) {
    bot.physicsEnabled = true;
    bot.setControlState('sneak', false);
    await H.rc('clear RotationBot', true);
    await H.stage(bot, bot.username, origin);
    // The generic probe wall is unnecessary here and would obstruct a south-side placement ray.
    await H.rc(`fill ${origin.x-2} ${origin.y} ${origin.z+3} ${origin.x+2} ${origin.y+2} ${origin.z+3} air`, true);
    await H.rc(`tp RotationBot ${origin.x+face.x} ${origin.y} ${origin.z+face.z}`, true);
    await H.sleep(500);
    const easel = await E.placeEasel(bot, bot.username, origin);
    await E.mountCanvasAndRide(bot, easel);
    bot.physicsEnabled = false;
    for (const target of [
      { packet: 'look', yaw: -24.530533, pitch: -16.000542, x: 6, y: 9 },
      { packet: 'position_look', yaw: 22.199617, pitch: 11.34086, x: 24, y: 20 },
      { packet: 'look', yaw: 1.39078, pitch: 0.7229024, x: 16, y: 16 },
    ]) {
      await H.sleep(220); // brush cooldown; deliberately no pause between rotation and click
      const position = bot.entity.position;
      const yaw = ((target.yaw + face.offset + 180) % 360 + 360) % 360 - 180;
      bot._client.write(target.packet, {
        x: position.x, y: position.y, z: position.z,
        yaw, pitch: target.pitch, onGround: false, flags: { onGround: false, hasHorizontalCollision: false },
      });
      bot.swingArm('right');
      console.log(`${face.name} stroke ${target.packet} yaw=${yaw} expected cell ${target.x},${target.y}`);
    }
    // ArtMap deliberately refuses dismounts for one second after a stroke (#292).
    await H.sleep(1500);
    await H.rc(`tp RotationBot ${origin.x + .5} ${origin.y} ${origin.z + .5}`, true);
    if (!await H.waitUntil(async () => !(await H.isRiding('RotationBot')), 5000))
      throw new Error(`did not dismount after ${face.name}`);
    await H.sleep(500);
  }
  console.log('PASS rotation packets sent; persisted cell assertions follow in the runner');
  clearTimeout(watchdog);
  await H.shutdown([bot], 0);
} catch (error) {
  console.error(error);
  clearTimeout(watchdog);
  await H.shutdown([bot], 1);
}

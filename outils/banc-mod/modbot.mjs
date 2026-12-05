// Deux faux joueurs qui se font passer pour le mod client : ils disent bonjour sur vorace:mod et notent tout ce qu'ils
// reçoivent (messages du mod, transformations des entités d'affichage) pour le rejouer dans le lecteur du mod.
import mineflayer from 'mineflayer';
import fs from 'node:fs';
const att = (ms) => new Promise(r => setTimeout(r, ms));
const sortie = fs.createWriteStream(process.argv[2] || '/tmp/modbot.jsonl');
const t0 = process.hrtime.bigint();
const ns = () => (process.hrtime.bigint() - t0).toString();
function bonjour() {
  const v = Buffer.from('essai', 'utf8');
  const b = Buffer.alloc(1 + 4 + 2 + v.length);
  b.writeUInt8(0, 0); b.writeInt32BE(1, 1); b.writeUInt16BE(v.length, 5); v.copy(b, 7);
  return b;
}
function creer(nom, mod) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: nom, auth: 'offline', hideErrors: true });
  bot._client.on('custom_payload', (p) => {
    if (p.channel === 'vorace:mod') sortie.write(JSON.stringify({ qui: nom, t: ns(), mod: Buffer.from(p.data).toString('base64') }) + '\n');
  });
  bot._client.on('entity_metadata', (p) => {
    const m = {};
    for (const e of p.metadata) if (e.key >= 11 && e.key <= 14) m[e.key] = e.value;
    if (Object.keys(m).length) sortie.write(JSON.stringify({ qui: nom, t: ns(), entite: p.entityId, meta: m }) + '\n');
  });
  bot.once('spawn', async () => {
    if (mod) {
      // le bonjour AVANT l'inscription au canal (le pire ordre) : le serveur doit attendre l'inscription pour servir
      bot._client.write('custom_payload', { channel: 'vorace:mod', data: bonjour() });
      await att(700);
      bot._client.write('custom_payload', { channel: 'minecraft:register', data: Buffer.from('vorace:mod\0') });
    }
  });
  return bot;
}
const tireur = creer('Tireur', true);
const temoin = creer('Temoin', true);
tireur.once('spawn', async () => {
  await att(4000);
  while (!fs.existsSync('/tmp/go3')) await att(200);
  tireur.chat('/essai ' + (process.argv[3] || 'tank')); await att(4000);
  temoin.chat('/tp Temoin Tireur'); await att(1500);
  const mq = tireur.nearestEntity(e => e.name === 'armor_stand' || e.type === 'mob');
  tireur._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 });
  await att(1500);
  if (mq) await tireur.lookAt(mq.position.offset(0, 1.2, 0), true);
  sortie.write(JSON.stringify({ qui: 'Tireur', t: ns(), note: 'debut' }) + '\n');
  for (let k = 0; k < 12; k++) {
    if (mq) tireur.attack(mq); else tireur.swingArm('right');
    if (k === 5) await tireur.look(tireur.entity.yaw + 0.6, 0.1, true);
    await att(450);
  }
  await att(2500);
  tireur.chat('/vorace mod');
  await att(500);
  sortie.end(() => process.exit(0));
});

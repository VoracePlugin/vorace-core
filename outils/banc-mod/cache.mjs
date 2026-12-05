// Les modèles d'entités d'un sort sont-ils cachés à ceux qui ont le mod ? Un bot « mod » (Moi) et un bot sans mod (Autre)
// regardent Lanceur (mod aussi) lancer ses sorts ; chacun compte les entités d'affichage dont l'objet a le modèle babel:proj/...
import mineflayer from 'mineflayer';
const att = (ms) => new Promise(r => setTimeout(r, ms));
function bonjour() { const v = Buffer.from('essai'); const b = Buffer.alloc(7 + v.length); b.writeUInt8(0, 0); b.writeInt32BE(5, 1); b.writeUInt16BE(v.length, 5); v.copy(b, 7); return b; }
const vus = {};
function creer(nom, mod) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: nom, auth: 'offline', hideErrors: true });
  vus[nom] = { proj: 0, affichages: 0, sorts: 0 };
  const ids = new Set();
  bot._client.on('spawn_entity', (p) => { if (p.type !== undefined) ids.add(p.entityId); });
  bot._client.on('entity_metadata', (p) => {
    if (!ids.has(p.entityId)) return;
    for (const m of p.metadata) {
      const s = JSON.stringify(m.value ?? '');
      if (s.includes('babel:proj/') || s.includes('proj/mage') || s.includes('proj/pretre') || s.includes('proj/eclat')) { vus[nom].proj++; ids.delete(p.entityId); break; }
    }
  });
  bot._client.on('custom_payload', (p) => { if (p.channel === 'vorace:mod' && p.data[0] === 17) vus[nom].sorts++; });
  bot.once('spawn', async () => {
    if (mod) {
      bot._client.write('custom_payload', { channel: 'minecraft:register', data: Buffer.from('vorace:mod\0') });
      await att(300);
      bot._client.write('custom_payload', { channel: 'vorace:mod', data: bonjour() });
    }
  });
  return bot;
}
const l = creer('Lanceur', true); creer('Moi', true); creer('Autre', false);
l.once('spawn', async () => {
  await att(6000);
  l.chat('/essai mage'); await att(3500);
  l.chat('/matsuri combo Lanceur javelot_de_foudre,javelot_de_foudre,javelot_de_foudre,nova'); await att(800);
  l._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 }); await att(1500);
  await l.look(0.3, -0.25, true); await att(1000);
  for (let k = 0; k < 12; k++) { l.swingArm('right'); await att(700); }
  await att(2000);
  console.log(JSON.stringify(vus));
  process.exit(0);
});

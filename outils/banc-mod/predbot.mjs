// Un faux joueur qui se fait passer pour le mod client (protocole 2) et lève le bras : on note tout ce qu'il reçoit et
// l'instant de chaque clic, pour rejouer les coups prédits dans le lecteur du mod (outils/Predit.java).
// node predbot.mjs <sortie.jsonl> <scenario : coups | combo:<classe>>
import mineflayer from 'mineflayer';
import fs from 'node:fs';
const att = (ms) => new Promise(r => setTimeout(r, ms));
const sortie = fs.createWriteStream(process.argv[2] || '/tmp/predbot.jsonl');
const scenario = process.argv[3] || 'coups';
const t0 = process.hrtime.bigint();
const ns = () => (process.hrtime.bigint() - t0).toString();
const note = (qui, quoi, plus = {}) => sortie.write(JSON.stringify({ qui, t: ns(), note: quoi, ...plus }) + '\n');
function bonjour() {
  const v = Buffer.from('essai', 'utf8');
  const b = Buffer.alloc(1 + 4 + 2 + v.length);
  b.writeUInt8(0, 0); b.writeInt32BE(5, 1); b.writeUInt16BE(v.length, 5); v.copy(b, 7);
  return b;
}
function creer(nom) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: nom, auth: 'offline', hideErrors: true });
  bot._client.on('custom_payload', (p) => {
    if (p.channel === 'vorace:mod') sortie.write(JSON.stringify({ qui: nom, t: ns(), mod: Buffer.from(p.data).toString('base64') }) + '\n');
  });
  bot._client.on('entity_metadata', (p) => {
    const m = {};
    for (const e of p.metadata) if (e.key >= 11 && e.key <= 14) m[e.key] = e.value;
    if (Object.keys(m).length) sortie.write(JSON.stringify({ qui: nom, t: ns(), entite: p.entityId, meta: m }) + '\n');
  });
  bot.on('messagestr', (m) => { if (process.env.BAVARD) console.log(nom, m); });
  // octets reçus par sorte de paquet (après « debut ») : pour comparer pantins en entités et pantins dessinés par le mod
  const compte = {};
  bot._client.on('raw', (tampon, meta) => {
    if (!compter) return;
    const n = meta.name === 'custom_payload' ? 'custom_payload' : meta.name;
    (compte[n] ??= [0, 0]); compte[n][0]++; compte[n][1] += tampon.length;
  });
  comptes[nom] = compte;
  bot.on('entitySpawn', (e) => { if (compter && e.name === 'item_display') { (compte['item_display'] ??= [0, 0]); compte['item_display'][0]++; } });
  bot.once('spawn', async () => {
    bot._client.write('custom_payload', { channel: 'minecraft:register', data: Buffer.from('vorace:mod\0') });
    await att(300);
    bot._client.write('custom_payload', { channel: 'vorace:mod', data: bonjour() });
  });
  return bot;
}
const comptes = {}; let compter = false;
const joueur = creer('Predit');
const temoin = creer('Temoin');
const clic = (plus = {}) => { note('Predit', 'clic', plus); joueur.swingArm('right'); };
joueur.once('spawn', async () => {
  await att(5000);
  while (!fs.existsSync('/tmp/go4')) await att(200);
  if (scenario.startsWith('combo:')) {
    joueur.chat('/essai ' + scenario.slice(6)); await att(4000);
    if (process.env.COMBO) { joueur.chat('/matsuri combo Predit ' + process.env.COMBO); await att(800); }
    joueur._client.write('block_dig', { status: 6, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 });   // mode combat (touche F)
    await att(1500);
  }
  temoin.chat('/tp Temoin Predit'); await att(1500);
  await joueur.look(0.3, 0, true);
  await att(2500);   // le temps des premières annonces
  note('Predit', 'debut', { id: joueur.entity.id }); compter = true;
  if (scenario === 'coups') {
    // coups espacés, puis rapprochés (pendant le coup d'avant), puis une arme en main, puis en regardant le sol (bloc)
    for (let k = 0; k < 6; k++) { clic(); await att(1300); }
    for (let k = 0; k < 8; k++) { clic(); await att(330); }
    await att(1500);
    joueur.chat('/give Predit iron_sword'); await att(1500);
    for (let k = 0; k < 6; k++) { clic(); await att(900); }
    await joueur.look(0.3, -1.4, true); await att(800);
    for (let k = 0; k < 3; k++) { clic({ bloc: true }); await att(900); }
    await joueur.look(0.3, 0, true); await att(800);
    for (let k = 0; k < 3; k++) { clic(); await att(1100); }
  } else {
    const rythmes = (process.argv[4] || '700,400,250,1500,550').split(',').map(Number);
    // CIBLE=1 : les coups sont donnés sur le mannequin d'essai (paquet d'attaque puis bras), et non dans le vide
    const mq = process.env.CIBLE ? joueur.nearestEntity(e => e.name !== 'player' && (e.name === 'armor_stand' || e.type === 'mob' || e.type === 'hostile')) : null;
    if (process.env.CIBLE) { console.log('cible', mq && mq.name); if (mq) await joueur.lookAt(mq.position.offset(0, 1.2, 0), true); await att(500); }
    for (const r of rythmes) for (let k = 0; k < 10; k++) {
      note('Predit', 'clic', { rythme: r });
      if (mq) joueur.attack(mq); else joueur.swingArm('right');
      await att(r);
    }
  }
  await att(2500);
  compter = false;
  for (const [nom, c] of Object.entries(comptes)) {
    const entites = ['spawn_entity', 'entity_metadata', 'set_passengers', 'entity_teleport', 'sync_entity_position', 'entity_destroy', 'rel_entity_move', 'entity_move_look', 'entity_look', 'entity_head_rotation', 'entity_velocity', 'entity_equipment'];
    let e = [0, 0]; for (const n of entites) if (c[n]) { e[0] += c[n][0]; e[1] += c[n][1]; }
    const m = c.custom_payload || [0, 0];
    console.log(`AFFICHAGES ${nom} : ${(c.item_display || [0])[0]} entités d'affichage d'objet apparues`);
    console.log(`OCTETS ${nom} : paquets d'entités ${e[0]} (${e[1]} o) ; canal du mod ${m[0]} (${m[1]} o) ; ` + Object.entries(c).filter(([n]) => entites.includes(n)).map(([n, v]) => `${n}=${v[0]}/${v[1]}o`).join(' '));
  }
  joueur.chat('/vorace mod');
  await att(500);
  sortie.end(() => process.exit(0));
});

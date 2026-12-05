// Mod obligatoire : trois faux joueurs (sans mod, mod à jour, mod d'un ancien protocole) ; on note qui est renvoyé, quand et pourquoi.
import mineflayer from 'mineflayer';
const t0 = Date.now();
function bonjour(version) {
  const v = Buffer.from('essai', 'utf8');
  const b = Buffer.alloc(1 + 4 + 2 + v.length);
  b.writeUInt8(0, 0); b.writeInt32BE(version, 1); b.writeUInt16BE(v.length, 5); v.copy(b, 7);
  return b;
}
function creer(nom, version) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: nom, auth: 'offline', hideErrors: true });
  bot.once('spawn', async () => {
    console.log(nom, 'en jeu', ((Date.now() - t0) / 1000).toFixed(1));
    if (version) {
      bot._client.write('custom_payload', { channel: 'minecraft:register', data: Buffer.from('vorace:mod\0') });
      setTimeout(() => bot._client.write('custom_payload', { channel: 'vorace:mod', data: bonjour(version) }), 300);
    }
  });
  bot.on('kicked', (raison) => console.log(nom, 'RENVOYE', ((Date.now() - t0) / 1000).toFixed(1), JSON.stringify(raison).slice(0, 400)));
  bot.on('end', (r) => console.log(nom, 'fin', ((Date.now() - t0) / 1000).toFixed(1), r));
  return bot;
}
creer('SansMod', 0); creer('AvecMod', 4); creer('VieuxMod', 1);
setTimeout(() => process.exit(0), Number(process.argv[2] || 22) * 1000);

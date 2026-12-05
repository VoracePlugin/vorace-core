# Banc du mod client

Des faux joueurs (Mineflayer) qui se font passer pour le mod client sur un serveur Paper d'essai, et deux programmes qui
rejouent ce qu'ils ont reçu dans le lecteur du mod (`fr.vorace.mod.Lecteur`), sans lancer Minecraft.

- `modbot.mjs` + `Rejeu.java` : les transformations calculées par le lecteur à chaque image du serveur sont comparées à
  celles que le serveur a données à ses entités d'affichage (elles doivent être égales à 1e-6 près).
- `oblig.mjs` : trois faux joueurs (sans mod, mod à jour, mod d'un ancien protocole) : avec `mod.obligatoire`, seuls le premier et le
  troisième sont renvoyés, chacun avec son message.
- `predbot.mjs` + `Predit.java` : le faux joueur lève le bras (coups normaux, ou combos d'un autre plugin) ; on compte les
  coups partis au clic, ceux que le serveur a confirmés, corrigés ou pas joués, et l'avance gagnée.

```
node predbot.mjs /tmp/pred.jsonl coups                 # coups normaux de Vorace (pantin.coups-temporaires: true)
node predbot.mjs /tmp/pred.jsonl combo:guerrier 700,250 # combos (commande /essai de MatsuriCoeur), un clic toutes les 700 puis 250 ms
CIBLE=1 node predbot.mjs /tmp/pred.jsonl combo:tank    # coups donnés sur le mannequin d'essai
javac -cp <classes de Vorace>:<joml, gson> Predit.java && java -cp ... Predit /tmp/pred.jsonl Predit
```

Les faux joueurs attendent le fichier `/tmp/go4` (ou `/tmp/go3` pour `modbot.mjs`) pour commencer : le temps de les passer
opérateurs et de les placer depuis la console.

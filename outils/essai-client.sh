#!/bin/bash
# Essai du mod client dans un vrai jeu (CI) : un serveur Paper avec Vorace, le jeu lancé par Loom sous un écran virtuel
# avec le mod, qui se connecte tout seul. Le mod note ce qu'il pilote et prend des captures (client/run/screenshots).
# Usage : outils/essai-client.sh <Vorace-x.jar> <java du serveur> [secondes en jeu]
set -uo pipefail
JAR=$(realpath "$1")
JAVA=${2:-java}
SECONDES=${3:-45}
# runClient : le mod dans le jeu de développement ; essaiProduction : le jar final, dans un jeu comme celui des joueurs
TACHE=${VORACE_TACHE:-runClient}
RACINE=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$RACINE/essai-client/plugins" && cd "$RACINE/essai-client"
cp "$JAR" plugins/
# coups normaux sur le pantin : c'est sur eux que l'essai vérifie les coups partis au clic (annonce, prédiction, confirmation)
mkdir -p plugins/Vorace
# (aussi sur un bloc : à la première personne l'essai baisse le regard vers le sol pour avoir les bras du pantin dans l'image)
# mod obligatoire et pantins dessinés par le mod : aucun morceau de pantin n'est envoyé au jeu comme entité
# (1.22.0) VORACE_PERMANENT=true : le corps animé reste en permanence (repos, marche...) au lieu de redevenir le joueur du jeu
PERMANENT=${VORACE_PERMANENT:-false}
printf 'pantin:\n  coups-temporaires: true\n  coups-temporaires-blocs: true\nmod:\n  obligatoire: true\n  dessin-pantins: %s\n  dessin-modeles: %s\n  dessin-sorts: true\n  corps-permanent: %s\n' "${VORACE_DESSIN:-corps}" "${VORACE_MODELES:-true}" "$PERMANENT" > plugins/Vorace/config.yml
echo "Corps permanent : $PERMANENT"
URL=$(curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/1.21.4/builds/latest" | python3 -c 'import json,sys; print(json.load(sys.stdin)["downloads"]["server:default"]["url"])')
echo "Paper : $URL"
curl -fsSL -o paper.jar "$URL"
echo "eula=true" > eula.txt
cat > server.properties <<PROPS
online-mode=false
level-type=minecraft\:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}
generate-structures=false
spawn-protection=0
spawn-monsters=false
spawn-animals=false
view-distance=4
simulation-distance=4
PROPS
rm -f console && mkfifo console
exec 3<>console
"$JAVA" -Xmx2G -jar paper.jar --nogui < console > journal.txt 2>&1 &
SERVEUR=$!
cmd() { echo ">>> $1" >> commandes.txt; echo "$1" >&3; }
attendre() { for _ in $(seq 1 "$3"); do grep -q "$1" "$2" 2>/dev/null && return 0; sleep 1; done; return 1; }
if ! attendre 'Done (' journal.txt 400; then echo "Le serveur n'a pas démarré"; tail -80 journal.txt; exit 1; fi
cmd "setworldspawn 0 -60 0"
cmd "gamerule doDaylightCycle false"
cmd "time set 6000"

# le jeu : réglages qui évitent les écrans d'accueil, et le serveur déjà dans la liste avec son pack accepté
mkdir -p "$RACINE/client/run"
echo "Tâche du jeu : $TACHE"
cat > "$RACINE/client/run/options.txt" <<OPT
onboardAccessibility:false
skipMultiplayerWarning:true
joinedFirstServer:true
tutorialStep:none
pauseOnLostFocus:false
narrator:0
renderDistance:4
simulationDistance:5
maxFps:60
graphicsMode:0
soundCategory_master:0.0
lang:fr_fr
OPT
python3 - "$RACINE/client/run/servers.dat" <<'PY'
import struct, sys
def texte(s): b = s.encode(); return struct.pack('>H', len(b)) + b
serveur = b'\x08' + texte('name') + texte('Essai') + b'\x08' + texte('ip') + texte('127.0.0.1:25565') + b'\x01' + texte('acceptTextures') + b'\x01' + b'\x00'
open(sys.argv[1], 'wb').write(b'\x0a' + texte('') + b'\x09' + texte('servers') + b'\x0a' + struct.pack('>i', 1) + serveur + b'\x00')
PY

# quand le joueur d'essai est là : un golem animé devant lui, puis son propre pantin qui joue une animation, en boucle
(
  attendre 'Essai joined the game' journal.txt 1500 || exit 0
  sleep 6
  cmd "op Essai"
  cmd "gamemode creative Essai"
  cmd "tp Essai -1.5 -60 -1.5 0 5"
  sleep 1
  cmd "vorace modele poser golem_rubis"
  sleep 1
  cmd "vorace modele anim marche boucle"
  # une carte dans la main gauche pendant les animations : elle doit rester dessinée à la première personne
  cmd "item replace entity Essai weapon.offhand with filled_map"
  for k in $(seq 1 16); do
    # « croix » (bras en croix) et « salut » : des poses qu'on reconnaît sur une capture
    if [ $((k % 2)) -eq 0 ]; then cmd "vorace pantin jouer Essai croix"; else cmd "vorace pantin jouer Essai salut"; fi
    sleep 1.5
    [ $((k % 4)) -eq 0 ] && cmd "vorace mod"
    [ $((k % 5)) -eq 0 ] && cmd "vorace modele anim attaque"
  done
  # ensuite le jeu d'essai lève le bras tout seul (coups au clic) : d'abord au poing, puis à l'épée
  sleep 16
  cmd "item replace entity Essai weapon.offhand with air"
  cmd "give Essai iron_sword"
  for k in $(seq 1 6); do sleep 4; cmd "vorace mod"; done
) &
SCENARIO=$!

cd "$RACINE/client"
# (les dépôts Maven répondent parfois « trop de demandes » aux machines de GitHub : on réessaie tant que le jeu n'a pas démarré)
for essai in 1 2 3; do
  VORACE_ESSAI=$SECONDES timeout 1500 xvfb-run -a -s "-screen 0 1280x720x24" gradle "$TACHE" > "$RACINE/essai-client/jeu.txt" 2>&1
  CODE=$?
  grep -aq "Vorace Client" "$RACINE/essai-client/jeu.txt" && break
  echo "Le jeu n'a pas démarré (essai $essai) :"; grep -a -E "What went wrong|Could not|429" "$RACINE/essai-client/jeu.txt" | head -5
  sleep 45
done
kill $SCENARIO 2>/dev/null
cd "$RACINE/essai-client"
cmd "vorace mod"
sleep 1
cmd "stop"
for _ in $(seq 1 60); do kill -0 $SERVEUR 2>/dev/null || break; sleep 1; done
kill $SERVEUR 2>/dev/null

echo "===== Jeu (code $CODE) : lignes du mod"
grep -a -E "Vorace Client|ESSAI|Exception|Mixin|ERROR|FATAL|crash" jeu.txt | head -260
echo "===== Fin du journal du jeu"; tail -25 jeu.txt
echo "===== Serveur (Vorace)"
grep -a -iE 'mod client|Essai|exception|at fr\.' journal.txt | head -60
echo "===== Commandes"; cat commandes.txt | tail -20
echo "===== Captures"; ls -la "$RACINE/client/run/screenshots" 2>/dev/null

# verdict : le jeu a tenu jusqu'au bout, le serveur a reconnu le mod, et le mod a posé des morceaux
grep -aq "ESSAI FIN" jeu.txt || { echo "ECHEC : le jeu n'est pas allé au bout de l'essai"; exit 1; }
grep -aq "Mod client : Essai" journal.txt || { echo "ECHEC : le serveur n'a pas reconnu le mod"; exit 1; }
POSES=$(grep -a "ESSAI FIN" jeu.txt | grep -o 'poses=[0-9]*' | cut -d= -f2)
TOUT=$(( ${POSES:-0} + $(grep -a "ESSAI FIN" jeu.txt | tail -1 | grep -o 'morceaux=[0-9]*' | cut -d= -f2 || echo 0) ))
[ "${TOUT:-0}" -gt 100 ] || { echo "ECHEC : le mod n'a posé ni dessiné aucun morceau (poses=${POSES:-0})"; exit 1; }
# coups au clic : le mod en a fait partir, et le serveur a joué la même animation à chaque fois (ou presque)
FIN=$(grep -a "ESSAI FIN" jeu.txt | tail -1)
PREDITS=$(echo "$FIN" | grep -o 'predits=[0-9]*' | cut -d= -f2)
CONFIRMES=$(echo "$FIN" | grep -o 'confirmes=[0-9]*' | cut -d= -f2)
CORRIGES=$(echo "$FIN" | grep -o 'corriges=[0-9]*' | cut -d= -f2)
echo "Coups au clic : $PREDITS partis, $CONFIRMES confirmés par le serveur, $CORRIGES corrigés"
if [ "$PERMANENT" = "true" ]; then
  # corps permanent : les coups du jeu se jouent par-dessus ses mouvements (pas d'annonce de Vorace : ce sont les combos de
  # MatsuriCoeur qui annoncent les leurs) ; on vérifie qu'il est dessiné tout le temps, entre les animations aussi
  LIGNES=$(grep -a "ESSAI t=" jeu.txt | awk -F't=' '{split($2,a," "); if (a[1]+0 >= 200) print}' | wc -l)
  AVEC=$(grep -a "ESSAI t=" jeu.txt | awk -F't=' '{split($2,a," "); if (a[1]+0 >= 200) print}' | grep -c ' corps=[1-9]')
  echo "Corps permanent : dessiné sur $AVEC relevés sur $LIGNES (après 10 s)"
  [ "${LIGNES:-0}" -gt 20 ] && [ "${AVEC:-0}" -ge $((LIGNES * 9 / 10)) ] || { echo "ECHEC : le corps n'est pas resté dessiné en permanence ($AVEC sur $LIGNES)"; exit 1; }
else
  [ "${PREDITS:-0}" -ge 10 ] || { echo "ECHEC : presque aucun coup n'est parti au clic (predits=${PREDITS:-0})"; exit 1; }
  [ "${CONFIRMES:-0}" -ge $((PREDITS * 8 / 10)) ] || { echo "ECHEC : le serveur n'a confirmé que $CONFIRMES coups sur $PREDITS"; exit 1; }
fi
# carte en main pendant une animation : la main du jeu (et la carte) reste dessinée à la première personne
if grep -a "ESSAI t=" jeu.txt | grep -q "carte=oui"; then
  grep -a "ESSAI t=" jeu.txt | grep "carte=oui" | grep -q "bras=corps" && { echo "ECHEC : avec une carte en main, la main du jeu a été cachée"; exit 1; }
  echo "Carte en main : la main du jeu est restée dessinée"
fi
# pantins dessinés par le mod : il a bien dessiné des morceaux lui-même
MORCEAUX=$(echo "$FIN" | grep -o 'morceaux=[0-9]*' | cut -d= -f2)
CORPS=$(echo "$FIN" | grep -o 'corpsEnTout=[0-9]*' | cut -d= -f2)
if [ "${VORACE_DESSIN:-corps}" != "entites" ]; then
  [ "${MORCEAUX:-0}" -gt 0 ] || { echo "ECHEC : le mod n'a dessiné aucun morceau de pantin lui-même (morceaux=${MORCEAUX:-0})"; exit 1; }
fi
if [ "${VORACE_DESSIN:-corps}" = "corps" ]; then
  [ "${CORPS:-0}" -gt 500 ] || { echo "ECHEC : le mod n'a pas dessiné le corps du joueur (corpsEnTout=${CORPS:-0})"; exit 1; }
fi
# sorts projetés : le serveur en a lancé, le mod les a reçus et dessinés
SORTS=$(echo "$FIN" | grep -o 'sortsRecus=[0-9]*' | cut -d= -f2)
SORTSD=$(echo "$FIN" | grep -o 'sortsDessines=[0-9]*' | cut -d= -f2)
echo "Sorts : $SORTS reçus, dessinés sur $SORTSD images"
[ "${SORTS:-0}" -ge 4 ] || { echo "ECHEC : le mod n'a presque reçu aucun sort (sortsRecus=${SORTS:-0})"; exit 1; }
[ "${SORTSD:-0}" -ge 20 ] || { echo "ECHEC : le mod n'a presque pas dessiné de sort (sortsDessines=${SORTSD:-0})"; exit 1; }
echo "ESSAI REUSSI : $SORTS sorts dessinés par le mod, $POSES poses d'entités, $MORCEAUX morceaux et $CORPS corps de joueur dessinés par le mod, $CONFIRMES coups partis au clic et confirmés"

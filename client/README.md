# Vorace Client

Le mod client de Vorace (Fabric, Minecraft 1.21.4). Facultatif : un joueur sans le mod joue comme avant.

## Ce qu'il fait

Vorace anime ses modèles (pantins des joueurs, mobs, effets) avec des entités d'affichage, et envoie une pose toutes les
deux images du serveur (dix par seconde) ; le jeu glisse d'une pose à l'autre, morceau par morceau. Un coup rapide tient
alors en une ou deux poses, et les morceaux se décollent pendant les mouvements vifs.

Avec le mod, le serveur envoie en plus de quoi **calculer** les poses : le squelette, les animations, et à chaque image
les couches en cours (quelle animation, à quel instant, avec quel poids, où regarde la tête). Le jeu du joueur refait le
calcul à chaque image de son écran, avec le même code que le serveur (`Animateur`). Le serveur garde toute la logique :
le mod ne décide de rien, il dessine.

## Coups partis au clic (0.2.0)

Sans cela, un coup se voit après l'aller-retour vers le serveur (le ping, plus un tic). Le serveur annonce donc à l'avance
au mod l'animation que donnera le prochain clic du joueur, et garde son pantin prêt (ses morceaux existent, cachés). Au
clic, le mod joue l'animation tout de suite et cache la main du jeu ; quand la réponse du serveur arrive, il continue sans
retour en arrière. Si le serveur joue autre chose, le mod le suit ; s'il ne joue rien, le geste s'efface. Les dégâts et les
effets restent ceux du serveur.

## Pantins dessinés par le mod (0.3.0)

Avec `mod.dessin-pantins` sur le serveur, les morceaux du pantin d'un joueur ne sont plus des entités d'affichage dans le
jeu : le serveur envoie une fois l'objet de chaque morceau, et le mod les dessine lui-même sur le joueur à chaque image.
Le serveur n'envoie plus aucun paquet d'entité pour les pantins.

## Le corps du joueur (0.4.0)

Avec `mod.dessin-pantins: corps`, le mod dessine le corps du joueur en pleine animation avec son vrai skin, sur le squelette
du pantin (coudes, genoux, taille). Les deux moitiés d'un membre sont soudées à la jointure : pas de trou ni de
chevauchement quand il plie. Pendant ce temps le joueur du jeu n'est pas dessiné ; dès que l'animation finit, il revient.

## Les sorts (0.6.0)

Avec `mod.dessin-sorts`, les sorts projetés (Javelot de foudre, Faisceau) sont dessinés par le mod en lumière, à chaque
image, sur la ligne exacte du serveur : éclair en zigzag avec ses branches, rayon enroulé de fils de lumière, éclats à
l'impact. Chez le lanceur, ils partent au clic.

## Dans le jeu

- `/voracemod` : état du mod (serveur reconnu, modèles pilotés, animations reçues).
- `/voracemod bascule` : coupe ou remet le pilotage, pour comparer avec et sans.
- `/voracemod prediction` : coupe ou remet les coups partis au clic.

## Compiler

GitHub Actions (`.github/workflows/mod-client.yml`) compile le mod à chaque changement et range le jar sur la branche
`mod-client-dist` (`mod/vorace-client-<version>.jar`, avec `mod/dernier.json` pour l'installateur).
À la main : `gradle build` dans ce dossier (Gradle 9.8, Java 21 ou plus).

Le cœur du mod (`fr.vorace.mod.Protocole`, `fr.vorace.mod.Lecteur`, `fr.vorace.modeles.Animateur`, `ModeleBB`, `Molang`)
est compilé depuis les sources du plugin : un seul code pour le serveur et le jeu.

## Essais

- `gradle tests` à la racine : `fr.vorace.mod.TestMod` (messages, lecteur contre les transformations du serveur).
- `outils/essai-client.sh` : un serveur Paper avec Vorace et un vrai jeu avec le mod sous un écran virtuel ; le mod note
  ce qu'il pilote et prend des captures (rangées sur `mod-client-dist`, dossier `essais/`).

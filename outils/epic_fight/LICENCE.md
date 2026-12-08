# Animations d'Epic Fight (GPL-3.0)

Les fichiers `*.json` de ce dossier sont copiés d'**Epic Fight** (branche `1.20.1`), mod Minecraft de Yesman et de ses
contributeurs : <https://github.com/Epic-Fight/epicfight/tree/1.20.1>
(`src/main/resources/assets/epicfight/animmodels/animations/biped/combat/`, `biped/living/hold_longsword.json` et `animmodels/entity/biped.json`, dont seul le
squelette est gardé : les sommets du maillage sont retirés de `_armature_biped.json`).

Cette version d'Epic Fight est publiée sous la **GNU General Public License v3.0** (texte complet : `GPL-3.0.txt`, copié du
même dépôt). Les temps des coups (`EF_TEMPS` d'`outils/armes_mods.py`) sont ceux de `gameasset/Animations.java`.

Ce qui en dérive reste sous GPL-3.0 :
- ces fichiers ;
- `outils/epic_fight.py` et `outils/armes_mods.py`, qui les lisent et les convertissent ;
- les coups du pantin qu'ils produisent (`coup_<famille>_*`), la garde du katana (`*_katana`, d'après `hold_longsword`)
  et l'arc bandé (`viser_arc*`, `tir_arc*`, d'après `bow_aim_mid`), dans
  `src/main/resources/exemples/modeles/pantin_mouvements.bbmodel`.

Un jar de Vorace qui contient ces animations est donc distribué sous GPL-3.0 (le reste du code de Vorace, sous licence MIT,
peut être repris sous GPL-3.0 ; voir `LICENSE` à la racine). Changements faits par Vorace : sommets retirés du squelette ;
la conversion (squelette du pantin, tenue des armes de Babel, retour à la pose de repos, arme jamais dans le sol) est faite
par les scripts ci-dessus.

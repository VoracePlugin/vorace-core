# Animations d'Epic Fight (GPL-3.0)

Les fichiers `*.json` de ce dossier sont copiés d'**Epic Fight 20.14.2** (Minecraft 1.20.1, commit `d4347c9`), mod
Minecraft de Yesman et de ses contributeurs : <https://github.com/Epic-Fight/epicfight/tree/d4347c9>
(`src/main/resources/assets/epicfight/animmodels/animations/biped/combat/`, `biped/living/hold_longsword.json` et `animmodels/entity/biped.json`, dont seul le
squelette est gardé : les sommets du maillage sont retirés de `_armature_biped.json`).

Cette version d'Epic Fight (`mod_license=GNU GENERAL PUBLIC LICENSE` dans son `gradle.properties`) est publiée sous la
**GNU General Public License v3.0** (texte complet : `GPL-3.0.txt`, copié du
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

**Ne jamais reprendre d'animation plus récente** : depuis le 11 déc. 2025 (commit `1bbe764`), les assets d'Epic Fight sont
« All rights reserved ». Tous les fichiers de ce dossier sont identiques octet pour octet à ceux de `d4347c9` (vérifié le
8 déc. 2026, `_armature_biped.json` : même squelette).

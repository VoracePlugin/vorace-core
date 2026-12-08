# Animations de Better Combat (GPL-3.0)

Les fichiers `*.json` de ce dossier sont copiés tels quels de **Better Combat** (branche `1.20.1`), mod Minecraft de
ZsoltMolnarrr et de ses contributeurs : <https://github.com/ZsoltMolnarrr/BetterCombat/tree/1.20.1>
(`common/src/main/resources/assets/bettercombat/attack_animations/`).

Cette version de Better Combat est publiée sous la **GNU General Public License v3.0** (texte complet : `GPL-3.0.txt`,
copié du même dépôt). Les versions plus récentes (1.21) sont « tous droits réservés » : rien n'en est repris.

Ce qui en dérive reste sous GPL-3.0 :
- ces fichiers ;
- `outils/better_combat.py` et `outils/armes_mods.py`, qui les lisent et les convertissent ;
- les animations du pantin qu'ils produisent (`coup_<famille>_*`, poses de repos à deux mains, dans
  `src/main/resources/exemples/modeles/pantin_mouvements.bbmodel`).

Un jar de Vorace qui contient ces animations est donc distribué sous GPL-3.0 (le reste du code de Vorace, sous licence MIT,
peut être repris sous GPL-3.0 ; voir `LICENSE` à la racine). Changements faits par Vorace : aucun dans les fichiers ;
la conversion (squelette du pantin, tenue des armes de Babel) est faite par les scripts ci-dessus.

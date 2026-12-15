# Journal des changements


## 1.30.1 (nuit du 15 au 16 déc.) — mod 0.13.0 : les ultimes des autres classes en effets maison

- **Mod 0.13.0** : 24 nouveaux grands effets (message `EFFET`), dans la DA des ultimes du Guerrier (lumière nette, vraies
  flammes, cubes du sol, nuages ronds, pétales, gouttes, arcs électriques). Leur nom est celui de l'animation de l'ultime :
  Archer (fleche_traqueuse, baliste, fleche_de_l_astre : charge de lumière puis rayon de 30 blocs), Assassin
  (requiem_des_lames : huit lames qui tournent ; lune_noire : lune noire cerclée de violet, ombres et entailles ; rapine ;
  chasse_a_l_homme), Mage (convergence : cercle qui change de couleur, feu, eau, foudre, terre ; armee_des_morts ;
  choeur_des_esprits ; grand_sceau), Prêtre (passage_des_ames, voute_des_fideles : voûte dorée), Spadassin (mille_petales,
  lance_celeste : éclair bleu qui tombe, danse_des_cent_bottes, lames_de_l_ombre), Tank (forteresse : dôme de boucliers
  dorés, bastion_inebranlable, egide_celeste : ailes de lumière, fend_la_terre : faille qui rougeoit), Pugiliste
  (danse_du_phenix, chute_du_titan, mille_cometes). Les quatre du Guerrier répondent aussi au nom de leur animation
  (pilier_de_l_aube, frappe_du_colosse, tempete_de_lames, avatar_du_sang), pour les classes avancées qui les reprennent.
- **Équipement invisible** (`vorace:equipment/vide`) : le jeu refusait un équipement sans couche (« layers » vide, erreur dans
  le journal) ; il a maintenant une couche qui pointe sur une image toute transparente.

## 1.30.0 (14 déc.) — mod 0.12.2 : retours d'Antoine sur la planche

Avis d'Antoine (14 déc. 16 h 26) : gardés tels quels fumée, lueur, rage, bénédiction, arcanes, givre, arcs électriques ;
refaits (planche v3, même lien) :
- éclats de sol = vrais petits cubes 3D éclairés sur leurs faces, à la couleur du bloc, qui tournent et rebondissent ;
- poussière = petits nuages ronds et doux (trois disques fondus) ;
- flammes et âmes = vraies flammes en goutte (bord, corps, cœur) qui dansent, avec quelques braises ;
- pétales = vrais pétales de cerisier (encoche), qui planent, tournent et se retournent ;
- éclaboussure = couronne de vraies gouttes (tête ronde, queue, reflet) et ronds dans l'eau ; le sang aussi en gouttes ;
- déflagration = vraie explosion (boule de feu blanc → rouge, onde de choc, débris, étincelles, fumée noire qui monte) ;
- poudre colorée = vraie poudre (tout petits grains ronds qui scintillent) ;
- cœurs de soin en rouge ;
- mort d'un monstre : plus d'effet, seulement un peu de poussière au sol (le modèle tombe et s'effrite).

## 1.30.0 (14 déc.) — mod 0.12.1 : effets maison en « lumière nette »

Retour d'Antoine sur la 0.12.0 (14 déc. 14 h 40 : « ça fait moche, jeu basique […] pas du tout les DA du Babel »). Les
carrés de pixels sont remplacés par des formes lisses et lumineuses, façon SAO / INFERNO, avec beaucoup moins d'éléments
(nouvelle planche, même lien) : traits blancs effilés (touche, critique, onde, bénédiction), éclats de verre qui tournent en
3D (sang, morceaux du sol à sa couleur, givre, eau, pétales, poudre), entaille rouge lumineuse sur la cible (cœurs noirs →
coupure), croissant lisse (balayage), anneaux fins, flash en étoile à quatre branches, bouffées à facettes (poussière,
fumée), flammes en losanges (feu, âme), signes tracés au trait (rage, cœur, croix de soin, runes, flocon), zigzags.
- Un seul effet par paquet pour les coups (critique, touche, coupure, balayage, rage), plafonds par paquet pour le reste.
- Ce qui touche une cible est avancé vers la caméra (on le voit devant le mob, pas dans son corps).
- Ultimes du Guerrier refaits dans la même DA : cercles fins, runes tracées, épée de lumière lisse, colonne en fondu
  (Aube) ; fissures lumineuses, morceaux du sol, poussière (Colosse) ; trois croissants lisses et vent en traits (Tempête) ;
  cercle de sang, flammes rouges (Avatar).
- Mort d'un mob : quelques bouffées pâles seulement (la mort des mobs dessinés est faite par leur modèle).

## 1.30.0 (14 déc.) — mod 0.12.0 : nos effets maison à la place des particules de Minecraft

Demande d'Antoine (14 déc. : « je veux qu'on n'utilise aucune particule de Minecraft […] crée un catalogue »). Tout se
passe dans le mod ; le plugin ne change pas (contient 1.29.2 des mobs).
- `ParticulesBabel` : catalogue de 22 effets (étincelle, impact, balayage, blessure, sang, onde, éclats de sol, poussière,
  fumée, lueur, rage, soin, braise, âme, arcane, givre, arc électrique, pétales, éclaboussure, déflagration, bénédiction,
  poudre colorée), en pixels de 1/16 de bloc face à la caméra, couleurs par paliers, lueur douce pour ce qui brille, la
  lumière du lieu pour le reste (fumée, poussière). Planche : https://claude.ai/artifact/22rvvATgNaAwAcaRJoG83v
- Chaque particule envoyée par le serveur (paquet `ClientboundLevelParticlesPacket`) d'une sorte connue est remplacée par
  son effet ; les autres restent celles du jeu. Les étincelles des coups critiques (émetteur sur l'entité), le totem et
  la fumée d'un mob qui meurt aussi. Les particules du décor faites par le jeu (torches, pluie, blocs cassés) ne changent pas.
- `/voracemod particules` coupe ou remet le remplacement ; `/voracemod` donne les compteurs.
- **Grands effets** (message `EFFET`, `VoraceAPI.effetMod`) : les ultimes du Guerrier dessinés par le mod en pixels de
  lumière (Matsuri Cœur 0.63.0) : « aube » (cercle de runes dorées, Épée de l'Aube qui tombe du ciel et se plante, colonne
  de lumière, cadres qui montent), « colosse » (fissures qui rougeoient, trois ondes, éclats à la couleur du sol,
  poussière), « tempete » (trois croissants d'acier qui tournent autour du joueur, vent qui tourbillonne), « avatar »
  (éclat rouge, cercle de sang sous les pieds, aura de braises rouges). Envoyé aux mods 0.12.0 et plus.

## 1.29.2 (14 déc.) — mod 0.11.2 : on voit quand on touche un mob

- Un mob dessiné par le mod rougit quand il prend un coup, comme une créature du jeu (le jeu ne teinte pas un objet
  dessiné : `Teinte` rougit chaque sommet pendant le `hurtTime` de son entité de base).
- Le jeu vise un mob dessiné par le mod sur la largeur de son corps (`EntityPickMixin` : `getPickRadius` + jusqu'à 0,6 bloc,
  d'après la plus petite largeur x/z des cubes du modèle, `Lecteur.demiLargeurMob`). Le serveur accepte ces coups (il ne
  vérifie que la distance à la boîte, 3 blocs de marge).

## 1.29.1 (14 déc.) — mod 0.11.1 : retours d'Antoine sur les mobs

- Yeux en combat plus visibles : cœur de lueur plus grand et plus fort (90 %), deux halos, posés un peu plus devant l'œil ;
  battement toutes les 1,6 s entre 30 et 100 % (avant : 2,4 s, 55-100 %).
- Zones au sol : rouge plus franc (lueur moins éclaircie), voile plus opaque (bord 80 %, intérieur rempli 38-46 %).
- Côté VoraceMob 1.17.1 : zones seulement pour les vraies attaques de zone, rouge par défaut plus vif.

## 1.29.0 (12 déc.) — mod 0.11.0 : les mobs rendus par le mod

Demande d'Antoine (12 déc. : « fais tout ce que tu as mis […] juste les yeux qui pulsent, fais attention »). Tout est
dessiné par le mod (0.11.0) chez les joueurs qui l'ont ; un mod plus ancien ou un joueur sans mod ne voit aucun changement.
- **Pieds posés** : sous chaque pied d'un mob (os `right_thigh` / `right_shin` / `right_foot`, `left_...`), le mod cherche le
  dessus du bloc. Une marche plus basse sous un pied abaisse le corps et l'autre jambe se plie ; une marche plus haute plie
  la jambe qui s'y pose. Un pied levé par l'animation compte de moins en moins ; au-dessus du vide, il ne cherche pas le
  sol. Adouci (70 ms), jusqu'à 32 blocs. `/voracemod pieds` pour comparer.
- **Zones des attaques au sol** (`VoraceAPI.signalMob` / `finSignalMob`, message `SIGNAL`) : cercle, cône, ligne en
  carreaux de 4 pixels posés sur le dessus de chaque bloc (elles épousent marches et dalles), bord franc dès le début,
  intérieur qui se remplit vers le bord en damier léger, flash quand le coup tombe, effacement si l'attaque est annulée.
  Le plugin des mobs garde ses particules seulement si un joueur proche n'a pas le mod.
- **Vraie mort** (message `MORT`) : à la fin du modèle, le mod garde sa dernière pose. Sans animation « mort », le mob tombe
  en arrière (petit rebond) ; puis il s'effrite du haut vers le bas, chaque morceau rapetisse et part en éclats de sa propre
  texture (particules d'objet), avec un peu de cendre. `/voracemod effrite`.
- **Yeux en combat** (`VoraceAPI.aggroModele`, message `ETAT`) : les cubes « oeil », « eye », « yeux »... d'un mob qui a une
  cible luisent doucement, de leur propre couleur (lue dans la texture, face la plus vive) : un petit carré de lumière et
  un halo pâle, qui montent en 0,5 s, pulsent lentement (2,4 s, entre 55 et 100 %) et s'éteignent en 1 s. `/voracemod yeux`.
- **Moins de détails au loin** : un mob hors de l'écran n'est ni calculé ni dessiné ; au-delà de 24 blocs sa pose est
  recalculée une image sur deux (sur trois au-delà de 40) ; au-delà de 40 blocs, ses tout petits bouts (3 pixels au plus,
  sans os porté) ne sont plus dessinés. `/voracemod loin`. `/voracemod` donne les compteurs.
- Détails calculés une fois par squelette par le serveur (`fr.vorace.mod.Details`, message `DETAILS`). `ModeleBB.Cube`
  garde le nom du cube.
## 1.28.4 (12 déc.) — mod 0.10.1 (inchangé)

Retour d'Antoine du 12 déc. après-midi :
- **Écu pendant les coups d'épée** (« pendant les 3 coups d'épée, en fait, le bouclier est devant nous, donc ça marche
  pas ») : le bras de l'écu ne monte plus en garde pendant les coups ; il reste tenu sur le côté, un peu levé, et suit le
  buste.
- **Écu dans la main gauche** (« il est bien quand il est dans la main principale, mais dans l'autre main, bah, il est un
  peu décalé comme avant ») : l'écu de la main gauche est maintenant le miroir exact de celui de la main droite (même bras,
  même réglage du jeu). En garde, le poing vient 2 px plus vers le milieu : l'écu, debout face à l'adversaire, couvre le
  milieu de la poitrine.
- **Arc au repos** (« il est tenu bizarrement […] regarde comment les gens ils tiennent des arcs ») : la tenue des archers
  au repos, « prêt à tirer » : bras détendu un peu devant, l'arc penché vers l'avant comme si la flèche visait le sol devant
  soi, la corde tournée vers soi. Mesuré sur les 4 arcs de la forge : rien dans le corps, rien sous le sol.

## 1.28.3 (12 déc.) — mod 0.10.1 (inchangé)

- **Arc au repos** (Antoine, 12 déc. : « que la ficelle, le fil, soit à côté de l'autre bras pour rapidement tirer » ; choix
  « en travers devant le ventre ») : l'arc barre le devant du corps, le poing porté devant la hanche droite, les branches
  presque à plat vers la gauche, la corde dessous, du côté de la main gauche (12 px au plus du poing gauche, 18,5 avant).
  Tenue cherchée parmi 900 essais sur les 4 arcs de la forge (long, court, composite, de traque) : rien d'enfoncé dans le
  corps au repos, en marchant, en courant, accroupi ni en sautant, et le passage au tir ne traverse plus le corps.

## 1.28.2 (12 déc.) — mod 0.10.1

Retour d'Antoine du 12 déc. (tests, avec captures) :
- **Écu** (« il est trop loin du bras », « quand on bloque […] il bloque pas assez devant soi, il bloque un peu sur le
  côté ») : tenu par sa poignée comme le bouclier du jeu, la plaque collée à l'avant-bras. Au repos et en marchant,
  l'avant-bras de l'écu est porté devant (coude plié) : l'écu est debout sur le côté, face dehors. En garde, le poing vient
  devant le milieu de la poitrine, le dos de la main vers l'avant : l'écu est debout devant soi, face à l'adversaire. Pendant
  les coups d'épée (« ils sont bien »), le bras de l'écu ne suit plus le clip (il passait l'écu devant le visage) : il monte
  en garde puis revient. Mesuré sur toutes les animations à l'écu : rien dans la tête, le corps ou les jambes.
- **Lame qui part dans tous les sens entre deux animations** (« quand je saute ou quoi que ce soit ») : dans le mod, quand
  un fondu en relançait un autre (repos → saut → chute), la couche qui devenait la base gardait son poids adouci et se
  mélangeait avec la pose zéro du modèle : bras et arme partaient quelques images. La base est maintenant toujours entière
  (mod 0.10.1).
- **Arc** (« quand on passe à tirer, l'arc va vraiment à travers tout le corps ») : le poing tourne du repos à la visée par le
  plus court chemin (les angles étaient mélangés un à un). Arc plus grand à la 1re personne (modèles v3j, ×1,25).
- **Bâton** (« faudrait juste que je puisse pas mettre ma tête dedans ») : le haut penche un peu plus vers l'avant et
  l'extérieur : la crosse reste à 1,8 px au moins de la tête (0,3 avant).
- **Accroupi** (« refait toutes les animations en shift […] il faut qu'elles soient logiques quand on bouge ou quand elles
  sont [à l'arrêt] ») : plus de grenouille tassée (genoux à 95°, petits pas raides) mais une garde basse : genoux à 60°, buste
  penché, tête droite, bras prêts ; en marchant, de vrais pas longs et bas, les bras qui balancent un peu, sans rebond.

## 1.28.1 (10 déc.) — mod 0.10.0 (inchangé)

Retour d'Antoine du 10 déc. 14 h (avec captures) :
- **Écu** (« c'est déjà bien mieux, mais […] il y a mon bras dedans », « quand on part avec, il rentre dans la tête », « il
  est pas la meilleure position du monde ») : l'écu n'est plus posé par la chaîne du bouclier du jeu (couché sur le côté,
  le haut vers l'avant). Il est tenu par sa poignée, avec une rotation fixe dans le poing cherchée sur toutes les animations
  à l'écu : au repos et en marchant, il pend sur le côté, face dehors, le haut penché vers l'avant ; en garde, il est debout
  devant soi, face à l'adversaire. Mesuré sur repos, marche, course, saut, accroupi, coups et garde : aucun point de la plaque
  dans le bras, la tête, le corps ou les jambes, et jamais sous le sol.
- **Arc au repos** (« il est tenu à l'envers ») : la corde revient du côté du corps, comme avant la 1.27.1, mais tournée de
  25° vers l'extérieur : elle ne rentre plus dans le bras (0 point de la corde dans le corps au repos, en marchant, en
  courant, accroupi et en sautant).
- **Bâton** (« faut le prendre un peu plus haut. Faut vraiment qu'il touche par terre », « la petite boucle en haut, tu l'as
  un peu pété », « la boucle, elle va vers notre tête ») : modèles v3i (crosse à ses proportions d'origine, manche raccourci,
  crochet vers la tête, prise à 17 px du talon au lieu de 11) ; le pantin reprend ses mesures (BOUTS, longueur 31 / prise
  17) : au repos le pied est à 2 px du sol (8 avant), en marchant à 1 px. Rangé dans le dos, on voit toujours la crosse et
  la pierre de dos.
- **Arc** (modèles v3i) : arc bandé à la 1re personne réglé comme l'arc du jeu ; faces confondues dans le modèle (corps,
  poignée, ligatures) écartées : la main ne clignote plus en marchant.

## 1.28.0 (10 déc.) — mod 0.10.0

Retour d'Antoine du 10 déc. sur les traînées blanches des coups de classe (« il y a toujours les anciennes, avec plein de
petits blocs ; refais-les avec les trucs du mod, avec des lumières un peu jolies, mais garde le blanc ») :
- Un modèle d'apparition qui porte un champ `vorace_ruban` (traînées de matsuri-classes 0.66.0 : chemin de la lame, pas par
  pas) est une **traînée** : elle est posée où est le modèle qui frappe, jamais tendue vers la cible visée (les tranches
  partaient voler vers la cible et restaient dans le ciel).
- Les joueurs qui ont le mod 0.10.0 ou plus la voient **dessinée en lumière par leur mod** (nouveau message `RUBAN`, que
  les mods plus anciens ignorent) : un ruban lisse le long du chemin de la lame, qui naît où la lame passe, plus fort vers
  la pointe, un fil de lumière blanche sur le bord, un voile pâle pour se voir sur le ciel clair, et qui s'éteint du plus
  ancien au plus récent. Le modèle en tranches leur est caché ; les autres le voient comme avant.
- Réglage `mod.dessin-trainees` (vrai par défaut).

## 1.27.1 (10 déc.) — mod 0.9.2 (inchangé)

Retour d'Antoine du 10 déc. (avec captures) :
- **Écu** (captures : l'écu flotte à plus d'un bloc de la main, de dos comme de face et en bloquant) : le vrai bug est
  trouvé. Le réglage « en main » d'un objet tenu n'était posé qu'à la création du pantin ; en prenant l'écu en main gauche
  (touche F), il gardait le réglage de la main vide, et le jeu ajoutait le décalage d'une main par-dessus la place calculée.
  Le réglage suit maintenant l'objet à chaque changement (le mod l'apprend avec l'objet).
- **Bâton** (« il est trop grand […] à taille humaine », « faudrait le tourner ») : modèles v3h (31 px, largeur d'origine,
  tourné d'un quart de tour autour du manche) ; le pantin reprend ses mesures (31 px, prise à 11 px) et le range dans le dos
  la crosse et la pierre tournées vers l'arrière.
- **Marche** (« j'ai l'impression que je gigote un peu trop […] enlève un peu » ; course, rebond et tête gardés) : genou un
  peu moins plié au retour (48 → 43°), buste qui tourne et roule moins (8 → 5,5° et 2 → 1,3°).
- **Arc au repos** (« la corde rentre dans mon bras ») : la corde passe devant le poing au lieu de remonter le long du bras ;
  l'arc garde son inclinaison. (Arc bandé à la 1re personne plus grand et dans l'axe du viseur : modèles v3h.)

## 1.27.0 (8 déc.) — mod 0.9.2 (inchangé) — essai « mouvements façon Sword Art Offline »

Demande d'Antoine (8 déc. 21 h 43) après l'analyse des vidéos de Sword Art Offline : essayer leurs mouvements de base en
gardant la tenue de nos armes.
- **Course** : buste penché de 20° (9° avant), genoux très pliés (le pied arrière remonte derrière), épaules qui tournent à
  l'inverse des hanches (12°), petit roulis, tête qui s'incline un peu avec le buste, rebond doux de 0,9 px.
- **Marche** : genou plus plié quand la jambe revient, buste un peu penché qui tourne et roule davantage, rebond léger.
- **Bras qui tient l'arme** : en marche et en course, il ne balance presque plus (un cinquième du balancement au lieu de la
  moitié) ; l'arme reste tenue basse. La prise et la tenue des armes ne changent pas ; les poses à deux mains non plus.

## 1.26.3 (8 déc.) — mod 0.9.2 (inchangé)

8e retour d'Antoine du 8 déc. (20 h 05) sur la 1.26.2 :
- **Bâton** (« le bâton, tu peux le remettre comme de base, s'il te plaît, parce que là, il est vraiment dégueulasse ») :
  les modèles de la forge sont revenus au bâton d'origine (42 px, tenu à 15 px du pied, incliné à 62°) ; le pantin reprend
  ces mesures pour le tenir debout comme une canne, le ranger dans le dos et le sortir.

## 1.26.2 (8 déc.) — mod 0.9.2 (inchangé)

7e retour d'Antoine du 8 déc. sur la 1.26.1 :
- **Écu** (« il est encore pire, il est plus loin maintenant », captures : à un bloc du bras, couché au sol en bloquant) : la
  compensation de la 1.23.2 supposait un demi-tour qui n'existe pas ; l'erreur valait 16 px dehors et 16 px le long du
  poing. L'écu est maintenant tenu exactement comme le bouclier du jeu en main gauche (prise du jeu, réglage main gauche du
  jeu retourné comme le jeu le fait).
- **Sortir et ranger** (« à la dernière seconde, elle fait de la merde […] accompagne le mouvement jusqu'à la fin », « elles
  font pas le même temps quand tu ranges et quand tu la mets ») : même chemin, même vitesse dans les deux sens. Pour sortir,
  la main vide va chercher l'arme rangée (l'arme reste à sa place jusqu'à l'événement « prendre »), puis la sort ; pour
  ranger, l'arme rentre au fourreau (« ranger »), puis la main vide revient.
- **Rien dans le corps** (« essaye vraiment qu'à chaque fois quand on rengaine, dégaine, ça ne rentre pas dans le corps ») :
  à chaque image du geste, l'arme qui traverserait le tronc, la tête ou les jambes tourne autour de la prise juste ce qu'il
  faut, en douceur.
- **Dans le dos** (« le bras il fait un truc chelou ») : la main reste près de l'épaule au lieu de partir loin devant.
- **Hache barbue** (« mets la tête vers le bas ») : le manche en haut vers l'épaule droite, le fer en bas.
- **Grimoire** (« garder le livre en main, le fermer et le mettre à ta ceinture ») : il a son geste pour sortir et ranger.
- **Orbe** (« faut pas qu'elle bouge en rond, faut qu'elle flotte vraiment autour de moi », « des fois elle passe dans mon
  bras ») : elle dérive lentement sans jamais refaire le même chemin, plus loin du bras droit.
- **Arc dans le dos** (« il tape le sol ») : plus haut, centré, à 40° : rien sous 4 px.
- **Arc bandé** (« la ficelle [ne doit pas passer] à travers le corps », « un angle droit un peu chelou ») : le corps se met
  de profil comme un archer, la corde et la flèche passent à gauche de la tête ; le coude qui tire reste en arrière, à peine
  levé.
- **Lances** (forge v3f, prise vers le talon) : longueur 56 px, la longueur est devant.

## 1.26.1 (8 déc.) — mod 0.9.2

6e retour d'Antoine du 8 déc. sur la 1.26.0 : « les animations […] sont trop bien », mais :
- **Rengainer** (« l'épée est déjà dans son fourreau ») : l'arme reste dans la main jusqu'à la fin du geste de rengainer,
  puis seulement va à sa place ; chaque famille a son rengainer (le dégainer joué à l'envers, plus lent).
- **Katana** (« je veux qu'il soit tout le temps dégainé quand on l'a dans la main ») : en main, il est tenu à deux mains en
  garde, la lame devant, d'après la garde d'Epic Fight (`hold_longsword`).
- **Dory et lances** (« il faut aussi qu'il ait des attaques de lance ») : le premier coup est un estoc (trident d'Epic
  Fight), puis les deux coups de lance à deux mains.
- **Haches** (« fallait que ce soit sur toutes les armes, pas juste sur la barbe ») : la grande hache frappe comme la hache
  barbue, plus un coup lourd.
- **Hache barbue** (« elle doit être dans le dos […] au milieu du dos ») : en travers du milieu du dos, le fer en haut vers
  l'épaule droite.
- **Première personne** (« on voit 0 main, on voit juste l'arme qui se bouge ») : le mod ne dessine plus ni les bras ni le
  corps à la première personne ; pendant un coup, seule l'arme suit le geste.
- **Écu** (« ça n'a pas changé du tout ») : la pose « objet en main gauche » du jeu tournait l'avant-bras de 32° par-dessus
  les mouvements de l'écu ; elle n'est plus jouée quand la main gauche tient un écu : la plaque reste le long de l'avant-bras.
- **Bâton** (« des pieds à la tête », « un peu plus bas ») et **sceptre** (« à peu près tenu comme le bâton ») : longueurs de
  la forge v3e, bâton plus bas dans le dos, sceptre tenu debout comme le bâton.
- **Orbe** (« un peu plus smooth […] un peu plus grande ») : un tour en 12 s au lieu de 6, presque sans montée, 1,3 fois plus
  grande.
- **Arc bandé** (« dégueulasse comme avant ») : la visée d'Epic Fight (`bow_aim_mid`, en miroir : l'arc dans la main
  droite), bras de l'arc tendu vers la cible, corps tourné d'un tiers, la main gauche à l'encoche.
- Longueurs des lances et des armes d'hast à jour (forge v3e) ; plus de bouts mesurés sur chaque arme : la hallebarde ne
  touche plus le sol pendant ses coups, le maillet non plus.

## 1.26.0 (8 déc.) — mod 0.9.1

5e retour d'Antoine du 8 déc. sur la 1.25.0 : « les directions des épées [j'aime bien], mais les directions du corps, je suis
pas fan », « le bras il va trop loin, c'est pas logique », « fais pas que Better Combat pour les animations, regarde
d'autres », « il faudrait vraiment que tu te bases sur les mouvements du corps humain ». Les **coups** viennent maintenant
d'**Epic Fight 1.20.1 (GPL-3.0)**, lus tels quels (`outils/epic_fight.py`, licence : `outils/epic_fight/LICENCE.md`) : tout
le corps travaille (pas, genoux pliés, hanches qui tournent), joués à leur vitesse, avec le fondu d'entrée d'Epic Fight
puis un retour à la pose de repos de la famille ; les poses de repos (que tu aimais) ne changent pas.
- **Combos** : épée = coupe verticale devant soi, diagonale, horizontale ; rapière = estocs ; épée à deux mains, grande
  hache, maillet = coups lourds ; katana = coups d'uchigatana ; lance = piqués ; hallebarde = deux tailles et un piqué ; hache
  et masse = coups de hache ; dague, katar, poings = coups rapides. Le corps n'avance plus (le bassin reste sur place).
- **Rien dans le sol** : si un bout de l'arme passerait sous le sol (lance, hallebarde, katana), le poignet la relève juste
  ce qu'il faut (bouts mesurés sur les modèles de la forge v3d).
- **Impact et enchaînement** : chaque coup porte les événements « impact » et « enchainer » ; les dégâts tombent à
  l'impact, le coup suivant part à la fin de la reprise (`Modeles.instantEvenement`).
- **Première personne** (« je vois l'animation sur mon corps mais pas en première personne », « je vois mon bras bouger,
  mais pas l'épée ») : les coups du combo se voient à la première personne, arme comprise ; dégainer et rengainer, eux, ne
  s'y voient plus (« quand je switch […] je le vois ranger l'équipement, faut pas »).
- **Saut avec les épées** (« il part en couille ») : les couches d'animation se fondent par le plus court chemin
  (quaternions) ; un fondu angle par angle faisait faire un tour au poing quand deux animations écrivaient la même pose
  autrement.
- **Ranger** : rengainer plus lent (0,8 s) ; katana glissé dans la ceinture, presque à l'horizontale, tranchant en haut
  (« faut le sortir comme si t'avais un katana ») ; hache barbue à la hanche, sortie comme l'épée (« c'est une petite
  hache ») ; lance et hallebarde plus bas dans le dos ; arc en travers du milieu du dos (« faut vraiment qu'il soit accroché
  au milieu du dos »). Longueurs des grandes armes à jour (forge v3d).
- **Taper vers le sol** avec une arme (hallebarde…) : son combo, plus le geste à une main ; seuls les outils du jeu gardent
  leur geste pour miner.
- **Magie** (« tout ce qui est de magie, faut pas que tu puisses les taper au corps à corps ») : bâton, sceptre, orbe,
  grimoire ne frappent plus (ni dégâts ni geste ; `armes.magie-sans-corps-a-corps`). Bâton tenu debout devant soi comme
  une canne, sceptre levé devant la poitrine, grimoire levé devant soi et ouvert aussi à la première personne.
- `SQUELETTES_ANCIENS` : empreinte du `pantin_mouvements.bbmodel` de la 1.25.0.

## 1.25.0 (8 déc.)

4e retour d'Antoine du 8 déc. sur la 1.24.0 : « J'ai ma jambe qui est sur le côté en mode bizarre. Et le dégainage, il est
pas bien », « Il y a tous mes membres qui sont pétés, même en F1 », « regarde tous les modes qui sont spécialisés dans les
poses et recopies leurs poses. Un copier-coller ». Les poses calculées dans le monde de la 1.24.0 (`outils/corps_armes.py`)
sont remplacées par les animations de **Better Combat 1.20.1 (GPL-3.0)**, converties exactement : `outils/better_combat.py`
(lecture playerAnimator : adoucissements, « torso » = corps entier, objet tenu ; vitesse en trois temps de Better Combat)
et `outils/armes_mods.py`. Licence et crédits : `outils/better_combat/LICENCE.md`.
- **Repos, marche, course… avec une arme** : la pose du jeu (bras qui tient l'objet, jambes droites, aucune torsion) ; les
  armes à deux mains prennent la pose de Better Combat (épée à deux mains, katana, armes d'hast, armes lourdes). Les
  réglages d'affichage de nos haches, masses, lances, bâtons et sceptres sont compensés pour que l'arme soit tenue comme
  l'épée que Better Combat suppose.
- **Coups** : ceux de Better Combat, famille par famille (épée : taille à droite, taille à gauche, estoc ; hache : deux
  coups comme son préréglage ; lance : piqués ; armes lourdes : taille et frappe de haut en bas…). Le coup porte au quart
  du temps de recharge (`Pantins.recharge`, `impactPrise`) ; un clic avant les trois quarts de la recharge du coup
  précédent est ignoré (on ne coupe plus un coup avant qu'il porte). En marchant : `_haut`, les jambes gardent le pas.
- **Arc** : archer de profil, bras de l'arc tendu vers la cible, la main gauche tire la corde jusqu'à l'encoche du modèle
  `_tension_2` (derrière l'oreille gauche) ; l'arc au repos ne touche plus le sol. **Arbalète** : poses du jeu.
- **Dégainer / rengainer** refaits : la main va chercher la poignée là où l'arme est rangée, le corps tourne en entier (plus
  de torsion à la taille), l'arme tourne par le plus court chemin (la lance et le bâton ne piquent plus vers le sol).
- **Mort avec une arme** : la chute part de la nouvelle pose de repos (plus de jambe de côté au début).
- `SQUELETTES_ANCIENS` : empreinte du `pantin_mouvements.bbmodel` de la 1.24.0.

## 1.24.0 (8 déc.)

3e retour d'Antoine du 8 déc. (« la position de base, pourquoi on est comme ça ? regarde comment font les mods ; le coup de
base bien droit ; une vraie animation de dégainage »). Postures et coups refaits d'après les mesures des animations
d'Epic Fight (idle, hold_longsword, hold_greatsword, hold_spear, walk/run, sword/longsword/greatsword/axe/spear/tachi auto)
et de Better Combat : nouveau générateur `outils/corps_armes.py` (poses du corps entier données dans le monde, jambes en
cinématique inverse : les pieds restent plantés).
- **Repos** : l'arme n'est plus tenue en garde devant le ventre ; le bras pend presque tendu, l'arme basse, la pointe
  vers l'avant et le bas, le corps de trois quarts, les pieds écartés l'un devant l'autre, les genoux souples, l'autre bras
  détendu. Épée à deux mains, grande hache, maillet : sur l'épaule. Lance : basse le long du corps, la pointe haute.
  Hallebarde : debout à côté de soi.
- **Coups** (12 familles) : armé, un pas en avant (le pied gauche avance, le bassin descend), le coup (les hanches d'abord,
  l'arme en dernier), la fin tenue, le retour. Coup 1 = coupe droite (l'arme monte derrière la tête et descend droit devant,
  dans un plan vertical) ; coup 2 = taille de droite à gauche ; coup 3 = estoc en fente (lames), diagonale vers le bas
  (deux mains), piqués (lance). Variante `coup_<famille>_<k>_haut` en marchant : le haut du corps seulement.
- **Dégainer** : `degainer_<famille>` (hanche gauche, en travers), `degainer_<famille>_droite` (hanche droite),
  `degainer_<famille>` depuis le dos ; `rengainer_g|d|dos` quand on lâche une arme. Config `pantin.degainer`.
- Hache et sceptre rangés plus haut dans le dos (la poignée à portée de main).

## 1.23.3 (8 déc.)

- **Correction** : plus aucune animation du corps en 1.23.2 dès qu'une case d'arme rangée était vide (Pantins.rangement :
  `Set.contains(null)` levait une exception à chaque tic).

## 1.23.2 (8 déc.)

Retours d'Antoine du 8 déc. sur la 1.23.1.
- **Écu en main gauche** : il flottait à près d'un bloc et demi du bras. L'affichage d'objet tourne encore l'objet d'un
  demi-tour en y : la compensation du (-0,5, -0,5, -0,5) du jeu s'ajoutait au lieu de s'annuler. Il est maintenant sanglé à
  l'avant-bras. Avec l'écu seul dans la main droite, le bras gauche reste détendu (variantes `_ecud`).
- **Armes rangées** : hache, lance, armes d'hast, bâton, sceptre (sauf baguette, éventail) toujours dans le dos, la tête en
  haut et rien ne touche le sol. La ligne passe à côté de la tête. Arc et arbalète à plat sur le dos (l'arbalète n'entre plus
  dans le corps). L'épée est plus haute à la hanche, garde et pommeau au-dessus de la ceinture. Le grimoire pend à la
  ceinture. La main vide garde les gants de la barre d'objets. L'orbe flotte devant l'épaule droite, même quand elle est
  seulement dans la barre d'objets, et bouge à peine.
- **Grimoire ouvert** en main : état « ouvert » (drapeau 6 de custom_model_data) tiré du modèle `<modele>_ouvert` ou du
  dossier voisin `..._ouvert` de la forge (GenerateurPack).
- **Plus de tremblements** : l'axe de l'arme et la place des deux mains sont cherchés une fois par mouvement (avant : à
  chaque image, ils sautaient d'une solution à l'autre, la lance « partait et revenait », l'arbalète tremblait).
- **Roulis de l'arme** : le poignet tourne le tranchant (la hache) dans le sens du coup, la corde de l'arc vers soi, le
  dessus de l'arbalète en haut, la crosse du bâton devant. Le bout de l'arme ne s'enfonce plus dans le sol.
- **Gardes** : épée plus détendue, la main libre prête ; hache tenue au bas du manche, manche presque debout ; hallebarde à
  part de la lance (fer en haut) ; bâton debout ; sceptre pointé devant et en haut ; grimoire ouvert devant soi ; orbe main
  détendue ; arc debout devant soi ; arbalète à droite. Accroupi : garde basse.
- **Coups** : épée, revers descendant au lieu du revers montant ; épée à deux mains avec tout le corps (le corps tourne
  jusqu'à 55°, fente vers l'avant) ; lance, piqués (court, fente, plongeant), et des piqués par-dessus l'épaule derrière
  l'écu (`coup_lance_ecu_1..3`) ; hallebarde, fer abattu d'en haut, balayage, piqué puis on ramène ; hache, frappe du
  tranchant ; bâton, gestes de sort.
- **Viser** : `viser_arc`, `viser_arc_tenu`, `tir_arc`, `charger_arbalete`, `viser_arbalete` refaits avec la tenue des armes
  de la forge (le corps de profil, l'arc debout, la corde tirée au menton ; l'arbalète en joue à droite).
- Empreinte du `pantin_mouvements.bbmodel` de la 1.23.1 ajoutée à la liste des fichiers livrés à remplacer.

## 1.23.1 (7 déc., soir)

- **Correction** : le serveur gardait l'ancien `pantin_mouvements.bbmodel` (l'empreinte de celui des 1.22.5 à 1.22.7 manquait à
  la liste des fichiers livrés à remplacer) : aucune animation par arme de la 1.23.0 n'était chargée.
- **En garde** (Antoine : « on tient jamais une épée comme ça ; quand elle est dégainée, faut qu'on soit en mode attaque ») :
  toutes les familles tiennent leur arme prête à frapper, au repos comme en marchant ; lance et armes d'hast à deux mains, de
  côté ; hache et masse levées devant, tenues au bas du manche ; grande hache et maillet en travers du corps ; bâton et
  sceptre pierre vers l'adversaire ; livre serré contre la poitrine ; poings en garde même en courant.
- **L'arme ne traverse plus le corps** : longueurs réelles (tailles de la forge × 1,25) ; l'axe voulu est écarté du tronc, de
  la tête, des jambes et du bras qui la tient (`degage` dans mouvements_armes.py), la main gauche reste sur la poignée.
- **Armes rangées** (`pantin.armes-rangees`, défaut true) : les armes de la barre d'objets qui ne sont pas en main sont
  portées sur le corps animé, la première grande dans le dos en travers, deux petites aux hanches, sans fourreau.
- **Orbe flottante** (`pantin.orbe-flottante`, défaut true) : une orbe en main tourne autour du joueur au lieu d'être dans sa
  main.

## 1.23.0 / mod client 0.9.0 (7 déc.)

- **Animations par arme** (demande d'Antoine : « si t'as un arc, une épée à deux mains, une lance, ça doit changer ») : le
  corps animé change selon l'arme tenue, à la manière d'Epic Fight (mouvements par type d'arme) et de Better Combat (combos
  de 3 coups, rythme armé / frappe / fin tenue / retour ; mesures seulement). 22 familles (epee, rapiere, espadon, katana,
  lance, hast, hache, grandehache, masse, maillet, fleau, dague, katar, poings, baton, focus, orbe, livre, arc, arbalete,
  fronde, ecu) : repos, marche, course, recul, accroupi, saut, chute, planer, vol (`<mouvement>_<famille>`, et
  `_<famille>_ecu` avec un écu à gauche pour épée, lance, hache, masse, fléau, dague), coups `coup_<famille>_1..3` (le
  gourdin écrase, le fléau fait tourner sa chaîne au-dessus de la tête puis fouette) et morts (en avant, sur le dos, ou à
  genoux sur l'arme lourde). Généré par `outils/mouvements_armes.py` (appelé par `mouvements-pantin.py`).
- La famille d'une arme : `prise: <famille>` dans un objet Vorace (clé vorace:prise), sinon la définition retrouvée par
  l'identifiant (objets déjà donnés), sinon devinée du nom (`forge_hallebarde_acier` : hast), gants VoraceItem portés par
  paire : poings, objets du jeu (épée, hache, trident, masse, arc, arbalète, bouclier).
- **Mort animée** : avec le corps permanent dessiné par le mod, le joueur qui meurt joue `mort` (ou `mort_<famille>`)
  pendant 1,5 s au lieu de disparaître (`pantin.permanent.mort-animee: false` pour l'ancien comportement).

## 1.22.7 / mod client 0.8.7 (7 déc.)

- **Cercles de sorts** (fil des sorts, branche `sorts-cercles`, 6fe7855) : cercle magique au torse du lanceur (plus petit et
  plus bas à la première personne), sorts lointains qui partent du cercle, drapeaux de style « +sol » / « +sans », nouveaux
  styles vent, meteore, nuage et pic de roche en colonne ; l'ancien modèle volant n'est plus montré quand le mod dessine le
  sort. Utilisé par MatsuriCoeur 0.57.0.

## 1.22.6

- **Caméra d'ultime** : avec le corps permanent, le joueur restait en mode spectateur après un ultime filmé (la caméra ne
  se terminait qu'à la disparition du pantin, qui n'arrive plus). Elle se termine maintenant à la fin de l'animation.

## 1.22.5 / mod client 0.8.6 (7 déc.)

- **Cape dans le bon sens** (mod) : retour d'Antoine, « on a l'impression qu'il y a une ombre dessus ». Les faces de la cape
  étaient tournées à l'envers : le jeu cachait la face de dehors, et de dos on voyait la face de dedans à travers (plus
  sombre, normale tournée vers le corps). Vérifié en jeu avec une cape de contrôle (dehors blanc, dedans rouge : avant on la
  voyait rouge de dos, maintenant blanche). L'image de la cape n'est plus retournée de gauche à droite. Le joueur de l'essai
  automatique porte cette cape de contrôle.
- **Armes à deux mains** : un objet Vorace avec `deux-mains: <pixels>` (écart des poings sur la poignée) porte la clé
  `vorace:deux_mains` ; tenu en main droite sans rien à gauche, le corps animé le tient à deux mains (gestes
  `tenir_deux_mains_2` à `_4` de `pantin_mouvements.bbmodel` : main gauche sous la droite sur la même poignée, lame en garde
  vers l'avant et le haut, au repos, à la marche et à la course, sans le balancement des bras). Les bras du jeu ne font que
  10 pixels : au-delà de 4 pixels d'écart, la main gauche reste à 4 (toujours sur la poignée), comme Better Combat.

## 1.22.4 / mod client 0.8.5 (7 déc.)

- **Sorts en pixels** (fil des sorts, branche `sorts-pixels`, 22b9cf4) : 11 styles de sorts dessinés en pixels par le mod
  (arc, arcane, rune, esprit, ombre, eau, feu, glace, sacre, sceau, roche) avec leurs impacts ; `ModClient.STYLES` les
  liste (utilisés par MatsuriCoeur 0.56.0).

## 1.22.3 / mod client 0.8.4 (7 déc.)

Retour d'Antoine : « ma tête saute », « mon corps et ma tête sont pas ensemble », coudes bizarres en se déplaçant.

- **Corps et tête comme le jeu** (mod) : pour un joueur debout (repos, marche, course, pas de côté, accroupi, saut, en
  tenant un objet), le lacet du corps, celui de la tête et son tangage sont pris au jeu à chaque image (`yBodyRot`,
  `yHeadRot`, comme le rendu du joueur de Minecraft), au lieu des valeurs du serveur qui arrivent un ou deux tics plus tard et
  étaient adoucies chacune de leur côté : en tournant, le corps et la tête ne se décalaient plus en même temps. Pendant un
  geste ou une compétence, rien ne change (le serveur aligne le corps) ; on passe d'un mode à l'autre en douceur.
- **Marche et course** (`pantin_mouvements.bbmodel`) : plus de rebond en dents de scie de la racine (1,5 pixel deux fois par
  foulée : toute la tête sautait), remplacé par une ondulation douce de 0,35 à 0,5 pixel ; coudes presque droits à la marche
  (5°) et stables à la course (12 à 20°) au lieu de s'ouvrir et se fermer à chaque pas ; épaules qui tournent moins sous la
  tête (3° à la marche, 5° à la course). Le fichier de la 1.22.1, s'il n'a pas été retouché, est remplacé au démarrage.

## Mod client 0.8.3 (7 déc.)

- **Sorts plus Minecraft** (fil des sorts, 88cacff) : pixels tournés vers la caméra et d'un nombre entier de pixels, trois
  tons par sort, lueurs réduites de moitié, lettres de la table d'enchantement dans le cercle de runes.

## 1.22.2

- **Polices du pack réparées** (Carte d'Orario en carrés blancs) : Minecraft refuse les majuscules dans un chemin de
  ressource, et une seule suffit pour qu'il rejette toute la police `minecraft:default` (les 1 186 glyphes de Vorace,
  carte comprise). 205 textures du tableau de quêtes (MatsuriQuetes, ex. `E01-Q001.png`) et les `cadre_A`/`noeud_U` de
  MatsuriCoeur en avaient. À la construction du pack, les fichiers sous `assets/` sont maintenant renommés en minuscules et
  les références des JSON réécrites ; un glyphe dont le chemin reste invalide est retiré (erreur au journal) au lieu de
  casser la police entière.

## 1.22.1

- **Repos, marche et course refaits** (`pantin_mouvements.bbmodel`, choix d'Antoine : « Minecraft de base, en plus
  vivant ») : genoux et coudes moins pliés, bras qui balancent librement comme ceux du jeu ; le buste tourne un peu à
  l'inverse des jambes et roule sur la jambe d'appui (la tête garde le regard droit), possible maintenant que le mod soude
  la taille et coud les cuisses au bassin ; au repos, respiration et poids du corps un peu plus visibles. Le fichier
  d'avant, s'il n'a pas été retouché, est remplacé au démarrage.

## Mod client 0.8.2 (7 déc.)

- **Le joueur se revoit dans son inventaire** : avec le corps animé en permanence, le jeu ne le dessinait plus nulle part,
  fenêtres comprises. Dans une fenêtre, c'est de nouveau le jeu qui le dessine.
- **La cape revient** : la cape du compte du joueur est dessinée par le mod sur le dos de son corps animé (elle suit le buste,
  se soulève en marchant et en courant comme celle du jeu) ; pas avec des élytres, ni si le joueur a caché sa cape.

## Mod client 0.8.1 (7 déc.)

- Sorts redessinés (branche sorts-beaux) : Javelot de foudre et Faisceau en cubes de lumière, étincelles carrées, voile, impacts plus longs (`Sorts.APRES_NS` 0,8 s).

## 1.22.0

- **Le corps animé en permanence** (`mod.corps-permanent`, vrai par défaut ; avec `mod.dessin-pantins: corps`) : chez les
  joueurs qui ont le mod, le corps dessiné par le mod ne repasse plus au joueur du jeu entre deux compétences : il joue le
  repos, la marche, la course, le saut... (pantin permanent), et les compétences par-dessus. Le serveur ne cache rien (ni
  invisibilité ni objets vidés) : le mod ne dessine pas le joueur du jeu tant qu'il dessine son corps. Les coups annoncés
  par un plugin de combat (`annoncerCoups`) partent aussi au clic sur ce corps permanent (il prend le modèle des coups).
- **À la première personne** (mod client 0.8.0) : la main du jeu reste pendant les mouvements de tous les jours (repos,
  marche, objet tenu, manger, viser...) ; les bras du corps la remplacent seulement pendant une compétence, un combo ou un
  coup parti au clic. **Une carte en main ne disparaît plus pendant une animation** : avec une carte (carte du jeu, ou un
  objet dont le modèle s'appelle « carte » ou « map », comme la Carte d'Orario) dans une main, la main du jeu et la carte
  restent dessinées.
- **Plus de coupure dans le corps** (mode corps) : le haut des cuisses est cousu au dessous du bassin (les jambes ne sont
  pas les enfants du bassin : quand il tournait ou se penchait pendant un coup, la taille s'ouvrait jusqu'à 5 pixels sur
  210 des 279 animations des classes) ; une jointure repliée à plus de 156° (coude, genou) reste fermée au lieu de
  s'ouvrir (3 animations : méditation du souffle, tir à l'arc, coup de coude).

## Mod client 0.6.1 et installateur (7 déc.)

- **Nom et ombre gardés pendant une animation** : quand le mod dessine le corps d'un joueur, le jeu ne saute plus tout le
  joueur, seulement son corps et ses couches (armure, objets tenus) ; le nom au-dessus de la tête et l'ombre restent.
- **Installateur** : trouve tout seul le launcher Minecraft du joueur (ouvert, Microsoft Store, registre, XboxGames,
  autre disque, raccourcis ; sinon on le glisse dans la fenêtre une fois) ; raccourci « Babel » qui met tout à jour, y
  compris l'installateur lui-même, puis ouvre le launcher ; une adresse de serveur changée remplace l'ancienne dans la liste.

## 1.21.0

- **Sorts projetés dessinés par le mod** (`mod.dessin-sorts`, faux par défaut ; mod client 0.6.0, protocole 5) : un plugin
  de combat lance un sort avec `VoraceAPI.lancerSortMod` et dit où il s'arrête avec `VoraceAPI.finSortMod` ; le mod le fait
  voler lui-même sur la même ligne et à la même vitesse que le serveur, à chaque image, et le dessine en lumière (couleurs
  ajoutées à l'image, sans texture) : `foudre` (vrai éclair en zigzag qui change 22 fois par seconde, avec ses branches,
  arcs qui jaillissent à l'impact), `faisceau` (rayon de lumière enroulé de deux fils, anneau et rais à l'impact, puis il
  s'amincit), toute autre valeur : une boule de lumière avec sa traînée. `VoraceAPI.sortsParLeMod` dit à qui ne plus montrer
  les modèles d'entités du sort.
- **Les sorts partent au clic** : un coup annoncé (`annoncerCoups`) peut porter son sort ; le mod du lanceur le fait partir
  au clic, après le délai du geste, sur la ligne de son regard, et l'arrête sur le premier bloc ou la première créature de
  son monde ; quand le serveur lance le même sort, il le reconnaît (pas de doublon) ; si le serveur s'arrête ailleurs, un
  éclat est aussi dessiné au point du serveur ; sans réponse du serveur en 0,7 s, il s'efface.
- `/vorace mod sorts [mod|entites]` (comparer avec les modèles d'avant) et `/vorace mod sort [foudre|faisceau]` (en lancer
  un à l'essai, sans dégâts). Pas de lumière projetée sur les blocs autour (le jeu ne le permet pas sans shaders).

## 1.20.0

- **Mobs, effets et modèles posés dessinés par le mod** (`mod.dessin-modeles`, faux par défaut ; mod client 0.5.0) : comme
  pour les pantins, leurs entités d'affichage restent sur le serveur, invisibles pour tous, et le mod dessine leurs
  morceaux lui-même. Un modèle porté par un mob suit le mob tel que le jeu le déplace ; un modèle sans entité connue du
  jeu (effet d'un coup) reçoit sa place (`PLACE`, seulement quand elle change) et glisse de l'une à l'autre.
  `/vorace mod modeles [mod|entites]`. Les modèles visés (sorts tendus vers leur cible) restent des entités.
- Le serveur ne déplace plus à chaque tic les entités d'un modèle dessiné par le mod (seulement quand sa base s'éloigne).

## 1.19.0

- **Le corps du joueur dessiné par le mod avec son vrai skin** (`mod.dessin-pantins: corps` ; mod client 0.4.0, protocole 4) :
  pendant une animation, le mod dessine le corps du joueur lui-même, avec la texture de son skin dans le jeu (base et
  seconde couche, bras larges ou fins), sur le squelette du pantin : tête, torse en deux, bras et jambes en deux. Les deux
  moitiés d'un membre (et du torse) sont **soudées à la jointure** : leurs coins communs sont posés sur le plan qui coupe
  l'angle en deux, la peau reste fermée et garde son épaisseur quand le coude, le genou ou la taille plient
  (`fr.vorace.mod.Corps`). Les morceaux de skin colorés pixel par pixel ne sont plus envoyés ; armures et objets tenus
  restent des morceaux dessinés par le mod.
- **Le serveur ne cache plus le vrai joueur** dans ce mode : le mod ne dessine pas le joueur du jeu (ni sa main à la
  première personne) tant qu'il dessine son corps animé, à l'image près. Plus d'invisibilité ni d'équipement vidé par
  paquets pour les pantins des compétences (le pantin permanent garde l'ancien fonctionnement).
- Coup reçu : l'éclair blanc puis le rouge des dégâts sont donnés au mod en une teinte (`CORPS`), plus en objets reteints.
- `mod.dessin-pantins` vaut maintenant `corps`, `morceaux` (1.18.0 : skin en morceaux d'objets) ou `entites` ; `true` et
  `false` d'avant valent `corps` et `entites`. `/vorace mod dessin [corps|morceaux|entites]`.

## 1.18.0

- **Pantins des joueurs dessinés par le mod** (`mod.dessin-pantins`, faux par défaut ; mod client 0.3.0, protocole 3) : les
  morceaux d'un pantin (skin, armure, objets tenus, copie pour soi) ne sont plus envoyés aux jeux. Leurs entités restent sur
  le serveur, invisibles pour tous (aucun paquet d'apparition, de monture ni de pose) ; le mod reçoit une fois l'objet de
  chaque morceau (`OBJET`, `PARTIES`) et les dessine lui-même sur le joueur, avec les transformations qu'il calculait déjà.
  À la première personne il ne dessine que les bras et les objets tenus de la copie pour soi (plus besoin du shader du pack
  pour effacer le reste). Un pantin caché pour un joueur, ou trop loin, cesse d'être dessiné tout de suite.
- `/vorace mod dessin [mod|entites]` : change le réglage, l'écrit dans config.yml et refait les pantins sur place.
- Un joueur sans le mod ne voit plus les pantins dans ce mode : à n'allumer qu'avec `mod.obligatoire`.
- Les modèles des mobs, des effets et les modèles posés restent des entités d'affichage pilotées par le mod.

## 1.17.0

- **Mod client obligatoire** (`mod.obligatoire`, faux par défaut) : un joueur dont le jeu n'a pas le mod, ou l'a dans une
  autre version du protocole, est renvoyé `mod.delai-refus-secondes` (10) après sa connexion, avec un message qui dit quoi
  faire (`mod.message-sans`, `mod.message-ancien`). Permission `vorace.mod.dispense` (à personne par défaut) pour jouer
  sans. `/vorace mod obligatoire [oui|non]` le règle et l'écrit dans config.yml ; `/vorace mod` dit s'il est obligatoire.

## 1.16.0

- **Coups partis au clic (mod client 0.2.0)** : le geste du pantin part chez le joueur à l'instant où il clique, sans
  attendre l'aller-retour vers le serveur. Le serveur annonce au mod l'animation que donnera son prochain clic
  (`VoraceAPI.annoncerCoups`, message `PREVU`) ; au clic, le mod la joue tout de suite sur le pantin du joueur et cache la
  main et le corps du jeu ; quand le serveur joue la même animation (message `DEPART`), le mod garde son avance et suit
  ensuite le serveur. Si le serveur en joue une autre, le mod la suit ; s'il ne joue rien, le geste s'efface après 0,7 s.
  Les dégâts, les effets et les sons restent décidés par le serveur, à son heure. Réglage `mod.prediction` (vrai par défaut) ;
  dans le jeu, `/voracemod prediction` coupe ou remet.
- **Pantin en veille** : entre deux animations, le pantin d'un joueur qui a le mod n'est plus retiré puis recréé ; ses
  entités d'affichage restent, cachées (échelle 0). Le coup suivant part donc au tic qui suit le clic chez tout le monde
  (avant : deux à trois tics pour créer et monter le pantin). `pantin.pret-pour-tous` l'étend aux joueurs sans le mod.
- Coups normaux de Vorace (`pantin.coups-temporaires`) : annoncés au mod par Vorace lui-même. Les autres plugins (combos)
  annoncent leurs coups avec `VoraceAPI.annoncerCoups` / `annulerCoups` ; `VoraceAPI.aLeMod` dit si un joueur a le mod.
- Protocole du mod : version 2 (messages `PREVU`, `VEILLE`, `DEPART`). Un mod 0.1.0 n'est plus servi par ce plugin, et
  inversement : mettre à jour les deux ensemble.
- Essais : `TestMod` (coup prédit, confirmé avec son avance, enchaîné, corrigé, abandonné, fenêtres), et l'essai dans un
  vrai jeu lève le bras tout seul et compte les coups partis au clic que le serveur a confirmés.

## 1.15.0

- **Mod client (facultatif pour les joueurs)** : un joueur qui a le mod « Vorace Client » (Fabric 1.21.4, dossier `client/`)
  reçoit sur le canal `vorace:mod` le squelette, les animations et l'état des couches de chaque modèle animé (pantins des
  joueurs, mobs, effets). Son jeu recalcule alors les poses à chaque image de l'écran avec le même `Animateur` que le
  serveur : le geste suit la courbe de l'animation au lieu de glisser d'une pose à l'autre dix fois par seconde, et tous les
  morceaux d'un modèle sortent du même calcul (ils ne se décollent plus). Le serveur garde toute la logique ; pour les
  joueurs sans le mod, rien ne change (ils ne reçoivent rien de plus).
- `/vorace mod` : joueurs en ligne qui ont le mod. Réglages `mod.actif`, `mod.modeles` (tous ou pantins), `mod.portee`.
- Dans le jeu du joueur : `/voracemod` (état du mod) et `/voracemod bascule` (couper ou remettre le pilotage, pour comparer).
- Les modèles visés (sorts tendus vers leur cible) ne sont pas pilotés par le mod pour l'instant.
- Installateur Windows (`installateur/`, Go) : installe Fabric, le mod et Fabric API dans un profil du launcher officiel.
- Essais : `fr.vorace.mod.TestMod` (messages relus à l'identique, lecteur du mod contre les transformations du serveur),
  et `outils/essai-client.sh` (un vrai jeu avec le mod sur un vrai serveur, captures d'écran).

## 1.14.0

- **Pantin à la première personne, bras seulement** (retour d'Antoine du 4 déc. : « il faut toujours le système de pantin
  comme à l'époque, on voit les bras, on voit pas le corps ») : la copie pour soi n'est plus effacée en entier. Ses bras,
  leurs manches d'armure et les objets tenus restent visibles à la première personne ; tête, torse, jambes et leur armure
  sont effacés près de la caméra. La copie est de nouveau reculée (`pantin.recul-pour-soi`, 4 pixels), comme avant 1.10.0.
  Le geste du coup se voit donc à la première personne, et non plus seulement le bras du jeu.

## 1.13.2

- Coups du pantin sans fondu d'entrée (`modeles.fondu-coups-secondes`, 0 par défaut) : une animation demandée jouée une
  fois et courte (1,5 s au plus) part tout de suite de sa première image. Avec le fondu de 0,2 s, la frappe des coups
  rapides (Tank : dans les 0,15 premières secondes) était mangée par le fondu et le geste arrivait en retard sur le clic
  (retour d'Antoine du 4 déc.). Les boucles, gestes et mouvements gardent `modeles.fondu-secondes`.

## 1.13.1

- `VoraceAPI.retenirApparitions(joueur, ms)` : retient pendant `ms` les apparitions qui volent du pantin de ce joueur (sorts
  lancés), pas celles posées sur un os (`@os` : pentacle, lueur). Pour un plugin qui fait voler lui-même un vrai projectile
  à l'endroit exact visé (matsuri-coeur 0.49.12) : on n'en voit plus deux.

## 1.13.0

- Clé de script `apparition <modèle> <animation> [taille] @<os>` : le modèle naît à la position de cet os à cet instant
  (`@milieu` : à mi-hauteur du modèle), tourné comme lui, sans viser. Sert aux effets 3D de MatsuriClasses (`fx_*`) qui
  remplacent les particules des animations (retour d'Antoine du 3 déc. : « change toutes les particules des animations par
  des vrais effets modélisés »).

## 1.12.0

- `VoraceAPI.aAnimation(modele, animation)` : savoir si un modèle a une animation avant de la jouer (Matsuri Cœur choisit la
  variante « _une_main » ou « _deux_mains » d'une compétence selon l'arme tenue, retour d'Antoine du 3 déc.).

## 1.11.1

- `construire-local.sh` (compilation sans Gradle) copie toutes les ressources, comme Gradle : le jar 1.11.0 compilé ainsi
  n'avait pas `pack-fantome/` (shaders du corps fantôme et de la copie pour soi, définitions des objets du jeu). Retour
  d'Antoine du 3 déc. : pack « pété », pantin encore vu à la première personne, joueur invisible en F5.

## 1.11.0

Compétences façon INFERNO (Devlog 2, analyse du 3 déc.) : trois effets 3D de plus, livrés et remis à chaque démarrage (comme
les éclats, ce sont les effets de Vorace : pour en changer un, le copier sous un autre nom) :
- `vorace_signal` (animation `lancer`) : losange doré au sol au lancement d'une compétence ;
- `vorace_charge` (`charge`) : étincelles dorées qui montent en spirale autour du joueur, puis éclair « prêt » au-dessus de
  son épaule ;
- `vorace_etourdi` (`etourdi`, 1 s) : deux anneaux blancs qui tournent autour de la tête d'un monstre étourdi.
Les éclats `vorace_impact` et `vorace_garde` sont maintenant remis eux aussi à chaque démarrage.

## 1.10.0

Retour d'Antoine du 3 déc., après l'analyse de la vidéo INFERNO (« enlève toutes les parties qui faisaient le truc avec le
pantin en F1 », « les trucs, il faut que ce soit des modèles 3D comme dans Inferno ») :

- **On ne voit plus son pantin à la première personne.** Sa copie (morceaux, armure, objets tenus) est marquée en entier :
  le shader du pack l'efface près de la caméra. À la première personne, on ne voit que les effets des compétences ; en F5
  et chez les autres, le pantin est entier, à sa vraie place (plus de recul de la copie). Retirés : la copie « première
  personne » sans les mouvements (1.9.0, marque 2, 1, 2), le recul de la copie (`recul-pour-soi`, `recul-regard-bas`),
  `casque-pour-soi`, la copie qui tourne avec la caméra (`soi-tourne-avec-la-camera`) et la vue « pantin » des pantins
  permanents (`premiere-personne`, `/vorace pantin vue` : la main du jeu tient toujours l'objet).
- **Touche comme INFERNO** : un mob touché devient presque blanc pendant 2 tics (`modeles.eclair-tics`, marque 3, 0, 3 lue
  par le shader du pack), reste figé le même temps sur sa pose (`modeles.arret-tics`, arrêt sur l'impact), puis rougit
  comme avant.
- **Éclats d'impact en 3D, sans particules** (`modeles.eclat-impact`) : quand un joueur frappe un mob, des traits blancs
  partent du point touché (bord de la boîte du mob tourné vers lui, à hauteur de ses yeux), avec de petits carrés blancs
  et un éclair au centre, en 0,25 s (modèle `vorace_impact`). Un coup paré au bouclier fait un éclat plus grand devant
  celui qui pare (`vorace_garde`). Les deux modèles sont livrés et remis s'ils manquent. API : `VoraceAPI.eclat`.

## 1.9.0

- **Première personne sans les mouvements** (`pantin.premiere-personne-sans-mouvements`, vrai par défaut, vue « pantin ») :
  à la première personne, ses bras et ce qu'il tient ne font plus la marche, la course, l'accroupi ni le saut ; en F5 et
  chez les autres, le pantin les fait toujours. Une seconde copie de ses bras, posée sur l'animation de repos (avec les
  gestes : objet tenu, coups par-dessus), porte une nouvelle marque (2, 1, 2) que le shader du pack efface hors de la
  première personne ; sa copie habituelle est alors marquée en entier (effacée à la première personne, entière en F5).
  Pendant une compétence, rien ne change : c'est sa copie habituelle qui joue le coup.

## 1.8.9

- `adopter-modele: ns:nom` (meuble) : le modèle du décor déjà posé à adopter, quand l'objet en a un autre (le décor d'Orario
  posé en `orario:x`, l'objet en main en `orario_main:x`, petit en main et dans l'inventaire).

## 1.8.8

- Meubles « visée » comme des blocs du jeu :
  - **collision** : `blocs: [...]` dans leur hitbox pose des barrières (aussi sur le décor adopté, seulement là où il y a
    de l'air) ;
  - **contour** : le meuble visé brille pour qui peut le casser ;
  - **molette** (prendre le bloc) : l'objet du meuble passe dans la main ; en créatif, il est créé s'il manque.

## 1.8.7

- **Meubles « visée »** (`hitbox: {visee: true, boite: [x1, y1, z1, x2, y2, z2]}`) : ni entité de clic ni barrière ; un coup
  porté en visant la boîte du modèle (à la taille et au décalage de l'ItemDisplay) casse le meuble, s'il est plus près que le
  premier bloc plein. Fait pour le décor d'une ville (des dizaines de milliers d'objets) : aucune entité en plus, on marche à
  travers comme avant.
- **`modele-pack: ns:nom`** : un objet prend un modèle d'objet déjà présent dans un pack des sources (rien n'est généré).
- **`adopter: <étiquette>`** (meuble) : les ItemDisplay déjà posés qui portent cette étiquette et ce modèle deviennent ce
  meuble à leur chargement, sans changer d'apparence (taille, décalage gardés).
- **`permission: <permission>`** (meuble) : seuls ceux qui l'ont posent et cassent ce meuble.


## 1.8.6

- `VoraceAPI.modeleCachePour(base, joueur, cache)` : cache le modèle d'une entité à un seul joueur, les autres le voient
  toujours (nouvelles parties et joueur reconnecté compris). Sert à Matsuri Quêtes : le PNJ partagé est caché au joueur
  qui a son propre guide du même nom.

## 1.8.5

- **Modèles copiés après le démarrage pris en compte** : quand un autre plugin pose ses modèles, objets ou glyphes dans
  `plugins/Vorace` après le chargement (Matsuri Classes, les 250 PNJ de Matsuri Quêtes), la reconstruction du pack les relit
  d'abord. Avant, `reconstruire()` refaisait le pack avec les anciens modèles et retenait les nouveaux fichiers comme déjà
  vus : il fallait `/vorace reload` ou un redémarrage.
- `VoraceAPI.rechargerModeles()` : relit modèles, objets et glyphes puis refait le pack (pour un plugin qui vient de copier
  ses fichiers).

## 1.8.4 (novembre 2026) : casque effacé en F1 seulement

Retour d'Antoine (29 nov., 13 h 31) : le casque doit disparaître en F1 mais pas en F5, « j'avais réussi à le faire avec
les pantins tout le temps ».

- Pendant une compétence, la tête et le casque de la copie que voit le joueur sont marqués comme ceux du pantin permanent
  (MarqueSoi) : le shader du pack les efface quand la caméra est dedans (F1) et les laisse en F5. La 1.8.3 retirait le
  casque dans les deux vues. `pantin.casque-pour-soi: true` : jamais effacés.

## 1.8.3 (novembre 2026) : le pantin entre sans trou, sans casque devant les yeux ; style d'infobulle des objets

Retours d'Antoine (29 nov.) : « je disparais pendant une microseconde avant » l'animation ; « quand j'ai une armure et que
je fais des compétences, je vois mon casque à la place de moi ».

- **Entrée du pantin** : le vrai joueur ne disparaît plus qu'au tic qui suit la première image visible de son pantin (avant,
  il disparaissait 2 ou 3 tics avant que les morceaux soient montés chez les clients : on ne voyait plus personne). Au plus
  tard 6 tics après, au cas où personne ne recevrait le pantin. Cette première image est posée d'un coup, sans glisser depuis
  l'échelle 0 des images d'attente ; le pantin part ensuite en fondu de la pose du joueur du jeu.
- **Casque pour soi** (`pantin.casque-pour-soi`, faux par défaut) : pendant une compétence, la copie que voit le joueur ne
  porte ni casque ni objet sur la tête ; les autres le voient toujours.
- **Objets** : `style-infobulle: <espace:nom>` (composant tooltip_style) : l'infobulle de l'objet prend les sprites
  `tooltip/<nom>_background` et `_frame` du pack (sacoche de cristaux de Babel).

## 1.8.2 (novembre 2026) : le pantin seulement sur les compétences, et vivant

Retours d'Antoine (29 nov.) : le pantin ne doit jouer que les compétences (combos et actives), comme du temps du
Pugiliste ; un coup normal reste le coup du jeu. Et pendant une compétence, le pantin doit rester vivant : « il regarde là
où tu regardes, ton corps il est pas raide ».

- **Coups normaux** : `pantin.coups-temporaires` passe à `false` par défaut. Sur un serveur qui a déjà un `config.yml`,
  mettre la clé à `false` à la main puis `/vorace reload`.
- **Tête vivante** (`pantin.tete-vivante`) : pendant une compétence et la pose tenue entre deux coups d'un combo, la tête
  du pantin suit le regard du joueur (en haut, en bas, sur les côtés) au lieu de rester figée par l'animation. Elle reste
  figée seulement couché et pendant une caméra de cinéma (ultimes).
- **Jambes vivantes** (`pantin.jambes-vivantes`) : quand le joueur avance pendant une compétence, les jambes du pantin
  marchent ou courent sous le coup (le haut du corps garde l'animation), en fondu selon la vitesse. Une compétence qui
  déplace tout le corps (roulade, bond : la racine tourne de plus de 25° ou glisse de plus de 3 pixels) garde ses jambes.

## 1.8.1 (novembre 2026) : le pantin seulement quand on tape

Décision d'Antoine (28 nov.) : plus de joueur animé en permanence. Le joueur reste le joueur du jeu ; son pantin n'apparaît
que quand il tape, puis repart en fondu. Les animations dessinées par le jeu du joueur viendront avec le mod du launcher.

- **Coups temporaires** (`pantin.coups-temporaires`, vrai par défaut, seulement sans pantin permanent) : au coup de bras,
  le pantin apparaît et joue le coup de l'objet en main (`coup_poing`, `coup_arme`, `coup_hache`, sinon `geste_main` ; main
  gauche comprise), gestes empruntés à `pantin_mouvements`. Les coups enchaînés reprennent le même pantin ; à la fin, il garde
  sa pose un instant puis revient en fondu à la pose du joueur du jeu (`pantin.pause-fin-secondes`, `pantin.retour-secondes`).
- Une compétence ou une emote en cours n'est jamais coupée par un coup normal.
- Miner ou poser un bloc ne fait pas apparaître le pantin (`pantin.coups-temporaires-blocs: false`).
- `VoraceAPI.ticsAvantImpact` vaut aussi pour ces coups : les dégâts peuvent tomber avec la lame.
- Correctif : un pantin de compétence trouve maintenant aussi les gestes du modèle des mouvements dès sa création.
- Le pantin permanent reste disponible mais coupé par défaut (`pantin.permanent.actif: false`).

## 1.8.0 (novembre 2026) : capes dans le dos, armures des packs portées par le pantin

Demande d'Antoine : de vraies capes dans le dos, qui bougent (« la cape du Passeur flotte même sans vent »).

- **Cape dans le dos du pantin** : `VoraceAPI.capePantin(joueur, objet)` pose l'objet affiché d'une cape (modèle dessiné dans
  le repère du haut du tronc : pivot de l'os en 8, 8, 8, dos de l'armure en z = 11, accroche aux épaules en
  8 ; 15,2 ; 11,6) ; `null` la retire. Gardée avec les données du joueur. Elle se soulève vers l'arrière avec la vitesse
  (≈ 30° en marchant, 40° en courant), un peu plus en tombant, et ondule doucement à l'arrêt. `pantin.cape: false`
  l'éteint. vorace-item 0.16 s'en sert pour la case « dos » de son menu `/equipement`.
- **Armures des packs portées sans réglage** (`pantin.armures-auto`, vrai par défaut) : tous les modèles d'équipement des
  packs fusionnés (`assets/<espace>/equipment/...`, ceux de vorace-item par exemple) sont portés par le pantin, sans les
  lister dans `pantin.armures-perso`. Sans cela, avec le pantin permanent, une armure de vorace-item ne se voyait nulle
  part (le vrai joueur est invisible et son pantin ne la connaissait pas).
- **Casque 3D de vorace-item** : un objet dont le composant equippable n'a pas de modèle d'équipement mais a un modèle
  d'objet (casque 3D sur un `iron_helmet`) est porté sur la tête du pantin tel quel, au lieu d'être dessiné en casque de fer.
- **Le pack de ressources change** (couches d'armure des armures des packs) : il est régénéré au démarrage.

## 1.7.9 (novembre 2026) : l'instant où un coup porte, pour les plugins de combat

Retour d'Antoine en jeu : « quand tu tapes avec une arme dans les animations basiques, le dégât se fait pas quand la lame
tombe, il se fait quand la lame monte. Il faut faire le dégât au moment où l'arme est censée taper. »

- `VoraceAPI.ticsAvantImpact(joueur)` : le nombre de tics entre le clic et l'instant où le coup de bras du pantin permanent
  porte (poing 4, épée 5, hache 6, autre objet 5 ; 0 sans pantin permanent ou sans coup à venir). Vorace n'applique aucun
  dégât lui-même : c'est le plugin de combat qui retarde les siens de ce délai (Matsuri Cœur 0.43.1 le fait pour
  l'attaque de base).

## 1.7.8 (novembre 2026) : genoux et coudes fermés

Retour d'Antoine en jeu : « ça se décale plus, mais quand je marche mon genou disparaît ».

- **Genoux et coudes fermés** : chaque moitié de membre (cuisse, tibia, bras, avant-bras) a maintenant une face qui ferme son
  bout du côté de l'articulation, pour la peau et pour l'armure. C'étaient des tubes ouverts : quand le genou pliait, le
  haut du tibia sortait devant la cuisse et l'on voyait au travers, surtout en regardant ses jambes à la première
  personne. Le skin n'a pas de pixels pour cette face : chaque colonne prend la couleur du pixel de la face avant qui la
  touche.
- **Le pack de ressources change** (modèles des morceaux de peau et d'armure) : il est régénéré au démarrage.

## 1.7.7 (novembre 2026) : armure fondue dans la peau, deux fois moins de paquets en armure

Chantier réseau validé par Antoine (« j'ai peur qu'avec beaucoup de gens, ça lag »).

- **Chaque couche d'armure est fondue dans le morceau de peau qui la porte** (`pantin.armures-fondues`) : un seul affichage
  au lieu de deux. Un pantin en armure complète passe de 26 morceaux (11 de corps, 15 d'armure) à 11, donc de 26 paquets
  par image et par spectateur à 11 ; sa copie pour lui-même aussi. L'objet du morceau porte la clé de l'armure
  (custom_model_data, chaînes 0 et 1 : plastron et jambières sur le tronc, jambières et bottes sur les jambes) et sa
  couleur (cuir teint) ; la définition du morceau dans le pack dessine l'armure par-dessus la peau, avec les mêmes modèles
  qu'avant, au même endroit.
- Mettre ou retirer une pièce d'armure ne refait plus le pantin : seul l'objet des morceaux concernés change.
- Gardent leur propre affichage : une pièce enchantée (son reflet couvrirait la peau), les armures en 3D et les objets
  portés sur la tête, et tout pantin dont la peau n'est pas celle du pack.
- **Le pack de ressources change** (définitions des morceaux de peau) : il est régénéré au démarrage. Avec l'ancien pack,
  l'armure du pantin ne s'afficherait pas.
- `pantin.armures-fondues: false` remet un affichage par couche, comme avant.

## 1.7.6 (novembre 2026) : tronc d'un bloc, marche qui ne repart plus de zéro, course à grande vitesse

Retours d'Antoine en jeu : « quand je marche, j'ai des parties de mon pantin qui se désassemblent : les jambes, la moitié
de mon tronc » ; « quand je vais un peu vite ou que je fais tout droit, à gauche, à droite, ça recommence l'animation de
zéro : je m'arrête, je reprends, je m'arrête, je reprends » ; « quand je vais trop vite, ma course est un peu chelou ».

- **Tronc d'un bloc** dans tous les mouvements et tous les gestes : il ne se tord plus et ne roule plus, il se penche
  seulement, autour des hanches, comme le corps du jeu. Le tronc est en deux morceaux et les jambes tiennent à la racine,
  pas au bassin : tourner le haut sur le bas (16° à la marche, 32° pour viser à l'arc) ou le bassin sur les jambes ouvrait
  des cassures à la taille et aux hanches. Le contrôle (`outils/verifier-mouvements.py`) et les tests le refusent
  maintenant. Le bras d'arc se tend devant l'épaule au lieu de compter sur la torsion.
- **La marche ne s'interrompt plus quand on change de direction** : tout droit, de biais ou de côté, c'est le même
  mouvement (le corps se tourne vers là où il va) ; seule la marche à reculons en est un autre, comme dans le jeu (à partir
  de 100° du regard, jusqu'à 85° pour en sortir). Avant, le sens était lu par rapport au corps en train de tourner : la
  marche, le pas de côté et le recul se relayaient à chaque changement de direction, chacun repartant de zéro.
- **Vitesse lissée** : le serveur reçoit les déplacements par à-coups (aucun pendant un tic, deux au suivant) ; la course
  sautait d'une allure à l'autre, repassait par le repos, et sa cadence tremblait. De la marche à la course à 0,24 bloc par
  tic, retour à la marche à 0,2 seulement.
- **À grande vitesse** (potion, élan d'une compétence) : la cadence de la course ne suit plus qu'à 40 % au-delà de son
  allure et plafonne à 1,3 fois, au lieu de 1,8 (les jambes moulinaient). En courant par bonds, un seul tic au sol entre
  deux sauts ne ramène plus la course.
- Le `pantin_mouvements.bbmodel` de la 1.7.5 est remplacé tout seul s'il n'a pas été retouché.

## 1.7.5 (novembre 2026) : un coup ne bouge que le bras qui frappe, moins de paquets

Retours d'Antoine en jeu : « pourquoi quand je tape, l'autre main se baisse en même temps ? Normalement il n'y a qu'une
main » ; « quand je tape, il y a la moitié de mon corps qui bouge, la moitié de l'armure qui ne devrait pas bouger » ;
« vérifie au niveau des paquets si on a fait le maximum pour pas que ça lag avec beaucoup de gens ».

- **Un coup ne bouge que le bras qui frappe** (`coup_poing`, `coup_arme`, `coup_hache`, `geste_main`) : plus de contrepoids
  de l'autre bras, plus de rotation du buste (la moitié haute du corps et de l'armure tournait sur la moitié basse, la cassure
  se voyait à la taille). Les tailles restent en diagonale, d'en haut à droite vers le bas à gauche.
- **Images presque identiques non renvoyées** (`modeles.economie-images`) : un morceau dont l'image a bougé de moins d'un
  quarantième de pixel et de 0,3° depuis la dernière envoyée n'est pas renvoyé. Avant, un pantin au repos envoyait un paquet
  par morceau à chaque tic (il respire : chaque image différait d'un cheveu). Vaut aussi pour les mobs animés.
- **Foule** (`pantin.permanent.foule`, 8) : quand plus de 8 autres joueurs sont à moins de 32 blocs d'un pantin, ses images
  partent tous les 2 tics au lieu de chaque tic (3 tics au-delà de 24 joueurs) ; le jeu adoucit entre deux. Sa propre copie
  reste à chaque tic.
- Le `pantin_mouvements.bbmodel` de la 1.7.4 est remplacé tout seul s'il n'a pas été retouché.

## 1.7.4 (novembre 2026) : tailles en diagonale, corps tourné vers là où il va, course et saut de combattant

Retours d'Antoine en jeu : « quand je cours en F1, je vois trop les bras » ; « le saut, c'est pas un saut normal : toute
l'animation doit être réaliste, mais stylée, un mec qui sait se battre » ; « pour les coups, regarde les compétences et fais
un coup en diagonale, d'en haut vers le bas, de droite à gauche » ; « quand tu avances et que tu vas vers la droite en même
temps sans bouger ton regard, ça fait un truc bizarre : le corps doit se décaler vers là où tu vas, la tête reste à regarder
au même endroit ».

- **Le corps se tourne vers là où il va**, comme le jeu (mesuré dans LivingEntity.tick de Minecraft 1.21.4) : en marche, il
  rejoint la direction du déplacement (30 % de l'écart par tic), sans s'écarter de plus de 50° du regard ; à plus de 95° du
  regard, il marche à reculons. En avançant de biais sans tourner la tête, le corps part de biais et marche droit devant
  lui, la tête regarde toujours devant. Pendant un coup ou une visée, il revient face au regard. Le mouvement joué (marche,
  recul, pas de côté) est choisi par rapport au corps. `pantin.corps-vers-le-mouvement: false` pour l'ancien réglage.
- **Tailles en diagonale** (`coup_arme`, `coup_hache`), sur le modèle de celles des compétences (Lame du vent, Taille
  croisée) : d'en haut à droite vers le bas à gauche. L'arme monte au-dessus de l'épaule, à l'extérieur, le buste se tourne
  (24°) ; il revient (jusqu'à -36°) et plonge, la lame traverse devant lui et finit basse devant l'autre hanche. Le coude
  plie dans le plan de la taille : la lame tranche sur son fil.
- **Course** : les bras restent bas et tirés vers l'arrière, un peu écartés (ils balancent de 23° devant à 37° derrière), le
  buste en avant. À la première personne, les mains restent à 60° sous le regard, hors du champ.
- **Saut** : un bond d'athlète (un genou haut, l'autre jambe repliée dessous, le buste en avant, les coudes tirés en
  arrière) au lieu des bras ouverts. **Chute** : maîtrisée, genoux pliés prêts à amortir, bras à peine ouverts au lieu
  d'être levés en croix.
- Le recul de sa copie à la première personne suit l'axe du regard (le corps peut maintenant être tourné de 50°).
- Le `pantin_mouvements.bbmodel` de la 1.7.3 est remplacé tout seul s'il n'a pas été retouché.

## 1.7.3 (novembre 2026) : arme portée sur le côté, un vrai coup par arme, tête et épaules à la première personne

Retours d'Antoine en jeu : « quand on marche, il faudrait que l'épée soit pas aussi devant nous, elle devrait être sur le
côté ; c'est bon pour un arc parce qu'il est court » ; « pour chaque coup, faut une vraie animation : un vrai coup de poing,
un vrai tapage à l'épée, à la hache, tous les coups possibles » ; « quand je regarde par terre en marchant, je vois ma
tête » ; « c'est un peu bizarre de voir ses épaules aussi grosses sur soi ».

- **Arme longue portée sur le côté** (`tenir_arme` : épée, hache, pioche, pelle, houe, lance, trident, masse) : le bras
  pend, la lame pointe vers le sol devant le pied, un peu ouverte vers l'extérieur. Elle ne barre plus la vue. Les autres
  objets (arc, bloc, nourriture) restent tenus devant, comme dans le jeu. Variantes pour les deux mains : `tenir_arme_gauche`,
  `tenir_arme_deux` (arme et objet), `tenir_deux_arme`, `tenir_armes`.
- **Un coup par sorte d'objet**, pour la main droite et la gauche :
  - main vide : `coup_poing`, un direct (le poing se ramène aux côtes, part droit devant, le buste tourne, l'autre main
    monte en garde) ;
  - épée, trident, lance : `coup_arme`, une taille de haut en bas avec tout le haut du corps (élan au-dessus de l'épaule, le
    buste revient et plonge, le poignet se casse, l'autre bras fait contrepoids), qui part du côté et y revient ;
  - hache, masse : `coup_hache`, plus lourd (élan plus long, la hache tombe de plus haut et finit basse) ;
  - pioche, pelle, houe, bloc, objet : `geste_main`, le coup court.
- **Un coup va au bout avant d'être relancé** : en minant, le jeu relance le bras tous les 3 ou 4 tics ; le geste repartait
  à chaque fois de son élan et ne frappait jamais. Il n'est relancé qu'après avoir porté (60 % de sa durée).
- **Sa tête n'est plus dessinée à la première personne** (pantin permanent) : la tête de sa copie porte la marque que le
  shader du pack efface près de la caméra, comme ses bras en vue « main-du-jeu ». En F5, elle est là. Elle se penche avec le
  regard et passait devant la caméra quand il regardait par terre.
- **Recul quand il regarde par terre** (`pantin.recul-regard-bas`, 5 pixels) : les yeux du jeu sont 3 pixels au-dessus du
  torse ; en baissant les yeux, le torse et les épaules remplissaient l'écran. Le corps recule à mesure que le regard
  descend (de 20° à 80°) : il voit son ventre en bas de l'écran et ses pieds.
- **Geste de fond** (la main qui tient un objet) : joué à 85 %, le bras qui porte l'arme balance un peu avec la marche au
  lieu d'être figé ; on passe d'un objet à l'autre en fondu (le bras ne retombe plus entre les deux) ; il s'efface à la
  nage, en rampant, en vol, sur une échelle et au lit, où les deux bras font le mouvement.
- Le `pantin_mouvements.bbmodel` de la 1.7.2 est remplacé tout seul s'il n'a pas été retouché (60 animations).

## 1.7.2 (novembre 2026) : course, vol en créatif, coup d'épée droit, manches courtes, épée en double

Retours d'Antoine en jeu : « comment tu cours, c'est pas beau, surtout les deux mains qui font comme ça ; c'est encore plus
dégueulasse en vol, quand tu voles en créatif, faudrait une animation spéciale » ; « quand je tape, j'ai l'impression que je
tape pas droit » ; « l'armure en diamant qui va sur la deuxième partie du bras, ça fait un bug de texture » ; « je vois l'épée
qui est dans ma main visible, qui est pas dans le pantin ». Mesures reprises sur Mo' Bends (course, coup d'outil, vol).

- **Course** : les bras restent longs, comme ceux du jeu (avant-bras plié de 20 à 46° au lieu de 72 à 88°), et le buste tourne
  deux fois moins. Les coudes pliés à 90° qui pompaient faisaient monter les deux mains dans le champ à la première personne.
- **Vol en créatif** : deux mouvements à lui au lieu de la course dans le vide. `planer` (sur place, en reculant ou de
  côté) : le corps flotte, bras un peu ouverts, une jambe pliée. `planer_avance` (vers l'avant) : le corps penché de 26°,
  les bras le long du corps, les jambes qui traînent ; la tête reste à la place du joueur.
- **Coup de bras droit** : de haut en bas devant l'épaule, comme le jeu, au lieu d'une diagonale venue du côté. Le bras
  reste dans le plan de l'épaule, l'épée descend sur son tranchant ; le poignet se casse pendant le coup (45°), la lame part
  de derrière la tête et finit pointée devant, un peu vers le bas.
- **Armures à manches courtes** : plus de couche d'armure sur l'avant-bras pour les armures du jeu. Mesuré sur leurs
  textures : la manche du plastron s'arrête au-dessus du coude (lignes 0 à 4 ou 5 des 12 du bras, 6 pour la netherite) ;
  la couche de l'avant-bras n'en montrait que le bord, qui partait avec l'avant-bras et se décollait de l'épaulière dès que
  le coude pliait. Pour une armure d'un pack : `pantin.armures-manches-courtes` dans config.yml.
- **Épée dessinée deux fois** (dans la main du jeu et dans celle du pantin) après l'avoir prise dans un inventaire, celui du
  mode créatif surtout : le client y déplace lui-même sa copie de l'objet, sans la marque « caché en main », et le serveur ne
  lui renvoyait rien. Sa barre lui est maintenant renvoyée un tic après chaque clic dans un inventaire et à sa fermeture.
- `outils/apercu-mouvements.py` : le fichier de relecture Blockbench avec une épée en main.
- Le `pantin_mouvements.bbmodel` de la 1.7.1 est remplacé tout seul s'il n'a pas été retouché.

## 1.7.1 (novembre 2026) : animations du pantin plus belles, contrôlées une à une

Retour d'Antoine : « c'est bien, mais faut vraiment aller beaucoup plus loin : des animations super belles, qui ne sont pas
buggées. Magnifiques, mais simples, pas trop compliquées. »

- **Un contrôle rejoue chaque animation tic par tic** (`outils/verifier-mouvements.py`) et signale : une main, un avant-bras ou
  un coude dans la tête ou le buste, un pied sous le sol, un os qui saute (plus de 70° en un tic, 90° pour un coude), une
  boucle qui ne se referme pas. Il a trouvé 12 défauts dans la 1.7.0, tous corrigés ; les 47 animations passent.
  - coup de bras : le bras tournait de 100° en un tic (il sautait à l'écran) ;
  - viser à l'arc : la main de corde entrait dans la tête ; elle s'arrête maintenant sous la mâchoire ;
  - manger : l'avant-bras touchait le visage ;
  - tir à l'arc : le bras de corde sautait au lâcher.
- **Coup de bras** refait (9 tics au lieu de 6) : la main suit une courbe (armé sur le côté, à hauteur d'épaule, bref arrêt,
  puis le coup accélère en diagonale), au lieu d'aller en ligne droite d'une pose à l'autre.
- **Arc bandé qui respire** (`viser_arc_tenu`) : après la traction (1 s), le pantin n'est plus figé, l'arc et la main de corde
  bougent à peine. **Tir** : la main de corde part en arrière, l'arc tient un instant puis redescend (10 tics).
- **Repos** : en plus de la respiration, le poids du corps passe lentement d'une jambe à l'autre (8 s), la tête suit à peine.
- **Marche et course** : l'avant-bras suit le bras avec un peu de retard (le coude se plie quand le bras arrive devant), et
  le corps monte et descend sans à-coup quand le pied d'appui change.
- **Coup reçu** : le bassin, le buste et la tête partent en arrière l'un après l'autre ; les bras gardent ce qu'ils faisaient
  (la main qui tient l'épée ne lâche plus sa pose). Il n'est plus joué pendant un geste tenu (arc bandé, bouclier levé,
  repas) : il coupait le geste, qui repartait de zéro.
- **D'un geste à l'autre sans que le bras retombe** : le geste tenu qu'on quitte reste sous le suivant le temps qu'il entre,
  puis sort en fondu (traction de l'arc → arc bandé → tir, fin d'un repas, bouclier baissé).
- Le fichier `plugins/Vorace/modeles-animes/pantin_mouvements.bbmodel` de la 1.7.0 est remplacé tout seul s'il n'a pas été
  retouché.

## 1.7.0 (novembre 2026) : toutes les animations du pantin refaites

Retour d'Antoine : « fais des animations plus réalistes que celles de Minecraft, prends en base les mods et les MMO ».

- **Les mouvements du pantin sont réécrits** (`pantin_mouvements.bbmodel`, généré par `outils/mouvements-pantin.py`) : 45
  animations au lieu de 24. Chaque mouvement part de celui du jeu (formules de Minecraft 1.21.4) et des mesures prises sur
  Mo' Bends (buste qui tourne de ±20° en marche, bras levés sur les côtés en chute...), avec des genoux et des coudes, les
  épaules qui tournent à l'inverse du bassin, et la racine qui descend pour que le pied d'appui touche le sol.
  - Mouvements : repos, marche, course, recul, pas de côté, accroupi, accroupi en marche, saut, chute, nage (la brasse du
    jeu), **ramper** (pose de nage hors de l'eau), échelle, assis, dormir, vol, **vrille** (trident avec Impulsion).
  - Gestes, pour la main droite et la main gauche (`_gauche`) : **tenir** (la main qui tient un objet, bras levé comme dans
    le jeu), coup de bras (armé près de l'oreille puis coup en diagonale, le buste tourne), manger, **boire**, viser à l'arc
    (la main de corde tire jusqu'à la joue en 1 s, le buste s'ouvre, puis tient), **tir à l'arc** (au lâcher de la flèche),
    **charger l'arbalète**, viser à l'arbalète (arbalète chargée en main), bouclier, trident, longue-vue, **cor**,
    **brosse**, coup reçu.
  - Les mains sont posées par cinématique inverse : le script dit où va la main (la bouche, la corde, l'œil), il trouve les
    angles du bras. Un test vérifie que Vorace les pose au même endroit que Blockbench.
  - Le fichier `plugins/Vorace/modeles-animes/pantin_mouvements.bbmodel` de la 1.6.0 est remplacé tout seul au démarrage
    s'il n'a pas été retouché ; un fichier retouché est gardé (le supprimer pour recevoir le nouveau).
- **Cadence réglée sur la vitesse du joueur**, comme le jeu : marche, course, recul, pas de côté, accroupi, échelle et
  ramper avancent de la distance parcourue. Les pieds ne glissent plus sous une lenteur ou un bonus de vitesse, et un joueur
  arrêté sur une échelle ne grimpe plus dans le vide. D'une allure à l'autre, le même pied reste devant.
- **Les bras qui visent suivent le regard** vers le haut et le bas (arc, arbalète, bouclier, longue-vue, cor), comme le jeu.
- **Le corps se penche vers le regard** à la nage, en vol et en vrille (le jeu fait pareil) ; la tête du pantin est à la place
  du joueur dans ces mouvements (ses yeux restent dans la tête du pantin, il ne voit plus son dos à la première personne).
- **Dormir** : le pantin est couché dans le sens du lit, la tête sur l'oreiller.
- **Geste de fond** : la main qui tient un objet reste levée sous les autres gestes ; un coup de bras part de cette pose et y
  revient, sans que le bras retombe. Les postures de classe (« combat ») gardent leurs propres bras.
- **Gestes tenus** (`hold`) : l'arc bandé et l'arbalète chargée restent sur leur dernière pose au lieu de rejouer. Un geste
  court (coup de bras) entre et sort en 2 tics : avec le fondu de 4 tics, il n'atteignait jamais sa pleine amplitude.

## 1.6.0 (novembre 2026) : pantin permanent, corps fantôme, armures en volume

- **Pantin permanent** (`pantin.permanent.actif`, ou `/vorace pantin permanent on`) : le joueur est remplacé tout le temps
  par son pantin. Il joue de lui-même le repos, la marche, la course, le recul, les pas de côté, l'accroupi, le saut, la
  chute, la nage, l'échelle, assis et couché ; par-dessus, les gestes du bras (frapper, poser, miner), manger, viser à l'arc
  ou à l'arbalète, le bouclier, le trident, la longue-vue, et un sursaut aux coups reçus. Les compétences se jouent sur le
  même pantin, qui revient ensuite à ses mouvements. Entre deux compétences, son corps tourne comme celui du jeu (en retard
  sur le regard, la tête suit). Retiré en spectateur, sous une vraie potion d'invisibilité et à la mort, remis tout seul.
- **Modèle des mouvements** `modeles-animes/pantin_mouvements.bbmodel` (installé s'il manque, généré par
  `outils/mouvements-pantin.py`) : ses animations sont prêtées à tout modèle au squelette du joueur (les modèles des
  classes) par le nom des os ; un modèle qui a sa propre « marche » garde la sienne. Postures : « marche_combat »,
  « repos_blesse »... sont prises à la place de « marche », « repos » quand la posture est donnée (API, commande).
- **Corps fantôme** : le vrai joueur n'est plus invisible pour le serveur (les monstres de vorace-mob ignoraient un joueur
  invisible) mais seulement dans les paquets. Chez lui, une équipe qui ne contient que lui le fait dessiner en fantôme ; le
  shader du pack le rend opaque dans les menus (il se voit dans son inventaire, armure comprise) et l'efface dans le monde.
  Les dessins d'armure portée du pack sont marqués (opacité 253) pour n'être dessinés sur le vrai joueur que dans les menus.
  Avec un pack de shaders Iris ou OptiFine, le fantôme reste semi-transparent (`pantin.fantome.equipe-soi: false` le coupe).
- **Montures par paquets** (`pantin.monter-par-paquets`) : les morceaux du pantin ne sont passagers du joueur que chez les
  clients ; les téléportations des plugins ne sont plus bloquées et les déplacements des morceaux ne sont plus envoyés.
- **Réseau** : au-delà de `pantin.permanent.distance` (48), un joueur ne reçoit plus les morceaux du pantin et voit le joueur
  du jeu (corps et équipement rendus chez lui seul) ; quand personne n'est tout près, les morceaux sont mis à jour moins
  souvent (la copie pour soi reste à chaque tic).
- **Armures** : objets portés sur la tête (casque 3D de vorace-item, citrouille, tête) posés sur la tête du pantin comme le
  jeu le fait ; armures en volume tirées d'un .bbmodel (`pantin.armures-3d`, groupes « casque », « plastron »,
  « jambieres », « bottes »).
- **Première personne comme le mod First-person Model** (`pantin.permanent.premiere-personne`, essai en jeu avec
  `/vorace pantin vue pantin|main-du-jeu`) :
  - `pantin` (défaut, le réglage d'origine du mod) : le pantin tient l'objet dans ses mains, à la première personne comme
    en F5 ; la main du jeu est cachée (l'objet garde son icône dans la barre). Le joueur voit ses bras et son arme bouger
    avec ses animations.
  - `main-du-jeu` (« Vanilla Hands » du mod) : la main du jeu tient l'objet ; les bras de sa propre copie du pantin (skin et
    armure) sont effacés quand la caméra est dans sa tête, par le shader du pack (ils portent une marque dans leur teinte,
    deux bits bas des couleurs, que les autres pantins évitent) ; sa copie ne tient rien hors compétence.
  Un pantin permanent a toujours sa copie pour lui-même, même avec `recul-pour-soi: 0`.
- **La tête du pantin suit le regard, comme dans le jeu** : l'os de tête du pantin (« peau_tete ») n'était pas reconnu, la
  tête ne tournait donc jamais, ni de côté ni de haut en bas. Elle regarde maintenant où regarde le joueur (jusqu'à 90°
  vers le haut ou le bas). À l'arrêt, elle tourne seule sans que le corps bouge, jusqu'à 50° (`pantin.tete-max`) ; au-delà,
  elle entraîne le corps. En marche, le corps rejoint le regard (`pantin.corps-suit-regard`). Pendant une compétence, le
  corps est face au regard tout de suite et la tête reste à l'animation ; pendant un coup de bras ou une visée, il
  s'aligne en deux ou trois tics.
- **Gestes en boucle (viser à l'arc, manger, bouclier levé)** : les bras ne retombent plus à chaque tour de l'animation
  (le fondu d'entrée repartait de zéro à chaque boucle, toutes les secondes pour l'arc).
- **Pantin à la taille des joueurs du jeu** (`pantin.taille: 0.9375`, 1,875 bloc) : à 1, il faisait 2 blocs et son crâne
  entrait dans le plafond.
- **Arc tendu dans la main du pantin** : pendant que le joueur vise, l'arc de son pantin est dessiné bandé (arc du jeu :
  définition du pack ; arcs de vorace-item 0.14.13 et plus : drapeau 5 « tendu »). Un affichage d'objet n'a pas de porteur,
  le jeu l'aurait laissé au repos.
- **Barre d'objets du pantin permanent** : les copies « cachées en main » des objets du jeu gardent leur vraie icône
  (potion à sa couleur, boussole et horloge qui tournent, arbalète chargée) et les blocs tenus sont cachés aussi (définitions
  du jeu 1.21.4 livrées avec Vorace ; sur une autre version, icônes simples et blocs non cachés, comme avant). Un objet
  dont l'apparence vient des nombres ou textes de custom_model_data (pack d'un autre plugin) n'est plus remplacé.
- **Mode créatif** : un objet de la barre déplacé avec le pantin permanent ne garde plus la marque « caché » (drapeau 4 ou
  0 et définition `cache_tiers/` ou `cache_en_main/` : il restait invisible en main pour tout le monde). Le serveur le
  reçoit nettoyé ; les objets déjà abîmés sont réparés tout seuls.
- **Armures effacées dans le monde seulement avec le pantin permanent** : sans lui (réglage par défaut), le pack ne touche
  plus aux armures portées. Avant, `cacher-toutes-armures` retirait leur armure à tous les joueurs, monstres et
  porte-armures même sans pantin permanent. Après `/vorace pantin permanent on|off`, la commande dit s'il faut reconstruire
  le pack. L'armure du joueur n'est plus jamais dessinée sur son corps invisible, même avec un pack pas encore reconstruit.
- **Caméra de cinéma avec les montures par paquets** : à la descente des morceaux, leur position exacte est renvoyée aux
  clients (le pantin d'un ultime pouvait être dessiné chez les autres joueurs décalé du chemin parcouru depuis son
  apparition).
- **Charge** : un joueur qui arrive reçoit une seule annonce de passagers par pantin (une par morceau avant) ; les morceaux
  montés par paquets ne sont plus déplacés sur le serveur à chaque tic, seulement quand le joueur s'éloigne de 2 blocs.
- Essai : `pantin.soi-tourne-avec-la-camera` (copie pour soi en billboard, plus de retard en tournant à la 1re personne).
- Commandes : `/vorace pantin permanent on|off`, `vue pantin|main-du-jeu`, `posture <posture|aucune> [joueur]`, `modele <modèle> [joueur]`.
- API : `pantinPermanentActif`, `pantinPermanent`, `modelePantin`, `posturePantin`, `autoriserPantin`. `arreterJoueur` et
  `relacherJoueur` n'arrêtent que l'animation d'un pantin permanent.

## 1.5.5 (novembre 2026) : fin d'animation sans saut vers le joueur

- **Le pantin revient à la pose du vrai joueur avant l'échange** : après sa dernière pose (gardée 0,1 s pour enchaîner un
  combo), il glisse en 0,25 s vers la pose que le jeu donne au joueur, puis l'échange se fait. Plus de « retour au skin de
  base » d'un coup à la fin d'une animation.
- **Le corps tourne comme celui du jeu** : le jeu fait tourner le corps du joueur en retard sur son regard ; le pantin part de
  cette orientation au début de l'animation et y revient à la fin, la tête continuant de regarder où regarde le joueur. Le
  torse ne pivote plus au moment de l'échange.
- **Bras comme le jeu les met** : le bras qui tient un objet est levé de 18° vers l'avant, comme sur le vrai joueur (main
  gauche des gauchers comprise), au départ comme au retour.
- Le coup suivant d'un combo lancé pendant le retour reprend le même pantin, en fondu.
- Nouveaux réglages `pantin.pause-fin-secondes` (0,1) et `pantin.retour-secondes` (0,25 ; 0 = échange immédiat comme avant).
- API : `VoraceAPI.relacherJoueur(joueur)` arrête une animation en boucle en douceur (`arreterJoueur` reste immédiat, à
  garder avant une téléportation).

## 1.5.4 (novembre 2026) : ranger les modèles animés dans des dossiers

- **Un modèle animé s'appelle par le nom de son fichier, quel que soit son dossier** : on peut ranger
  `plugins/Vorace/modeles-animes/` en sous-dossiers (par exemple `classes/mage/mage.bbmodel`), le modèle s'appelle toujours
  `mage`. Avant, il s'appelait `classes/mage/mage` et les plugins qui le demandaient par son nom ne le trouvaient plus.
- L'ancien nom par chemin marche toujours (`modelengine/…`, mobs déjà posés).
- Si deux fichiers portent le même nom dans deux dossiers, chacun garde son chemin comme nom et la console le signale.

## 1.5.3 (novembre 2026) : icônes « cachées en main » voulues

- **Une icône peut garder sa définition « caché en main »** : un objet du serveur marqué `vorace:cache_en_main_voulu` (donnée
  persistante) n'est plus « réparé » par Vorace. Matsuri Cœur 0.42.1 s'en sert pour les icônes de compétences de la barre
  (dessinées dans la barre, rien dans la main quand on passe sur leur case) ; sans la marque, la réparation des copies du mode
  créatif leur retirait leur modèle toutes les 2 secondes et la barre ne montrait plus que des papiers.

## 1.5.2 (novembre 2026) : objets du jeu cachés en main, bouclier sanglé

(La 1.5.1, branche `tenue-retournee`, est abandonnée.)

- **L'arme de la main droite ne disparaît plus chez les autres joueurs après une animation** : à la fin du pantin,
  l'équipement réel était renvoyé aux autres avant que le joueur ne soit retiré des entités cachées ; l'écoute des paquets
  (fil réseau) vidait encore le premier envoyé, la main droite, et l'arme restait invisible pour les autres jusqu'au
  changement suivant. Le joueur est maintenant retiré d'abord, les deux mains sont renvoyées encore une fois au tick
  suivant, et le filet qui rattrape un joueur resté caché renvoie aussi son équipement aux autres.
- **Pendant une animation du pantin, plus d'arme en double** : un objet à l'apparence du jeu (épée de netherite, épée de fer,
  bâton de blaze, bouclier...) n'a pas de définition de vorace-item qui lise le drapeau « caché en main » ; le joueur le voyait
  encore dans sa main (première personne et F5) en plus de celui du pantin. Sa copie prend maintenant la définition
  `vorace:cache_en_main/<objet>` du pack de Vorace : rien en main, l'icône du jeu dans l'inventaire, au sol et dans un cadre.
  Une copie revenue du client en mode créatif est réparée (modèle retiré).
- **Bouclier dans la main gauche du pantin** : il est sanglé à l'avant-bras (plaque à l'extérieur du bras, haut vers le
  coude, centre 4 pixels au-dessus du poing), comme l'écu des animations. Avant, le réglage « main gauche » du bouclier du jeu
  était pris égal au réglage droit (translation (10, 6, -4)) alors qu'il vaut (10, 6, 12) : la plaque flottait à 28 pixels du
  poing, près de 2 blocs.
- **Poignet qui tourne autour de la poignée** : l'objet tenu part maintenant du bout de l'avant-bras calculé depuis le pivot de
  l'os du poing (milieu du bas du cube de l'avant-bras), et non plus du pivot lui-même. Un pantin dont le pivot du poing est
  posé sur la poignée de l'arme (matsuri-classes 0.39.0) plie le poignet sans que la poignée sorte du poing ; un pantin au
  pivot classique (bout de l'avant-bras) ne change pas.
- **Apparition posée sur la cible** : clé « apparition <modèle> <animation> [taille] posee[=centre] ». Visée, elle n'est plus
  étirée entre la main et la cible : tout le modèle, dessiné centré à `centre` blocs devant le lanceur (2 par défaut), est
  déplacé d'un bloc jusqu'à la vraie cible et à sa hauteur (`Visee.posee`). Pour ce qui se pose au sol (sceau, zone, pluie
  d'éclairs) : étiré, un cercle s'allongeait et se décalait de la cible.
- **Double d'un joueur** : `VoraceAPI.attacherDouble(mob, joueur, modèle, animation)` habille un mob du skin, de l'armure et des
  objets en main d'un joueur, sur un modèle au squelette du pantin (Clone d'ombre de l'Assassin : avant, un zombie coiffé de sa tête).

## 1.5.0 (novembre 2026) : apparitions visées

- **Une apparition peut viser un point** : `VoraceAPI.viser(joueur, point)` donne aux apparitions que lance le pantin de ce joueur
  (clé « apparition <modèle> <animation> ») un point à atteindre pendant deux secondes. Un sort dessiné pour une cible à deux blocs
  devant le lanceur vole alors jusqu'à la vraie cible, à n'importe quelle distance et hauteur : l'apparition se tourne vers elle,
  et les places de ses pièces sont étirées entre la main (11/16 de bloc devant) et la cible dessinée (2 blocs devant, à 21/16 de
  bloc de haut). Le dessin des pièces ne change pas ; une pièce et ses filles bougent ensemble.
- **Pièces tendues** : une pièce dont le nom finit par `_tendu` (éclair, rayon tiré d'un point vers un autre, le long de son -z)
  est en plus retournée et allongée pour rejoindre le point suivant.
- `VoraceAPI.viser(joueur, null)` efface le point (compétence sans cible, ultime). Sans appel, rien ne change.
- Tests : `TestVisee` (cible dessinée sur la vraie cible, mi-course, lacet, trait tendu, taille).

## 1.4.10 (novembre 2026)

- Caméra de cinéma : de nouveau en mode spectateur rattaché à un affichage invisible (fluide, sans barre d'objets ni
  interface). `pantin.camera-mode: monture` pour garder la barre d'objets (moins fluide).
- Emojis du chat collés tels quels : gardés pour un joueur qui a leur permission (glyphes à raccourci, hors fonds de
  menus, 16 pixels de haut au plus). Les autres caractères des polices (interface, espaces négatifs) restent retirés.

## 1.4.9 (novembre 2026)

- Caméra de cinéma : la monture est un support d'armure invisible (marqueur) au lieu d'un affichage d'objet ; le client
  adoucit ses déplacements, le joueur monté dessus suit la caméra sans à-coups.
- Arme par paire : de nouveau montrée au joueur lui-même dans sa main gauche (deux armes en F5) ; la case de la main
  gauche à côté de la barre d'objets est transparente dans le pack (`pantin.cacher-case-main-gauche`), et la copie n'y
  montre pas d'icône. `pantin.paires-soi` pour revenir à « les autres seulement ».

## 1.4.8 (novembre 2026) : sécurité

- Caractères des polices du pack (zone d'usage privé d'Unicode : images de l'interface, espaces négatifs) retirés de ce
  qu'écrivent les joueurs : chat, commandes, panneaux, livres, renommage à l'enclume. Ils pouvaient couvrir l'écran des
  autres ou imiter l'interface et les messages du serveur. Les emojis passent toujours par leurs raccourcis. Permission
  `vorace.glyphes.bruts` (op) pour les écrire quand même.
- Skins du pantin : téléchargés seulement depuis les serveurs de Mojang (un profil trafiqué ne fait plus télécharger
  n'importe quelle adresse au serveur), 256 Ko au plus.
- `/vorace pack` : une demande toutes les 10 secondes pour un joueur.

## 1.4.7 (novembre 2026)

- **Caméra de cinéma, interface gardée** : le jeu ne dessine la barre d'objets que si la caméra est le joueur lui-même ;
  le joueur (invisible) monte donc sur l'entité caméra, son regard est tourné vers la cible à chaque tic
  (ClientboundPlayerRotationPacket) ; Maj ne le fait pas descendre. Sans monture possible : mode spectateur.
- **Arme par paire** : la copie de la main gauche n'est plus envoyée au joueur lui-même (la case de la main gauche
  apparaissait à côté de sa barre d'objets) ; les autres le voient toujours avec une arme dans chaque main.
- Couleurs du bras à la première personne appliquées aussi quand tout l'inventaire est renvoyé.

## 1.4.6 (novembre 2026)

- **Armure invisible, casque posé sur la tête** : en mode créatif, le client renvoie ses objets au serveur ; les copies
  d'armure de l'animation devenaient de vrais objets. Elles sont maintenant marquées (drapeau 3) et refusées, et les
  objets déjà abîmés sont réparés toutes les deux secondes (armure du jeu rendue à son équipement d'origine ; les objets
  de vorace-item retrouvent le leur à la connexion suivante).
- **Caméra de cinéma sans mode spectateur** : la caméra est posée par le paquet du jeu ; le joueur garde son mode de
  jeu, sa barre d'objets et son interface, immobile (marche, saut et vol à zéro, ramené à sa place) et intouchable
  jusqu'à la fin. Sans la couche paquets, mode spectateur comme avant.

## 1.4.5 (novembre 2026)

- **Bras à la première personne avec une arme de poing** : le jeu ne dessine plus le bras dès qu'un objet est en main ;
  Vorace fournit un modèle du bras droit (un carré teinté par pixel, large et fin) posé exactement là où le jeu met le
  bras à main vide (`PeauUV.PREMIERE_ROTATION` / `PREMIERE_TRANSLATION`), et envoie au joueur seulement ses armes par
  paire avec les couleurs de son skin (custom_model_data, drapeau 2 « bras fin ») ; vorace-item 0.14.9 les assemble.
  En créatif, ces couleurs sont retirées de ce que le client renvoie.
- **Casque pendant une animation** : il apparaissait comme un objet posé sur la tête (pièce sans modèle porté) ; il
  reçoit maintenant un équipement sans couche (`vorace:vide`).
- **Manches sur le pantin** : avec une arme par paire, la manche d'armure des avant-bras n'est plus posée (elle ressortait
  par endroits à travers l'arme pendant les coups).

## 1.4.4 (novembre 2026)

- Fin d'animation : l'armure et les objets du joueur ne revenaient pas chez lui (la fin ne rendait pas la main à
  `ObjetsCaches`) ; filet en plus : chaque seconde, un joueur qui n'est plus caché par son pantin revoit tout.
- Arme par paire : la copie de la main gauche (qui n'existe que chez le client) ne peut plus devenir un vrai objet en
  mode créatif (paquet de case créative refusé, inventaire renvoyé). Revue toutes les demi-secondes (mode combat et
  plugins qui changent l'inventaire sans événement), renvoyée seulement quand elle change.

## 1.4.3 (novembre 2026)

- **Rien sur le corps invisible** : pendant une animation, le joueur ne voit plus son armure ni ses objets sur son
  corps caché (F5), même quand son inventaire change (arme usée par un coup). Plus d'objets « invisibles » dans
  l'inventaire : les icônes restent, seuls les modèles portés et tenus disparaissent. Vorace change les objets des
  paquets envoyés (`ObjetsCaches` : armure sans modèle porté, objets en main avec le drapeau 0 de custom_model_data),
  jamais l'inventaire du serveur, et le renvoie tel quel à la fin. Les autres reçoivent son équipement vide pendant
  toute l'animation.
- **Arme par paire** : la copie de la main gauche porte le drapeau 1 (« paire ») : vue en F5 et par les autres, pas à
  la première personne ni dans la case de la main gauche. Renvoyée aussi quand un joueur en voit arriver un autre.

## 1.4.2 (novembre 2026)

- **Taille du pantin** : le bas du torse ne remonte plus dans le haut ; le haut du torse descend d'un demi-pixel
  par-dessus (un vingtième de pixel plus large), comme une veste sur une ceinture. Quand le buste tourne ou se penche, le
  bas ne ressort plus sur les côtés. Le bas du torse a un dessus. `joueur.bbmodel` d'une version précédente remplacé
  s'il n'a pas été retouché.
- **Objets tenus, main gauche** : épée, outil ou objet à plat pris avec le réglage droit de leur modèle (c'est ce que le
  jeu fait dans la main gauche) ; bouclier replacé comme le jeu le tient ; arme par paire avec son modèle de main gauche.
- **Plus de double** : pendant l'animation, le jeu ne dessine plus les objets tenus du joueur chez lui (première
  personne, F5), seulement ceux de sa copie du pantin. `pantin.cacher-objets-soi`.
- **Armes par paire** (armes de poing) : sans rien dans la main gauche, l'arme y est aussi montrée hors animation, à
  tous et au joueur (copie envoyée au client, inventaire inchangé). `pantin.paires`.

## 1.4.1 (novembre 2026)

- **Objets tenus sur le pantin** : l'arme (ou tout objet) en main droite et en main gauche est dans les mains du
  pantin, placée et tournée comme le jeu la tient à la troisième personne (même réglage « en main » de son modèle) ;
  une arme marquée « par paire » par vorace-item (`voraceitem:paire`, armes de poing) va dans les deux mains si la
  main gauche est vide. La copie du pantin pour soi les tient aussi. `pantin.objets-en-main`.

## 1.4.0 (novembre 2026) : pantin des joueurs et réactions des monstres

### Pantin des joueurs (animations du corps entier avec le vrai skin, sans mod)
- **Skin dessiné pixel par pixel** (même technique que BetterModel) : chaque morceau du pantin est un modèle du pack
  fait d'un carré par pixel, coloré avec le skin du joueur par le composant custom_model_data (seconde couche
  affichée selon un drapeau par pixel ; bras fins pour les skins « slim »). Plus de MineSkin ni de clé : le skin est lu
  chez Mojang une fois puis gardé dans `peaux/`. Le jeu dessine ces modèles faces arrière élaguées : le joueur voit son
  propre pantin depuis ses yeux, tête comprise, sans en voir l'intérieur, et se voit avec sa vraie tête en F5.
- Copie du pantin pour le joueur lui-même, reculée de `pantin.recul-pour-soi` pixels (4, comme le mod « First Person
  Model ») : à la première personne, il voit ses bras et ses poings partir devant lui sans les épaules dans la caméra.
- `VoraceAPI.animerJoueur(joueur, modèle, animation)` : pendant l'animation, le joueur est caché (corps invisible,
  équipement vide envoyé aux autres) et remplacé par un modèle animé dont chaque os « peau_... » porte le morceau de
  skin correspondant. Le pantin disparaît à la fin.
- Squelette `modeles-animes/joueur.bbmodel` (tête + tronc, bras et jambes en deux morceaux), remis s'il manque ; un
  modèle de classe reprend ce squelette et ajoute ses animations. Animations d'essai : `essai`, `salut`, `croix`.
- Skin préparé à la connexion ; pendant la préparation : habits par défaut du squelette.
- Le pantin est monté sur le joueur (ses morceaux sont des passagers) : il le suit sans aucun retard, même à la
  première personne, et regarde là où le joueur regarde. Pendant une animation, Paper refuse de téléporter un joueur
  qui porte des passagers : appeler d'abord `VoraceAPI.arreterJoueur`. Le pantin s'arrête à la mort et au départ.
  `pantin.monter-sur-le-joueur: false` rend l'ancien suivi.
- Pantin mis à jour à chaque tic.
- Armure sur le pantin : casque, plastron, jambières et bottes portés sont dessinés sur le pantin et suivent
  l'animation (modèles générés pour chaque os avec les textures d'équipement du jeu, ajoutées à l'atlas des objets ;
  cuir teint de sa couleur, éclat des pièces enchantées). `pantin.armure`, `pantin.armures-perso` pour les armures d'un
  pack. Les ornements (trims) ne sont pas dessinés.
- Coudes, genoux et taille fermés : la moitié basse de chaque membre et du tronc reprend deux lignes du skin au-dessus
  de la jointure et remonte de deux pixels dans le morceau du dessus (un peu plus fine, sans scintillement).
- `/vorace pantin preparer|etat [joueur]`, `jouer <joueur> <animation> [modèle]`, `essai [animation]`.
- Réglages de secours `pantin.correction.rotation-y` et `decalage-y` si les têtes sont mal tournées en jeu.
- Coups enchaînés : le même pantin joue l'animation suivante sans disparaître, et garde sa dernière pose 0,25 s.
- `VoraceAPI.animerJoueurEnBoucle` et `arreterJoueur` (animation tenue, comme la Reprise de souffle).
- Repères `poing_droit`, `poing_gauche`, `pied_droit`, `pied_gauche` dans le squelette (sans cube).

### Clés d'effet plus riches (toutes les animations)
- Particule : `nom[#RRGGBB[:taille]][*nombre][@os][~écart][^vitesse]`, par exemple `flame*30@poing_droit~0.3^0.05` ou
  `dust#FF6A00:1.6*40~1.2` (particules colorées) ; placée sur l'os nommé, sinon au milieu du modèle.
- Son : `nom[*volume][^hauteur]`, par exemple `entity.generic.explode*1.5^0.7`. L'ancienne écriture (nom seul) ne change pas.

### Caméra de cinéma
- Une animation du pantin dont l'os « camera » est animé (et « camera_cible », le point regardé) se voit comme un film :
  le joueur passe en spectateur rattaché à une caméra invisible (entité d'affichage, mouvements adoucis), le pantin
  reste sur place, puis le joueur retrouve son mode de jeu, sa place et son regard à la fin (même après un arrêt du
  serveur, à sa connexion). `pantin.camera-ultimes`.
- Fin d'une caméra de cinéma : le joueur ne reste plus invisible (son état d'avant était lu alors qu'il était déjà
  spectateur). `/vorace pantin visible [joueur]` rend visible un joueur resté invisible.
- Maj pendant une caméra de cinéma ne la détache plus (plus d'à-coups).
- La caméra est redonnée au joueur quelques tics après son apparition : le client ignore une caméra qu'il ne connaît
  pas encore, et le joueur restait dans ses propres yeux.

### Apparitions (phénix, météorite, titan des ultimes)
- `VoraceAPI.apparition(modèle, endroit, yaw, animation, taille)` : un modèle animé apparaît le temps d'une
  animation puis disparaît (rien n'est gardé avec le monde ; base invisible côté joueurs).
- Depuis une animation : clé de script (piste « Effets », timeline) `apparition <modèle> <animation> [taille]` ; le
  modèle apparaît à l'endroit du modèle qui joue l'animation, tourné comme lui (le pantin d'un joueur : à ses pieds,
  dans la direction où il regarde). On dessine donc l'apparition dans le même repère que l'animation qui l'appelle.
- Os dont le nom commence par `lum_` : toujours éclairés à fond (feu, braise, yeux qui brillent la nuit).
- `/vorace modele apparition <modèle> <animation> [taille]` (devant soi), avec l'auto-complétion.

### Réactions des monstres
- `VoraceAPI.reaction(entité, réaction)` : le modèle du monstre joue `saisi`, `plaque`, `souleve`, `projete`,
  `repousse`, `etourdi` ou `resiste` s'il a cette animation (noms anglais acceptés : grabbed, slam, launched...).
- Mannequin d'essai `mannequin_reactions.bbmodel` avec les sept réactions ; `/vorace modele reaction <réaction>`.

### Divers
- config.yml : les sections de premier niveau ajoutées par une nouvelle version sont écrites à la fin du fichier du
  serveur, avec leurs commentaires.

## 1.3.1 (novembre 2026) : corrections

- **Joueurs déconnectés par « Recursive update »** : la couche paquets nommait les paquets rangés dans un autre
  (`ServerboundMovePlayerPacket.Pos`, envoyé dès qu'un joueur bouge) avec un `computeIfAbsent` qui se rappelait
  lui-même sur la même table. Selon le démarrage du serveur, les deux noms tombaient dans la même case de la table :
  Java levait `IllegalStateException: Recursive update` au milieu du paquet et le joueur était déconnecté (vu une fois
  dans l'essai serveur). Le nom est maintenant calculé hors de la table. Test : plus de 200 classes imbriquées du JDK.
- **Pack introuvable juste après une reconstruction** : le serveur web ne servait que le dernier pack. Un joueur qui
  avait reçu l'adresse du pack juste avant une reconstruction (`/vorace reload`, vorace-item au démarrage) recevait un
  404, et était expulsé si le pack est obligatoire. Les deux packs précédents restent servis par leur empreinte.

## 1.3.0 (novembre 2026) : Paper 1.21.4 au minimum

Vorace demande maintenant un serveur **Paper 1.21.4 ou plus récent** (`api-version: '1.21.4'`) : il ne se charge
plus sur 1.21 à 1.21.3. La dernière version pour ces serveurs est la 1.2.1.

- Le plugin est compilé contre l'API Paper 1.21.4 (au lieu de 1.21.1), y compris la dépendance JitPack.
- La compilation automatique vérifie 1.21.4, 1.21.11 et 26.2.
- Rien ne change dans les commandes, la config ni l'API.

## 1.2.1 (novembre 2026)

### Mise à jour des objets : chaque exemplaire garde ce qui lui appartient

Avant, quand la définition d'un objet changeait, l'objet refait à la connexion ne gardait que la quantité, l'usure et
les enchantements : le nom donné à l'enclume et tout ce qu'un autre plugin avait mis dessus disparaissaient.
Maintenant sont aussi gardés :

- le nom donné à l'enclume (ou par un plugin) ;
- les données des autres plugins (PersistentDataContainer : stats, qualité, forgeron...) ;
- les lignes de description ajoutées par d'autres plugins, à leur place, avant ou après celles de Vorace (qui, elles,
  sont remplacées par la définition actuelle) ;
- les modificateurs d'attributs des autres plugins, la garniture d'armure et le coût de réparation.

Vorace note pour cela sur chaque objet l'empreinte du nom et des lignes qu'il a écrits (`vorace:nom`,
`vorace:description`). Les objets fabriqués avant la 1.2.1 n'ont pas ces repères : leur première mise à jour se fait
comme avant. Les objets de Nexo et d'Oraxen convertis sont refaits comme avant.

Nouvel événement `VoraceObjetMisAJourEvent` : un plugin y remet ce que Vorace ne garde pas tout seul.
Essai sur un vrai serveur : `/vorace maj essai` (objet renommé, enregistré puis relu, définition changée).

### Maillages Blockbench (meshes)

Les maillages des .bbmodel ne sont plus ignorés : chaque face plate et rectangulaire devient un élément plat
(épaisseur nulle, texturé des deux côtés), tourné comme la face. Une face droite ou tournée sur un seul axe par pas
de 22,5° reste dans son os ; sinon elle devient une partie à elle seule. Les triangles et les faces tordues ne
peuvent pas entrer dans le format de Minecraft : le nombre de faces non affichées est signalé au chargement.

## 1.2.0 (novembre 2026) : vorace-core

Le dépôt devient **vorace-core** dans l'organisation [VoracePlugin](https://github.com/VoracePlugin). Le plugin
garde son nom (`Vorace`), ses commandes et ses dossiers.

- Les mobs (cerveau, troupeaux, apparitions, volants, décors vivants) sortent dans le plugin
  [vorace-mob](https://github.com/VoracePlugin/vorace-mob), qui dépend de vorace-core. Retirés d'ici : le paquet
  `fr.vorace.mobs`, `/vorace mob` (remplacé par `/vmob`), la section `mobs` de `config.yml`, les méthodes de mobs de
  `VoraceAPI` (maintenant `VoraceMobAPI`) et `VoraceMobActionEvent` (maintenant dans `fr.vorace.mobs`).
- Vorace-mob reprend tout seul les fichiers de `plugins/Vorace/mobs`, `zones` et `apparitions`.
- Dépendance JitPack : `com.github.VoracePlugin:vorace-core:<version>`.
- L'essai sur la map d'Orario part dans vorace-mob ; l'essai serveur d'ici ne vérifie plus que l'affichage.

## 1.1.0 (novembre 2026, branche `ameliorations-modeles` du fork d'Antoine)

Par rapport à la 1.0.0 (`main`) : modèles animés plus fluides et moins coûteux, et un système de mobs complet
(le rôle de MythicMobs). Rien n'est retiré, aucune commande ni méthode d'API existante ne change. Le détail de
chaque réglage est dans le README (sections « Modèles animés » et « Mobs »).

Ces changements ont été faits pour le serveur Babel d'Antoine (ville d'Orario : 2 185 animaux sur 1 083 points
d'apparition) et testés sur un vrai serveur Paper 1.21.4 avec un faux joueur (voir « Tests » plus bas).

### À savoir avant de mettre à jour

- **Les modèles animés ne s'affichent plus au-delà de 48 blocs** d'un joueur (`modeles.distance-affichage`).
  Mettre `0` pour les afficher toujours, comme en 1.0.
- Le passage d'une animation à l'autre se fait en fondu de 0,2 s (`modeles.fondu-secondes: 0` pour une coupure nette).
- Le pack généré donne aux parties des modèles animés une teinte réglée par le serveur (pour le rouge des dégâts) :
  regénérer le pack après la mise à jour.
- Nouvelles sections `modeles` et `mobs` dans `config.yml`, avec des valeurs par défaut : une ancienne
  configuration marche sans rien changer. Les mobs se coupent avec `mobs.actif: false`.
- Nouveaux dossiers `plugins/Vorace/mobs`, `zones` et `apparitions` (exemples fournis).

### Modèles animés

- Portée d'affichage : les entités d'un modèle n'existent que près des joueurs ; au-delà de la moitié de la
  portée, les images sont envoyées deux fois moins souvent.
- Fondus entre animations.
- Couches : `degat`, `attaque` et `clic` se jouent par-dessus l'animation en cours (un mob attaque en marchant).
- Tête qui suit le regard du mob (os `h_...`, `head` ou `tete`).
- Textures animées de Blockbench (le `.mcmeta` est écrit tout seul).
- Teinte rouge quand le mob est touché (1.21.4 et plus).
- Clés d'effet de Blockbench : sons, particules, scripts transmis par `VoraceModeleEffetEvent`.
- Os spéciaux : `tag_...` (nom du mob), position de n'importe quel os par l'API.
- Taille par modèle, gardée avec le monde.
- Molang dans les clés d'animation (opérations, conditions, `math.*`, `query.anim_time`).

### Mobs (nouveau)

- Cerveau : besoins (faim, soif, fatigue), émotions (peur, colère) ; chaque action reçoit une note et la meilleure
  l'emporte : repos, errer, manger, boire, dormir, rejoindre le troupeau, rentrer, fuir, attaquer.
- Caractères paisible, craintif, territorial, agressif ; horaires diurne, nocturne, toujours.
- Troupeaux, maison et laisse, zones (rectangle, cercle, polygone) avec mangeoire, abreuvoir et abri.
- Points d'apparition : population gardée autour d'un endroit, morts remplacés après un délai, rien n'apparaît sans
  joueur à moins de 96 blocs.
- Volants (oiseaux, papillons) : vrais mobs qu'on peut taper, posés au sol ou en hauteur, envol quand on approche,
  vol de point en point, atterrissage dans la laisse ; les oiseaux qui marchent (pigeons) trottinent et picorent ;
  volée : toute la bande part ensemble ; ils ne se posent pas à côté d'un joueur.
- Décors vivants (`type: decor`) : modèle sans entité (bain d'oiseaux, nid) qui joue `envol` quand on approche et
  `retour` 15 s après le départ du dernier joueur.
- Mob coincé : repart quelques blocs plus loin, ou reposé sur un sol libre s'il n'a de chemin nulle part.
- Un mob monté ou tenu en laisse obéit au joueur.
- Les joueurs en créatif font vivre et effraient les mobs comme les autres, sans jamais être attaqués.
- IA au choix : `vorace` (le cerveau), `jeu` (IA du jeu gardée en laisse : poissons, abeilles) ou `aucune`.
- Performances : un mob à plus de 64 blocs de tout joueur ne réfléchit pas ; les autres deux fois par seconde,
  chacun à son tour.

Corrections trouvées sur la vraie map pendant les essais :
- le sol d'un oiseau se cherche sous lui en sautant les barrières (un plafond de barrières invisibles était pris
  pour le sol : les oiseaux ne marchaient ni ne s'envolaient) ;
- les joueurs en créatif étaient ignorés, donc aucun mob ne « réfléchissait » autour d'eux ;
- un mob qui broutait loin de son troupeau faisait des allers-retours ; il broute maintenant près de lui ;
- une fuite sans chemin prend une autre direction, sinon le mob se calme.

### Commandes et API

- `/vorace mob [liste|invoquer <mob> [nombre]|info [début|*] [joueur]|apparitions|retirer|recharger]` ; `info` donne
  l'action, les besoins, la position, la distance parcourue et, pour un décor, l'animation, les sons et les
  particules joués ; depuis la console, le nom d'un joueur relève les mobs autour de lui.
- `/vorace modele taille <facteur>` et `/vorace modele anim <animation> [boucle] dessus`.
- API : `invoquerMob`, `mobVorace`, `actionMob`, `effrayerMob`, `jouerAnimationParDessus`, `tailleModele`,
  `regardModele`, `positionOs`.
- Événements : `VoraceMobActionEvent` (changement d'action d'un mob), `VoraceModeleEffetEvent` (clé d'effet, annulable).

### Tests

- `gradle tests` : nouveaux tests sans serveur `TestMobs` et `TestModelesAvances`.
- `outils/essai-serveur.sh` (workflow « Compilation ») : vrai serveur Paper avec un faux joueur (mineflayer) et un
  « zoo » de mobs.
- `outils/essai-orario.sh` (workflow « Essai Orario ») : propre au serveur d'Antoine. Il lance un serveur sur un
  extrait de sa map rangé dans la branche `essai-orario-donnees` et suit chaque animal. Sans cette branche, le
  workflow ne fait rien.

### Fichiers principaux

- `src/main/java/fr/vorace/mobs/` (nouveau) : `Mobs` (gestion et pilotage), `Cerveau` (choix des actions), `Vol`
  (volants), `Apparition`, `DefinitionMob`, `Zone`, `Geometrie`, `EcouteurMobs`.
- `src/main/java/fr/vorace/modeles/` : `Modeles`, `Animateur`, `Molang` et `Teinte` (nouveaux), `LecteurBBModel`,
  `GenerateurModeles`.
- `src/main/java/fr/vorace/api/` : nouvelles méthodes et les deux événements.

Les messages de commit décrivent chaque changement ; ceux marqués `[orario]` lançaient l'essai sur la map d'Antoine.

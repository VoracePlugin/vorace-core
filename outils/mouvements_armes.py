# Mouvements et coups du pantin des joueurs SELON L'ARME TENUE (7 déc., demande d'Antoine : « si t'as un arc, une épée à
# deux mains, une lance, ça doit changer ; un gourdin tu vas taper, le gourdin à chaîne tu tapes bizarrement »).
# Lancé par mouvements-pantin.py (runpy, avec ses fonctions et sa liste A) : ne se lance pas seul.
#
# Comment font les mods (mesuré le 23 nov. et le 7 déc., notes dans knowledge/claude/Babel_gestes_*.md) :
#   - Epic Fight : chaque sorte d'arme a ses « mouvements vivants » (repos, marche, course, accroupi, saut, chute, mort...)
#     et sa suite de coups (auto 1, 2, 3...). C'est ce qu'on fait ici : une variante du mouvement par famille d'arme.
#   - Better Combat : une pose de tenue par arme (épée, deux mains lourde, lance...) posée sur la marche, et des combos de 2 à
#     4 coups qui alternent (taille droite → gauche, revers, estoc), au rythme montée / coup bref / fin tenue / retour.
#   - Les deux : le buste et le corps entier tournent pour donner la force du coup, le bras reste presque tendu.
#
# Ce qui est produit, pour chaque famille F (clé vorace:prise de l'objet, voir Pantins.prise côté Java) :
#   repos_F, marche_F, course_F, recul_F, accroupi_F, accroupi_marche_F, saut_F, chute_F, planer_F, planer_avance_F,
#   vol_F, mort_F (mouvements du corps entier, l'arme tenue comme il faut) ; coup_F_1, coup_F_2, coup_F_3 (combo, gestes
#   par-dessus la marche) ; et pour les armes à une main, les mêmes mouvements avec un écu dans l'autre main (« F_ecu »).
#
# Repères : ceux de mouvements-pantin.py (x à droite du personnage, y en haut, il regarde vers -z). Les mains et l'axe de
# l'arme se donnent DANS LE REPÈRE DU BUSTE (comme si le tronc était droit) : quand le corps se penche ou tourne, l'arme suit.
import math

# ------------------------------------------------------------------ outils

ID = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
_animation = animation


def animation(nom, duree, boucle, pistes):
    """Comme dans mouvements-pantin.py, mais l'animation va directement dans la liste A."""
    a = _animation(nom, duree, boucle, pistes)
    A.append(a)
    while len(ALERTES) > len(PAR_ANIM):
        PAR_ANIM.append(nom)
    return a



def val(v, t, T, boucle):
    """Valeur d'une piste de mouvements-pantin.py à l'instant t (constante, Lin ou courbe)."""
    if isinstance(v, tuple):
        return v
    if boucle == "loop" and T > 0 and t > T:
        t = t % T
    if isinstance(v, Lin):
        if t <= v[0][0]:
            return v[0][1]
        for (t0, a), (t1, b) in zip(v, v[1:]):
            if t <= t1:
                return mix(a, b, (t - t0) / (t1 - t0) if t1 > t0 else 1.0)
        return v[-1][1]
    return courbe(v, t)


def piste_base(nom, os, canal, t, defaut=(0.0, 0.0, 0.0)):
    T, b, p = BASE[nom]
    v = p.get(os, {}).get(canal)
    return defaut if v is None else val(v, t, T, b)


def rot_entre(a, b):
    """Matrice de la plus petite rotation qui amène le vecteur unité a sur b."""
    v = croix(a, b)
    s, c = norme(v), dot(a, b)
    if s < 1e-7:
        if c > 0:
            return ID
        p = unite(croix(a, (1, 0, 0) if abs(a[0]) < 0.9 else (0, 1, 0)))
        return [[2 * p[i] * p[j] - (1 if i == j else 0) for j in range(3)] for i in range(3)]
    k = mul(v, 1 / s)
    K = [[0, -k[2], k[1]], [k[2], 0, -k[0]], [-k[1], k[0], 0]]
    K2 = mm(K, K)
    return [[ID[i][j] + s * K[i][j] + (1 - c) * K2[i][j] for j in range(3)] for i in range(3)]


def rot_axe(k, a):
    """Rotation d'angle a autour de l'axe unité k."""
    c, s_ = math.cos(a), math.sin(a)
    K = [[0, -k[2], k[1]], [k[2], 0, -k[0]], [-k[1], k[0], 0]]
    K2 = mm(K, K)
    return [[ID[i][j] + s_ * K[i][j] + (1 - c) * K2[i][j] for j in range(3)] for i in range(3)]


def angle_entre(a, b):
    m = mm(tr(a), b)
    return math.acos(max(-1.0, min(1.0, (m[0][0] + m[1][1] + m[2][2] - 1) / 2)))


def axe_poing(e):
    """Axe de l'arme dans le repère du poing (bras au repos, pendant) : inclinaison « e » du réglage en main de la forge
    (tenue2.py : -5 lames, 40 haches à une main, 25 sceptres, 62 hampes debout)."""
    a = math.radians(e)
    return (0.0, math.sin(a), -math.cos(a))


def dans_tronc(p):
    """Le point est-il dans le buste ou le ventre (boîtes de verifier-mouvements.py, marge 0,6) ?"""
    return abs(p[0]) < 4.6 and -2.6 < p[2] < 2.6 and 11.4 < p[1] < 24.6


ALERTES = []
PAR_ANIM = []

# (7 déc. soir) longueur de l'arme et ce qui dépasse derrière le poing (pommeau, bas de hampe), en pixels : tailles de
# tenue2.py × 1,25 (les armes ont été agrandies). Sert à ce que l'arme ne traverse ni le corps, ni la tête, ni les jambes.
LONG = {"epee": (26, 4), "rapiere": (29, 4), "espadon": (42, 9), "katana": (33, 6), "lance": (50, 17), "hast": (55, 17),
        "hache": (26, 5), "grandehache": (41, 15), "masse": (22, 5), "maillet": (35, 12), "fleau": (22, 6), "dague": (17, 3),
        "baton": (52, 19), "focus": (24, 4), "fronde": (25, 7), "arc": (32, 16), "arbalete": (18, 4)}


def _monde(bas, haut, p):
    rb, rh = mat(bas), mat(haut)
    return add(BASSIN, mv(rb, add(sub(BUSTE, BASSIN), mv(rh, sub(p, BUSTE)))))


def arme_touche(main, axe, lon, bas=(0, 0, 0), haut=(0, 0, 0)):
    """Profondeur dont l'arme (main + s·axe, s de -dos à longueur - dos) entre dans le tronc, la tête ou les jambes."""
    L, dos = lon
    pire = 0.0
    s = -dos
    while s <= L - dos:
        if abs(s) > 1.5:
            q = add(main, mul(axe, s))
            for (x0, y0, z0), (x1, y1, z1) in (((-4.5, 11.5, -2.5), (4.5, 24.5, 2.5)), ((-4.5, 24.0, -4.5), (4.5, 32.5, 4.5))):
                d_ = min(q[0] - x0, x1 - q[0], q[1] - y0, y1 - q[1], q[2] - z0, z1 - q[2])
                pire = max(pire, d_)
            r = _monde(bas, haut, q)
            d_ = min(r[0] + 4.5, 4.5 - r[0], r[1] + 1, 12.0 - r[1], r[2] + 2.5, 2.5 - r[2])
            pire = max(pire, d_)
            if abs(s) > 3.5:
                # le bras qui tient l'arme (à peu près : de l'épaule à la main, 2 pixels d'épaisseur)
                ep = EPAULE["droit"]
                v_ = sub(main, ep)
                k_ = max(0.0, min(1.0, dot(sub(q, ep), v_) / max(1e-6, dot(v_, v_))))
                d_ = 2.0 - norme(sub(q, add(ep, mul(v_, k_))))
                pire = max(pire, d_)
        s += 1.0
    return pire


def a_portee(main, cote):
    """La main ramenée au bout du bras si elle est trop loin (comme le fera poser)."""
    v = sub(main, EPAULE[cote])
    n = norme(v)
    lim = BRAS_HAUT + BRAS_BAS - 0.1
    return main if n <= lim else add(EPAULE[cote], mul(v, lim / n))


def degage(main, axe, lon, bas=(0, 0, 0), haut=(0, 0, 0)):
    """L'axe le plus proche de celui voulu pour lequel l'arme ne traverse pas le corps : on l'écarte du corps (de 5 en 5°,
    du côté où la main est déjà, vers le dehors et le haut)."""
    if lon is None or axe is None or arme_touche(main, axe, lon, bas, haut) <= 0.2:
        return axe
    dehors = unite(add(sub(main, (0, 18, 0)), (0, 4, -6)))
    p1 = unite(croix(axe, (0, 1, 0) if abs(axe[1]) < 0.9 else (1, 0, 0)))
    p2 = croix(axe, p1)
    for deg in range(5, 125, 5):
        a = math.radians(deg)
        cands = []
        for k in range(16):
            ph = 2 * math.pi * k / 16
            d_ = add(mul(p1, math.cos(ph)), mul(p2, math.sin(ph)))
            c = unite(add(mul(axe, math.cos(a)), mul(d_, math.sin(a))))
            if arme_touche(main, c, lon, bas, haut) <= 0.2:
                cands.append((-dot(d_, dehors), c))
        if cands:
            return min(cands)[1]
    return axe


def hors_du_sol(main, axe, lon, bas=(0, 0, 0), haut=(0, 0, 0), sol=0.3, racine_y=0.0):
    """(1.23.2) Le bout de l'arme ne s'enfonce pas dans le sol (la lance, le bâton « vont dans le sol ») : s'il passe sous
    les pieds, l'axe se relève (vers l'horizontale, dans le même plan vertical) juste assez."""
    if lon is None or axe is None:
        return axe
    L, dos = lon

    def plus_bas(a):
        return min(_monde(bas, haut, add(main, mul(a, L - dos)))[1], _monde(bas, haut, add(main, mul(a, -dos)))[1]) + racine_y

    if plus_bas(axe) >= sol:
        return axe
    # on relève : vers le haut si la pointe descend, vers le bas si c'est le talon (le bas de la hampe) qui touche
    pointe = _monde(bas, haut, add(main, mul(axe, L - dos)))[1] <= _monde(bas, haut, add(main, mul(axe, -dos)))[1]
    cible = (0.0, 1.0, 0.0) if pointe else (0.0, -1.0, 0.0)
    for k in range(1, 41):
        a = unite(mix(axe, cible, k / 40.0))
        if plus_bas(a) >= sol:
            return a
    return axe


def poser(f, T, boucle, base=None, garde_base=()):
    """
    Pistes d'une animation : f(t) → dict
      bas, haut : rotations de corps_bas et corps_haut ; tete : rotation voulue de la tête PAR RAPPORT AU REGARD (on retire
      ce que le tronc a tourné) ; racine_rot, racine_pos ;
      droit : (main, axe de l'arme ou None, coude) dans le repère du buste ; e_droit : inclinaison du réglage en main ;
      gauche : (main, coude) dans le repère du buste ; poignet_gauche : rotation de poing_gauche ;
      jambes : {os: rotation} (sinon celles de `base`).
    base : mouvement de mouvements-pantin.py dont on garde les os que f ne pose pas (jambes, bras libre...).
    """
    cache = {}

    def e(t):
        k = round(t, 4)
        if k not in cache:
            cache[k] = f(t)
        return cache[k]

    def ch(nom, canal, g):
        pistes.setdefault(nom, {})[canal] = ech(T, g)

    pistes = {}
    if base is not None:
        for o, canaux in BASE[base][2].items():
            pistes[o] = dict(canaux)
    e0 = e(0.0)
    if "bas" in e0:
        ch("corps_bas", "rotation", lambda t: e(t)["bas"])
    if "haut" in e0:
        ch("corps_haut", "rotation", lambda t: e(t)["haut"])
    if "racine_rot" in e0:
        ch("racine", "rotation", lambda t: e(t)["racine_rot"])
    if "racine_pos" in e0:
        ch("racine", "position", lambda t: e(t)["racine_pos"])
    if "tete" in e0 or "bas" in e0 or "haut" in e0:
        def tete(t):
            x = e(t)
            b, h, v = x.get("bas", (0, 0, 0)), x.get("haut", (0, 0, 0)), x.get("tete", (0, 0, 0))
            r = x.get("racine_rot", (0, 0, 0))
            # la tête garde le regard : elle rend le lacet du tronc et du corps, et la moitié de son tangage
            return (v[0] - 0.6 * (b[0] + h[0]), v[1] - b[1] - h[1] - r[1], v[2] - b[2] - h[2])
        ch("tete", "rotation", tete)
    for o, _ in e0.get("jambes", {}).items():
        ch(o, "rotation", lambda t, o=o: e(t)["jambes"][o])

    def monde(x, p):
        """Point du repère du buste → repère de la racine (le tronc penché ou tourné l'emporte)."""
        rb, rh = mat(x.get("bas", (0, 0, 0))), mat(x.get("haut", (0, 0, 0)))
        return add(BASSIN, mv(rb, add(sub(BUSTE, BASSIN), mv(rh, sub(p, BUSTE)))))

    def tronc(x):
        return mm(mat(x.get("bas", (0, 0, 0))), mat(x.get("haut", (0, 0, 0))))

    def vers_buste(x, q):
        """Point du repère de la racine → repère du buste (l'inverse de monde)."""
        rb, rh = mat(x.get("bas", (0, 0, 0))), mat(x.get("haut", (0, 0, 0)))
        return add(BUSTE, mv(tr(rh), sub(mv(tr(rb), sub(q, BASSIN)), sub(BUSTE, BASSIN))))

    for cote in ("droit", "gauche"):
        if cote not in e0:
            continue

        suite = {"t": None, "m": None, "res": None, "cache": {}}

        def ik(t, cote=cote, suite=suite):
            if boucle == "loop" and abs(t - T) < 1e-6:
                t = 0.0             # une boucle se referme sur sa première image
            k_ = round(t, 4)
            if k_ in suite["cache"]:
                return suite["cache"][k_]
            r_ = ik_brut(t, cote, suite)
            suite["cache"][k_] = r_
            return r_

        def ik_brut(t, cote, suite):
            x = e(t)
            main, coude = x[cote][0], x[cote][-1]
            if dans_tronc(main):
                ALERTES.append("main %s dans le tronc %s" % (cote, tuple(round(v, 1) for v in main)))
            # hors d'atteinte : la main s'arrête au bout du bras, dans la même direction (le bras est tendu)
            ecart = norme(sub(main, EPAULE[cote]))
            if ecart > BRAS_HAUT + BRAS_BAS - 0.1:
                if ecart > BRAS_HAUT + BRAS_BAS + 1.5:
                    ALERTES.append("main %s loin (%.1f px) %s" % (cote, ecart, tuple(round(v, 1) for v in main)))
                main = add(EPAULE[cote], mul(sub(main, EPAULE[cote]), (BRAS_HAUT + BRAS_BAS - 0.1) / ecart))
            m = monde(x, main)
            b_, h_ = x.get("bas", (0, 0, 0)), x.get("haut", (0, 0, 0))
            indice = mv(tronc(x), coude)
            def coude_dedans(r):
                # coude et milieu de l'avant-bras dans le tronc ? (repère du buste)
                rt = tronc(x)
                ep = monde(x, EPAULE[cote])
                cm = add(ep, mv(mm(rt, mat(r[0])), (0, -BRAS_HAUT, 0)))
                pts = [vers_buste(x, cm), vers_buste(x, mix(cm, m, 0.4))]
                return sum(1.0 for q in pts if dans_tronc(q))
            if suite["m"] is None or t < 1e-6:
                res = bras(cote, m, indice, bas=b_, haut=h_)
                if coude_dedans(res):
                    mieux = None
                    axe_ = unite(sub(m, monde(x, EPAULE[cote])))
                    for deg in range(-150, 151, 15):
                        r = bras(cote, m, mv(rot_axe(axe_, math.radians(deg)), indice), bas=b_, haut=h_)
                        d_ = coude_dedans(r) * 10 + 0.004 * abs(deg)
                        if mieux is None or d_ < mieux[0]:
                            mieux = (d_, r)
                    res = mieux[1]
            else:
                # le coude peut tourner autour de la ligne épaule → main sans que la main bouge : on prend la position du
                # coude la plus proche de celle de l'image d'avant (sinon, bras levé, l'épaule se retourne d'un coup)
                epaule = monde(x, EPAULE[cote])
                axe_ = unite(sub(m, epaule))
                mieux = None
                for deg in range(-120, 121, 15):
                    ind = mv(rot_axe(axe_, math.radians(deg)), indice)
                    r = bras(cote, m, ind, bas=b_, haut=h_)
                    d_ = angle_entre(suite["m"], mat(r[0])) + 0.004 * abs(deg) + 0.6 * coude_dedans(r)
                    if mieux is None or d_ < mieux[0]:
                        mieux = (d_, r)
                res = mieux[1]
            suite["m"] = mat(res[0])
            return res

        ch("bras_%s_haut" % cote, "rotation", lambda t, ik=ik: ik(t)[0])
        ch("bras_%s_bas" % cote, "rotation", lambda t, ik=ik: ik(t)[1])
        if cote == "droit" and e0["droit"][1] is not None:
            etat = {"avant": None}

            def poignet(t, ik=ik, etat=etat):
                if boucle == "loop" and abs(t - T) < 1e-6 and "premier" in etat:
                    return etat["premier"]
                x = e(t)
                hd, bd = ik(t)
                rf = mm(tronc(x), mm(mat(hd), mat(bd)))
                voulu = unite(mv(tr(rf), mv(tronc(x), unite(x["droit"][1]))))
                base_ = rot_entre(axe_poing(x.get("e_droit", -5)), voulu)
                # l'arme peut tourner sur son axe sans changer de direction : on garde le poignet le plus proche de
                # celui de l'image d'avant (sinon il se retourne d'un coup) ; à la première image, le plus naturel
                avant = etat["avant"] if t > 1e-6 else ID
                # (1.23.2) roulis voulu : un côté de l'arme (le tranchant, la corde de l'arc, le dessus de l'arbalète, la
                # crosse du bâton), donné dans le repère du poing, tourné vers une direction du buste (là où va le coup,
                # vers l'adversaire...). Antoine, 8 déc. : « la hache tape du plat, il faut taper avec le tranchant ».
                roulis = x.get("roulis")
                poids_ = 1.0
                if roulis is not None:
                    cote_, vers_ = roulis[0], roulis[1]
                    poids_ = roulis[2] if len(roulis) > 2 else 1.0
                    vers_ = mv(tr(rf), mv(tronc(x), unite(vers_)))
                mieux = None
                for k in range(0, 360, 5):
                    r = mm(rot_axe(voulu, math.radians(k)), base_)
                    d_ = angle_entre(avant, r) if t > 1e-6 else 0.0
                    if roulis is not None:
                        # au plus 50° de plus par image (0,05 s) pour aller chercher le tranchant : pas de poignet qui se
                        # retourne d'un coup
                        trop = t > 1e-6 and d_ > math.radians(50) + angle_entre(avant, base_) * 0.0
                        d_ = 0.35 * d_ - poids_ * dot(mv(r, cote_), vers_) + (10.0 if trop else 0.0)
                    if mieux is None or d_ < mieux[0]:
                        mieux = (d_, r)
                etat["avant"] = mieux[1]
                if t < 1e-6:
                    etat["premier"] = euler(mieux[1])
                return euler(mieux[1])
            ch("poing_droit", "rotation", poignet)
        if cote == "droit" and e0["droit"][1] is None and base is not None:
            pistes.pop("poing_droit", None)
    if "poignet_gauche" in e0:
        ch("poing_gauche", "rotation", lambda t: e(t)["poignet_gauche"])
    return pistes


# ------------------------------------------------------------------ familles d'armes
#
# Pour chaque famille : e (inclinaison du réglage en main de la forge : l'axe de l'arme dans le poing ; None = ne pas
# tourner le poignet : arc, arbalète, livre, orbe), deux (prise à deux mains : écart cherché entre les poings le long de
# l'arme, négatif = main gauche vers le pommeau), poids (léger / moyen / lourd : rythme des coups, posture), et les gardes :
#   repos, marche, course, air (saut, chute), accroupi, vol : (main droite, axe de l'arme) ;
#   gauche : où est la main gauche quand elle ne tient pas l'arme (None : elle balance comme sans arme) ;
#   penche : buste penché en plus (repos, marche, course) ; flechi : genoux pliés en plus au repos (garde basse) ;
#   tourne : lacet du haut du buste (garde de profil).
# Les mains doivent rester à portée (bras de 4 + 6 pixels) et hors du tronc : poser() le signale.

def u(*v):
    return unite(v)


FAMILLES = {}


def famille(nom, **k):
    k.setdefault("e", -5)
    k.setdefault("deux", None)
    k.setdefault("gauche", None)
    k.setdefault("penche", (0, 0, 0))
    k.setdefault("flechi", 0)
    k.setdefault("tourne", 0)
    k.setdefault("ecu", False)
    k.setdefault("mort", "avant")
    k.setdefault("pivot", 0)
    k.setdefault("gauche_course", False)
    k.setdefault("long", LONG.get(nom))
    k.setdefault("roulis", None)
    k.setdefault("oscille", False)
    k.setdefault("coude", None)
    FAMILLES[nom] = k


# (7 déc. soir, Antoine : « on tient jamais une épée comme ça ; quand elle est dégainée, faut qu'on soit en mode attaque »)
# Toutes les gardes sont prêtes à frapper : l'arme devant soi, pointe ou tête vers l'adversaire, au repos comme en marchant ;
# en courant, l'arme reste devant, un peu plus basse. « pivot » : le corps entier tourné (lacet de la racine, + = l'épaule
# droite en arrière), pour les armes longues tenues à deux mains (garde de côté, la main gauche devant).

# Côtés de l'arme dans le poing (repère du poing, bras pendant ; Modeles.TENUE et tenue3.py) pour le roulis voulu :
def tranchant(e):
    """Tranchant d'une lame ou d'une hache tenue avec l'inclinaison e (le côté du petit doigt, perpendiculaire à l'axe)."""
    a = math.radians(e)
    return (0.0, -math.cos(a), -math.sin(a))


CORDE_ARC = unite((-0.574, 0.819, 0.0))      # la corde de l'arc (tenue3 : +x du modèle de l'arc)
DESSUS_ARBALETE = (0.0, 0.0, -1.0)           # le dessus de l'arbalète (z du modèle, côté pouce)
CROSSE_BATON = (-1.0, 0.0, 0.0)              # la crosse et la pierre du bâton (+x du modèle : vers le corps sans roulis)
DEVANT = (0.0, -0.25, -1.0)

# (8 déc., 2e retour d'Antoine) bras moins crispés : la main armée plus loin de l'épaule (le coude s'ouvre), l'autre main
# PRÊTE devant le ventre pour les armes à une main (« le deuxième bras doit être en mode tu attaques »), détendue avec un
# simple écu.
G_PRETE = ((-5.0, 16.4, -5.2), (-0.8, -1, 0.3))

# épée à une main : pointe vers l'adversaire, lame montante, bras armé presque tendu devant la hanche droite
famille("epee", poids="moyen", ecu=True,
        repos=((6.6, 15.0, -6.2), u(-0.2, 0.5, -0.84)),
        marche=((6.8, 14.8, -5.8), u(-0.18, 0.45, -0.87)),
        course=((7.2, 14.6, -4.8), u(-0.1, 0.35, -0.93)),
        air=((7.0, 16.8, -6.0), u(-0.2, 0.65, -0.73)),
        gauche=G_PRETE, roulis=(tranchant(-5), (0.3, -1, 0)),
        penche=(3, 0, 0), flechi=5, tourne=-4)
# rapière, fleuret, estoc, colichemarde : en garde d'escrime, le bras armé devant, la pointe vers l'adversaire, la main
# gauche levée en arrière ; buste de profil
famille("rapiere", poids="leger",
        repos=((5.0, 17.4, -8.2), u(-0.1, 0.22, -0.97)),
        marche=((5.2, 17.0, -7.8), u(-0.08, 0.15, -0.98)),
        course=((6.2, 16.0, -6.6), u(-0.05, 0.1, -0.99)),
        air=((5.6, 18.4, -7.8), u(-0.05, 0.3, -0.95)),
        gauche=((-7.6, 22.6, 3.4), (-0.8, -0.6, 0.6)), roulis=(tranchant(-5), (0.3, -1, 0)),
        tourne=-7, flechi=6, mort="arriere")
# épée à deux mains, flamberge, épée de bourreau, épée longue : garde du milieu à deux mains, lame levée vers l'avant
famille("espadon", poids="lourd", deux=-3,
        repos=((2.0, 16.2, -7.0), u(-0.1, 0.62, -0.78)),
        marche=((2.2, 16.0, -6.8), u(-0.1, 0.6, -0.8)),
        course=((3.0, 15.4, -6.4), u(0.0, 0.45, -0.89)),
        air=((2.0, 17.4, -6.8), u(-0.1, 0.72, -0.68)),
        roulis=(tranchant(-5), (0.0, -1, -0.3)),
        penche=(4, 0, 0), flechi=8, pivot=8, mort="lourd")
# katana, tachi, odachi, bokken : garde du milieu (chudan), les deux mains devant le nombril, la pointe vers les yeux
famille("katana", poids="moyen", deux=-3,
        repos=((1.0, 17.6, -6.0), u(0.0, 0.5, -0.87)),
        marche=((1.0, 17.4, -5.8), u(0.0, 0.45, -0.89)),
        course=((1.6, 16.6, -5.8), u(0.0, 0.35, -0.94)),
        air=((1.0, 18.4, -5.8), u(0.0, 0.6, -0.8)),
        roulis=(tranchant(-5), (0.0, -1, -0.3)),
        penche=(3, 0, 0), flechi=8, pivot=6)
# lance (lance légère, de garde, dory, trident) : à deux mains, de côté, la pointe vers l'adversaire (la main gauche
# devant sur la hampe) ; avec un écu, à une main, la hampe sous le bras, pointe devant
famille("lance", e=62, poids="moyen", deux=4, ecu=True,
        repos=((3.6, 15.0, -5.0), u(-0.45, 0.3, -0.84)),
        marche=((3.6, 15.0, -5.0), u(-0.42, 0.28, -0.86)),
        course=((4.0, 15.2, -5.0), u(-0.38, 0.2, -0.9)),
        air=((3.6, 16.0, -5.2), u(-0.42, 0.42, -0.8)),
        ecu_garde=((7.4, 15.4, -4.6), u(0.0, 0.18, -0.98)),
        roulis=(tranchant(62), (0, 1, 0)),
        penche=(3, 0, 0), flechi=6, pivot=25)
# armes d'hast (hallebarde, bardiche, naginata, partisane, lance lourde, faux de guerre) : PAS comme une lance (Antoine,
# 8 déc.) : la hampe en travers du corps, le fer EN HAUT devant (prêt à s'abattre), la main gauche haute sur la hampe, la
# droite basse devant le ventre
famille("hast", poids="lourd", deux=5,
        repos=((0.6, 14.8, -4.4), u(-0.3, 0.72, -0.62)),
        marche=((0.8, 14.8, -4.4), u(-0.28, 0.72, -0.63)),
        course=((1.4, 15.0, -4.6), u(-0.25, 0.6, -0.76)),
        air=((0.6, 15.6, -4.6), u(-0.3, 0.78, -0.55)),
        roulis=(tranchant(-5), (0.0, 0.0, -1.0)),
        penche=(4, 0, 0), flechi=8, pivot=12, mort="lourd")
# hache à une main (hache barbue) : PAS comme une épée : tenue au bas du manche devant la hanche, le manche presque debout,
# la tête à hauteur d'épaule, le TRANCHANT tourné vers l'adversaire
famille("hache", e=40, poids="moyen", ecu=True,
        repos=((6.8, 14.4, -5.0), u(0.05, 0.9, -0.42)),
        marche=((7.0, 14.2, -4.8), u(0.05, 0.88, -0.46)),
        course=((7.2, 14.0, -4.0), u(0.08, 0.82, -0.56)),
        air=((7.0, 16.6, -5.2), u(0.05, 0.94, -0.33)),
        gauche=G_PRETE, roulis=(tranchant(40), DEVANT),
        penche=(4, 0, 0), flechi=5)
# grande hache, hache d'exécuteur, labrys : à deux mains en travers du corps, la tête haute à droite, prête à tomber
famille("grandehache", poids="lourd", deux=-4,
        repos=((2.2, 17.4, -6.6), u(0.35, 0.8, -0.48)),
        marche=((2.4, 17.2, -6.4), u(0.35, 0.78, -0.5)),
        course=((2.8, 16.6, -6.2), u(0.3, 0.7, -0.64)),
        air=((2.2, 18.4, -6.4), u(0.35, 0.85, -0.4)),
        roulis=(tranchant(-5), DEVANT),
        penche=(6, 0, 0), flechi=10, pivot=10, mort="lourd")
# masse d'armes : comme la hache à une main, la tête levée devant
famille("masse", e=40, poids="moyen", ecu=True,
        repos=((6.6, 15.4, -5.8), u(-0.08, 0.88, -0.46)),
        marche=((6.8, 15.2, -5.6), u(-0.06, 0.86, -0.5)),
        course=((7.2, 15.0, -4.8), u(0.0, 0.8, -0.6)),
        air=((7.0, 17.2, -5.4), u(0.0, 0.92, -0.38)),
        gauche=G_PRETE, penche=(4, 0, 0), flechi=5)
# maillet de guerre, marteau de combat, morgenstern : comme la grande hache, plus lourd (genoux plus pliés)
famille("maillet", poids="lourd", deux=-4,
        repos=((2.2, 17.2, -6.6), u(0.3, 0.82, -0.48)),
        marche=((2.4, 17.0, -6.4), u(0.3, 0.8, -0.52)),
        course=((2.8, 16.4, -6.2), u(0.28, 0.7, -0.66)),
        air=((2.2, 18.2, -6.4), u(0.3, 0.86, -0.42)),
        penche=(7, 0, 0), flechi=12, pivot=10, mort="lourd")
# fléau, dague à chaîne : le manche levé devant, la chaîne et la boule qui PENDENT (modèle v3c) ; le poignet balance un
# peu, la boule avec (oscille)
famille("fleau", poids="moyen", ecu=True,
        repos=((6.8, 16.4, -6.0), u(0.05, 0.45, -0.89)),
        marche=((7.0, 16.2, -5.8), u(0.05, 0.4, -0.92)),
        course=((7.2, 15.8, -5.0), u(0.05, 0.3, -0.95)),
        air=((7.0, 17.6, -5.8), u(0.05, 0.55, -0.83)),
        gauche=G_PRETE, oscille=True,
        penche=(3, 0, 0), flechi=5)
# dague, tanto, kriss, sai : garde basse et ramassée, genoux pliés, lame devant, l'autre main en garde devant
famille("dague", poids="leger", ecu=True,
        repos=((5.6, 15.4, -6.6), u(-0.05, 0.25, -0.97)),
        marche=((5.8, 15.2, -6.2), u(-0.05, 0.2, -0.98)),
        course=((6.6, 15.0, -5.4), u(0.0, 0.15, -0.99)),
        air=((6.6, 17.6, -6.0), u(0.0, 0.3, -0.95)),
        gauche=((-4.8, 17.4, -5.8), (-0.8, -1, 0.3)), roulis=(tranchant(-5), (0.3, -1, 0)),
        penche=(6, 0, 0), flechi=12, mort="arriere")
# katar : la lame dans le prolongement du poing (on frappe comme un coup de poing) ; garde de boxe
famille("katar", e=None, poids="leger",
        repos=((4.6, 19.2, -6.8), None), marche=((4.8, 19.0, -6.6), None), course=((5.4, 17.6, -6.0), None),
        air=((5.0, 20.0, -6.4), None),
        gauche=((-3.8, 20.4, -6.2), (-0.8, -1, 0.3)),
        penche=(6, 0, 0), flechi=10, mort="arriere")
# poings (gants, bandes de combat) : garde de boxe, les deux poings devant le menton, même en courant
famille("poings", e=None, poids="leger",
        repos=((3.6, 20.4, -6.4), None), marche=((3.8, 20.2, -6.2), None), course=((4.4, 19.0, -6.0), None),
        air=((4.4, 21.2, -6.0), None),
        gauche=((-3.6, 20.4, -6.4), (-0.8, -1, 0.3)), gauche_course=True,
        penche=(5, 0, 0), flechi=10, mort="arriere")
# bâton de mage (bâton, caducée) : DEBOUT (Antoine, 8 déc. : « c'est pour lancer des sorts, pas pour taper »), la main
# à hauteur de poitrine, l'avant-bras devant, la pierre en haut tournée vers l'avant ; le bas ne touche jamais le sol
famille("baton", e=62, poids="moyen",
        repos=((7.2, 18.6, -5.6), u(0.05, 0.95, -0.3)),
        marche=((7.4, 18.4, -5.4), u(0.05, 0.94, -0.33)),
        course=((7.4, 18.6, -5.0), u(0.05, 0.9, -0.43)),
        air=((7.2, 19.4, -5.6), u(0.05, 0.96, -0.27)),
        roulis=(CROSSE_BATON, (0, 0, -1)),
        penche=(2, 0, 0), flechi=3, mort="arriere")
# sceptre, sceptre à crâne, baguette, éventail : levé devant soi, pointé vers l'avant et le haut (magie), prêt à lancer
famille("focus", e=25, poids="leger",
        repos=((6.6, 18.6, -7.0), u(-0.02, 0.78, -0.62)),
        marche=((6.8, 18.4, -6.8), u(-0.02, 0.76, -0.65)),
        course=((7.0, 17.8, -6.2), u(0.0, 0.7, -0.71)),
        air=((6.6, 19.2, -6.8), u(-0.02, 0.84, -0.54)),
        penche=(2, 0, 0), mort="arriere")
# orbe : elle flotte à côté de l'épaule (Modeles, type 8) : la main reste détendue, un peu ouverte vers elle
famille("orbe", e=None, poids="leger",
        repos=((7.4, 13.2, -2.6), None), marche=((7.6, 13.0, -2.2), None), course=((7.8, 13.4, -1.0), None),
        air=((8.4, 15.2, -2.4), None), mort="arriere")
# grimoire, codex, nécrocodex : OUVERT devant soi, tenu normalement (Antoine, 8 déc. : « pas le bras en V ») : la main
# droite dessous, l'avant-bras à plat vers l'avant ; la gauche tient l'autre page
famille("livre", e=None, poids="leger",
        repos=((3.4, 16.6, -7.4), None), marche=((3.4, 16.4, -7.2), None), course=((3.8, 16.2, -6.6), None),
        air=((3.6, 17.2, -7.2), None),
        gauche=((-1.6, 16.8, -7.0), (-0.8, -1, 0.3)), gauche_course=True,
        coude=(0.6, -1, 0.6), penche=(3, 0, 0), mort="arriere")
# arc (tenu comme une poignée d'épée, en travers du poing) : DEBOUT devant soi (« je veux voir l'arc devant moi »), la
# corde vers soi, le bas de l'arc au-dessus du sol ; prêt à bander (viser_arc prend le relais)
famille("arc", e=-5, poids="leger",
        repos=((6.4, 16.8, -6.8), u(0.08, 0.97, -0.22)), marche=((6.6, 16.6, -6.6), u(0.08, 0.97, -0.22)),
        course=((7.0, 16.0, -5.6), u(0.1, 0.94, -0.33)), air=((6.8, 17.6, -6.6), u(0.08, 0.98, -0.18)),
        roulis=(CORDE_ARC, (-0.35, 0, 1)), mort="arriere")
# arbalète (tenue comme un pistolet : l'arbrier dans l'axe de l'avant-bras) : pointée devant, À DROITE, le dessus en haut ;
# l'autre main prête
famille("arbalete", e=-90, poids="moyen",
        repos=((5.4, 15.6, -6.8), u(-0.05, 0.05, -1)), marche=((5.6, 15.6, -6.6), u(-0.05, 0.05, -1)),
        course=((6.0, 15.4, -5.8), u(-0.04, 0.1, -0.99)), air=((5.6, 16.4, -6.6), u(-0.05, 0.15, -0.99)),
        gauche=((-3.6, 15.6, -5.8), (-0.8, -1, 0.3)), roulis=(DESSUS_ARBALETE, (0, 1, 0)),
        penche=(3, 0, 0), mort="arriere")
# fronde, lance-pierre : tenue devant soi, prête à tirer
famille("fronde", e=25, poids="leger",
        repos=((6.4, 15.6, -5.8), u(0.0, 0.6, -0.8)),
        marche=((6.6, 15.4, -5.6), u(0.0, 0.58, -0.81)),
        course=((7.0, 15.0, -5.0), u(0.0, 0.5, -0.87)),
        air=((7.0, 16.6, -5.6), u(0.0, 0.7, -0.71)),
        mort="arriere")

# l'écu à gauche (familles à une main « F_ecu », et « ecu » seul, main droite vide) : avant-bras devant le ventre, l'écu
# devant soi, prêt à monter en garde (garde_bouclier)
ECU_GAUCHE = ((-5.2, 15.4, -5.6), (-0.9, -0.8, 0.2))
ECU_COURSE = ((-6.6, 14.2, -3.2), (-0.8, -1, 0.3))


# ------------------------------------------------------------------ mouvements du corps entier par famille

MOUVEMENTS = ("repos", "marche", "course", "recul", "accroupi", "accroupi_marche", "saut", "chute", "planer",
              "planer_avance", "vol")
# quelle garde de la famille sert à chaque mouvement, et de combien la main suit le pas (balancement du bras armé)
GARDE = {"repos": ("repos", 0.0), "marche": ("marche", 1.2), "course": ("course", 1.6), "recul": ("marche", 0.8),
         "accroupi": ("repos", 0.0), "accroupi_marche": ("marche", 0.6), "saut": ("air", 0.0), "chute": ("air", 0.0),
         "planer": ("air", 0.0), "planer_avance": ("course", 0.0), "vol": ("course", 0.0)}


def variante(mouv, nom, F, ecu=False):
    T, boucle, _ = BASE[mouv]
    cle, balance = GARDE[mouv]
    main0, axe0 = F[cle]
    if ecu and F.get("ecu_garde"):
        main0, axe0 = F["ecu_garde"]
    piv = 0 if ecu else F["pivot"] * (0.5 if cle in ("course", "air") else 1.0)
    lourd = F["poids"] == "lourd"
    deux_mains = F["deux"] is not None and not ecu and F.get("deux_mvt", True)
    a_plat = mouv in ("vol", "planer_avance")
    accroupi = mouv in ("accroupi", "accroupi_marche")
    if accroupi:
        # (8 déc. : « accroupi, rien ne change ») garde basse : l'arme descend et avance, la pointe vers le sol devant
        main0 = add(main0, (0.0, -1.8, -0.6))
        if axe0 is not None:
            axe0 = unite(add(axe0, (0.0, -0.25, 0.0)))

    def tronc0(t):
        bas = piste_base(mouv, "corps_bas", "rotation", t)
        haut = piste_base(mouv, "corps_haut", "rotation", t)
        if mouv in ("repos", "marche", "course", "recul"):
            bas = add(bas, F["penche"] if mouv != "course" else mul(F["penche"], 0.5))
            haut = add(haut, (0, F["tourne"], 0))
        if accroupi:
            bas = add(bas, (5, 0, 0))
        return bas, haut

    # (1.23.2) l'axe de l'arme et la place des deux mains sont cherchés UNE fois pour le mouvement, sur la garde : avant,
    # ils l'étaient à chaque image et sautaient d'une solution à l'autre quand la main suivait le pas (la lance « partait
    # et revenait dans la main », l'arbalète tremblait, les mains gigotaient)
    b0, h0 = tronc0(0.0)
    m_fixe = a_portee(main0, "droit")
    # (8 déc.) l'arme lourde posée SUR l'épaule la touche par définition : pas d'écart
    axe_fixe = axe0 if F.get("sur_epaule") else degage(m_fixe, axe0, F["long"], b0, h0)
    if not a_plat and mouv not in ("planer",):
        ry = -2.0 if accroupi else (-(F["flechi"] * 0.12) if mouv == "repos" else 0.0)
        axe_fixe = hors_du_sol(m_fixe, axe_fixe, F["long"], b0, h0, racine_y=ry)
    glisse = (0.0, 0.0, 0.0)
    if deux_mains:
        m2, _g = deux_mains_sur(m_fixe, axe_fixe, F["deux"])
        axe2 = degage(m2, axe_fixe, F["long"], b0, h0)
        if axe2 != axe_fixe:
            axe_fixe = axe2
            m2, _g = deux_mains_sur(m_fixe, axe_fixe, F["deux"])
        glisse = sub(m2, m_fixe)

    def f(t):
        phi = PHI(t, T)
        x = {}
        bas, haut = tronc0(t)
        x["bas"], x["haut"] = bas, haut
        if piv:
            x["racine_rot"] = add(piste_base(mouv, "racine", "rotation", t), (0, piv, 0))
        x["tete"] = add(piste_base(mouv, "tete", "rotation", t), (0.6 * (bas[0] + haut[0]), bas[1] + haut[1], 0))
        # la main armée suit un peu le pas (en arrière quand la jambe droite avance), et monte et descend avec lui
        main = add(m_fixe, glisse)
        if balance and mouv in ("marche", "course", "recul", "accroupi_marche"):
            main = add(main, (0, 0.25 * balance * math.cos(2 * phi), balance * math.cos(phi)))
        elif mouv == "repos":
            main = add(main, (0, 0.2 * math.sin(PHI(t, 4.0)), 0))
        x["e_droit"] = F["e"] if F["e"] is not None else -5
        main = a_portee(main, "droit")
        axe = axe_fixe
        if axe is not None and F["oscille"]:
            # fléau : le poignet balance doucement, la boule pendue suit
            axe = unite(add(axe, (0.12 * math.sin(phi if balance else PHI(t, 2.0)), 0.06 * math.cos(2 * phi), 0)))
        if deux_mains:
            gauche = poing_gauche_sur(main, axe, F["deux"])
            x["gauche"] = (gauche, (-1.0, -0.5, 0.1))
        elif ecu:
            g = ECU_COURSE if cle == "course" else ECU_GAUCHE
            x["gauche"] = (add(g[0], (0, 0, -0.6 * balance * math.cos(phi))) if balance else g[0], g[1])
        elif F["gauche"] is not None and (cle != "course" or F["gauche_course"]):
            gm = F["gauche"][0]
            if accroupi:
                gm = add(gm, (0.0, -1.6, -0.4))
            if balance and mouv in ("marche", "course", "recul", "accroupi_marche"):
                gm = add(gm, (0, 0.2 * balance * math.cos(2 * phi), -0.5 * balance * math.cos(phi)))
            x["gauche"] = (add(gm, (0, 0.15 * math.sin(PHI(t, 4.0 if mouv == "repos" else T)), 0)), F["gauche"][1])
        coude = F["coude"] or ((1.0, -0.5, 0.2) if deux_mains else (0.8, -0.9, 0.5))
        x["droit"] = (main, axe, coude)
        if F["roulis"] is not None and axe is not None:
            x["roulis"] = F["roulis"]
        # genoux pliés (garde basse) au repos : la racine descend d'autant pour garder les pieds au sol
        if mouv == "repos" and F["flechi"]:
            k = F["flechi"]
            jambes = {}
            for c_ in ("droite", "gauche"):
                h = piste_base(mouv, "jambe_%s_haut" % c_, "rotation", t)
                g_ = piste_base(mouv, "jambe_%s_bas" % c_, "rotation", t)
                jambes["jambe_%s_haut" % c_] = (h[0] - k, h[1], h[2] + (2.5 if c_ == "droite" else -2.5) * (1 if lourd else 0.5))
                jambes["jambe_%s_bas" % c_] = (g_[0] + 2 * k, g_[1], g_[2])
            x["jambes"] = jambes
            haut_pied = pied(-0.75 - k, 1.5 + 2 * k)[0] - (CUISSE + TIBIA)
            x["racine_pos"] = (0, haut_pied, 0)
        return x

    pistes = poser(f, T, boucle, base=mouv)
    if a_plat:
        pass
    return animation(mouv + "_" + nom, T, boucle, pistes)


def poing_gauche_sur(main, axe, ecart):
    """Main gauche sur la poignée, à ecart pixels de la droite le long de l'arme (vers le pommeau si négatif). Écart fixe
    (avant : cherché entre 2 et 7 pixels, la main sautait d'un cran à l'autre et le bras gauche se retournait d'un coup) :
    si elle n'y arrive pas, deux_mains_sur fait glisser les deux mains vers l'épaule gauche."""
    return add(main, mul(axe, ecart))


def deux_mains_sur(main, axe, ecart):
    """Les deux poings sur l'arme : si la main gauche n'arrive pas à la poignée, les deux mains glissent ensemble vers
    l'épaule gauche (l'arme reste dans le même axe), sans que la droite sorte de sa portée."""
    ecart_d = norme(sub(main, EPAULE["droit"]))
    if ecart_d > BRAS_HAUT + BRAS_BAS - 0.2:
        main = add(EPAULE["droit"], mul(sub(main, EPAULE["droit"]), (BRAS_HAUT + BRAS_BAS - 0.2) / ecart_d))
    gauche = poing_gauche_sur(main, axe, ecart)
    for _ in range(6):
        trop = norme(sub(gauche, EPAULE["gauche"])) - (BRAS_HAUT + BRAS_BAS - 0.3)
        if trop <= 0:
            break
        dep = mul(unite(sub(EPAULE["gauche"], gauche)), trop + 0.1)
        nm = add(main, dep)
        if norme(sub(nm, EPAULE["droit"])) > BRAS_HAUT + BRAS_BAS - 0.1 or dans_tronc(nm):
            # la droite ne peut pas suivre : on glisse en partie, le long du buste
            dep = mul(dep, 0.5)
            nm = add(main, dep)
            if norme(sub(nm, EPAULE["droit"])) > BRAS_HAUT + BRAS_BAS - 0.1 or dans_tronc(nm):
                break
        main = nm
        gauche = poing_gauche_sur(main, axe, ecart)
    return main, gauche


# ------------------------------------------------------------------ mort (une fois, puis tenue)

def mort(nom, F):
    """
    Trois chutes : « avant » (les genoux lâchent, il tombe face contre terre), « arriere » (touché, il part en arrière et
    tombe sur le dos : armes légères, à distance, magie), « lourd » (il tombe à genoux appuyé sur son arme, puis bascule
    sur le côté : armes lourdes).
    """
    T = 1.4
    style = F["mort"]
    main0, axe0 = F["repos"]

    def f(t):
        x = {}
        choc = entre(t, 0.0, 0.12) * (1 - entre(t, 0.12, 0.35))
        genoux = entre(t, 0.15, 0.6)
        chute = entre(t, 0.6, 1.05) if style != "lourd" else entre(t, 0.75, 1.2)
        if style == "arriere":
            genoux = entre(t, 0.15, 0.55) * 0.6
            chute = entre(t, 0.4, 0.95)
        # à genoux : cuisses droites, tibias à plat (la racine descend de la longueur d'une cuisse)
        hj = -4 * genoux
        kj = 92 * genoux
        if style == "lourd":
            # un genou à terre (le gauche), l'autre jambe pliée devant : il s'appuie sur son arme
            jd = (-72 * genoux, 0, 4), (80 * genoux, 0, 0)
            jg = (6 * genoux, 0, -4), (92 * genoux, 0, 0)
        else:
            jd = (hj, 0, 4 * genoux), (kj, 0, 0)
            jg = (hj + 6 * genoux, 0, -4 * genoux), (kj - 10 * genoux, 0, 0)
        # puis il tombe : jambes qui se déplient sur le sol
        jd = (mix(jd[0], (2, 0, 6), chute), mix(jd[1], (8, 0, 0), chute))
        jg = (mix(jg[0], (-2, 0, -6), chute), mix(jg[1], (14, 0, 0), chute))
        x["jambes"] = {"jambe_droite_haut": jd[0], "jambe_droite_bas": jd[1], "jambe_gauche_haut": jg[0], "jambe_gauche_bas": jg[1]}
        bas_h = max(pied(jd[0][0], jd[1][0])[0], pied(jg[0][0], jg[1][0])[0]) - (CUISSE + TIBIA) + 1.2 * genoux
        if style == "avant":
            x["racine_rot"] = (90 * chute, 0, 8 * chute)
            x["racine_pos"] = (0, mix((bas_h,), (2.2,), chute)[0], 16 * chute)
            x["bas"] = (8 * genoux * (1 - chute) - 6 * choc, 0, 0)
            x["haut"] = (5 * genoux * (1 - chute), 0, 3 * choc)
            x["tete"] = (-14 * choc + 20 * genoux * (1 - chute) - 40 * chute, 10 * chute, 0)
        elif style == "arriere":
            x["racine_rot"] = (-90 * chute, 0, -6 * chute)
            x["racine_pos"] = (0, mix((bas_h,), (2.2,), chute)[0], -16 * chute)
            x["bas"] = (-10 * choc - 6 * genoux * (1 - chute), 0, 0)
            x["haut"] = (-4 * choc, 0, -3 * choc)
            x["tete"] = (-22 * choc + 10 * chute, -12 * chute, 0)
        else:
            x["racine_rot"] = (0, 0, -86 * chute)
            x["racine_pos"] = (14 * chute, mix((bas_h,), (2.2,), chute)[0], 0)
            x["bas"] = (14 * genoux * (1 - chute) - 6 * choc, 0, 0)
            x["haut"] = (6 * genoux * (1 - chute), 0, 0)
            x["tete"] = (-12 * choc + 28 * genoux * (1 - 0.5 * chute), 0, -10 * chute)
        # bras : l'arme reste en main ; le bras armé tombe le long du corps puis s'ouvre sur le sol, l'autre aussi
        if style == "lourd" and F["e"] is not None:
            appui = (2.4, 15.4, -6.8)      # les deux mains sur la poignée, la pointe plantée devant le genou
            main = mix(mix(main0, appui, genoux), (9.6, 18.6, -3.0), chute)
            axe = unite(mix(mix(axe0, (0.05, -1, -0.15), genoux), (0.3, 0.3, -0.9), chute))
            x["droit"] = (main, axe, (0.8, -0.9, 0.5))
            x["gauche"] = (mix(add(appui, (-2.6, 1.6, 0.2)), (-9.4, 17.0, -2.0), chute), (-0.9, -0.8, 0.3))
        else:
            main = mix(mix(main0, add(main0, (1.2, -1.4, 2.0)), choc), (10.0, 19.0, -3.0) if style != "arriere" else (10.0, 21.0, -1.0), chute)
            axe = None if axe0 is None else unite(mix(axe0, (0.4, 0.1, -0.9), chute))
            x["droit"] = (main, axe, (0.8, -0.9, 0.5))
            x["gauche"] = (mix((-6.8, 12.6, -1.4), (-10.0, 19.0, -3.0) if style != "arriere" else (-10.0, 21.0, -1.0), chute), (-0.8, -0.9, 0.5))
        x["e_droit"] = F["e"] if F["e"] is not None else -5
        return x

    animation("mort_" + nom, T, "hold", poser(f, T, "hold"))


# ------------------------------------------------------------------ coups (combo de 3, gestes par-dessus la marche)
#
# Rythme de Better Combat (validé par Antoine le 7 déc. : « lenteur parfaite ») : montée douce jusqu'à 40 % (pas d'armé
# figé), coup bref de 40 à 55 %, fin tenue jusqu'à 72 % (elle glisse encore un peu), retour en garde. Durées : léger
# 0,45 s, moyen 0,6 s, lourd 0,8 s. Le coup porte au milieu du coup bref (Pantins.IMPACTS le sait).
# Chaque clé : (part de la durée, main droite, axe de l'arme, lacet du corps entier (racine, les pieds pivotent), lacet du
# haut du buste (≤ 12°), tangage du bassin, main gauche ou None (elle garde la marche), poignet gauche).
# Lacet : positif = l'épaule droite part en arrière (armé d'une taille de droite à gauche), négatif = elle vient devant.

DUREES = {"leger": 0.45, "moyen": 0.6, "lourd": 0.8}
IMPACT = 0.46      # part de la durée où le coup porte


def loin_epaule(main, cote, mini=7.0):
    """Better Combat : le bras reste presque tendu pendant tout le coup. Une main trop près de l'épaule (le coude replié
    au maximum) est repoussée sur la même ligne : le bras ne se replie plus puis se déplie d'un coup."""
    v = sub(main, EPAULE[cote])
    n = norme(v)
    return main if n >= mini or n < 1e-6 else add(EPAULE[cote], mul(v, mini / n))


def coup(nom, F, k, cles, duree=None, garde=None, ecu=False):
    """Une clé : (part de la durée, main droite, axe, lacet racine, lacet du haut du buste, tangage du bassin, main gauche,
    [extras]) ; extras (1.23.2, « avec le corps » pour les armes lourdes) : {"avance": pixels vers l'avant, "baisse":
    pixels vers le bas} du corps entier (fente, on plie les genoux)."""
    T = duree or DUREES[F["poids"]]
    main0, axe0 = garde or F["repos"]
    deux_mains = F["deux"] is not None and not ecu
    g0 = F["gauche"][0] if F["gauche"] is not None else None
    if ecu:
        g0 = ECU_GAUCHE[0]
    debut = (0.0, main0, axe0, 0, 0, 0, None)
    fin = (1.0, main0, axe0, 0, 0, 0, None)
    # les clés sont écrites sur la grille (A_, I_, B_, H_) ; un coup léger étale son coup bref un peu plus (il dure moins
    # longtemps : sinon la lame passait en moins d'un tic)
    grille = [(0.0, 0.0), (A_, RYTHME[F["poids"]][0]), (I_, RYTHME[F["poids"]][1]), (B_, RYTHME[F["poids"]][2]),
              (H_, RYTHME[F["poids"]][3]), (1.0, 1.0)]

    def remap(a):
        for (x0, y0), (x1, y1) in zip(grille, grille[1:]):
            if a <= x1:
                return y0 + (y1 - y0) * (a - x0) / (x1 - x0)
        return 1.0
    cles = [debut] + [(remap(c[0]),) + tuple(c[1:]) for c in cles] + [fin]
    ext = [(c[0], (c[7].get("avance", 0.0), c[7].get("baisse", 0.0), 0.0) if len(c) > 7 else (0.0, 0.0, 0.0)) for c in cles]
    a_ext = any(e[1] != (0.0, 0.0, 0.0) for e in ext)
    # roulis : le tranchant (ou le côté qui frappe) tourné dans le sens du coup, celui du coup bref (de l'armé à l'impact,
    # bout de l'arme) ; il est déjà tourné ainsi à l'armé, comme on arme une hache
    # (le sens est celui où va le bout de l'arme à cet instant ; quand il bouge à peine, le poignet garde sa position)
    lf = 0.6 * (F["long"][0] - F["long"][1]) if F["long"] is not None else 10.0

    def bout(s_):
        pts_ = [(c[0], c) for c in cles]
        return add(courbe([(a, c[1]) for a, c in pts_], s_), mul(unite(courbe([(a, c[2]) for a, c in pts_], s_)), lf))
    sens = None
    if axe0 is not None and F["roulis"] is not None:
        d_ = sub(bout(RYTHME[F["poids"]][2]), bout(RYTHME[F["poids"]][0]))
        if norme(d_) > 3.0:
            sens = unite(d_)

    def f(t):
        s = t / T
        pts = [(c[0], c) for c in cles]
        main = loin_epaule(courbe([(a, c[1]) for a, c in pts], s), "droit")
        axe = None if axe0 is None else unite(courbe([(a, c[2]) for a, c in pts], s))
        lacet = courbe([(a, (c[3], c[4], c[5])) for a, c in pts], s)
        bas_c, haut_c = (lacet[2], 0, 0), (0, max(-12.0, min(12.0, lacet[1])), 0)
        main = a_portee(main, "droit")
        if axe is not None:
            axe = degage(main, axe, F["long"], bas_c, haut_c)
            axe = hors_du_sol(main, axe, F["long"], bas_c, haut_c, sol=-0.5)
        x = {"racine_rot": (0, lacet[0] + (0 if ecu else F["pivot"]), 0), "haut": (0, max(-12.0, min(12.0, lacet[1])), 0),
             "bas": (lacet[2], 0, 0), "tete": (0, 0, 0)}
        if a_ext:
            av, bs, _ = courbe(ext, s)
            # la fente part dans le sens du regard (le corps est tourné de la racine : on reste dans son repère)
            x["racine_pos"] = (0, -bs, -av)
        x["e_droit"] = F["e"] if F["e"] is not None else -5
        if deux_mains:
            main, gauche = deux_mains_sur(main, axe, F["deux"])
            if axe is not None:
                axe2 = degage(main, axe, F["long"], bas_c, haut_c)
                if axe2 != axe:
                    axe = axe2
                    gauche = poing_gauche_sur(main, axe, F["deux"])
            x["gauche"] = (gauche, (-1.0, -0.5, 0.1))
        elif ecu:
            x["gauche"] = (ECU_GAUCHE[0], ECU_GAUCHE[1])
        elif any(c[6] is not None for c in cles[1:-1]) or g0 is not None:
            gs = [(a, c[6] if c[6] is not None else (g0 if g0 is not None else (-6.4, 13.0, -1.6))) for a, c in pts]
            x["gauche"] = (loin_epaule(courbe(gs, s), "gauche"), (-0.8, -0.9, 0.4))
        x["droit"] = (main, axe, (1.0, -0.5, 0.2) if deux_mains else (1.0, -0.6, 0.35))
        if axe is not None and F["roulis"] is not None:
            # le tranchant tourné dans le sens du coup (du bout de l'arme à l'armé vers sa fin de coup), surtout pendant le
            # coup bref ; avant et après, le poignet garde sa position (sinon il se retournait d'un coup)
            ra, rb, rh = RYTHME[F["poids"]][0], RYTHME[F["poids"]][2], RYTHME[F["poids"]][3]
            w_ = entre(s, ra - 0.12, ra - 0.02) * (1 - entre(s, rh, rh + 0.12))
            if sens is not None and w_ > 0.02:
                x["roulis"] = (F["roulis"][0], sens, 1.6 * w_)
        return x

    pistes = poser(f, T, "once")
    animation("coup_%s_%d" % (nom + ("_ecu" if ecu else ""), k), T, "once", pistes)


def combo(nom, F, liste, **k):
    for i, cles in enumerate(liste):
        coup(nom, F, i + 1, cles, **k)


A_ = 0.36           # fin de la montée (armé)
I_ = 0.46           # le coup porte
B_ = 0.56           # fin du coup bref
H_ = 0.74           # fin de la pose tenue
# grille réelle de chaque poids (armé, porte, fin du coup, fin tenue) : le coup bref dure au moins 2 tics et demi
RYTHME = {"leger": (0.28, 0.44, 0.58, 0.78), "moyen": (0.33, 0.46, 0.57, 0.76), "lourd": (0.36, 0.47, 0.57, 0.76)}

# épée à une main : taille de droite à gauche, revers montant de gauche à droite, estoc
TAILLE_DG = [(A_, (9.2, 20.6, 0.4), u(0.55, 0.45, 0.7), 26, 8, -2, None),
             (I_, (4.6, 19.0, -8.6), u(-0.2, 0.05, -0.98), 0, 0, 4, None),
             (B_, (1.6, 18.2, -8.0), u(-0.92, -0.1, -0.38), -26, -8, 6, None),
             (H_, (1.4, 17.8, -7.8), u(-0.95, -0.15, -0.3), -30, -10, 6, None)]
# (8 déc., Antoine : « pas de coup de bas en haut, humainement c'est presque impossible ; le 2e tape avec le bas de la
# lame ») revers DESCENDANT : la lame armée au-dessus de l'épaule gauche, elle tombe en travers vers le bas à droite
REVERS_GD = [(A_, (-0.4, 23.4, -5.6), u(-0.6, 0.6, 0.5), -30, -10, -2, None),
             (I_, (4.6, 19.2, -9.4), u(-0.1, 0.05, -0.99), 0, 0, 5, None),
             (B_, (8.6, 15.4, -5.8), u(0.7, -0.45, -0.55), 26, 8, 8, None),
             (H_, (8.8, 15.0, -5.4), u(0.72, -0.5, -0.48), 30, 10, 8, None)]
ESTOC = [(A_, (7.8, 17.6, 1.2), u(0.0, 0.05, -1), 22, 8, -3, (-6.0, 17.0, -6.0)),
         (I_, (5.2, 19.0, -9.4), u(-0.05, 0.05, -1), -12, -6, 8, (-7.4, 15.0, 3.0)),
         (B_, (4.8, 19.0, -9.8), u(-0.05, 0.05, -1), -16, -8, 9, (-7.6, 14.8, 3.4)),
         (H_, (4.8, 18.8, -9.6), u(-0.05, 0.0, -1), -16, -8, 9, (-7.6, 14.8, 3.2))]


def coups_epee():
    combo("epee", FAMILLES["epee"], [TAILLE_DG, REVERS_GD, ESTOC])


# rapière : estoc fendu, coupé du poignet, double estoc
def coups_rapiere():
    F = FAMILLES["rapiere"]
    g = F["gauche"][0]
    combo("rapiere", F, [
        [(A_, (6.4, 18.4, -4.4), u(-0.05, 0.15, -1), 12, 0, -3, g),
         (I_, (4.6, 19.4, -9.8), u(-0.05, 0.05, -1), -8, -10, 10, add(g, (0, 0.6, 1.0))),
         (B_, (4.4, 19.4, -9.9), u(-0.05, 0.05, -1), -10, -10, 11, add(g, (0, 0.6, 1.2))),
         (H_, (4.4, 19.2, -9.8), u(-0.05, 0.03, -1), -10, -10, 11, add(g, (0, 0.6, 1.0)))],
        [(A_, (7.8, 22.0, -5.2), u(0.3, 0.8, -0.5), 8, 0, 0, g),
         (I_, (4.6, 17.6, -9.2), u(-0.15, -0.3, -0.94), -6, -8, 5, g),
         (B_, (3.2, 15.8, -8.2), u(-0.4, -0.6, -0.7), -10, -10, 6, g),
         (H_, (3.0, 15.6, -8.0), u(-0.42, -0.62, -0.66), -10, -10, 6, g)],
        [(0.2, (6.4, 18.4, -4.6), u(-0.05, 0.15, -1), 8, 0, -2, g),
         (0.3, (4.6, 19.2, -9.8), u(-0.05, 0.05, -1), -6, -10, 9, g),
         (A_, (6.2, 18.6, -5.0), u(-0.05, 0.12, -1), 6, -2, 0, g),
         (I_, (4.4, 19.6, -9.9), u(-0.05, 0.05, -1), -10, -10, 11, g),
         (H_, (4.4, 19.4, -9.8), u(-0.05, 0.03, -1), -10, -10, 11, g)],
    ], garde=F["repos"])


# espadon (deux mains, lourd) : (8 déc., Antoine : « avec le corps, une épée à deux mains c'est une autre physique ») tout le
# corps arme le coup (il tourne de 45 à 55°, le bassin se cabre), puis le poids part dans la lame : fente vers l'avant, le
# buste plonge, le corps finit tourné de l'autre côté. Grande taille de l'épaule droite vers le bas à gauche, grand
# balayage de gauche à droite, coup vertical d'en haut.
def coups_espadon(nom="espadon"):
    F = FAMILLES[nom]
    garde = ((1.6, 17.0, -7.4), u(0.1, 0.6, -0.8))
    combo(nom, F, [
        [(0.2, (2.6, 23.0, -5.6), u(0.3, 0.75, 0.4), 30, 8, -4, None, {"avance": -0.5}),
         (A_, (3.4, 25.6, -4.6), u(0.45, 0.55, 0.7), 48, 12, -8, None, {"avance": -1.0}),
         (I_, (1.6, 18.2, -9.0), u(-0.35, -0.2, -0.92), 0, 0, 12, None, {"avance": 2.5}),
         (B_, (0.0, 14.4, -7.4), u(-0.6, -0.7, -0.38), -42, -12, 20, None, {"avance": 3.5}),
         (H_, (0.0, 14.2, -7.2), u(-0.62, -0.72, -0.32), -46, -12, 20, None, {"avance": 3.5})],
        [(0.2, (0.2, 16.8, -7.0), u(-0.85, 0.1, -0.5), -36, -10, 4, None, {"avance": 3.0}),
         (A_, (0.0, 17.0, -6.6), u(-0.95, 0.08, -0.3), -55, -12, 6, None, {"avance": 2.5}),
         (I_, (2.4, 18.0, -9.0), u(0.0, 0.08, -1), 0, 0, 10, None, {"avance": 3.5}),
         (B_, (6.0, 18.2, -6.4), u(0.92, 0.06, -0.38), 52, 12, 10, None, {"avance": 3.0}),
         (H_, (6.2, 18.2, -6.2), u(0.94, 0.04, -0.34), 58, 12, 10, None, {"avance": 3.0})],
        [(0.2, (1.0, 23.4, -6.2), u(0.0, 0.85, 0.5), 8, 0, -6, None, {"avance": 1.0}),
         (A_, (1.0, 27.0, -5.2), u(0.05, 0.42, 0.9), 12, 2, -12, None, {"avance": 0.0}),
         (I_, (1.2, 19.0, -9.6), u(0.0, -0.1, -1), 0, 0, 16, None, {"avance": 4.0}),
         (B_, (1.2, 14.6, -8.2), u(0.0, -0.8, -0.6), -4, 0, 26, None, {"avance": 5.0}),
         (H_, (1.2, 14.4, -8.0), u(0.0, -0.82, -0.57), -4, 0, 26, None, {"avance": 5.0})],
    ], garde=garde)


# katana : kesa-giri (de l'épaule droite vers la hanche gauche), gyaku-kesa (remontant), men (de haut en bas)
def coups_katana():
    F = FAMILLES["katana"]
    combo("katana", F, [
        [(A_, (2.8, 25.0, -6.5), u(0.3, 0.75, 0.6), 16, 8, -2, None),
         (I_, (1.0, 18.0, -8.8), u(-0.3, -0.2, -0.93), -4, -4, 7, None),
         (B_, (0.2, 14.4, -7.0), u(-0.55, -0.7, -0.45), -20, -8, 9, None),
         (H_, (0.2, 14.2, -6.9), u(-0.56, -0.72, -0.4), -22, -10, 9, None)],
        [(A_, (0.2, 14.2, -6.9), u(-0.56, -0.72, -0.4), -20, -8, 8, None),
         (I_, (2.0, 18.6, -8.8), u(0.3, 0.3, -0.9), 0, 0, 4, None),
         (B_, (3.6, 23.6, -6.0), u(0.5, 0.75, -0.3), 20, 8, 0, None),
         (H_, (3.6, 23.8, -5.8), u(0.52, 0.76, -0.26), 22, 10, 0, None)],
        [(A_, (0.8, 25.8, -6.6), u(0.0, 0.6, 0.8), 2, 0, -4, None),
         (I_, (1.0, 19.0, -9.4), u(0.0, 0.05, -1), 0, 0, 8, None),
         (B_, (1.0, 16.2, -8.6), u(0.0, -0.35, -0.94), 0, 0, 10, None),
         (H_, (1.0, 16.0, -8.5), u(0.0, -0.38, -0.92), 0, 0, 10, None)],
    ], garde=F["repos"])


# lance (8 déc., Antoine : « à une main elle tape comme une épée ; à deux mains pas ouf, regarde comment on frappe avec
# une vraie lance ») : on ne taille pas avec une lance, on PIQUE. À deux mains : la main arrière (droite) pousse, la main
# avant (gauche) guide, le corps de profil avance avec la pointe. Coup 1 : piqué court et vif ; 2 : grande fente, tout le
# poids dans la pointe ; 3 : piqué plongeant d'en haut (la hampe au-dessus de l'épaule). À une main (avec l'écu) : la
# lance par-dessus l'épaule, pointe vers le bas, piqués devant le bouclier (coup_lance_ecu_1..3).
def coups_lance(nom="lance"):
    F = FAMILLES[nom]
    pointe = u(-0.55, 0.1, -0.83)       # la lance part en avant-gauche : le corps est de profil (pivot de 25°)
    combo(nom, F, [
        [(A_, (5.6, 15.8, -1.6), pointe, 8, 2, -2, None),
         (I_, (1.8, 17.2, -7.0), pointe, -4, -4, 6, None, {"avance": 1.5}),
         (B_, (1.6, 17.2, -7.2), pointe, -4, -4, 6, None, {"avance": 1.5}),
         (H_, (2.0, 17.0, -6.8), pointe, -2, -2, 5, None, {"avance": 1.0})],
        [(0.2, (5.6, 15.6, -0.8), pointe, 14, 4, -3, None, {"avance": -1.0}),
         (A_, (6.0, 15.4, 0.4), pointe, 20, 6, -5, None, {"avance": -1.5}),
         (I_, (0.4, 18.0, -8.4), pointe, -10, -10, 12, None, {"avance": 4.5}),
         (B_, (0.2, 18.0, -8.6), pointe, -12, -10, 13, None, {"avance": 5.0}),
         (H_, (0.4, 17.8, -8.2), pointe, -10, -10, 12, None, {"avance": 4.5})],
        [(A_, (5.4, 25.0, -1.6), u(-0.45, -0.3, -0.84), 10, 4, -4, None),
         (I_, (2.4, 21.4, -8.8), u(-0.4, -0.35, -0.85), -6, -6, 8, None, {"avance": 3.0}),
         (B_, (2.2, 21.0, -9.0), u(-0.4, -0.38, -0.83), -8, -6, 9, None, {"avance": 3.0}),
         (H_, (2.4, 20.8, -8.6), u(-0.4, -0.38, -0.83), -6, -6, 8, None, {"avance": 2.5})],
    ])
    # à une main, derrière l'écu
    dessus = u(0.0, -0.18, -0.98)
    for k, cles in enumerate([
        [(A_, (7.6, 24.6, 1.6), dessus, 8, 4, -2, None),
         (I_, (5.6, 21.6, -9.2), dessus, -6, -6, 8, None, {"avance": 2.0}),
         (B_, (5.4, 21.4, -9.4), dessus, -8, -6, 9, None, {"avance": 2.0}),
         (H_, (5.6, 21.6, -9.0), dessus, -6, -6, 8, None, {"avance": 1.5})],
        [(A_, (8.0, 16.0, 2.0), u(0.0, 0.12, -0.99), 12, 6, -2, None),
         (I_, (5.4, 17.4, -9.6), u(-0.05, 0.08, -1), -8, -8, 9, None, {"avance": 3.0}),
         (B_, (5.2, 17.4, -9.8), u(-0.05, 0.08, -1), -10, -8, 10, None, {"avance": 3.0}),
         (H_, (5.4, 17.2, -9.4), u(-0.05, 0.08, -1), -8, -8, 9, None, {"avance": 2.5})],
        [(A_, (7.8, 25.0, 2.0), dessus, 10, 4, -3, None),
         (I_, (5.2, 21.0, -9.4), u(-0.1, -0.3, -0.95), -10, -8, 10, None, {"avance": 3.5}),
         (B_, (5.0, 20.6, -9.6), u(-0.1, -0.32, -0.94), -12, -8, 11, None, {"avance": 3.5}),
         (H_, (5.2, 20.8, -9.2), u(-0.1, -0.3, -0.95), -10, -8, 10, None, {"avance": 3.0})]]):
        coup(nom, F, k + 1, cles, garde=F["ecu_garde"], ecu=True)


# hast (hallebarde...) : (8 déc. : « le premier coup ne veut rien dire, le 2e de côté c'est bien, refais-les ») 1 : le fer
# monte au-dessus de la tête et s'abat de tout son poids (la hache de la hallebarde) ; 2 : balayage de côté (gardé) ;
# 3 : piqué de la pointe, puis on ramène (le crochet tire l'adversaire)
def coups_hast():
    F = FAMILLES["hast"]
    combo("hast", F, [
        [(0.2, (6.0, 22.0, -2.6), u(0.1, 0.8, 0.6), 14, 4, -4, None),
         (A_, (6.4, 24.8, -1.8), u(0.15, 0.5, 0.85), 20, 6, -8, None, {"avance": -0.5}),
         (I_, (1.4, 18.8, -9.0), u(0.0, -0.15, -0.99), 0, 0, 12, None, {"avance": 3.0}),
         (B_, (1.2, 15.2, -7.8), u(0.0, -0.7, -0.7), -4, 0, 20, None, {"avance": 4.0}),
         (H_, (1.2, 15.0, -7.6), u(0.0, -0.72, -0.68), -4, 0, 20, None, {"avance": 4.0})],
        [(A_, (4.8, 18.6, -5.8), u(0.9, 0.1, -0.42), 40, 10, 4, None),
         (I_, (2.2, 18.0, -8.6), u(0.0, 0.05, -1), 0, 0, 8, None, {"avance": 2.0}),
         (B_, (0.4, 17.4, -7.0), u(-0.9, 0.0, -0.42), -40, -12, 10, None, {"avance": 2.0}),
         (H_, (0.4, 17.4, -6.9), u(-0.92, -0.02, -0.38), -44, -12, 10, None, {"avance": 2.0})],
        [(A_, (3.6, 16.6, -1.6), u(-0.1, 0.12, -0.99), 22, 6, -3, None, {"avance": -1.0}),
         (I_, (1.2, 18.0, -9.2), u(-0.1, 0.05, -1), -8, -6, 12, None, {"avance": 4.5}),
         (B_, (1.2, 18.0, -9.2), u(-0.1, 0.05, -1), -8, -6, 12, None, {"avance": 4.5}),
         (H_, (2.8, 17.0, -5.4), u(-0.1, 0.3, -0.95), 6, 2, 4, None, {"avance": 1.0})],
    ])


# hache à une main : (8 déc. : « elle tape comme une épée et du plat ») on frappe avec le TRANCHANT (roulis tourné dans le
# sens du coup), le corps donne le poids : coup d'en haut en diagonale, coup de côté, coup d'en haut droit
def coups_hache(nom="hache"):
    F = FAMILLES[nom]
    combo(nom, F, [
        [(A_, (8.4, 26.2, 1.0), u(0.25, 0.5, 0.83), 26, 10, -5, None),
         (I_, (4.2, 18.2, -9.0), u(-0.15, -0.15, -0.98), -4, -2, 10, None, {"avance": 1.5}),
         (B_, (3.0, 14.2, -7.4), u(-0.3, -0.78, -0.55), -24, -10, 14, None, {"avance": 2.0}),
         (H_, (2.8, 14.0, -7.2), u(-0.32, -0.8, -0.5), -26, -10, 14, None, {"avance": 2.0})],
        [(A_, (9.4, 19.6, 1.6), u(0.62, 0.3, 0.72), 36, 12, -2, None),
         (I_, (4.4, 18.4, -8.8), u(-0.15, 0.15, -0.97), 0, 0, 6, None, {"avance": 1.5}),
         (B_, (1.4, 17.6, -7.6), u(-0.9, 0.05, -0.42), -34, -12, 8, None, {"avance": 1.5}),
         (H_, (1.2, 17.4, -7.4), u(-0.92, 0.02, -0.38), -38, -12, 8, None, {"avance": 1.5})],
        [(A_, (6.6, 27.6, 1.4), u(0.05, 0.3, 0.95), 10, 2, -8, None),
         (I_, (5.2, 18.6, -9.2), u(0.0, -0.3, -0.95), 0, 0, 14, None, {"avance": 2.0}),
         (B_, (5.0, 15.0, -8.0), u(0.0, -0.8, -0.6), 0, 0, 18, None, {"avance": 2.5}),
         (H_, (5.0, 14.8, -7.8), u(0.0, -0.82, -0.57), 0, 0, 18, None, {"avance": 2.5})],
    ])


# masse, gourdin (« un gourdin, tu vas taper ») : on écrase de haut en bas, encore, puis un grand revers de côté
def coups_masse():
    F = FAMILLES["masse"]
    ECRASE = [(A_, (6.4, 27.8, 1.0), u(0.05, 0.3, 0.95), 10, 2, -5, (-6.6, 16.0, -4.0)),
              (I_, (5.2, 18.4, -9.2), u(0.0, -0.35, -0.94), 0, 0, 13, (-7.0, 14.0, 1.0)),
              (B_, (5.0, 14.8, -8.0), u(0.0, -0.82, -0.57), 0, 0, 16, (-7.0, 13.6, 1.4)),
              (H_, (5.0, 14.6, -7.8), u(0.0, -0.84, -0.54), 0, 0, 16, (-7.0, 13.6, 1.2))]
    combo("masse", F, [ECRASE,
                       [(A_, (9.6, 26.5, 1.5), u(0.3, 0.2, 0.93), 18, 8, -5, None),
                        (I_, (4.4, 18.2, -9.2), u(-0.15, -0.35, -0.92), -4, -2, 12, None),
                        (B_, (3.4, 14.6, -7.8), u(-0.3, -0.8, -0.52), -16, -6, 15, None),
                        (H_, (3.2, 14.4, -7.6), u(-0.32, -0.82, -0.47), -18, -8, 15, None)],
                       [(A_, (9.4, 19.4, 1.4), u(0.6, 0.4, 0.7), 32, 10, -2, None),
                        (I_, (4.2, 18.4, -8.8), u(-0.15, 0.3, -0.94), 0, 0, 5, None),
                        (B_, (1.4, 17.8, -7.8), u(-0.9, 0.2, -0.38), -30, -10, 7, None),
                        (H_, (1.2, 17.6, -7.6), u(-0.92, 0.15, -0.36), -34, -12, 7, None)]])


# maillet, marteau de combat : grand écrasement à deux mains jusqu'au sol, balayage, écrasement
def coups_maillet():
    F = FAMILLES["maillet"]
    garde = ((1.6, 17.0, -7.4), u(0.1, 0.6, -0.8))
    ECRASE = [(A_, (0.8, 25.8, -6.6), u(0.05, 0.45, 0.89), 8, 2, -7, None),
              (I_, (1.2, 18.0, -9.0), u(0.0, -0.3, -0.95), 0, 0, 16, None),
              (B_, (1.2, 14.2, -7.6), u(0.0, -0.85, -0.52), 0, 0, 22, None),
              (H_, (1.2, 14.0, -7.4), u(0.0, -0.88, -0.47), 0, 0, 22, None)]
    combo("maillet", F, [ECRASE,
                         [(A_, (0.4, 16.6, -7.2), u(-0.9, 0.15, -0.4), -32, -10, 6, None),
                          (I_, (2.4, 18.0, -8.6), u(0.0, 0.15, -0.99), 0, 0, 6, None),
                          (B_, (5.4, 18.4, -6.8), u(0.9, 0.15, -0.4), 32, 10, 6, None),
                          (H_, (5.6, 18.4, -6.6), u(0.92, 0.12, -0.36), 36, 12, 6, None)],
                         ECRASE])


# fléau (« le gourdin avec chaîne, tu tapes bizarrement parce qu'il y a une chaîne ») : la boule tourne au-dessus de la tête
# avant de s'abattre (la main décrit un cercle, la boule traîne derrière), un fouetté de côté où la boule arrive APRÈS la
# main, un coup de pendule qui remonte par en dessous
def coups_fleau():
    F = FAMILLES["fleau"]
    combo("fleau", F, [
        [(0.12, (7.6, 24.0, -3.0), u(0.3, 0.6, -0.75), 4, 0, 0, None),
         (0.20, (6.4, 27.0, -1.8), u(-0.75, 0.3, -0.6), 0, 0, -2, None),
         (0.28, (6.0, 27.4, 1.6), u(-0.5, 0.2, 0.84), -4, 0, -3, None),
         (0.35, (8.6, 26.6, 1.4), u(0.8, 0.2, 0.56), 6, 4, -4, None),
         (A_, (6.6, 27.4, 0.0), u(0.2, 0.3, 0.93), 10, 6, -5, None),
         (I_, (4.8, 18.6, -9.4), u(0.0, -0.2, -0.98), 0, 0, 11, None),
         (B_, (4.4, 14.8, -8.0), u(-0.15, -0.9, -0.4), -4, -2, 14, None),
         (H_, (4.4, 14.6, -7.8), u(-0.15, -0.92, -0.36), -4, -2, 14, None)],
        [(A_, (9.4, 19.0, 1.0), u(0.7, -0.05, 0.7), 30, 10, -2, None),
         (I_, (3.6, 18.6, -9.0), u(0.75, 0.0, -0.66), 2, 0, 4, None),
         (B_, (1.4, 18.0, -8.0), u(-0.4, 0.05, -0.92), -26, -8, 6, None),
         (H_, (1.2, 17.8, -7.8), u(-0.95, 0.0, -0.3), -30, -10, 6, None)],
        [(A_, (7.8, 13.0, 2.4), u(0.1, -0.5, 0.86), 14, 4, -2, None),
         (I_, (5.2, 16.8, -8.6), u(0.0, 0.2, -0.98), -2, 0, 4, None),
         (B_, (5.0, 21.8, -6.4), u(0.0, 0.9, -0.42), -6, -2, 0, None),
         (H_, (5.0, 22.2, -6.0), u(0.0, 0.95, -0.3), -6, -2, 0, None)],
    ])


# dague : piqué rapide, entaille de droite à gauche, piqué remontant
def coups_dague(nom="dague"):
    F = FAMILLES[nom]
    g = F["gauche"][0] if F["gauche"] else None
    combo(nom, F, [
        [(A_, (7.4, 16.4, -2.2), u(0.0, 0.1, -1), 14, 6, 0, add(g, (0.6, 0.4, -1.2)) if g else None),
         (I_, (4.6, 18.4, -10.0), u(-0.05, 0.05, -1), -14, -8, 8, add(g, (0, -1.0, 2.6)) if g else None),
         (B_, (4.4, 18.4, -10.2), u(-0.05, 0.05, -1), -16, -9, 9, add(g, (0, -1.0, 2.8)) if g else None),
         (H_, (4.4, 18.2, -10.0), u(-0.05, 0.03, -1), -16, -9, 9, add(g, (0, -1.0, 2.6)) if g else None)],
        [(A_, (8.8, 20.0, -1.2), u(0.6, 0.3, -0.74), 22, 8, 0, g),
         (I_, (4.6, 18.6, -9.0), u(-0.1, 0.1, -0.99), 0, 0, 5, g),
         (B_, (1.6, 17.8, -8.0), u(-0.85, 0.0, -0.52), -24, -8, 7, g),
         (H_, (1.4, 17.6, -7.8), u(-0.88, -0.02, -0.48), -26, -10, 7, g)],
        [(A_, (6.8, 13.6, -4.0), u(0.0, -0.3, -0.95), 8, 2, 4, g),
         (I_, (4.6, 19.6, -9.6), u(0.0, 0.45, -0.89), -10, -6, 4, g),
         (B_, (4.4, 21.4, -8.6), u(0.0, 0.6, -0.8), -12, -8, 2, g),
         (H_, (4.4, 21.4, -8.4), u(0.0, 0.62, -0.78), -12, -8, 2, g)],
    ])


# poings et katar : direct, crochet, direct de l'autre main (le katar perce comme un poing)
def coups_poings(nom="poings"):
    F = FAMILLES[nom]
    g = F["gauche"][0]
    combo(nom, F, [
        [(A_, (5.2, 18.8, -3.6), None, 10, 4, 0, g),
         (I_, (4.0, 20.6, -10.2), None, -14, -8, 6, add(g, (0, -0.6, 2.0))),
         (B_, (4.0, 20.6, -10.3), None, -15, -9, 6, add(g, (0, -0.6, 2.2))),
         (H_, (4.0, 20.4, -10.0), None, -15, -9, 6, add(g, (0, -0.6, 2.0)))],
        [(A_, (8.4, 20.4, -2.6), None, 24, 8, 0, g),
         (I_, (4.6, 20.6, -8.8), None, 0, -2, 4, g),
         (B_, (1.2, 20.4, -8.0), None, -24, -10, 5, g),
         (H_, (1.0, 20.2, -7.8), None, -26, -10, 5, g)],
        [(A_, (5.6, 19.0, -3.8), None, -10, -4, 0, add(g, (0.4, 0.2, 2.4))),
         (I_, (5.2, 18.6, -4.6), None, 14, 8, 6, (-4.2, 20.6, -10.0)),
         (B_, (5.2, 18.6, -4.4), None, 15, 9, 6, (-4.2, 20.6, -10.2)),
         (H_, (5.2, 18.6, -4.6), None, 15, 9, 6, (-4.2, 20.4, -10.0))],
    ], duree=0.45)


# bâton : (8 déc. : magie, pas pour taper) on lance : la pierre pointée vers l'adversaire, le bâton levé au ciel puis
# abaissé vers lui, un grand cercle devant soi ; le bâton reste debout ou pointé, jamais à plat
def coups_baton():
    F = FAMILLES["baton"]
    combo("baton", F, [
        [(A_, (7.4, 19.6, -3.6), u(0.05, 0.98, 0.1), 8, 2, -2, None),
         (I_, (6.0, 20.6, -8.6), u(0.0, 0.5, -0.87), -6, -4, 5, None),
         (B_, (5.8, 20.6, -8.8), u(0.0, 0.48, -0.88), -8, -6, 6, None),
         (H_, (5.8, 20.4, -8.6), u(0.0, 0.5, -0.87), -8, -6, 6, None)],
        [(A_, (7.0, 27.4, -3.0), u(0.0, 1.0, 0.05), 4, 0, -5, None),
         (I_, (6.0, 22.6, -8.0), u(0.0, 0.6, -0.8), -2, 0, 6, None),
         (B_, (5.8, 21.4, -8.4), u(0.0, 0.5, -0.87), -2, 0, 7, None),
         (H_, (5.8, 21.2, -8.2), u(0.0, 0.52, -0.85), -2, 0, 7, None)],
        [(A_, (8.8, 20.4, -4.0), u(0.35, 0.92, -0.15), 20, 8, 0, None),
         (I_, (5.0, 21.0, -8.6), u(0.0, 0.8, -0.6), 0, 0, 4, None),
         (B_, (2.0, 20.6, -7.8), u(-0.35, 0.9, -0.25), -20, -8, 5, None),
         (H_, (2.0, 20.4, -7.6), u(-0.35, 0.9, -0.25), -22, -8, 5, None)],
    ])


# sceptre, baguette, éventail, orbe : on pointe, on balaie, on lève
def coups_focus(nom="focus"):
    F = FAMILLES[nom]
    axe = F["e"] is not None
    combo(nom, F, [
        [(A_, (7.4, 22.4, -3.4), u(0.2, 0.9, -0.3) if axe else None, 10, 4, -2, None),
         (I_, (4.8, 20.0, -9.6), u(0.0, 0.2, -0.98) if axe else None, -6, -4, 6, None),
         (B_, (4.6, 19.8, -9.8), u(0.0, 0.15, -0.99) if axe else None, -8, -6, 7, None),
         (H_, (4.6, 19.6, -9.6), u(0.0, 0.15, -0.99) if axe else None, -8, -6, 7, None)],
        [(A_, (9.0, 20.4, -1.4), u(0.7, 0.5, -0.5) if axe else None, 22, 8, 0, None),
         (I_, (4.6, 19.4, -9.0), u(0.0, 0.3, -0.95) if axe else None, 0, 0, 4, None),
         (B_, (1.6, 19.0, -8.0), u(-0.75, 0.3, -0.6) if axe else None, -22, -8, 5, None),
         (H_, (1.4, 18.8, -7.8), u(-0.78, 0.28, -0.56) if axe else None, -24, -10, 5, None)],
        [(A_, (6.0, 15.0, -5.2), u(0.0, 0.3, -0.95) if axe else None, 4, 0, 3, None),
         (I_, (5.2, 24.4, -7.4), u(0.0, 0.95, -0.3) if axe else None, -2, 0, -3, None),
         (B_, (5.2, 25.8, -6.2), u(0.0, 0.99, -0.1) if axe else None, -2, 0, -4, None),
         (H_, (5.2, 25.8, -6.0), u(0.0, 0.99, -0.1) if axe else None, -2, 0, -4, None)],
    ])


# livre : on le referme sur l'adversaire (coup du plat, à deux mains), deux fois, puis un revers
def coups_livre():
    F = FAMILLES["livre"]
    g = (-5.6, 15.0, -3.6)
    combo("livre", F, [
        [(A_, (4.4, 19.6, -4.6), None, 12, 4, -2, add(g, (0, 2.0, 2.0))),
         (I_, (3.2, 19.4, -9.6), None, -6, -4, 8, add(g, (0, 2.4, -2.6))),
         (B_, (3.0, 19.2, -9.8), None, -8, -6, 9, add(g, (0, 2.4, -2.8))),
         (H_, (3.0, 19.0, -9.6), None, -8, -6, 9, add(g, (0, 2.2, -2.6)))],
        [(A_, (8.6, 21.0, -1.6), None, 24, 8, 0, None),
         (I_, (4.4, 19.4, -9.0), None, 0, 0, 5, None),
         (B_, (1.4, 18.8, -8.0), None, -24, -8, 6, None),
         (H_, (1.2, 18.6, -7.8), None, -26, -10, 6, None)],
        [(A_, (4.4, 19.6, -4.6), None, 12, 4, -2, add(g, (0, 2.0, 2.0))),
         (I_, (3.2, 19.4, -9.6), None, -6, -4, 8, add(g, (0, 2.4, -2.6))),
         (B_, (3.0, 19.2, -9.8), None, -8, -6, 9, add(g, (0, 2.4, -2.8))),
         (H_, (3.0, 19.0, -9.6), None, -8, -6, 9, add(g, (0, 2.2, -2.6)))],
    ])


# arc, arbalète, fronde : un coup de l'arme elle-même (on repousse), pas de vraie lame
def coups_distance(nom):
    F = FAMILLES[nom]
    axe = F["e"] is not None
    g = F["gauche"][0] if F["gauche"] else None
    POUSSE = [(A_, (7.4, 18.6, -2.0), u(0.2, 0.9, -0.3) if axe else None, 16, 6, -2, g),
              (I_, (4.6, 19.0, -9.6), u(0.0, 0.6, -0.8) if axe else None, -8, -6, 7, add(g, (0.4, 1.0, -0.8)) if g else None),
              (B_, (4.4, 19.0, -9.8), u(0.0, 0.6, -0.8) if axe else None, -10, -8, 8, add(g, (0.4, 1.0, -0.9)) if g else None),
              (H_, (4.4, 18.8, -9.6), u(0.0, 0.6, -0.8) if axe else None, -10, -8, 8, add(g, (0.4, 1.0, -0.8)) if g else None)]
    REVERS = [(A_, (9.0, 20.0, -0.6), u(0.6, 0.6, -0.5) if axe else None, 24, 8, 0, g),
              (I_, (4.6, 19.0, -9.0), u(0.0, 0.5, -0.86) if axe else None, 0, 0, 4, g),
              (B_, (1.6, 18.4, -8.0), u(-0.7, 0.4, -0.6) if axe else None, -24, -8, 5, g),
              (H_, (1.4, 18.2, -7.8), u(-0.72, 0.4, -0.56) if axe else None, -26, -10, 5, g)]
    combo(nom, F, [POUSSE, REVERS, POUSSE])


# ------------------------------------------------------------------ viser à l'arc, à l'arbalète (1.23.2)
#
# Refaits avec la tenue des armes de la forge (8 déc., Antoine : « l'arc, une catastrophe : mal tenu, dans le corps, il vise
# mal ; je veux voir l'arc devant moi, bien fait, qui tire vraiment la corde » ; l'arbalète chargée passait à gauche, dans
# la tête). Avant, ces gestes posaient la main sans l'axe de l'arme : le poignet restait celui de la marche.
#
# Arc : le corps se met de profil (racine tournée de 55°, l'épaule de l'arc vers la cible ; la tête regarde toujours
# devant), le bras de l'arc tendu vers la cible, l'arc debout, la corde vers soi ; la main gauche prend la corde à l'arc et
# la tire jusque sous la joue droite, sur la ligne de la flèche.

def _vers_buste(lacet, v):
    return mv(tr(mat((0, lacet, 0))), v)


LACET_ARC = -55.0
CIBLE_ARC = _vers_buste(LACET_ARC, (0.0, 0.0, -1.0))
# la main de corde devant le menton (côté gauche du visage tourné vers la cible), l'arc 7 px plus loin sur la ligne de visée :
# les deux bras (10 px) y arrivent
JOUE = add((0.0, 23.4, 0.0), mv(mat((0, -LACET_ARC, 0)), (-2.0, 0.0, -4.6)))
ARC_TENDU = a_portee(add(JOUE, mul(CIBLE_ARC, 7.0)), "droit")
CORDE_TIREE = a_portee(JOUE, "gauche")
AXE_ARC = unite(_vers_buste(LACET_ARC, (0.1, 1.0, 0.0)))
REPOS_ARC = FAMILLES["arc"]["repos"]


def _arc(leve, tire, lacher=0.0, souffle=0.0):
    lacet = LACET_ARC * leve
    cible = _vers_buste(lacet, (0.0, 0.0, -1.0))
    main = mix(REPOS_ARC[0], ARC_TENDU, leve)
    axe = unite(mix(REPOS_ARC[1], AXE_ARC, leve))
    a_l_arc = mix(JOUE, main, 0.4)
    corde = mix(a_l_arc, CORDE_TIREE, tire)
    corde = add(corde, mul(cible, -2.6 * lacher))
    if leve < 1:
        corde = mix(G_PRETE[0], corde, entre(leve, 0.3, 1.0))
    corde = add(corde, (0, 0.1 * souffle, 0))
    return {"racine_rot": (0, lacet, 0), "bas": (0, 0, 0), "haut": (0, 0, 0), "tete": (0, 0, 0), "e_droit": -5,
            "droit": (add(main, (0, 0.12 * souffle, 0)), axe, (0.6, -1, 0.2)),
            "gauche": (corde, mix((-0.6, -1, 0.3), (-0.4, 0.3, 1.0), leve)),
            "roulis": (CORDE_ARC, mul(cible, -1.0))}


def _deux(nom, T, boucle, f):
    global A
    A[:] = [a for a in A if a["name"] not in (nom, nom + "_gauche")]
    pistes = poser(f, T, boucle)
    animation(nom, T, boucle, pistes)
    animation(nom + "_gauche", T, boucle, miroir(pistes))


def gestes_tir():
    _deux("viser_arc", 1.0, "hold", lambda t: _arc(entre(t, 0.0, 0.22), entre(t, 0.18, 1.0)))
    T = 3.0
    _deux("viser_arc_tenu", T, "loop", lambda t: _arc(1.0, 1.0, souffle=math.sin(PHI(t, T))))
    _deux("tir_arc", 0.5, "once", lambda t: _arc(1.0 - entre(t, 0.2, 0.5), 1.0 - entre(t, 0.0, 0.08), lacher=entre(t, 0.0, 0.1)))

    # arbalète, tenue comme un pistolet, À DROITE (jamais par-dessus la tête) :
    F = FAMILLES["arbalete"]
    rep, gr = F["repos"], F["gauche"][0]
    # charger : pointée vers le sol devant soi, penché dessus ; la main gauche remonte la corde (va-et-vient de la manivelle)
    def charge(t):
        u_ = entre(t, 0.0, 0.25)
        k = PHI(t, 0.42)
        main = mix(rep[0], (4.0, 14.6, -6.6), u_)
        axe = unite(mix(rep[1], (0.05, -0.55, -0.83), u_))
        g = mix(gr, add((0.6, 16.4, -5.0), (0.0, 0.9 * math.sin(k), 0.7 * math.cos(k))), u_)
        return {"bas": (12 * u_, 0, 0), "haut": (0, 0, 0), "tete": (6 * u_, 0, 0), "e_droit": -90,
                "droit": (main, axe, (0.8, -0.9, 0.5)), "gauche": (g, (-0.8, -1, 0.3)), "roulis": (DESSUS_ARBALETE, (0, 0.4, 1))}
    _deux("charger_arbalete", 1.25, "hold", charge)
    # en joue : le bras droit tendu devant l'épaule droite, l'arbalète pointée devant, le dessus en haut ; la main gauche
    # soutient l'avant-bras droit
    T = 3.0
    enjoue = a_portee((5.0, 21.2, -9.6), "droit")
    def vise(t):
        sf = math.sin(PHI(t, T))
        return {"racine_rot": (0, -10, 0), "bas": (0, 0, 0), "haut": (0, 0, 0), "tete": (0, 0, 0), "e_droit": -90,
                "droit": (add(enjoue, (0, 0.12 * sf, 0)), unite(_vers_buste(-10, (0.0, 0.03, -1.0))), (0.6, -1, 0.2)),
                "gauche": (add((0.8, 19.4, -6.8), (0, 0.12 * sf, 0)), (-0.8, -0.6, 0.3)),
                "roulis": (DESSUS_ARBALETE, (0, 1, 0))}
    _deux("viser_arbalete", T, "loop", vise)


# ------------------------------------------------------------------ génération

COUPS = {"epee": coups_epee, "rapiere": coups_rapiere, "espadon": coups_espadon, "katana": coups_katana,
         "lance": coups_lance, "hast": coups_hast, "hache": coups_hache, "grandehache": lambda: coups_espadon("grandehache"),
         "masse": coups_masse, "maillet": coups_maillet, "fleau": coups_fleau, "dague": coups_dague,
         "katar": lambda: coups_poings("katar"), "poings": coups_poings, "baton": coups_baton, "focus": coups_focus,
         "orbe": lambda: coups_focus("orbe"), "livre": coups_livre, "arc": lambda: coups_distance("arc"),
         "arbalete": lambda: coups_distance("arbalete"), "fronde": lambda: coups_distance("fronde")}

# (8 déc., 3e retour) gardes, coups et dégainage refaits d'après Epic Fight et Better Combat : corps_armes.py
import runpy as _runpy
SPECIAUX = {}      # (mouvement, famille) → fonction qui écrit l'animation à la place de variante()
_CA = _runpy.run_path(__import__("os").path.join(__import__("os").path.dirname(__import__("os").path.abspath(__file__)), "corps_armes.py"),
                init_globals=globals())

avant = len(A)
import os as _os
_SEULES = set(filter(None, _os.environ.get("ARMES_SEULES", "").split(",")))
for nom, F in FAMILLES.items():
    if _SEULES and nom not in _SEULES:
        continue
    for mv_ in MOUVEMENTS:
        if (mv_, nom) in SPECIAUX:
            SPECIAUX[(mv_, nom)]()
        else:
            variante(mv_, nom, F)
    mort(nom, F)
    COUPS[nom]()
    if F["ecu"]:
        for mv_ in MOUVEMENTS:
            variante(mv_, nom + "_ecu", F, ecu=True)
if not _SEULES or "arc" in _SEULES or "arbalete" in _SEULES:
    gestes_tir()
# (8 déc.) dégainer (de la hanche ou du dos) et rengainer
_CA["_degainer_tous"]()
# l'écu seul (main droite vide) : la main droite pend, l'écu devant
FAMILLES["ecu"] = dict(FAMILLES["poings"], e=None, gauche=None, penche=(2, 0, 0), flechi=4,
                       repos=((6.8, 12.8, -1.6), None), marche=((7.0, 13.0, -1.4), None), course=((7.2, 13.6, 0.6), None),
                       air=((8.4, 15.8, -2.0), None))
for mv_ in MOUVEMENTS:
    variante(mv_, "ecu", FAMILLES["ecu"], ecu=True)
# (1.23.2) l'écu dans la MAIN DROITE (Antoine, 8 déc. : « l'écu en main principale, trop bien ; mais l'autre bras ne doit
# pas être tendu, c'est juste un bouclier ») : la main gauche vide balance comme sans arme (Pantins.prises : « ecud »)
FAMILLES["ecud"] = dict(FAMILLES["ecu"], gauche=None)
for mv_ in MOUVEMENTS:
    variante(mv_, "ecud", FAMILLES["ecud"])
# mort sans arme (mains vides) : celle qui tombe en avant
mort("vide", dict(FAMILLES["poings"], e=None, mort="avant", repos=((6.6, 12.6, -1.2), None)))
A[-1]["name"] = "mort"      # « mort_vide » → « mort » : celle de tout le monde

resume = {}
for a, n in zip(ALERTES, PAR_ANIM):
    k = (n, a.split(" (")[0].split(" (")[0].rsplit(" ", 0)[0][:22])
    resume[k] = resume.get(k, 0) + 1
print("armes :", len(A) - avant, "animations ;", len(ALERTES), "alertes")
for (n, a), c in sorted(resume.items()):
    print("   %-28s %-24s %d" % (n, a, c))
if _os.environ.get("ARMES_DETAIL"):
    for a, n in zip(ALERTES, PAR_ANIM):
        if n in _os.environ["ARMES_DETAIL"].split(","):
            print("     ", n, a)

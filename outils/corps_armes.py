# (8 déc., 3e retour d'Antoine : « regarde la position de base, pourquoi on est comme ça ? vérifie comment font les mods,
# le coup de base bien droit, une vraie animation de dégainage, des physiques parfaites, une logique derrière »)
#
# Lancé par mouvements_armes.py (runpy, avec ses fonctions) AVANT la génération : remplace, pour les armes de corps à corps,
# la pose de repos, les tenues de marche et de course, et les coups ; ajoute le dégainage et le rengainage.
#
# Mesuré sur Epic Fight (animations du joueur, 1.20.1 : idle, hold_longsword, walk_longsword, run_longsword,
# hold_greatsword, hold_spear, hold_tachi, sword_auto1..4, longsword_auto1..3, greatsword_auto1..2, axe_auto1..2,
# dagger_auto1..3, spear_twohand_auto1..2, uchigatana_auto1..3) et Better Combat (attaques et poses à deux mains), en
# pixels du joueur. Ce qu'on en retient, et qu'on refait ici avec nos propres clés :
#   - AU REPOS, l'arme n'est PAS tenue en garde devant le ventre : le bras pend presque tendu, un peu écarté, l'arme
#     tenue basse, la pointe vers l'avant et le bas (15 à 20°) ; le corps est tourné de 25 à 40° (l'épaule droite en
#     arrière), les pieds écartés, l'un devant l'autre, les genoux souples ; l'autre bras pend, détendu. Les armes lourdes
#     à deux mains reposent SUR L'ÉPAULE (hold_greatsword) ; la lance est tenue basse le long du corps.
#   - EN MARCHANT, la même tenue, le corps un peu moins tourné ; EN COURANT, le buste penché, l'arme basse et en dehors.
#   - UN COUP : l'armé (le poids sur le pied arrière, le corps tourné, l'arme haute derrière l'épaule), puis UN PAS en
#     avant (le bassin avance de 6 à 16 px, il descend de 1 à 3 px : les genoux plient), les hanches partent d'abord, les
#     épaules suivent, le bras se déplie, l'arme passe en dernier ; elle finit basse, le corps tourné dans le sens du coup
#     (50 à 70°) ; on tient la fin, puis on revient en garde.
#   - Les pieds restent PLANTÉS : ils ne glissent pas, seul le pied qui fait le pas bouge.
#
# Repère : celui de mouvements-pantin.py (x à droite, y en haut, il regarde vers -z), mais ici tout est donné DANS LE
# MONDE (le repère du joueur immobile) : l'arme qui va droit devant va vers -z, même quand le corps tourne. On convertit
# ensuite pour poser() (racine, buste).

import math as _m

# ------------------------------------------------------------------ jambes : pieds plantés (cinématique inverse)

HANCHE = {"droite": (2.0, 12.0, 0.0), "gauche": (-2.0, 12.0, 0.0)}


def jambe_ik(cote, pied_r, genou_vers):
    """Clés (haut, bas) de la jambe pour que le bas du tibia soit en pied_r (repère de la racine), le genou tourné vers
    genou_vers (direction, repère de la racine). Les jambes sont filles de la racine."""
    h = HANCHE[cote]
    v = sub(pied_r, h)
    d = max(0.6, min(CUISSE + TIBIA - 0.03, norme(v)))
    u_ = unite(v)
    cosa = (CUISSE ** 2 + d * d - TIBIA ** 2) / (2 * CUISSE * d)
    sina = _m.sqrt(max(0.0, 1 - cosa * cosa))
    w = sub(genou_vers, mul(u_, dot(genou_vers, u_)))
    w = unite(w) if norme(w) > 1e-6 else (0.0, 0.0, -1.0)
    a = unite(add(mul(u_, cosa), mul(w, sina)))                       # hanche → genou
    genou = add(h, mul(a, CUISSE))
    cible = add(h, mul(u_, d))
    f0 = unite(sub(cible, genou))                                    # genou → pied
    f = sub(f0, mul(a, dot(f0, a)))
    f = unite(f) if norme(f) > 1e-4 else mul(w, -1.0)               # le tibia part vers l'arrière du genou
    ey, ez = mul(a, -1.0), f
    ex = croix(ey, ez)
    M = [[ex[i], ey[i], ez[i]] for i in range(3)]
    pli = _m.degrees(_m.acos(max(-1.0, min(1.0, dot(a, f0)))))
    return euler(M), (pli, 0.0, 0.0)


def ry_monde(lacet):
    """Rotation de la racine pour un lacet (+ : l'épaule droite part en arrière, comme dans coup())."""
    return mat((0.0, lacet, 0.0))


# ------------------------------------------------------------------ une pose du corps entier, dans le monde

def pose_vers_poser(P):
    """
    P (monde) → dict de poser(). Clés de P :
      O : décalage du bassin (x, y, z) ; L : lacet de la racine ; B, H : rotations de corps_bas et corps_haut ;
      PD, PG : pieds (x, z, lacet du pied, levé) ; MD, AD, CD : main droite, axe de l'arme, coude (direction) ;
      MG, CG : main gauche et coude (None : le bras gauche n'est pas posé) ; ED : inclinaison du réglage en main ;
      R : roulis (côté de l'arme dans le poing, direction voulue DANS LE MONDE, poids) ; T : tête (en plus du regard).
    """
    R_ = ry_monde(P["L"])
    O = P["O"]
    x = {"racine_rot": (0.0, P["L"], 0.0), "racine_pos": (-O[0], O[1], O[2]),
         "bas": P.get("B", (0, 0, 0)), "haut": P.get("H", (0, 0, 0)), "tete": P.get("T", (0, 0, 0))}

    def vers_racine(p):
        return mv(tr(R_), sub(p, O))

    def dir_racine(v):
        return mv(tr(R_), v)

    rb, rh = mat(x["bas"]), mat(x["haut"])
    tronc_ = mm(rb, rh)

    def vers_buste(q):
        return add(BUSTE, mv(tr(rh), sub(mv(tr(rb), sub(q, BASSIN)), sub(BUSTE, BASSIN))))

    def dir_buste(v):
        return mv(tr(tronc_), dir_racine(v))

    # jambes
    if P.get("PD") is not None:
        j = {}
        for cote, cle in (("droite", "PD"), ("gauche", "PG")):
            px_, pz_, lac_, leve = P[cle]
            pied_r = vers_racine((px_, leve, pz_))
            a_ = _m.radians(lac_)
            avant = dir_racine((_m.sin(a_), 0.0, -_m.cos(a_)))
            # le genou suit la pointe du pied, un peu en dehors
            dehors = (1.0, 0.0, 0.0) if cote == "droite" else (-1.0, 0.0, 0.0)
            hj, bj = jambe_ik(cote, pied_r, unite(add(avant, mul(dir_racine(dehors), 0.25))))
            j["jambe_%s_haut" % cote] = hj
            j["jambe_%s_bas" % cote] = bj
        x["jambes"] = j
    md = vers_buste(vers_racine(P["MD"]))
    ad = None if P.get("AD") is None else unite(dir_buste(P["AD"]))
    cd = dir_buste(P.get("CD", (0.6, -0.6, 0.5)))
    x["droit"] = (md, ad, cd)
    x["e_droit"] = P.get("ED", -5)
    if P.get("MG") is not None:
        x["gauche"] = (vers_buste(vers_racine(P["MG"])), dir_buste(P.get("CG", (-0.8, -0.9, 0.4))))
    if P.get("R") is not None and ad is not None:
        cote_, vers_, poids_ = P["R"]
        x["roulis"] = (cote_, unite(dir_buste(vers_)), poids_)
    return x


# ------------------------------------------------------------------ interpolation des poses clés

def _lisse(points, t):
    """Entre deux clés, une courbe douce qui s'arrête sur chaque clé (pieds, bassin : ils se posent, ne glissent pas)."""
    if t <= points[0][0]:
        return points[0][1]
    if t >= points[-1][0]:
        return points[-1][1]
    for (t0, v0), (t1, v1) in zip(points, points[1:]):
        if t <= t1:
            u_ = doux((t - t0) / (t1 - t0)) if t1 > t0 else 1.0
            return tuple(a + (b - a) * u_ for a, b in zip(v0, v1)) if isinstance(v0, tuple) else v0 + (v1 - v0) * u_
    return points[-1][1]


DOUX_CANAUX = ("PD", "PG", "O")      # posés (doux) ; les autres en arc (Catmull-Rom)


def interpoler(cles, s):
    """cles : [(s, P)] ; P complets (mêmes clés). Renvoie la pose à s (0..1)."""
    P0 = cles[0][1]
    res = {}
    for k, v in P0.items():
        if k in ("R", "deux", "libre"):
            res[k] = v
            continue
        if v is None or isinstance(v, (str, bool)) or k == "ED":
            res[k] = v
            continue
        pts = [(c[0], c[1][k]) for c in cles]
        if any(p[1] is None for p in pts):
            res[k] = v
            continue
        res[k] = _lisse(pts, s) if k in DOUX_CANAUX else courbe(pts, s)
    for k in ("AD", "CD", "CG"):
        if res.get(k) is not None:
            res[k] = unite(res[k])
    return res


# ------------------------------------------------------------------ gardes (repos) : comme les mods

def tourne(lacet, p):
    """Point (ou direction) du repère du bassin tourné → monde."""
    return mv(ry_monde(lacet), p)


def pieds_garde(lacet, ecart=2.6, devant=2.2, ouvre=20.0, baisse=0.0):
    """Pieds d'une garde : le pied gauche devant, le droit derrière (le corps tourné de `lacet`) ; repère du bassin
    tourné, puis monde. Le pied arrière s'ouvre vers l'extérieur."""
    pd = tourne(lacet, (ecart, 0.0, devant * 0.5))
    pg = tourne(lacet, (-ecart, 0.0, -devant * 0.5))
    return (pd[0], pd[2], -lacet + ouvre, 0.0), (pg[0], pg[2], -lacet * 0.6, 0.0)


# Une garde : lacet du corps, bassin (baisse), penché, main droite (repère du bassin TOURNÉ), axe de l'arme (MONDE),
# main gauche (repère du bassin tourné, ou None), écart et décalage des pieds.
GARDES = {}


def garde(nom, lacet, main, axe, gauche=None, baisse=0.5, penche=2.0, ecart=2.6, devant=2.4, coude=(0.5, -0.5, 0.6),
          coude_g=(-0.6, -0.8, 0.3), sur_epaule=False):
    GARDES[nom] = dict(lacet=lacet, main=main, axe=axe, gauche=gauche, baisse=baisse, penche=penche, ecart=ecart,
                       devant=devant, coude=coude, coude_g=coude_g, sur_epaule=sur_epaule)


# épée, rapière, dague, hache, masse, fléau, katana : tenues basses d'une main (hold_longsword, hold_tachi, idle)
garde("epee", 24, (7.6, 13.0, -1.6), (0.18, -0.34, -0.92), gauche=(-6.9, 12.8, 0.3))
garde("rapiere", 20, (7.4, 13.6, -2.6), (0.1, -0.22, -0.97), gauche=(-6.8, 13.2, 0.6))
garde("dague", 18, (7.0, 13.2, -2.2), (0.15, -0.3, -0.94), gauche=(-6.6, 13.4, -0.6), baisse=0.8)
garde("hache", 22, (7.6, 13.0, -0.8), (0.2, 0.55, -0.81), gauche=(-6.9, 12.8, 0.3))     # la tête levée devant, manche bas
garde("masse", 22, (7.6, 13.0, -0.8), (0.18, 0.5, -0.85), gauche=(-6.9, 12.8, 0.3))
garde("fleau", 22, (7.4, 13.4, -1.8), (0.12, 0.25, -0.96), gauche=(-6.9, 12.8, 0.3))
garde("katana", 26, (7.4, 13.4, -2.0), (0.32, -0.3, -0.9), gauche=(-6.8, 12.8, 0.4))
# armes lourdes à deux mains : SUR L'ÉPAULE droite (hold_greatsword), le corps de trois quarts ; la main gauche sur le
# pommeau devant la poitrine
garde("espadon", 34, (3.4, 18.6, -5.4), (0.22, 0.55, 0.8), gauche=None, baisse=0.8, penche=2.0, ecart=3.2, devant=2.8,
      coude=(0.9, -0.6, 0.3), sur_epaule=True)
garde("grandehache", 34, (3.4, 18.6, -5.4), (0.22, 0.55, 0.8), gauche=None, baisse=0.9, ecart=3.2, devant=2.8,
      coude=(0.9, -0.6, 0.3), sur_epaule=True)
garde("maillet", 34, (3.4, 18.6, -5.4), (0.22, 0.55, 0.8), gauche=None, baisse=1.0, ecart=3.4, devant=2.8,
      coude=(0.9, -0.6, 0.3), sur_epaule=True)
# lance : tenue basse le long du corps d'une main, la pointe haute devant (hold_spear) ; la hampe passe devant la cuisse
garde("lance", 22, (7.4, 15.4, -3.0), (0.12, 0.78, -0.6), gauche=(-6.9, 12.8, 0.3), coude=(0.6, -0.6, 0.5))
# armes d'hast : DEBOUT à côté de soi, la hampe presque verticale, le fer en haut (le hallebardier au repos)
garde("hast", 14, (7.4, 17.4, -3.6), (0.05, 0.99, -0.1), gauche=(-6.9, 12.8, 0.3), coude=(0.6, -0.6, 0.5))


def pose_garde(f, s=0.0):
    """La garde de la famille f en pose monde (s : temps du souffle, 0..1 sur 4 s)."""
    G = GARDES[f]
    lac = G["lacet"]
    souffle = 0.15 * _m.sin(2 * _m.pi * s)
    pd, pg = pieds_garde(lac, G["ecart"], G["devant"])
    P = {"O": (0.0, -G["baisse"] + souffle * 0.3, 0.0), "L": lac, "B": (G["penche"], 0, 0), "H": (0.6 * souffle, 0, 0),
         "PD": pd, "PG": pg,
         "MD": add(tourne(lac, G["main"]), (0, -G["baisse"] + souffle, 0)), "AD": G["axe"], "CD": tourne(lac, G["coude"]),
         "MG": None if G["gauche"] is None else add(tourne(lac, G["gauche"]), (0, -G["baisse"] + 0.6 * souffle, 0)),
         "CG": tourne(lac, G["coude_g"]), "ED": FAMILLES[f]["e"] if FAMILLES[f]["e"] is not None else -5, "T": (0, 0, 0)}
    if FAMILLES[f]["deux"] is not None and G["gauche"] is None:
        # deux mains : la gauche sur la poignée (côté pommeau)
        P["MG"] = add(P["MD"], mul(unite(P["AD"]), FAMILLES[f]["deux"]))
        P["CG"] = tourne(lac, (-1.0, -0.5, 0.1))
        P["deux"] = FAMILLES[f]["deux"]
    if G["sur_epaule"]:
        P["libre"] = True
    return P


def poser_monde(nom, T, boucle, cles_ou_f, base=None, roulis=None, garde_f=None):
    """Écrit l'animation `nom` : cles_ou_f = [(s, P)] (poses clés) ou f(s) → P."""
    if callable(cles_ou_f):
        fP = cles_ou_f
    else:
        fP = lambda s: interpoler(cles_ou_f, s)
    F = FAMILLES.get(garde_f) if garde_f else None

    def f(t):
        P = fP(t / T if T > 0 else 0.0)
        if roulis is not None:
            r_ = roulis(t / T) if callable(roulis) else roulis
            if r_ is not None:
                P = dict(P, R=r_)
        x = pose_vers_poser(P)
        # une main qui entrerait dans le tronc en est sortie par la face la plus proche (devant, derrière ou le côté)
        for c_ in ("droit", "gauche"):
            if c_ in x and x[c_][0] is not None and dans_tronc(x[c_][0]):
                q = x[c_][0]
                choix = [(4.8 - abs(q[0]), (4.8 if q[0] >= 0 else -4.8, q[1], q[2])),
                         (q[2] + 2.8, (q[0], q[1], -2.8)), (2.8 - q[2], (q[0], q[1], 2.8))]
                x[c_] = (min(choix)[1],) + tuple(x[c_][1:])
        if P.get("deux") is not None and x["droit"][1] is not None:
            # deux mains sur l'arme : si la gauche n'arrive pas à la poignée, les deux glissent ensemble (buste)
            main, gauche = deux_mains_sur(x["droit"][0], x["droit"][1], P["deux"])
            x["droit"] = (main, x["droit"][1], x["droit"][2])
            x["gauche"] = (gauche, x.get("gauche", (None, (-1.0, -0.5, 0.1)))[1])
        # l'arme ne traverse pas le corps ni le sol (sécurité ; les poses sont faites pour ne pas en avoir besoin)
        if F is not None and x["droit"][1] is not None and F["long"] is not None and not P.get("libre"):
            main, axe, coude_ = x["droit"]
            axe2 = degage(main, axe, F["long"], x["bas"], x["haut"])
            axe2 = hors_du_sol(main, axe2, F["long"], x["bas"], x["haut"], sol=-0.3, racine_y=x["racine_pos"][1])
            x["droit"] = (main, axe2, coude_)
        return x

    pistes = poser(f, T, boucle, base=base)
    return animation(nom, T, boucle, pistes)


# ------------------------------------------------------------------ repos des familles qui ont une garde

def _repos(f):
    T, boucle, _ = BASE["repos"]

    def fP(s):
        return pose_garde(f, (s * T) / 4.0)
    return poser_monde("repos_" + f, T, "loop", fP, base="repos", garde_f=f,
                       roulis=(FAMILLES[f]["roulis"][0], (0.0, -1.0, 0.0), 0.6) if FAMILLES[f]["roulis"] else None)


for _f in GARDES:
    SPECIAUX[("repos", _f)] = (lambda f=_f: _repos(f))


# ------------------------------------------------------------------ marche, course, saut : la même tenue basse
# (repère du buste ; walk_longsword : le bras pend, la main un peu derrière la hanche, la lame vers l'avant et le bas ;
# run_longsword : l'arme basse, en dehors, le buste penché)

def _tenues(f, marche, course, air=None, pivot=14, gauche=None, deux_mvt=None):
    F = FAMILLES[f]
    F["marche"] = (marche[0], u(*marche[1]))
    F["course"] = (course[0], u(*course[1]))
    F["air"] = (air[0], u(*air[1])) if air else (add(marche[0], (0.0, 1.2, -0.6)), u(*marche[1]))
    G = GARDES[f]
    F["repos"] = (G["main"], unite(mv(tr(ry_monde(G["lacet"])), G["axe"])))      # accroupi : repère du buste
    F["pivot"] = pivot
    F["gauche"] = gauche
    F["penche"] = (2, 0, 0)
    F["flechi"] = 0
    F["tourne"] = 0
    if deux_mvt is not None:
        F["deux_mvt"] = deux_mvt


_tenues("epee", ((8.0, 13.6, 0.8), (0.05, -0.25, -0.97)), ((8.6, 13.4, 0.6), (0.42, -0.32, -0.85)))
_tenues("rapiere", ((7.8, 14.0, 0.2), (0.04, -0.18, -0.98)), ((8.6, 13.6, 0.4), (0.38, -0.25, -0.89)))
_tenues("dague", ((7.6, 13.6, -0.6), (0.12, -0.28, -0.95)), ((8.4, 13.6, 0.4), (0.4, -0.3, -0.87)))
_tenues("hache", ((8.0, 13.4, 0.0), (0.18, 0.5, -0.85)), ((8.6, 13.4, 0.6), (0.35, 0.3, -0.89)))
_tenues("masse", ((8.0, 13.4, 0.0), (0.16, 0.48, -0.86)), ((8.6, 13.4, 0.6), (0.33, 0.3, -0.89)))
_tenues("fleau", ((7.8, 13.8, -0.8), (0.1, 0.22, -0.97)), ((8.4, 13.6, 0.2), (0.3, 0.1, -0.95)))
_tenues("katana", ((7.8, 13.8, 0.2), (0.3, -0.25, -0.92)), ((8.6, 13.4, 0.6), (0.5, -0.32, -0.8)), deux_mvt=False, pivot=16)
_tenues("lance", ((7.8, 15.4, -2.4), (0.1, 0.78, -0.6)), ((8.2, 14.4, -1.2), (0.14, 0.55, -0.82)), deux_mvt=False, pivot=14)
_tenues("hast", ((7.4, 17.2, -3.2), (0.05, 0.98, -0.18)), ((7.6, 16.4, -3.0), (0.08, 0.9, -0.42)), deux_mvt=False, pivot=8)
for _f in ("espadon", "grandehache", "maillet"):
    # sur l'épaule en marchant et en courant aussi (walk_greatsword, run_greatsword)
    _tenues(_f, ((3.4, 18.6, -5.4), (0.22, 0.55, 0.8)), ((3.8, 18.4, -5.0), (0.24, 0.5, 0.83)),
            air=((3.4, 19.4, -5.4), (0.22, 0.6, 0.77)), pivot=18)
    FAMILLES[_f]["coude"] = (0.9, -0.6, 0.3)
    FAMILLES[_f]["sur_epaule"] = True


# ------------------------------------------------------------------ coups : armé, un pas, le coup, la fin tenue, le retour
#
# Un coup se décrit par trois poses (armé, impact, fin), chacune :
#   L : lacet du corps (+ : l'épaule droite en arrière) ; M : main droite et A : axe de l'arme, DANS LE MONDE (relatifs au
#   bassin qui avance : ils suivent le pas) ; C : coude droit ; G : main gauche (repère du corps tourné) ou None ;
#   B : buste penché (+ : en avant) ; T : tête.
# Le pas : le pied gauche (devant) avance de `pas` px entre l'armé et l'impact, le bassin avance de `avance` et descend de
# `baisse` (genoux pliés) ; au retour, le pied revient. Le poids part d'abord en arrière à l'armé (recul du bassin).

COUPS_DEF = {}
RYTHME_CORPS = {"leger": (0.24, 0.44, 0.58, 0.78), "moyen": (0.28, 0.46, 0.57, 0.76), "lourd": (0.32, 0.47, 0.57, 0.76)}       # (famille, k) → définition (pour les variantes « _haut » et le contrôle)


def ph(L, M, A, C=(0.6, -0.6, 0.4), G=None, B=4.0, T=(0, 0, 0), corps=False):
    """corps=True : la main M est donnée dans le repère du corps tourné (armes d'hast : la main reste à la hanche)."""
    return dict(L=L, M=M, A=A, C=C, G=G, B=B, T=T, corps=corps)


def _pose_phase(f, phs, O, pieds, ecu, haut_seul=False):
    """Pose monde d'une phase du coup (bassin en O, pieds donnés)."""
    F = FAMILLES[f]
    L = phs["L"]
    Lr = 0.0 if haut_seul else L
    Ob = (0.0, 0.0, 0.0) if haut_seul else O
    M = add(tourne(L, phs["M"]) if phs.get("corps") else phs["M"], Ob)
    P = {"O": Ob, "L": Lr, "B": (phs["B"], max(-18.0, min(18.0, L)) if haut_seul else 0.0, 0.0), "H": (0, 0, 0),
         "PD": None if haut_seul else pieds[0], "PG": None if haut_seul else pieds[1],
         "MD": M, "AD": phs["A"], "CD": phs["C"], "T": phs["T"],
         "ED": F["e"] if F["e"] is not None else -5}
    if F["deux"] is not None and not ecu:
        P["MG"] = add(M, mul(unite(phs["A"]), F["deux"]))
        P["CG"] = (-1.0, -0.5, 0.1)
        P["deux"] = F["deux"]
    elif ecu:
        P["MG"] = add(tourne(L, ECU_GAUCHE[0]), Ob)
        P["CG"] = tourne(L, ECU_GAUCHE[1])
    else:
        g = phs["G"] if phs["G"] is not None else (-6.8, 13.4, 0.2)
        P["MG"] = add(tourne(L, g), Ob)
        P["CG"] = tourne(L, (-0.7, -0.8, 0.4))
    return P


def milieu_axe(a, b, main, O=(0.0, 0.0, 0.0)):
    """Direction de l'arme à mi-chemin entre a et b : la moyenne, ou, si elles sont presque opposées, la direction qui
    passe par le dehors du corps (de la poitrine vers la main : par-dessus la tête quand la main est haute, par la droite
    quand elle est à droite)."""
    a, b = unite(a), unite(b)
    m = add(a, b)
    dehors = unite(add(sub(main, add(O, (0.0, 19.0, 0.0))), (0.0, 2.0, 0.0)))
    if norme(m) > 0.9:
        return unite(m)
    # perpendiculaire à (b - a) la plus proche du dehors
    d = unite(sub(b, a))
    p = sub(dehors, mul(d, dot(dehors, d)))
    p = unite(p) if norme(p) > 1e-3 else (0.0, 1.0, 0.0)
    return unite(add(mul(m, 0.5), p))


def coup_corps(f, k, arme, impact, fin, pas=5.0, avance=4.0, baisse=1.5, recul=0.8, ecu=False, haut_seul=False,
               duree=None, rythme=None, nom=None):
    """Écrit coup_<f>[_ecu]_<k>[_haut] : garde → armé → impact → fin → tenue → garde."""
    F = FAMILLES[f]
    T = duree or DUREES[F["poids"]]
    # (armé, porte, fin du coup, fin tenue) : l'impact au même instant qu'avant (les dégâts tombent avec la lame), mais
    # l'armé fini un peu plus tôt : la lame a 2 tics pour passer de derrière la tête à devant (au lieu d'un et demi)
    ra, ri, rb, rh = rythme or RYTHME_CORPS[F["poids"]]
    G0 = pose_garde(f, 0.0)
    if ecu:
        G0 = dict(G0, MG=add(tourne(G0["L"], ECU_GAUCHE[0]), G0["O"]), CG=tourne(G0["L"], ECU_GAUCHE[1]))
    if haut_seul:
        G0 = dict(G0, O=(0.0, 0.0, 0.0), L=0.0, B=(G0["B"][0], max(-18.0, min(18.0, G0["L"])), 0.0), PD=None, PG=None)
    pd0, pg0 = GARDES[f] and pieds_garde(GARDES[f]["lacet"], GARDES[f]["ecart"], GARDES[f]["devant"])
    # le pas : le pied gauche avance, le droit pivote sur place (il suit le corps)
    def pieds(Lc, av):
        pd = (pd0[0], pd0[1], -Lc + 20.0, 0.0)
        pg = (pg0[0], pg0[1] - av, -0.6 * Lc, 0.0)
        return pd, pg
    O_arme = (0.0, -0.3, recul)
    O_imp = (0.0, -baisse, -avance)
    O_fin = (0.0, -baisse * 1.15, -avance * 1.1)
    Pa = _pose_phase(f, arme, O_arme, pieds(arme["L"], 0.0), ecu, haut_seul)
    Pi = _pose_phase(f, impact, O_imp, pieds(impact["L"], pas), ecu, haut_seul)
    Pf = _pose_phase(f, fin, O_fin, pieds(fin["L"], pas), ecu, haut_seul)
    Ph = dict(Pf)
    # pied levé pendant le pas (à mi-chemin)
    Pm = None
    if not haut_seul and pas > 0.5:
        s_m = (ra + ri) / 2
        Pm = interpoler([(ra, Pa), (ri, Pi)], s_m)
        Pm["PG"] = (Pm["PG"][0], pg0[1] - pas * 0.55, Pm["PG"][2], 1.6)
    # anticipation : le poids part en arrière, l'arme commence à monter
    Pan = interpoler([(0.0, G0), (1.0, Pa)], 0.4)
    Pan["AD"] = milieu_axe(G0["AD"], Pa["AD"], Pan["MD"])
    if not haut_seul:
        Pan["PD"], Pan["PG"] = G0["PD"], G0["PG"]
    # milieu du coup : l'arme passe par le bon côté (par-dessus la tête, par la droite...), jamais par le corps
    if Pm is None:
        Pm = interpoler([(ra, Pa), (ri, Pi)], (ra + ri) / 2)
    Pm["AD"] = milieu_axe(Pa["AD"], Pi["AD"], Pm["MD"], O=Pm["O"])
    Pr = interpoler([(rh, Ph), (1.0, G0)], 0.5 * (rh + 1.0))
    Pr["AD"] = milieu_axe(Ph["AD"], G0["AD"], Pr["MD"], O=Pr["O"])
    if not haut_seul:
        Pr["PG"] = (Pr["PG"][0], Pr["PG"][1], Pr["PG"][2], 1.2 if pas > 0.5 else 0.0)
    cles = [(0.0, G0), (ra * 0.45, Pan), (ra, Pa), ((ra + ri) / 2, Pm)]
    cles += [(ri, Pi), (rb, Pf), (rh, Ph), (0.5 * (rh + 1.0), Pr), (1.0, G0)]
    # les clés n'ont pas toutes les mêmes entrées (MG None en garde) : on complète
    for _, P in cles:
        if P.get("MG") is None:
            P["MG"] = add(tourne(P["L"] if not haut_seul else 0.0, (-6.8, 13.0, 0.2)), P["O"])
            P["CG"] = tourne(P["L"], (-0.7, -0.8, 0.4))
        P.setdefault("deux", None)
        P.setdefault("libre", None)
        P.setdefault("T", (0, 0, 0))
    # roulis : le tranchant dans le sens du coup (le bout de l'arme de l'armé à la fin)
    lf = 0.6 * (F["long"][0] - F["long"][1]) if F["long"] is not None else 10.0
    bout = lambda P: add(P["MD"], mul(unite(P["AD"]), lf))
    sens = sub(bout(Pf), bout(Pa))
    roul = None
    if F["roulis"] is not None and norme(sens) > 3.0:
        sens = unite(sens)
        cote_ = F["roulis"][0]

        def roul(s, cote_=cote_, sens=sens):
            w_ = entre(s, ra * 0.5, ra) * (1 - entre(s, rh, min(1.0, rh + 0.12)))
            return (cote_, sens, 1.6 * w_) if w_ > 0.02 else None
    n = nom or ("coup_%s%s_%d%s" % (f, "_ecu" if ecu else "", k, "_haut" if haut_seul else ""))
    return poser_monde(n, T, "once", cles, roulis=roul, garde_f=f)


def combo_corps(f, liste, ecu=False, **k):
    """liste : [(arme, impact, fin, options)] ; écrit aussi les variantes « _haut » (en marchant : les jambes continuent)."""
    for i, (a, im, fi, opt) in enumerate(liste):
        o = dict(k, **opt)
        coup_corps(f, i + 1, a, im, fi, ecu=ecu, **o)
        coup_corps(f, i + 1, a, im, fi, ecu=ecu, haut_seul=True, **o)


# ------------------------------------------------------------------ les combos
# Logique (Antoine : « une logique derrière ; le coup de base bien droit : tu l'amènes vers l'avant et tu coupes droit ») :
#   1. COUPE DROITE : l'arme monte derrière la tête, puis descend droit devant soi, dans un plan vertical (la lame ne part
#      ni à gauche ni à droite), finit basse devant, la pointe au-dessus du sol.
#   2. TAILLE : armée à droite à hauteur d'épaule, elle traverse à plat de droite à gauche, le corps tourne avec.
#   3. le coup qui finit la suite : ESTOC (fente) pour les lames, coupe en diagonale vers le bas pour les armes lourdes.
# Jamais de coup de bas en haut (8 déc.).

def U(*v):
    return unite(v)


# --- épée à une main (dague, rapière : variantes plus courtes, plus légères)
def _lame_une_main(f, g=1.0, pas=5.0):
    s = g        # échelle de l'amplitude
    droite = (ph(18, (6.8, 28.2, 1.4), U(0.14, 0.5, 0.85), C=(0.9, 0.2, 0.3), G=(-4.6, 17.6, -6.4), B=-2),
              ph(4, (3.2, 18.8, -10.2), U(0.0, -0.22, -0.97), G=(-6.8, 14.6, 1.0), B=10),
              ph(0, (2.8, 15.0, -8.6), U(0.0, -0.5, -0.87), G=(-7.0, 13.6, 2.6), B=12),
              dict(pas=pas, avance=4.0 * s, baisse=1.6 * s))
    taille = (ph(38, (9.4, 21.0, 3.4), U(0.62, 0.12, 0.78), C=(0.7, 0.0, 0.7), G=(-4.6, 17.0, -6.4), B=0),
              ph(0, (3.6, 19.8, -9.6), U(-0.45, 0.0, -0.89), C=(0.5, -0.5, 0.5), G=(-7.0, 14.6, 2.0), B=8),
              ph(-34, (-3.4, 19.0, -7.0), U(-0.96, -0.08, 0.25), C=(0.4, -0.6, 0.4), G=(-7.4, 14.0, 3.0), B=8),
              dict(pas=pas * 0.8, avance=3.4 * s, baisse=1.4 * s))
    estoc = (ph(30, (8.4, 18.4, 3.6), U(0.02, 0.04, -1), C=(0.6, -0.7, 0.4), G=(-4.0, 19.4, -8.0), B=0),
             ph(-14, (3.8, 19.6, -10.0), U(0.0, 0.02, -1), C=(0.5, -0.6, 0.3), G=(-7.6, 15.6, 4.4), B=12),
             ph(-16, (3.6, 19.4, -10.6), U(0.0, 0.0, -1), C=(0.5, -0.6, 0.3), G=(-7.6, 15.4, 4.6), B=13),
             dict(pas=pas * 1.4, avance=6.0 * s, baisse=2.4 * s))
    return droite, taille, estoc


def coups_epee2():
    d, t, e = _lame_une_main("epee")
    combo_corps("epee", [d, t, e])
    combo_corps("epee", [d, t, e], ecu=True)


def coups_dague2():
    d = (ph(14, (6.2, 25.6, 0.6), U(0.05, 0.55, 0.83), C=(0.9, 0.2, 0.3), G=(-4.4, 18.0, -6.4), B=0),
         ph(2, (3.2, 18.8, -9.4), U(0.0, -0.3, -0.95), G=(-6.8, 15.0, 0.6), B=10),
         ph(-4, (2.8, 15.8, -8.2), U(0.0, -0.58, -0.81), G=(-7.0, 14.0, 2.0), B=12),
         dict(pas=3.5, avance=3.0, baisse=1.4))
    _, t, e = _lame_une_main("dague", g=0.8, pas=4.0)
    combo_corps("dague", [d, t, e])
    combo_corps("dague", [d, t, e], ecu=True)


def coups_rapiere2():
    _, t, e = _lame_une_main("rapiere", g=0.9, pas=5.0)
    fente = (ph(26, (8.0, 19.4, 2.6), U(0.0, 0.03, -1), C=(0.6, -0.7, 0.4), G=(-5.6, 22.4, 2.4), B=0),
             ph(-20, (3.8, 20.0, -10.4), U(0.0, 0.0, -1), C=(0.5, -0.6, 0.3), G=(-7.8, 18.4, 4.6), B=14),
             ph(-22, (3.6, 19.8, -10.8), U(0.0, -0.02, -1), C=(0.5, -0.6, 0.3), G=(-7.8, 18.4, 4.8), B=15),
             dict(pas=9.0, avance=8.0, baisse=3.0))
    combo_corps("rapiere", [e, t, fente])


# --- hache, masse, fléau (une main) : coupe droite par-dessus la tête, diagonale vers le bas, taille
def _lourde_une_main(f):
    droite = (ph(20, (5.8, 28.0, 1.8), U(0.1, 0.35, 0.93), C=(0.9, 0.3, 0.3), G=(-4.6, 17.6, -6.4), B=-3),
              ph(4, (3.0, 18.2, -10.2), U(0.0, -0.2, -0.98), G=(-6.8, 14.4, 1.0), B=12),
              ph(0, (2.8, 15.2, -8.6), U(0.0, -0.55, -0.83), G=(-7.0, 13.6, 2.6), B=14),
              dict(pas=5.0, avance=4.4, baisse=2.0))
    diag = (ph(34, (9.0, 26.0, 2.6), U(0.45, 0.45, 0.77), C=(0.9, 0.2, 0.4), G=(-4.6, 17.0, -6.4), B=-2),
            ph(2, (2.6, 18.6, -10.0), U(-0.35, -0.2, -0.91), G=(-7.0, 14.6, 1.6), B=10),
            ph(-30, (-3.0, 15.8, -7.4), U(-0.75, -0.45, -0.48), G=(-7.4, 13.8, 3.0), B=12),
            dict(pas=5.0, avance=4.0, baisse=2.0))
    taille = (ph(40, (9.4, 21.0, 3.4), U(0.62, 0.15, 0.77), C=(0.7, 0.0, 0.7), G=(-4.6, 17.0, -6.4), B=0),
              ph(0, (3.6, 19.6, -9.6), U(-0.45, 0.0, -0.89), C=(0.5, -0.5, 0.5), G=(-7.0, 14.6, 2.0), B=8),
              ph(-36, (-3.4, 19.0, -7.0), U(-0.96, -0.08, 0.25), C=(0.4, -0.6, 0.4), G=(-7.4, 14.0, 3.0), B=8),
              dict(pas=4.0, avance=3.6, baisse=1.6))
    return droite, diag, taille


def coups_hache2(f="hache"):
    l = list(_lourde_une_main(f))
    combo_corps(f, l)
    if FAMILLES[f]["ecu"]:
        combo_corps(f, l, ecu=True)


# --- deux mains : épée à deux mains, katana, grande hache, maillet
def _deux_mains(f, lourd=False):
    b = 1.3 if lourd else 1.0
    droite = (ph(10, (2.4, 28.0, -5.6), U(0.05, 0.95, 0.3), C=(1.0, 0.3, 0.2), B=-3),
              ph(0, (1.8, 19.4, -10.0), U(0.0, -0.2, -0.98), C=(1.0, -0.5, 0.2), B=12),
              ph(-4, (1.4, 15.6, -8.6), U(0.0, -0.3, -0.95), C=(1.0, -0.5, 0.2), B=16),
              dict(pas=6.0, avance=5.0, baisse=2.2 * b))
    taille = (ph(46, (8.8, 21.4, 3.0), U(0.7, 0.1, 0.7), C=(0.8, -0.2, 0.5), B=0),
              ph(0, (2.6, 19.2, -9.8), U(-0.4, 0.0, -0.92), C=(1.0, -0.5, 0.2), B=8),
              ph(-48, (-3.0, 18.8, -7.2), U(-0.95, -0.05, 0.3), C=(0.8, -0.6, 0.3), B=8),
              dict(pas=6.0, avance=5.0, baisse=2.0 * b))
    diag = (ph(-34, (-3.0, 22.5, -6.5), U(-0.6, 0.55, 0.58), C=(0.6, 0.2, 0.4), B=-2),
            ph(0, (2.4, 19.4, -10.0), U(0.25, -0.25, -0.93), C=(1.0, -0.5, 0.2), B=10),
            ph(36, (7.0, 15.4, -6.6), U(0.75, -0.3, -0.59), C=(1.0, -0.5, 0.3), B=12),
            dict(pas=6.0, avance=5.0, baisse=2.4 * b))
    return droite, taille, diag


def coups_deux2(f):
    combo_corps(f, list(_deux_mains(f, FAMILLES[f]["poids"] == "lourd")))


# --- lance : des piqués seulement (8 déc.), de côté, les deux mains sur la hampe
def coups_lance2():
    K = dict(corps=True, C=(0.7, -0.7, 0.3))
    poitrine = (ph(60, (5.8, 16.6, 1.6), U(0.0, 0.05, -1), B=0, **K),
                ph(44, (5.6, 17.4, -1.4), U(0.0, 0.03, -1), B=8, **K),
                ph(42, (5.6, 17.4, -1.8), U(0.0, 0.02, -1), B=9, **K),
                dict(pas=6.0, avance=5.0, baisse=1.6))
    haut = (ph(60, (6.0, 21.0, 1.0), U(0.0, -0.06, -1), B=0, **K),
            ph(44, (5.8, 21.2, -1.6), U(0.0, -0.05, -1), B=5, **K),
            ph(42, (5.8, 21.2, -2.0), U(0.0, -0.05, -1), B=6, **K),
            dict(pas=5.0, avance=4.4, baisse=1.2))
    fente = (ph(62, (5.8, 15.4, 2.0), U(0.0, 0.08, -1), B=2, **K),
             ph(40, (5.6, 17.2, -1.6), U(0.0, 0.02, -1), B=14, **K),
             ph(38, (5.6, 17.0, -2.0), U(0.0, 0.0, -1), B=15, **K),
             dict(pas=8.5, avance=7.5, baisse=3.0))
    combo_corps("lance", [poitrine, haut, fente])
    # avec un écu : d'une main, par-dessus l'épaule, vers l'avant et un peu vers le bas
    p1 = (ph(22, (7.4, 24.4, 3.0), U(0.0, -0.08, -1), C=(0.9, 0.3, 0.3), B=0),
          ph(4, (5.2, 22.2, -7.8), U(0.0, -0.15, -0.99), C=(0.7, -0.2, 0.4), B=8),
          ph(2, (5.0, 22.0, -8.2), U(0.0, -0.16, -0.99), C=(0.7, -0.2, 0.4), B=9),
          dict(pas=5.0, avance=4.4, baisse=1.4))
    p2 = (ph(26, (7.6, 23.6, 3.4), U(0.0, -0.04, -1), C=(0.9, 0.3, 0.3), B=0),
          ph(6, (5.4, 21.4, -8.0), U(0.0, -0.1, -0.99), C=(0.7, -0.2, 0.4), B=8),
          ph(4, (5.2, 21.2, -8.4), U(0.0, -0.1, -0.99), C=(0.7, -0.2, 0.4), B=9),
          dict(pas=4.0, avance=3.6, baisse=1.2))
    p3 = (ph(24, (7.2, 25.0, 3.6), U(0.0, -0.12, -1), C=(0.9, 0.3, 0.3), B=-2),
          ph(0, (5.0, 22.4, -8.4), U(0.0, -0.2, -0.98), C=(0.7, -0.2, 0.4), B=12),
          ph(-2, (4.8, 22.0, -8.8), U(0.0, -0.22, -0.97), C=(0.7, -0.2, 0.4), B=13),
          dict(pas=7.0, avance=6.0, baisse=2.4))
    combo_corps("lance", [p1, p2, p3], ecu=True)


# --- armes d'hast : coupe droite (la hampe levée debout, le fer tombe devant), fauche, piqué
def coups_hast2():
    K = dict(corps=True, C=(0.7, -0.7, 0.3))
    droite = (ph(20, (6.0, 18.4, -3.2), U(0.02, 1.0, 0.06), B=-2, **K),
              ph(4, (5.4, 17.2, -2.6), U(0.0, -0.05, -1), B=12, **K),
              ph(2, (5.2, 16.6, -2.8), U(0.0, -0.28, -0.96), B=14, **K),
              dict(pas=6.0, avance=5.0, baisse=2.4))
    fauche = (ph(50, (4.8, 17.0, -4.4), U(0.75, 0.1, 0.65), B=0, **K),
              ph(10, (5.2, 17.0, -3.0), U(-0.25, 0.0, -0.97), B=8, **K),
              ph(-30, (4.6, 17.0, -4.0), U(-0.92, -0.05, 0.38), B=8, **K),
              dict(pas=6.0, avance=5.0, baisse=2.0))
    pique = (ph(58, (5.8, 16.6, 1.6), U(0.0, 0.05, -1), B=0, **K),
             ph(42, (5.6, 17.4, -1.4), U(0.0, 0.02, -1), B=10, **K),
             ph(40, (5.6, 17.4, -1.8), U(0.0, 0.0, -1), B=11, **K),
             dict(pas=7.0, avance=6.0, baisse=2.4))
    combo_corps("hast", [droite, fauche, pique])


for _f, _fn in (("epee", coups_epee2), ("dague", coups_dague2), ("rapiere", coups_rapiere2),
                ("hache", lambda: coups_hache2("hache")), ("masse", lambda: coups_hache2("masse")),
                ("fleau", lambda: coups_hache2("fleau")), ("espadon", lambda: coups_deux2("espadon")),
                ("katana", lambda: coups_deux2("katana")), ("grandehache", lambda: coups_deux2("grandehache")),
                ("maillet", lambda: coups_deux2("maillet")), ("lance", coups_lance2), ("hast", coups_hast2)):
    COUPS[_f] = _fn


# ------------------------------------------------------------------ dégainer, rengainer
# (Antoine, 8 déc. : « quand on dégaine, une vraie animation de dégainage, pas l'arme qui apparaît dans la main »)
# L'arme part de l'endroit où elle était rangée (Pantins.rangement : hanche gauche, hanche droite, dos) : au premier tic la
# main est sur la poignée rangée, l'arme dans le même axe ; elle sort en glissant le long de sa lame, passe devant
# (en arc, sans traverser le corps) et finit dans la tenue de repos. Geste par-dessus les mouvements (bras et buste
# seulement : on dégaine aussi en marchant). Repère du buste.

LONGUEUR_JAVA = {"epee": (26, 4), "rapiere": (29, 4), "espadon": (42, 9), "katana": (33, 6), "lance": (50, 17),
                 "hast": (55, 17), "hache": (26, 5), "grandehache": (41, 15), "masse": (22, 5), "maillet": (35, 12),
                 "fleau": (14, 3), "dague": (17, 3), "baton": (52, 19), "focus": (24, 4), "fronde": (25, 4),
                 "arc": (32, 16), "arbalete": (18, 4), "livre": (10, 5), "katar": (16, 3)}
TETE_EN_HAUT = ("lance", "hast", "baton", "grandehache", "maillet", "hache", "focus")
DANS_LE_DOS = ("espadon", "lance", "hast", "grandehache", "maillet", "baton", "hache", "focus", "arc", "arbalete")


def detourne(lacet, v):
    return mv(tr(ry_monde(lacet)), v)


def rangee(f, lieu):
    """(prise, axe de l'arme) de l'arme rangée (repère du modèle), comme Pantins.rangement (1.23.4)."""
    L, bk = LONGUEUR_JAVA[f]
    if lieu in ("g", "d"):
        c = -1.0 if lieu == "g" else 1.0
        return (4.6 * c, 13.6, -3.0), unite((0.1 * c, -0.66, 0.74))
    z = 4.3
    if f == "arbalete":
        vers = unite((0.18, 0.98, 0.0))
        return sub((0.0, 22.5, z + 0.6), mul(vers, L - bk - 1)), vers
    a = _m.radians(28 if L > 45 else 38)
    haut = (_m.sin(a), _m.cos(a), 0.0)
    lc = L * _m.cos(a)
    y_bas = 17 - lc / 2 if lc <= 20 else max(8.0, 17 - lc / 2)
    if f == "espadon":
        y_bas = max(3.0, 30 - lc)
    if f in TETE_EN_HAUT and L <= 30:
        y_bas = 16.0          # (1.23.4) hache, sceptre : plus hauts, la poignée à portée de la main droite
    x_bas = 6.5 + _m.tan(a) * (y_bas - 28)
    bas = (x_bas, y_bas, z)
    if f in TETE_EN_HAUT or f == "arc":
        return add(bas, mul(haut, bk)), haut
    return add(bas, mul(haut, L - bk)), mul(haut, -1.0)


def _fin_degainer(f):
    """Main droite, axe, main gauche (repère du buste) de la tenue de repos de la famille."""
    F = FAMILLES[f]
    if f in GARDES:
        G = GARDES[f]
        P = pose_garde(f, 0.0)
        main = G["main"]
        axe = detourne(G["lacet"], G["axe"])
        gauche = G["gauche"]
        if gauche is None and F["deux"] is not None:
            gauche = add(main, mul(unite(axe), F["deux"]))
        return main, axe, gauche, G["coude"]
    m, a = F["repos"]
    g = F["gauche"][0] if F["gauche"] is not None else None
    return m, a, g, F["coude"] or (0.8, -0.9, 0.5)


def degainer(f, lieu):
    F = FAMILLES[f]
    prise, vers = rangee(f, lieu)
    prise = a_portee(prise, "droit")
    m3, a3, g3, c3 = _fin_degainer(f)
    if a3 is None:
        return None         # livre, katar : pas d'axe d'arme à faire sortir
    T = 0.7 if F["poids"] == "lourd" else 0.55
    lf = F["long"][0] - F["long"][1] if F["long"] else 12
    if lieu == "g":
        # en travers : la main droite va à la hanche gauche, tire vers l'avant et le haut, la lame fait un arc devant
        cles = [(0.0, prise, vers, (0.7, -0.5, -0.4), -10.0),
                (0.24, (-1.2, 18.6, -7.6), unite((-0.25, -0.35, 0.9)), (0.8, -0.4, 0.1), -6.0),
                (0.46, (4.8, 21.8, -7.2), unite((0.55, 0.75, -0.35)), (0.8, -0.2, 0.4), 4.0),
                (0.72, add(m3, (0.0, 1.2, -1.0)), unite(add(a3, (0.0, 0.25, 0.0))), c3, 2.0),
                (1.0, m3, a3, c3, 0.0)]
    elif lieu == "d":
        cles = [(0.0, prise, vers, (0.8, -0.4, 0.4), 4.0),
                (0.24, (7.0, 18.6, -5.4), unite((0.12, -0.3, 0.95)), (0.9, -0.3, 0.3), 6.0),
                (0.46, (7.4, 21.4, -6.6), unite((0.3, 0.8, -0.5)), (0.8, -0.2, 0.4), 4.0),
                (0.72, add(m3, (0.0, 1.2, -1.0)), unite(add(a3, (0.0, 0.25, 0.0))), c3, 2.0),
                (1.0, m3, a3, c3, 0.0)]
    else:
        # dans le dos : la main passe par-dessus l'épaule droite, sort l'arme vers le haut, puis la ramène devant
        haut_ = add(prise, mul(unite(sub((6.0, 31.0, -1.0), prise)), 6.0))
        haut_ = a_portee(haut_, "droit")
        cles = [(0.0, prise, vers, (0.9, 0.4, -0.2), 0.0),
                (0.3, haut_, unite(add(mul(vers, 0.6), (0.0, 0.6, 0.2))), (0.9, 0.5, 0.0), 6.0),
                (0.55, (6.0, 26.0, -4.6), unite((0.15, 0.75, -0.65)), (0.9, 0.0, 0.4), 4.0),
                (0.78, add(m3, (0.0, 1.0, -0.8)), unite(add(a3, (0.0, 0.2, 0.0))), c3, 2.0),
                (1.0, m3, a3, c3, 0.0)]
    deux = F["deux"] is not None and g3 is not None and f in ("espadon", "grandehache", "maillet")

    def x(t):
        s = t / T
        main = courbe([(c[0], c[1]) for c in cles], s)
        axe = unite(courbe([(c[0], c[2]) for c in cles], s))
        coude = unite(courbe([(c[0], c[3]) for c in cles], s))
        tw = courbe([(c[0], c[4]) for c in cles], s)
        r = {"haut": (0.0, tw, 0.0), "droit": (a_portee(main, "droit"), axe, coude),
             "e_droit": F["e"] if F["e"] is not None else -5}
        if g3 is not None:
            # la main gauche reste détendue, puis rejoint sa place (le pommeau pour une arme à deux mains) à la fin
            libre = (-6.6, 13.2, 0.4)
            cible = add(main, mul(axe, F["deux"])) if deux else g3
            r["gauche"] = (a_portee(mix(libre, cible, entre(s, 0.6, 0.95)), "gauche"), (-0.8, -0.8, 0.3))
        return r

    pistes = poser(x, T, "once")
    return animation("degainer_%s%s" % (f, "_droite" if lieu == "d" else ""), T, "once", pistes)


def rengainer(lieu):
    """La main droite (vide : l'arme est déjà rangée) va jusqu'à la poignée rangée puis revient, détendue."""
    T = 0.45
    if lieu == "g":
        p, c = (-3.6, 14.4, -4.6), (0.7, -0.5, -0.4)
    elif lieu == "d":
        p, c = (5.6, 14.6, -3.6), (0.8, -0.4, 0.4)
    else:
        p, c = (5.4, 24.6, 2.8), (0.9, 0.4, -0.2)
    libre = (6.6, 12.8, -0.8)

    def x(t):
        s = t / T
        k = entre(s, 0.0, 0.4) * (1 - entre(s, 0.62, 1.0))
        return {"droit": (a_portee(mix(libre, p, k), "droit"), None, unite(mix((0.6, -0.8, 0.4), c, k)))}
    pistes = poser(x, T, "once")
    return animation("rengainer_%s" % lieu, T, "once", pistes)


DEGAINES = []


def _degainer_tous():
    seules = set(filter(None, __import__("os").environ.get("ARMES_SEULES", "").split(",")))
    for f in LONGUEUR_JAVA:
        if f not in FAMILLES or (seules and f not in seules):
            continue
        if f in DANS_LE_DOS:
            ok = degainer(f, "dos")
        else:
            ok = degainer(f, "g") and degainer(f, "d")
        if ok:
            DEGAINES.append(f)
    for l_ in ("g", "d", "dos"):
        rengainer(l_)

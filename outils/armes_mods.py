# (8 déc., 4e retour d'Antoine : « regarde les mods spécialisés dans les poses et recopie leurs poses, un copier-coller »)
# Poses et coups des armes REPRIS de Better Combat 1.20.1 (GPL-3.0, voir outils/better_combat/LICENCE.md) : les fichiers
# d'animation du mod sont lus tels quels (outils/better_combat/*.json) et joués sur le pantin avec les mêmes calculs que le
# jeu (better_combat.py) : bras droits comme dans Minecraft, corps entier qui tourne autour des hanches, objet qui tourne
# dans la main, vitesse du coup en trois temps. Les mouvements (repos, marche, course...) restent ceux du jeu « en plus
# vivant » (mouvements-pantin.py) : le bras armé prend la pose « objet en main » du jeu (levé de 18°, balancement à
# moitié), et les armes à deux mains la pose de Better Combat (pose_two_handed_*), comme chez un joueur qui a le mod.
#
# Lancé par mouvements-pantin.py après mouvements_armes.py : remplace les animations de même nom.
import copy as _copy
import math as _m
import os as _os
import sys as _sys

_sys.path.insert(0, _os.path.dirname(_os.path.abspath(__file__)))
import better_combat as BC

# famille → recharge (s, = 20 / vitesse d'attaque), coups du combo [(animation, miroir)], pose à deux mains (ou None),
# mains tenues au repos (« d », « g », « dg »)
J = lambda n, mi=False: (n, mi)
ARMES = {
    "epee": dict(recharge=0.625, coups=[J("one_handed_slash_horizontal_right"), J("one_handed_slash_horizontal_left"),
                                        J("one_handed_stab")]),
    "rapiere": dict(recharge=0.5, coups=[J("one_handed_stab"), J("one_handed_slash_horizontal_left"), J("one_handed_stab")]),
    "espadon": dict(recharge=0.85, pose="pose_two_handed_sword",
                    coups=[J("two_handed_slash_horizontal_right"), J("two_handed_stab_left"), J("two_handed_slam")]),
    "katana": dict(recharge=0.7, pose="pose_two_handed_katana",
                   coups=[J("two_handed_slash_horizontal_right"), J("two_handed_slash_vertical_left"),
                          J("two_handed_slash_vertical_right")]),
    "lance": dict(recharge=0.8, affichage=(62.0, -90.0, 0.0), pose="pose_two_handed_polearm",
                  coups=[J("two_handed_stab_right"), J("two_handed_stab_left"), J("two_handed_stab_right")]),
    "hast": dict(recharge=0.85, pose="pose_two_handed_polearm",
                 coups=[J("two_handed_slash_vertical_left"), J("two_handed_slash_horizontal_right"), J("two_handed_stab_right")]),
    # (preset « axe » de Better Combat : deux coups seulement, le combo reprend au premier)
    "hache": dict(recharge=0.8, affichage=(40.0, -90.0, 0.0), coups=[J("one_handed_slash_horizontal_right"),
                                                                    J("one_handed_slash_horizontal_left")]),
    "grandehache": dict(recharge=1.0, pose="pose_two_handed_heavy",
                        coups=[J("two_handed_slash_horizontal_right"), J("two_handed_slam"), J("two_handed_spin")]),
    "masse": dict(recharge=0.75, affichage=(40.0, 90.0, 0.0), coups=[J("one_handed_slash_horizontal_right"), J("one_handed_slash_horizontal_left"),
                                        J("one_handed_slam")]),
    "maillet": dict(recharge=1.0, pose="pose_two_handed_heavy",
                    coups=[J("two_handed_slam"), J("two_handed_slash_horizontal_right"), J("two_handed_slam")]),
    "fleau": dict(recharge=0.8, coups=[J("one_handed_slash_horizontal_right"), J("one_handed_slash_horizontal_left"),
                                       J("one_handed_slam")]),
    "dague": dict(recharge=0.5, coups=[J("one_handed_slash_horizontal_right"), J("one_handed_slash_horizontal_left"),
                                       J("dual_handed_stab")]),
    "katar": dict(recharge=0.5, bras=(-32.0, -24.0), coups=[J("one_handed_punch"), J("one_handed_swipe_horizontal_right"), J("one_handed_punch", True)],
                  mains="d"),
    "poings": dict(recharge=0.5, coups=[J("one_handed_punch"), J("one_handed_punch", True), J("one_handed_uppercut_right")],
                   mains="dg"),
    "baton": dict(recharge=0.75, affichage=(-150.0, 0.0, -180.0), coups=[J("two_handed_slash_horizontal_right"), J("two_handed_slash_horizontal_left"),
                                        J("two_handed_slam")]),
    "focus": dict(recharge=0.625, affichage=(-150.0, 0.0, -180.0), coups=[J("one_handed_stab"), J("one_handed_slash_horizontal_right"), J("one_handed_stab")]),
    "orbe": dict(recharge=0.625, coups=[J("one_handed_punch"), J("one_handed_punch", True), J("one_handed_uppercut_right")],
                 mains=""),
    "livre": dict(recharge=0.625, bras=(-48.0, -38.0), coups=[J("one_handed_punch", True), J("one_handed_punch"), J("one_handed_uppercut_right")]),
    "arc": dict(recharge=0.625, bras=(-30.0, None), coups=[J("one_handed_punch"), J("one_handed_punch", True), J("one_handed_punch")]),
    "arbalete": dict(recharge=0.625, coups=[J("one_handed_punch"), J("one_handed_punch", True), J("one_handed_punch")]),
    "fronde": dict(recharge=0.625, coups=[J("one_handed_punch"), J("one_handed_punch", True), J("one_handed_punch")]),
}
AVEC_ECU_BC = ("epee", "lance", "hache", "masse", "fleau", "dague")
# avec un écu, la lance se tient à une main (preset « lance » de Better Combat : estoc, estoc par-dessus)
ECU_COUPS = {"lance": [J("one_handed_stab"), J("one_handed_stab_mounted"), J("one_handed_stab")]}
_CACHE = {}
_animation = animation          # celle de mouvements-pantin.py (rend l'animation sans l'ajouter à A)
MOUVEMENTS = ("repos", "marche", "course", "recul", "accroupi", "accroupi_marche", "saut", "chute", "planer",
              "planer_avance", "vol")


def anim_bc(nom):
    if nom not in _CACHE:
        _CACHE[nom] = BC.Anim(nom)
    return _CACHE[nom]


def _remplacer(a):
    for i, x in enumerate(A):
        if x["name"] == a["name"]:
            A[i] = a
            return a
    A.append(a)
    return a


def _piste(nom, os, canal):
    T, b, p = BASE[nom]
    return p.get(os, {}).get(canal)


def _val(nom, os, canal, t):
    T, b, p = BASE[nom]
    v = p.get(os, {}).get(canal)
    if v is None:
        return (0.0, 0.0, 0.0)
    if isinstance(v, tuple):
        return v
    if b == "loop" and T > 0:
        t = t % T if t != T else T
    if isinstance(v, Lin):
        if t <= v[0][0]:
            return v[0][1]
        for (t0, a), (t1, c) in zip(v, v[1:]):
            if t <= t1:
                u = (t - t0) / (t1 - t0) if t1 > t0 else 1.0
                return tuple(x + (y - x) * u for x, y in zip(a, c))
        return v[-1][1]
    return courbe(v, t)


def _temps(T, boucle):
    n = max(1, round(T / (0.05 if T <= 1.5 else 0.2)))
    return [round(i * T / n, 4) for i in range(n + 1)]


def ecart_de(f):
    r = ARMES.get(f, {}).get("affichage")
    return None if r is None else BC.ecart_affichage(r)


def _pose_bc_fixe(nom, f=None):
    """Pose à deux mains de Better Combat (en boucle, constante) → clés du pantin des bras et des poings."""
    a = anim_bc(nom)
    k = BC.vers_pantin(BC.pose(a, 1.0), ecart=ecart_de(f))
    return {o: k[o] for o in ("bras_droit_haut", "bras_droit_bas", "poing_droit", "bras_gauche_haut", "bras_gauche_bas",
                              "poing_gauche")}, BC.pose(a, 1.0)


def mains_de(f, ecu=False):
    F = ARMES.get(f, {})
    m = F.get("mains", "d")
    if ecu:
        m += "g"
    return m


def tenue_du_jeu(mv_, t, cote, f=None):
    """Bras qui tient un objet (HumanoidModel.poseRightArm, ITEM) : xRot × 0,5 − π/10 sur le bras du mouvement."""
    b = _val(mv_, "bras_%s_haut" % cote, "rotation", t)
    c = _val(mv_, "bras_%s_bas" % cote, "rotation", t)
    leve, coude = ECU_BRAS if f == "ecu" else ARMES.get(f, {}).get("bras", (-18.0, None))
    # (8 déc., essai façon Sword Art Offline) : en marche et en course, le bras qui tient l'arme ne balance presque plus
    # (le jeu garde la moitié du balancement ; ici un cinquième) : l'arme reste tenue basse, la prise ne change pas
    k = BALANCE_ARME.get(mv_, 0.5)
    if k != 0.5:
        r = _val("repos", "bras_%s_haut" % cote, "rotation", 0.0)
        return (k * b[0] + (0.5 - k) * r[0] + leve, b[1], b[2]), (0.4 * c[0] if coude is None else coude, c[1], c[2])
    return (0.5 * b[0] + leve, b[1], b[2]), (0.4 * c[0] if coude is None else coude, c[1], c[2])


BALANCE_ARME = {"marche": 0.2, "course": 0.15}
# (1.28.2, Antoine, 12 déc. : l'écu « est trop loin du bras ») : le bras de l'écu porte l'avant-bras vers l'avant, coude plié
# (comme un chevalier qui porte son écu), au lieu de pendre : l'écu est tenu au poing, collé à l'avant-bras, sans toucher le
# sol ni les jambes
# (1.28.4, Antoine, 12 déc. : l'écu « est bien quand il est dans la main principale, mais dans l'autre main […] il est un
# peu décalé ») : l'écu de la main gauche est le miroir exact de celui de la main droite (bras du jeu, réglage du jeu) : le
# bras qui le tient est celui de la main droite en miroir
ECU_BRAS = (-18.0, None)
# pendant les coups d'épée, le bras de l'écu est levé de 15° de plus qu'au repos : l'écu reste sur le côté, un peu devant,
# sans toucher le sol quand le coup 3 se fend
ECU_COUP_LEVE = -15.0


def _f_cote(f, cote, ecu=False):
    """Famille qui règle le bras de ce côté : l'arme à droite ; l'écu à gauche."""
    if cote == "droit":
        return None if f in ("ecu",) else f
    return "ecu" if (ecu or f == "ecu") else None


# ------------------------------------------------------------------ arc et arbalète : poses du jeu (BOW_AND_ARROW,
# CROSSBOW_CHARGE, CROSSBOW_HOLD de HumanoidModel / AnimationUtils), l'objet orienté dans la main comme celui du jeu

def _unite(v):
    n = _m.sqrt(sum(x * x for x in v))
    return tuple(x / n for x in v)


def _base(u, v):
    e1 = _unite(u)
    d = sum(a * b for a, b in zip(v, e1))
    e2 = _unite(tuple(b - d * a for a, b in zip(e1, v)))
    e3 = (e1[1] * e2[2] - e1[2] * e2[1], e1[2] * e2[0] - e1[0] * e2[2], e1[0] * e2[1] - e1[1] * e2[0])
    return [[e1[i], e2[i], e3[i]] for i in range(3)]


# réglage en main de nos modèles (forge) : rotation, translation, échelle ; poignée et axes dans le modèle
OBJETS = {
    "arc": dict(affichage=((175.0, -54.9, -180.0), (-0.16, -1.74, 2.2), (1.103, 0.959, 1.103)), prise=(7.75, 7.75, 8.0),
                axe1=(0, 1, 0), axe2=(1, 0, 0)),          # branches (haut), corde (vers l'archer)
    "arbalete": dict(affichage=((-90.0, 0.0, 0.0), (0.0, 2.57, -6.03), (1.207, 1.207, 1.207)), prise=(8.0, 1.35, 4.25),
                     axe1=(0, 1, 0), axe2=(0, 0, 1)),     # devant (le carreau part en +y), dessus (+z)
}


def poing_oriente(objet, bras, monde1, monde2):
    """Clés du poing (rotation, position) qui orientent l'objet : axe1 du modèle → monde1, axe2 → monde2 (repère du
    corps), la poignée restant dans le poing ; bras = clé de rotation du bras (avant-bras droit)."""
    O = OBJETS[objet]
    rot, tra, ech = O["affichage"]
    Rd = BC.rot_affichage(rot)
    a1 = BC.mv(BC.TENUE, BC.mv(Rd, tuple(x * e for x, e in zip(O["axe1"], ech))))
    a2 = BC.mv(BC.TENUE, BC.mv(Rd, tuple(x * e for x, e in zip(O["axe2"], ech))))
    Ra = BC.mat(bras)
    b1 = BC.mv(BC.tr(Ra), monde1)
    b2 = BC.mv(BC.tr(Ra), monde2)
    Q = BC.mm(_base(b1, b2), BC.tr(_base(a1, a2)))
    g = BC.add(BC.mv(Rd, tuple((p - 8.0) * e for p, e in zip(O["prise"], ech))), tra)
    c = BC.add((0.0, 0.0, -2.0), BC.mv(BC.TENUE, g))
    w = BC.sub(c, BC.mv(Q, c))
    return {"rotation": BC.euler(Q), "position": (-w[0], w[1], w[2])}


def point_objet(objet, bras_k, poing_k, p_modele, cote="droit"):
    """Point du modèle de l'objet tenu (pixels du modèle) dans le repère du corps (tronc droit)."""
    O = OBJETS[objet]
    rot, tra, ech = O["affichage"]
    Rd = BC.rot_affichage(rot)
    piv = BC.PIVOT["bras_%s_haut" % cote]
    bp = bras_k.get("position", (0.0, 0.0, 0.0))
    epaule = BC.add(piv, (-bp[0], bp[1], bp[2]))
    Ra = BC.mat(bras_k["rotation"])
    pp = BC.sub(BC.PIVOT["poing_" + cote], piv)
    wp = poing_k.get("position", (0.0, 0.0, 0.0))
    poing = BC.add(epaule, BC.mv(Ra, BC.add(pp, (-wp[0], wp[1], wp[2]))))
    Q = BC.mat(poing_k["rotation"])
    v = BC.add(BC.mv(Rd, tuple((a - 8.0) * e for a, e in zip(p_modele, ech))), tra)
    return BC.add(poing, BC.mv(Ra, BC.mv(Q, BC.add((0.0, 0.0, -2.0), BC.mv(BC.TENUE, v)))))


def _miroir_cles(k):
    """Clés {os: {canal: valeur}} pour l'autre côté (comme mouvements-pantin.miroir)."""
    def autre(o):
        return o.replace("droite", "\0").replace("gauche", "droite").replace("\0", "gauche") if "jambe" in o else \
            o.replace("droit", "\0").replace("gauche", "droit").replace("\0", "gauche")
    return {autre(o): {c: ((v[0], -v[1], -v[2]) if c == "rotation" else (-v[0], v[1], v[2])) for c, v in cs.items()}
            for o, cs in k.items()}


def bras_jeu(droit, gauche):
    """Bras droits du jeu (xRot, yRot, zRot en radians, pivots par défaut) → clés du pantin des bras."""
    p = {"head": [0, 0, 0, 0, 0, 0], "body": [0, 0, 0, 0, 0, 0], "rightLeg": [-1.9, 12, 0.1, 0, 0, 0],
         "leftLeg": [1.9, 12, 0.1, 0, 0, 0], "rightItem": [0] * 6, "leftItem": [0] * 6,
         "rightArm": [-5, 2, 0] + list(droit), "leftArm": [5, 2, 0] + list(gauche)}
    k = BC.vers_pantin(p)
    return {o: k[o] for o in ("bras_droit_haut", "bras_droit_bas", "bras_gauche_haut", "bras_gauche_bas")}


def direction_main(bras):
    """Direction épaule → main d'une clé de bras (repère du corps)."""
    return BC.mv(BC.mat(bras), (0.0, -1.0, 0.0))


def gestes_tir_mods():
    HAUT = (0.0, 1.0, 0.0)
    # arc bandé : les deux bras tendus devant, le gauche rentré vers la corde (BOW_AND_ARROW)
    # (1.25.0) en archer : le corps entier de profil (épaule de l'arc vers la cible), la tête tournée vers la cible, la
    # flèche dans l'axe de la visée qui passe à gauche du visage, la main qui tire derrière l'oreille gauche. De face, la
    # flèche du modèle (19 px une fois tenue, plus que le bras) envoyait la main qui tire derrière la nuque.
    PROFIL = float(_os.environ.get("ARC_PROFIL", "-80"))
    FLECHE_X = float(_os.environ.get("ARC_X", "-5.6"))
    Rr = BC.mat((0.0, PROFIL, 0.0))
    monde = lambda v: BC.mv(Rr, v)
    corps = lambda v: BC.mv(BC.tr(Rr), v)
    epaule = monde(BC.PIVOT["bras_droit_haut"])
    L_BRAS = 10.0
    dx, dy = (FLECHE_X - epaule[0]) / L_BRAS, 0.1
    dir_m = (dx, dy, -_m.sqrt(max(0.0, 1 - dx * dx - dy * dy)))
    dir_c = corps(dir_m)
    meilleur = None
    for i in range(-40, 41):
        for j in range(-60, 61):
            xr, yr = -_m.pi / 2 + i * 0.02, j * 0.025
            d_ = direction_main(bras_jeu((xr, yr, 0.0), (-_m.pi / 2, 0.5, 0.0))["bras_droit_haut"]["rotation"])
            sc = sum(p_ * q_ for p_, q_ in zip(d_, dir_c))
            if meilleur is None or sc > meilleur[0]:
                meilleur = (sc, xr, yr)
    bras = bras_jeu((meilleur[1], meilleur[2], 0.0), (-_m.pi / 2, 0.5, 0.0))
    vers = direction_main(bras["bras_droit_haut"]["rotation"])
    # l'arc debout, la flèche droit vers la cible (monde -z) : le poignet tourne un peu vers l'intérieur
    arc = poing_oriente("arc", bras["bras_droit_haut"]["rotation"], corps(HAUT), corps((0.0, 0.0, 1.0)))
    T = 1.0
    repos_d, _ = tenue_du_jeu("repos", 0.0, "droit")
    repos_g = _val("repos", "bras_gauche_haut", "rotation", 0.0)
    repos_gb = _val("repos", "bras_gauche_bas", "rotation", 0.0)
    # au repos : l'arc pend devant la hanche, le haut penché vers l'avant (rien ne touche le sol)
    # (1.27.1, Antoine, 10 déc. : « la corde rentre dans mon bras ») : la corde passe devant le poing, plus derrière (elle
    # remontait le long de l'avant-bras) ; l'arc garde son inclinaison et son profil vu de dos
    # (1.27.2, Antoine, 10 déc. : « il est tenu à l'envers ») : la corde revient du côté du corps (vers l'arrière),
    # tournée de 25° vers l'extérieur autour des branches : elle ne touche plus le bras (0 point de la corde dans le corps
    # au repos, en marchant, en courant, accroupi et en sautant)
    repos_arc, _ = tenue_du_jeu("repos", 0.0, "droit", "arc")
    # (1.28.3, Antoine, 12 déc. : « que la ficelle soit à côté de l'autre bras ») : essai en travers devant le ventre.
    # (1.28.4, Antoine, 12 déc. : « il est tenu bizarrement […] regarde comment les gens ils tiennent des arcs ») : la tenue
    # des archers au repos, « prêt à tirer » (low ready) : bras de l'arc détendu, un peu devant, l'arc incliné vers l'avant
    # comme si la flèche visait le sol devant soi (branche du haut vers l'avant, à 50° de la verticale), la corde tournée
    # vers soi. Retenue parmi 270 tenues de ce genre mesurées sur les 4 arcs de la forge : rien d'enfoncé dans le corps au
    # repos, en marchant, en courant, accroupi ni en sautant, rien sous le sol.
    arc0 = poing_oriente("arc", repos_arc, _unite((-0.18, 0.6, -0.78)), _unite((0.285, 0.79, 0.542)))
    # (1.26.1, Antoine : « l'arc bandé est dégueulasse comme avant ») : la visée d'Epic Fight (biped/combat/bow_aim_mid,
    # GPL-3.0) passée en miroir (Epic Fight tient l'arc de la main gauche, le pantin de la droite) : le bras de l'arc tendu
    # vers la cible, le corps tourné d'un tiers, la tête vers la cible ; l'arc debout dans le poing, la main gauche à
    # l'encoche comme avant
    EFK = None
    if _os.environ.get("ARC_EF", "1") == "1":
        import epic_fight as _EF
        a_ef = _EF.Anim("bow_aim_mid")
        k_ef = _EF.vers_pantin(a_ef.monde(a_ef.duree), haut_seul=True)
        EFK = _miroir_cles({o: {"rotation": tuple(v["rotation"]), "position": tuple(v["position"])} for o, v in k_ef.items()})
        Rc = BC.mm(BC.mm(BC.mat(EFK["racine"]["rotation"]), BC.mat(EFK["corps_bas"]["rotation"])),
                   BC.mat(EFK["corps_haut"]["rotation"]))
        corps = lambda v: BC.mv(BC.tr(Rc), v)
        # (1.26.2, Antoine : « je fais un angle droit un peu chelou ») : le corps tourne deux fois moins qu'Epic Fight, et le
        # bras de l'arc est recalculé pour viser droit devant (la flèche passe juste à gauche du visage)
        TOUR = float(_os.environ.get("ARC_TOUR", "1.7"))
        for o in ("racine", "corps_bas", "corps_haut", "tete"):
            EFK[o]["rotation"] = tuple(TOUR * v for v in EFK[o]["rotation"])
        VX = float(_os.environ.get("ARC_VX", "0.0"))
        Rc = BC.mm(BC.mm(BC.mat(EFK["racine"]["rotation"]), BC.mat(EFK["corps_bas"]["rotation"])),
                   BC.mat(EFK["corps_haut"]["rotation"]))
        corps = lambda v: BC.mv(BC.tr(Rc), v)
        vise = corps(_unite((VX, 0.06, -1.0)))
        meilleur = None
        for xr in range(-130, -49, 1):
            for yr in range(-60, 61, 1):
                d_ = direction_main((float(xr), float(yr), 0.0))
                sc = sum(p_ * q_ for p_, q_ in zip(d_, vise))
                if meilleur is None or sc > meilleur[0]:
                    meilleur = (sc, xr, yr)
        bras["bras_droit_haut"] = {"rotation": (float(meilleur[1]), float(meilleur[2]), 0.0),
                                   "position": EFK["bras_droit_haut"]["position"]}
        arc = poing_oriente("arc", bras["bras_droit_haut"]["rotation"], corps(HAUT), corps((0.0, 0.0, 1.0)))
    # (Antoine : « voir l'arc devant et vraiment tirer la corde ») : la main gauche va chercher l'encoche de la flèche
    # (modèle _tension_2), coude plié et levé vers l'arrière, comme un archer
    encoche = point_objet("arc", bras["bras_droit_haut"], arc, (23.6, 9.75, 8.0))
    # coude gauche en arrière et à peine levé (plus d'angle droit en l'air)
    g_haut, g_bas = globals()["bras"]("gauche", encoche, corps(_unite((-0.55, -0.05, 0.85))))
    bras["bras_gauche_haut"] = {"rotation": g_haut, "position": (0.0, 0.0, 0.0)}
    bras["bras_gauche_bas"] = {"rotation": g_bas, "position": (0.0, 0.0, 0.0)}

    def melange(a, b, u):
        return tuple(x + (y - x) * u for x, y in zip(a, b))

    def lisse(u):
        u = max(0.0, min(1.0, u))
        return u * u * (3 - 2 * u)

    def pistes_arc(u_bras, souffle=0.0):
        """u_bras : 0 repos → 1 bandé."""
        r = {}
        r["bras_droit_haut"] = {"rotation": melange(repos_arc, bras["bras_droit_haut"]["rotation"], u_bras),
                                "position": melange((0, 0, 0), bras["bras_droit_haut"]["position"], u_bras)}
        g = bras["bras_gauche_haut"]["rotation"]
        r["bras_gauche_haut"] = {"rotation": melange(repos_g, (g[0] + souffle, g[1], g[2]), u_bras),
                                 "position": melange((0, 0, 0), bras["bras_gauche_haut"]["position"], u_bras)}
        r["bras_droit_bas"] = {"rotation": (0.0, 0.0, 0.0)}
        r["bras_gauche_bas"] = {"rotation": melange(repos_gb, bras["bras_gauche_bas"]["rotation"], u_bras)}
        # (1.28.2, Antoine, 12 déc. : « quand on passe à tirer, l'arc va vraiment à travers tout le corps ») : le poing
        # tourne par le plus court chemin (slerp) ; le mélange des angles un à un faisait passer l'arc dans le corps
        r["poing_droit"] = {"rotation": BC.euler(_slerp(BC.mat(arc0["rotation"]), BC.mat(arc["rotation"]), u_bras)),
                            "position": melange(arc0["position"], arc["position"], u_bras)}
        if EFK is None:
            r["racine"] = {"rotation": (0.0, PROFIL * u_bras, 0.0)}
            r["tete"] = {"rotation": (0.0, -PROFIL * u_bras, 0.0)}
            return r
        for o in ("racine", "corps_bas", "corps_haut", "tete"):
            r[o] = {"rotation": melange((0.0, 0.0, 0.0), EFK[o]["rotation"], u_bras)}
        return r

    def ecrire(nom, T, boucle, f):
        ts = [round(i * 0.05, 4) for i in range(int(round(T / 0.05)) + 1)]
        img = [(t, f(t)) for t in ts]
        pistes = {}
        for o in img[0][1]:
            pistes[o] = {}
            for canal in img[0][1][o]:
                pistes[o][canal] = Lin((t, k[o][canal]) for t, k in img)
        _remplacer(_animation_mods(nom, T, boucle, pistes))
        _remplacer(_animation_mods(nom + "_gauche", T, boucle, miroir(pistes)))

    ecrire("viser_arc", 1.0, "hold", lambda t: pistes_arc(lisse(t / 0.2)))
    ecrire("viser_arc_tenu", 3.0, "loop", lambda t: pistes_arc(1.0, 0.6 * _m.sin(2 * _m.pi * t / 3.0)))
    ecrire("tir_arc", 0.5, "once", lambda t: pistes_arc(1.0 - lisse((t - 0.15) / 0.35)))

    # arbalète : chargée en joue (CROSSBOW_HOLD), et pendant qu'on la charge (CROSSBOW_CHARGE)
    tenue = bras_jeu((-_m.pi / 2 + 0.1, -0.3, 0.0), (-1.5, 0.6, 0.0))
    vers = direction_main(tenue["bras_droit_haut"]["rotation"])
    vise = poing_oriente("arbalete", tenue["bras_droit_haut"]["rotation"], _unite((vers[0], 0.0, vers[2])), HAUT)
    rep_arb = poing_oriente("arbalete", repos_d, (0.0, 0.0, -1.0), HAUT)

    def pistes_vise(u, souffle=0.0):
        r = {}
        for o in ("bras_droit_haut", "bras_gauche_haut"):
            k = tenue[o]["rotation"]
            r0 = repos_d if o == "bras_droit_haut" else repos_g
            r[o] = {"rotation": melange(r0, (k[0] + souffle, k[1], k[2]), u),
                    "position": melange((0, 0, 0), tenue[o]["position"], u)}
        r["bras_droit_bas"] = {"rotation": (0.0, 0.0, 0.0)}
        r["bras_gauche_bas"] = {"rotation": (0.0, 0.0, 0.0)}
        r["poing_droit"] = {"rotation": melange(rep_arb["rotation"], vise["rotation"], u),
                            "position": melange(rep_arb["position"], vise["position"], u)}
        return r
    ecrire("viser_arbalete", 3.0, "loop", lambda t: pistes_vise(1.0, 0.4 * _m.sin(2 * _m.pi * t / 3.0)))

    def pistes_charge(t):
        g = min(1.0, t / 1.25)
        u = lisse(t / 0.15)
        cb = bras_jeu((-0.97079635, -0.8, 0.0), (-0.97079635 + (-_m.pi / 2 + 0.97079635) * g, 0.4 + 0.45 * g, 0.0))
        dr = cb["bras_droit_haut"]["rotation"]
        vers_ = direction_main(dr)
        q = poing_oriente("arbalete", dr, _unite((vers_[0], 0.35, vers_[2])), _unite((0.0, 0.6, 0.8)))
        r = {}
        for o in ("bras_droit_haut", "bras_gauche_haut"):
            r0 = repos_d if o == "bras_droit_haut" else repos_g
            r[o] = {"rotation": melange(r0, cb[o]["rotation"], u), "position": melange((0, 0, 0), cb[o]["position"], u)}
        r["bras_droit_bas"] = {"rotation": (0.0, 0.0, 0.0)}
        r["bras_gauche_bas"] = {"rotation": (0.0, 0.0, 0.0)}
        r["poing_droit"] = {"rotation": melange(rep_arb["rotation"], q["rotation"], u),
                            "position": melange(rep_arb["position"], q["position"], u)}
        return r
    ecrire("charger_arbalete", 1.25, "hold", pistes_charge)
    return arc0, rep_arb


_TENUES_OBJET = {}      # famille → clés du poing droit au repos (arc, arbalète)


def item_depuis_poing(k):
    """Clés du poing droit → valeurs rightItem du jeu (inverse de better_combat.vers_pantin)."""
    Q = BC.mat(k["rotation"])
    p = k.get("position", (0.0, 0.0, 0.0))
    w = (-p[0], p[1], p[2])
    Ri = BC.mm(BC.TENUE_INV, BC.mm(Q, BC.TENUE))
    pos = BC.mv(BC.TENUE_INV, BC.add(BC.sub(w, (0.0, 0.0, -2.0)), BC.mv(Q, (0.0, 0.0, -2.0))))
    return list(pos) + list(BC.angles_jeu(Ri))


def poing_repos(f):
    """Clés du poing droit au repos pour la famille (arc et arbalète orientés, bâton remonté dans la main), ou None."""
    if f in _TENUES_OBJET:
        return _TENUES_OBJET[f]
    leve = ARMES.get(f, {}).get("leve")
    if leve:
        return {"rotation": (0.0, 0.0, 0.0), "position": BC.vers_pantin(
            {**{q: [0] * 6 for q in BC.PARTIES}, "rightArm": [-5, 2, 0, 0, 0, 0], "leftArm": [5, 2, 0, 0, 0, 0],
             "rightLeg": [-1.9, 12, 0.1, 0, 0, 0], "leftLeg": [1.9, 12, 0.1, 0, 0, 0],
             "rightItem": [0.0, 0.0, leve, 0.0, 0.0, 0.0]})["poing_droit"]["position"]}
    return None


def variante_mods(mv_, nom, f, ecu=False, mains=None):
    """Mouvement mv_ (repos, marche...) avec l'arme de la famille f : bras du jeu ou pose à deux mains de Better Combat."""
    T, boucle, base = BASE[mv_]
    pistes = _copy.deepcopy(base)
    F = ARMES.get(f, {})
    pose = F.get("pose") if not ecu else None
    ts = _temps(T, boucle)
    mains = mains_de(f, ecu) if mains is None else mains
    if pose:
        fixe, _ = _pose_bc_fixe(pose, f)
        kk = {o: (k["rotation"], k["position"]) for o, k in fixe.items()}
        kk.update(pose_garde(f) or {})
        kk = garde_sol(kk, f)
        for o, k in kk.items():
            pistes[o] = {"rotation": k[0], "position": k[1]}
    else:
        for cote, lettre in (("droit", "d"), ("gauche", "g")):
            if lettre not in mains:
                continue
            haut, bas = [], []
            for t in ts:
                h, b = tenue_du_jeu(mv_, t, cote, _f_cote(f, cote, ecu))
                haut.append((t, h))
                bas.append((t, b))
            pistes["bras_%s_haut" % cote] = {"rotation": Lin(haut)}
            pistes["bras_%s_bas" % cote] = {"rotation": Lin(bas)}
        pr = poing_repos(f) if "d" in mains else None
        if pr is not None:
            pistes["poing_droit"] = {"rotation": pr["rotation"], "position": pr["position"]}
        pm = pose_magie(f) if "d" in mains else None
        if pm:
            for o, (r, p) in pm.items():
                pistes[o] = {"rotation": r, "position": p}
    return _remplacer(_animation_mods(mv_ + "_" + nom, T, boucle, pistes))


def _animation_mods(nom, T, boucle, pistes):
    return _animation(nom, T, boucle, pistes)


def courant_de(f, ecu=False):
    """État courant (valeurs du jeu) avant et après un coup : la pose de repos de la famille."""
    F = ARMES.get(f, {})
    pose = F.get("pose") if not ecu else None
    cour = {}
    if pose:
        _, bc = _pose_bc_fixe(pose, f)
        for p in ("rightArm", "leftArm", "rightItem", "leftItem"):
            cour[p] = bc[p]
        return cour
    else:
        mains = mains_de(f, ecu)
        for cote, p, lettre in (("droit", "rightArm", "d"), ("gauche", "leftArm", "g")):
            if lettre in mains:
                h, _ = tenue_du_jeu("repos", 0.0, cote, _f_cote(f, cote, ecu))
            else:
                h = _val("repos", "bras_%s_haut" % cote, "rotation", 0.0)
            cour[p] = BC.depuis_pantin_bras(h, (0.0, 0.0, 0.0), cote)
    pr = poing_repos(f)
    if pr is not None:
        cour["rightItem"] = item_depuis_poing(pr)
    X = ecart_de(f)
    if X is not None:
        # au repos, l'arme garde son propre réglage : dans les valeurs du mod, c'est l'écart lui-même
        cour["rightItem"] = [0.0, 0.0, 0.0] + list(BC.angles_jeu(X))
    return cour


def coup_mods(nom, f, anim, miroir, haut, ecu=False):
    """Coup de Better Combat joué comme dans le jeu (vitesse en trois temps), jusqu'au retour au repos."""
    F = ARMES[f]
    a = anim_bc(anim)
    L = F["recharge"]
    T = BC.duree_coup(a, L)
    cour = courant_de(f, ecu)
    # instants : toutes les 25 ms, plus chaque clé du fichier (les coups de Better Combat sont très rapides à l'armé)
    ts = set(round(i * 0.025, 4) for i in range(int(T / 0.025) + 1))
    ticks = sorted(set(k[0] for c in a.canaux.values() for k in c) | {a.fin, a.arret})
    for tk in ticks:
        lo, hi = 0.0, T
        for _ in range(40):
            mi = (lo + hi) / 2
            if BC.tick_anim(a, mi, L) >= tk:
                hi = mi
            else:
                lo = mi
        ts.add(round(hi, 4))
    ts = sorted(t for t in ts if t <= T + 1e-6)
    images = []
    for t in ts:
        u = BC.tick_anim(a, t, L)
        images.append((t, BC.vers_pantin(BC.pose(a, u, cour, miroir), haut_seul=haut, ecart=ecart_de(f))))
    pistes = {}
    for o in images[0][1]:
        pistes[o] = {}
        for canal in ("rotation", "position"):
            pistes[o][canal] = Lin((t, k[o][canal]) for t, k in images)
    return _remplacer(_animation_mods(nom, round(T, 3), "once", pistes))


def mort_mods(f):
    """La chute de 1.24.0 partait de l'ancienne garde (jambe de côté) : elle part maintenant de la pose de repos de la famille
    (celle du jeu / de Better Combat) et rejoint la chute en 0,7 s."""
    nom = "mort_" + f
    T, b, p = BASE[nom]
    _, _, pr = BASE["repos_" + f]
    ts = _temps(T, b)
    pistes = {}
    for o in set(p) | set(pr):
        for canal in ("rotation", "position"):
            if p.get(o, {}).get(canal) is None and pr.get(o, {}).get(canal) is None:
                continue
            r0 = _val("repos_" + f, o, canal, 0.0)
            vals = []
            for t in ts:
                u = min(1.0, t / 0.7)
                w = u * u * (3 - 2 * u)
                m = _val(nom, o, canal, t)
                vals.append((t, tuple(a + (c - a) * w for a, c in zip(r0, m))))
            pistes.setdefault(o, {})[canal] = Lin(vals)
    _remplacer(_animation(nom, T, b, pistes))



# ------------------------------------------------------------------ (8 déc., 5e retour : « fais pas que Better Combat… dans une
# version un peu plus humaine ») coups d'Epic Fight 1.20.1 (GPL-3.0, outils/epic_fight/LICENCE.md) : tout le corps travaille
# (pas, genoux pliés, hanches qui tournent), la lame part du bon côté. Lus tels quels (epic_fight.py) et joués à leur vitesse.
import epic_fight as EF

# animation → (convertTime, antic, contact, recovery) d'Animations.java (BasicAttackAnimation)
EF_TEMPS = {
    "sword_auto1": (0.1, 0.0, 0.1, 0.4), "sword_auto2": (0.1, 0.05, 0.15, 0.4), "sword_auto4": (0.13, 0.05, 0.15, 0.4),
    "greatsword_auto1": (0.25, 0.15, 0.25, 0.65), "greatsword_auto2": (0.1, 0.5, 0.65, 1.5),
    "spear_onehand_auto": (0.1, 0.35, 0.45, 0.75), "spear_twohand_auto1": (0.1, 0.2, 0.3, 0.45),
    "spear_twohand_auto2": (0.1, 0.2, 0.3, 0.7), "axe_auto1": (0.15, 0.05, 0.15, 0.7), "axe_auto2": (0.15, 0.05, 0.15, 0.85),
    "longsword_auto1": (0.1, 0.25, 0.35, 0.5), "longsword_auto2": (0.15, 0.2, 0.3, 0.45),
    "longsword_auto3": (0.05, 0.2, 0.3, 1.0), "tachi_auto1": (0.1, 0.35, 0.4, 0.55), "tachi_auto2": (0.15, 0.2, 0.3, 0.5),
    "tachi_auto3": (0.15, 0.2, 0.3, 0.85), "uchigatana_auto1": (0.05, 0.15, 0.25, 0.3),
    "uchigatana_auto2": (0.05, 0.2, 0.3, 0.3), "uchigatana_auto3": (0.1, 0.15, 0.25, 0.5),
    "dagger_auto1": (0.05, 0.05, 0.15, 0.25), "dagger_auto2": (0.05, 0.0, 0.1, 0.25), "dagger_auto3": (0.05, 0.2, 0.25, 0.4),
    "fist_auto1": (0.08, 0.05, 0.15, 0.15), "fist_auto2": (0.08, 0.05, 0.15, 0.15), "fist_auto3": (0.08, 0.05, 0.15, 0.5),
    "trident_auto1": (0.3, 0.05, 0.16, 0.45), "trident_auto2": (0.05, 0.25, 0.36, 0.55),
}
# combos par famille (coup 1 = coupe droite devant soi quand l'arme en a une ; jamais de coup de bas en haut) ; la magie ne
# frappe pas au corps à corps (Antoine : « tout ce qui est de magie, faut pas que tu puisses les taper au corps à corps »)
EF_COMBOS = {
    "epee": ["sword_auto4", "sword_auto1", "sword_auto2"],
    "rapiere": ["dagger_auto1", "sword_auto2", "spear_onehand_auto"],
    "espadon": ["greatsword_auto1", "greatsword_auto2"],
    "katana": ["uchigatana_auto1", "uchigatana_auto2", "uchigatana_auto3"],
    # (1.26.1, Antoine : « le dory […] il faut aussi qu'il ait des attaques de lance ») : un vrai piqué à deux mains d'abord
    "lance": ["trident_auto1", "spear_twohand_auto1", "spear_twohand_auto2"],
    "hast": ["longsword_auto1", "longsword_auto2", "spear_twohand_auto1"],
    "hache": ["axe_auto1", "axe_auto2"],
    # (1.26.1, Antoine : les coups de la hache barbue « sur toutes les armes » : toutes les haches frappent comme elle)
    "grandehache": ["axe_auto1", "axe_auto2", "greatsword_auto2"],
    "masse": ["axe_auto1", "axe_auto2", "sword_auto4"],
    "maillet": ["greatsword_auto1", "greatsword_auto2"],
    "fleau": ["axe_auto1", "axe_auto2", "sword_auto4"],
    "dague": ["dagger_auto1", "dagger_auto2", "dagger_auto3"],
    "katar": ["fist_auto1", "fist_auto2", "fist_auto3"],
    "poings": ["fist_auto1", "fist_auto2", "fist_auto3"],
    "arc": ["fist_auto1", "fist_auto2"],
    "arbalete": ["fist_auto1", "fist_auto2"],
    "fronde": ["fist_auto1", "fist_auto2"],
    "baton": [], "focus": [], "orbe": [], "livre": [],
}
EF_ECU = {"lance": ["spear_onehand_auto"]}
MAGIE = ("baton", "focus", "orbe", "livre")
RETOUR = 0.3           # après le geste, retour en fondu à la pose de repos de la famille


def cles_repos(f, ecu=False):
    """Clés de la pose de repos de la famille (comme variante_mods au temps 0) : os → (rotation, position)."""
    T, b, p = BASE["repos"]
    k = {}
    for o in ("racine", "corps_bas", "corps_haut", "tete", "bras_droit_haut", "bras_droit_bas", "bras_gauche_haut",
              "bras_gauche_bas", "jambe_droite_haut", "jambe_droite_bas", "jambe_gauche_haut", "jambe_gauche_bas",
              "poing_droit", "poing_gauche"):
        k[o] = (_val("repos", o, "rotation", 0.0), _val("repos", o, "position", 0.0))
    if not ecu:
        for o, v in repos_famille(f).items():
            k[o] = v
    else:
        for cote in ("droit", "gauche"):
            h, b_ = tenue_du_jeu("repos", 0.0, cote, _f_cote(f, cote, ecu))
            k["bras_%s_haut" % cote] = (h, (0.0, 0.0, 0.0))
            k["bras_%s_bas" % cote] = (b_, (0.0, 0.0, 0.0))
        pr = poing_repos(f)
        if pr is not None:
            k["poing_droit"] = (tuple(pr["rotation"]), tuple(pr["position"]))
    return k


def _melange_cle(a, b, u):
    """Mélange de deux clés (rotation, position) : rotation par le plus court chemin (slerp), position linéaire."""
    R = _slerp(BC.mat(a[0]), BC.mat(b[0]), u)
    return (BC.euler(R), tuple(x + (y - x) * u for x, y in zip(a[1], b[1])))


def _effets(evts):
    return {"name": "Effects", "type": "effect", "keyframes": [
        {"channel": "timeline", "data_points": [{"script": v}], "uuid": uid(), "time": round(t, 4), "color": -1,
         "interpolation": "linear"} for t, v in evts]}



# ------------------------------------------------------------------ rien ne touche le sol (règle d'Antoine) : les deux bouts de
# l'arme (mesurés sur les modèles de la forge v3d, repère du poing : poignée en (0, 0, -2)) restent au-dessus du sol ; sinon le
# poignet relève l'arme autour de la poignée, juste ce qu'il faut
BOUTS = {
    'epee': ((0.4, 4.4, -21.3), (-0.2, -0.1, -21.0), (-0.4, 4.4, -21.3), (0.7, 1.8, 4.7), (0.7, -5.1, 1.8), (0.7, 3.0, 4.6), (-0.7, 1.8, 4.7), (-0.7, -5.3, 0.2), (-0.7, -5.1, 1.8), (-1.8, 1.3, -2.4), (-0.7, 8.8, -6.0), (-0.7, 4.0, 3.7), (0.7, 8.8, -6.0), (0.7, 4.0, 3.7), (0.2, -0.1, -21.0), (0.7, -5.3, 0.2), (1.8, 1.3, -2.4)),
    'rapiere': ((0.5, 2.0, 4.5), (0.5, 2.8, 4.5), (-0.5, 2.0, 4.5), (0.2, 0.0, -25.1), (-0.2, -0.4, -25.1), (-0.2, 0.0, -25.1), (-0.5, -5.2, -2.5), (-0.5, -5.2, -2.1), (-1.2, 1.3, -2.8), (-0.5, 8.7, -3.3), (-0.5, 3.6, 3.7), (0.5, -5.2, -2.1), (0.5, 8.7, -3.3), (0.5, 3.6, 3.7), (0.2, -0.4, -25.1), (0.5, -5.2, -2.5), (1.2, 1.3, -2.8)),
    'espadon': ((0.7, 3.1, 6.3), (0.7, 2.0, 6.4), (-0.7, 3.1, 6.3), (-0.2, -0.6, -27.6), (0.2, -0.2, -27.6), (0.2, -0.6, -27.6), (-0.2, -3.9, -24.4), (-0.7, -7.5, -2.1), (-0.7, -7.5, -1.8), (-0.2, -0.2, -27.6), (-1.3, 1.2, -2.1), (-0.7, 2.0, 6.4), (-0.2, 3.6, -25.1), (-0.7, 11.0, -3.4), (-0.7, 4.2, 5.5), (0.7, -7.5, -1.8), (0.2, 3.6, -25.1), (0.7, 11.0, -3.4), (0.7, 4.2, 5.5), (0.2, -3.9, -24.4), (0.7, -7.5, -2.1), (1.3, 1.2, -2.1)),
    'katana': ((0.5, 1.4, 6.1), (0.5, 0.9, 5.7), (0.5, 3.6, 5.9), (-0.5, 1.4, 6.1), (0.4, 3.8, -29.2), (-0.1, 3.6, -29.2), (-0.4, 3.8, -29.2), (-0.4, 3.7, -29.2), (-0.0, -1.6, -2.7), (-0.7, 0.7, 5.4), (-1.8, 1.3, -2.1), (0.0, 5.2, -2.5), (-0.5, 4.1, 5.5), (-0.1, 3.1, -28.7), (0.5, 4.1, 5.5), (0.4, 3.7, -29.2), (0.7, 0.7, 5.4), (1.8, 1.3, -2.1)),
    'lance': ((-0.2, 42.2, -21.9), (0.3, 42.6, -21.1), (-0.3, 42.2, -21.9), (0.3, 42.2, -21.9), (0.3, -13.3, 8.5), (0.3, -13.6, 7.9), (-0.3, -13.3, 8.5), (-0.9, -12.8, 6.3), (-0.9, -13.3, 7.4), (-0.9, -12.7, 8.6), (-0.3, 41.5, -22.0), (-1.6, 24.0, -12.2), (-0.9, -11.5, 8.8), (-0.3, 42.6, -21.1), (-0.4, 28.4, -6.6), (0.9, -12.8, 6.3), (0.9, -11.5, 8.8), (0.3, 42.3, -20.5), (0.9, -13.3, 7.4), (0.9, -12.7, 8.6), (0.3, 41.5, -22.0), (1.6, 24.0, -12.2), (0.4, 28.4, -6.6)),
    'hast': ((-0.2, -1.8, -39.0), (-0.3, 44.2, -22.9), (0.2, -1.8, -39.0), (0.9, 4.2, 16.8), (0.9, 2.8, 16.9), (-0.9, 4.2, 16.8), (-0.2, -11.9, -29.0), (-0.7, -17.1, -19.4), (-0.9, 0.7, 15.7), (-0.2, -1.0, -39.1), (-1.8, -0.2, -15.6), (-0.9, 2.8, 16.9), (-0.3, 44.6, -22.1), (-0.3, 44.3, -21.4), (0.7, -17.1, -19.4), (0.9, 0.7, 15.7), (0.2, -1.0, -39.1), (0.3, 44.6, -22.1), (0.3, 44.3, -21.4), (0.2, -11.9, -29.0), (1.8, -0.2, -15.6), (0.3, 44.2, -22.9)),
    'hache': ((0.7, -0.6, 4.0), (0.7, 0.8, 4.1), (0.7, -1.5, 3.3), (-0.7, -0.6, 4.0), (-0.2, 7.3, -23.7), (1.1, 16.1, -14.2), (-0.2, 6.6, -23.8), (0.2, 7.3, -23.7), (-0.2, 5.2, -22.9), (-0.7, -1.8, 1.9), (-0.7, -1.5, 3.3), (-1.4, 12.2, -13.0), (-0.7, 0.8, 4.1), (-1.1, 16.1, -14.2), (-1.0, 16.8, -10.7), (-1.0, 16.3, -10.1), (0.7, -1.8, 1.9), (0.2, 8.1, -23.0), (1.0, 16.8, -10.7), (1.0, 16.3, -10.1), (0.2, 5.2, -22.9), (0.2, 6.6, -23.8), (1.4, 12.2, -13.0)),
    'grandehache': ((-0.2, -19.5, -19.3), (0.2, 15.1, -22.3), (0.2, -19.5, -19.3), (0.9, 4.6, 11.3), (0.9, 2.2, 11.9), (0.9, 6.1, 9.3), (-0.9, 4.6, 11.3), (-0.9, -0.4, 9.9), (-0.2, 15.1, -22.3), (-1.8, -0.2, -15.7), (-0.9, 2.2, 11.9), (-0.2, 16.5, -21.4), (-0.9, 17.2, -13.7), (0.2, -18.4, -7.7), (0.2, 16.5, -21.4), (0.2, 17.3, -12.7), (0.9, -0.4, 9.9), (1.8, -0.2, -15.7), (0.9, 17.2, -13.7)),
    'masse': ((-0.7, -0.7, 4.1), (-0.7, -1.6, 3.4), (0.7, -0.7, 4.1), (0.2, 13.8, -13.1), (-0.2, 12.8, -13.9), (-0.2, 13.8, -13.1), (-0.5, 6.6, -12.1), (-0.7, -2.0, 1.9), (-0.2, 12.1, -13.9), (-3.9, 9.5, -8.0), (-0.7, 0.8, 4.3), (-0.2, 14.0, -12.4), (-0.5, 12.3, -5.6), (0.2, 14.0, -12.4), (0.5, 12.3, -5.6), (0.5, 6.6, -12.1), (0.7, -2.0, 1.9), (0.7, -1.6, 3.4), (0.2, 12.1, -13.9), (3.9, 9.5, -8.0), (0.7, 0.8, 4.3)),
    'maillet': ((1.1, 3.8, 10.0), (1.1, 5.5, 9.0), (-1.1, 0.1, 9.5), (-1.1, 3.8, 10.0), (-4.2, -2.3, -17.6), (4.2, 13.2, -18.6), (-4.2, -12.3, -16.3), (4.2, -2.3, -17.6), (-4.7, -13.1, -15.4), (-4.2, 13.2, -18.6), (-7.1, 0.5, -12.6), (-1.1, 2.0, 10.1), (-4.7, 14.2, -17.8), (-4.7, 14.4, -15.3), (-1.1, 5.5, 9.0), (-3.7, -12.3, -16.3), (-3.7, -13.1, -15.4), (1.1, 0.1, 9.5), (3.7, 13.2, -18.6), (1.1, 2.0, 10.1), (3.7, 14.2, -17.8), (3.7, 14.4, -15.3), (4.7, -13.1, -15.4), (7.1, 0.5, -12.6), (4.7, 14.2, -17.8), (4.7, 14.4, -15.3)),
    'fleau': ((11.3, 2.0, 3.3), (11.3, 2.0, 2.9), (7.4, 2.2, 6.1), (10.3, -0.5, 3.5), (10.3, 5.0, 3.0), (-1.0, 2.7, -5.6), (-1.1, 3.1, 5.0), (-1.0, -0.2, -4.9), (-1.0, 3.3, -5.2), (-0.7, 0.7, 5.2), (-1.2, 1.1, -3.7), (-0.7, 1.9, 6.0), (-0.9, 4.1, 3.2), (-0.7, 4.2, 4.9), (6.8, -1.9, 3.2), (7.4, -1.9, 3.6), (1.0, 2.7, -5.6), (1.0, 3.3, -5.2), (6.8, 6.5, 2.9), (7.4, 0.5, -5.1), (10.3, -0.5, 3.1), (9.9, -0.9, 3.5), (7.4, 2.5, -5.3)),
    'dague': ((0.6, 1.9, 3.9), (0.6, 2.8, 3.8), (-0.6, 1.9, 3.9), (0.0, 0.9, -15.0), (-0.0, 0.5, -14.9), (-0.2, 0.7, -15.0), (0.2, 0.7, -15.0), (-0.6, -1.9, -2.1), (-0.6, 0.7, 3.1), (-1.8, 1.3, -2.1), (-0.5, 1.9, -14.1), (-0.6, 5.6, -2.0), (-0.6, 3.8, 2.9), (0.6, 0.7, 3.1), (0.5, 1.9, -14.1), (0.6, 5.6, -2.0), (0.6, 3.7, 3.0), (0.6, -1.9, -2.1), (1.8, 1.3, -2.1), (0.6, 3.8, 2.9)),
    'katar': ((-0.5, 4.2, -2.4), (-0.5, 4.2, 2.4), (0.5, 4.2, -2.4), (0.1, -12.1, -0.1), (-0.1, -12.1, 0.1), (0.4, -12.1, -0.1), (-0.4, -12.1, -0.1), (-0.4, -12.1, 0.1), (-0.7, -0.5, -0.4), (0.4, -12.1, 0.1), (0.7, -0.5, -0.4), (0.5, 3.6, 2.4), (0.5, 4.2, 2.4)),
    'baton': ((-5.6, 8.8, -12.6), (-1.0, -13.2, 7.0), (-0.4, -13.2, 8.5), (-5.0, 9.5, -13.8), (-6.0, 9.4, -3.3), (-1.0, -12.3, 8.7), (-1.1, 12.0, -15.9), (-6.0, 12.5, -5.0), (1.0, -13.2, 7.0), (0.4, -13.6, 7.8), (0.4, -13.2, 8.5), (1.1, 10.8, -16.7), (1.0, -12.3, 8.7), (1.1, 12.0, -15.9), (-2.5, 14.3, -5.9), (5.6, 8.8, -12.6), (5.0, 9.5, -13.8), (5.0, 10.2, -13.4), (0.5, 12.1, -4.7)),
    'focus': ((-0.5, 0.3, 4.2), (0.5, 0.3, 4.2), (-0.5, -0.8, 3.5), (0.5, 10.9, -17.1), (-0.5, 10.9, -17.1), (0.5, 12.4, -16.3), (-4.6, 8.6, -13.5), (-1.6, -0.4, 2.9), (-2.1, 9.9, -16.3), (-4.6, 9.8, -11.9), (-1.6, 0.7, 3.5), (-2.1, 12.1, -15.0), (-4.6, 10.4, -12.5), (2.1, 9.9, -16.3), (0.5, -0.8, 3.5), (0.4, 0.9, 3.9), (4.6, 8.6, -13.5), (1.6, -0.4, 2.9), (4.6, 9.8, -11.9), (1.6, 0.7, 3.5), (2.1, 12.1, -15.0), (4.6, 10.4, -12.5)),
}
SOL_MIN = 1.0
_PARENT_OS = {"racine": None, "corps_bas": "racine", "corps_haut": "corps_bas", "tete": "corps_haut",
              "bras_droit_haut": "corps_haut", "bras_droit_bas": "bras_droit_haut", "poing_droit": "bras_droit_bas",
              "bras_gauche_haut": "corps_haut", "bras_gauche_bas": "bras_gauche_haut", "poing_gauche": "bras_gauche_bas"}


def _monde(k, os_):
    """Position et rotation monde d'un os (clés {os: (rotation, position)}), comme le dessine le pantin."""
    chaine = []
    o = os_
    while o is not None:
        chaine.append(o)
        o = _PARENT_OS[o]
    P, R = (0.0, 0.0, 0.0), BC.mat((0.0, 0.0, 0.0))
    for o in reversed(chaine):
        r, p = k.get(o, ((0.0, 0.0, 0.0), (0.0, 0.0, 0.0)))
        par = _PARENT_OS[o]
        piv = BC.PIVOT[o]
        ppar = BC.PIVOT[par] if par else (0.0, 0.0, 0.0)
        loc = (piv[0] - ppar[0] - p[0], piv[1] - ppar[1] + p[1], piv[2] - ppar[2] + p[2])
        if par is None:
            P, R = loc, BC.mat(r)
        else:
            P, R = BC.add(P, BC.mv(R, loc)), BC.mm(R, BC.mat(r))
    return P, R


def _rot_axe(ax, a):
    x, y, z = ax
    c, s, C = _m.cos(a), _m.sin(a), 1 - _m.cos(a)
    return [[c + x * x * C, x * y * C - z * s, x * z * C + y * s], [y * x * C + z * s, c + y * y * C, y * z * C - x * s],
            [z * x * C - y * s, z * y * C + x * s, c + z * z * C]]


def garde_sol(k, f):
    """Relève l'arme tenue en main droite si un de ses bouts passe sous le sol (k modifié en place)."""
    if f not in BOUTS or "poing_droit" not in k:
        return k
    for _ in range(6):
        Pp, Rp = _monde(k, "poing_droit")
        G = BC.add(Pp, BC.mv(Rp, (0.0, 0.0, -2.0)))
        bas = None
        for e in BOUTS[f]:
            E = BC.add(Pp, BC.mv(Rp, e))
            if E[1] < SOL_MIN and (bas is None or E[1] < bas[1]):
                bas = E
        if bas is None:
            return k
        v = BC.sub(bas, G)
        n = _m.sqrt(sum(x * x for x in v))
        ax = (-v[2], 0.0, v[0])      # v × haut : tourner autour de cet axe lève v
        na = _m.sqrt(ax[0] ** 2 + ax[2] ** 2)
        if na < 1e-6 or n < 1e-6:
            return k
        ax = (ax[0] / na, 0.0, ax[2] / na)
        voulu = _m.asin(max(-1.0, min(1.0, (SOL_MIN + 0.2 - G[1]) / n)))
        a = voulu - _m.asin(max(-1.0, min(1.0, v[1] / n)))
        if a <= 0:
            return k
        R2 = BC.mm(_rot_axe(ax, a), Rp)
        Pb, Rb = _monde(k, "bras_droit_bas")
        Q = BC.mm(BC.tr(Rb), R2)
        pos = BC.sub(G, BC.mv(R2, (0.0, 0.0, -2.0)))
        loc = BC.sub(BC.mv(BC.tr(Rb), BC.sub(pos, Pb)), BC.sub(BC.PIVOT["poing_droit"], BC.PIVOT["bras_droit_bas"]))
        k["poing_droit"] = (BC.euler(Q), (-loc[0], loc[1], loc[2]))
    return k

# (1.26.2, Antoine : « essaye vraiment qu'à chaque fois quand on rengaine, dégaine, ça ne rentre pas dans le corps ») : boîtes
# du corps (repère de chaque os, pixels, un demi-pixel de marge) et correction de l'arme tenue qui les traverse
_CORPS = {"corps_bas": ((-4.5, 12.0, -2.5), (4.5, 18.0, 2.5)), "corps_haut": ((-4.5, 17.5, -2.5), (4.5, 24.0, 2.5)),
          "tete": ((-4.5, 24.0, -4.5), (4.5, 32.5, 4.5)),
          "jambe_droite_haut": ((-0.5, 0.0, -2.5), (4.5, 12.0, 2.5)), "jambe_gauche_haut": ((-4.5, 0.0, -2.5), (0.5, 12.0, 2.5))}


def _echantillons(f):
    """Points de l'arme dans le repère du poing : ses bouts et des points vers eux depuis la prise."""
    G = (0.0, 0.0, -2.0)
    pts = []
    for e in BOUTS.get(f, ()):
        for u in (0.35, 0.6, 0.8, 1.0):
            pts.append(tuple(g + (x - g) * u for g, x in zip(G, e)))
    return pts


def _dans_corps(k, pts_monde):
    n = 0
    for o, (lo, hi) in _CORPS.items():
        if o.startswith("jambe"):
            P, R = _monde(k, "racine")
            piv, ppar = BC.PIVOT[o], (0.0, 0.0, 0.0)
            base = BC.add(P, BC.mv(R, piv))
        else:
            base, R = _monde(k, o)
            piv = BC.PIVOT[o]
        for q in pts_monde:
            l = BC.add(BC.mv(BC.tr(R), BC.sub(q, base)), piv)
            if all(a_ < x < b_ for a_, x, b_ in zip(lo, l, hi)):
                n += 1
    return n


_AXES_HC = [_unite(v) for v in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1), (1, 1, 0), (-1, 1, 0),
                                (1, -1, 0), (-1, -1, 0), (0, 1, 1), (0, 1, -1), (0, -1, 1), (0, -1, -1), (1, 0, 1),
                                (-1, 0, 1), (1, 0, -1), (-1, 0, -1))]


def _poser_arme(k, R2, G):
    """Poing droit tourné (monde R2) autour de la prise G (monde), comme garde_sol."""
    Pb, Rb = _monde(k, "bras_droit_bas")
    Q = BC.mm(BC.tr(Rb), R2)
    pos = BC.sub(G, BC.mv(R2, (0.0, 0.0, -2.0)))
    loc = BC.sub(BC.mv(BC.tr(Rb), BC.sub(pos, Pb)), BC.sub(BC.PIVOT["poing_droit"], BC.PIVOT["bras_droit_bas"]))
    k["poing_droit"] = (BC.euler(Q), (-loc[0], loc[1], loc[2]))


def hors_corps(images, f):
    """Sort l'arme tenue du corps image par image (rotation la plus petite autour de la prise), puis lisse les corrections."""
    pts = _echantillons(f)
    if not pts:
        return images
    corr = []
    prec = None
    for t, k in images:
        Pp, Rp = _monde(k, "poing_droit")
        G = BC.add(Pp, BC.mv(Rp, (0.0, 0.0, -2.0)))
        monde = lambda R_: [BC.add(Pp, BC.mv(R_, q)) for q in pts]
        if _dans_corps(k, monde(Rp)) == 0:
            corr.append((0.0, 0.0, 0.0))
            prec = None
            continue
        meilleur = None
        for ang in range(10, 181, 10):
            cands = sorted(_AXES_HC, key=lambda ax: -sum(a_ * b_ for a_, b_ in zip(ax, prec)) if prec else 0)
            for ax in cands:
                R2 = BC.mm(_rot_axe(ax, _m.radians(ang)), Rp)
                Pq = BC.sub(G, BC.mv(R2, (0.0, 0.0, -2.0)))
                if _dans_corps(k, [BC.add(Pq, BC.mv(R2, q)) for q in pts]) == 0:
                    meilleur = tuple(a_ * _m.radians(ang) for a_ in ax)
                    break
            if meilleur:
                break
        corr.append(meilleur or (0.0, 0.0, 0.0))
        prec = _unite(meilleur) if meilleur else None
    # la première image (l'arme à sa place de rangement) ne bouge pas : l'arme rangée y est dessinée telle quelle
    corr[0] = (0.0, 0.0, 0.0)
    # lissage (fenêtre de ±3 images) : pas de saut d'une image à l'autre
    n = len(corr)
    lisse = []
    for i in range(n):
        acc, w = [0.0, 0.0, 0.0], 0.0
        for j in range(max(0, i - 3), min(n, i + 4)):
            c = 1.0 / (1 + abs(i - j))
            acc = [a_ + c * b_ for a_, b_ in zip(acc, corr[j])]
            w += c
        v = tuple(a_ / w for a_ in acc)
        if sum(x * x for x in corr[i]) > sum(x * x for x in v):
            v = corr[i]
        lisse.append(v)
    for (t, k), v in zip(images, lisse):
        a_ = _m.sqrt(sum(x * x for x in v))
        if a_ < 1e-6:
            continue
        Pp, Rp = _monde(k, "poing_droit")
        G = BC.add(Pp, BC.mv(Rp, (0.0, 0.0, -2.0)))
        _poser_arme(k, BC.mm(_rot_axe(tuple(x / a_ for x in v), a_), Rp), G)
    return images


def coup_ef(nom, f, anim, haut, ecu=False):
    """Coup d'Epic Fight : fondu depuis la pose de repos (convertTime), l'animation à sa vitesse, retour au repos.
    Événements « impact » (milieu du contact) et « enchainer » (fin de la reprise : le coup suivant peut partir)."""
    a = EF.Anim(anim)
    conv, antic, contact, recup = EF_TEMPS[anim]
    # après la reprise, Epic Fight ramène le corps à SA pose de repos (lance debout la pointe en bas, sabre le long de la
    # jambe) : on n'en garde que le début, puis on rejoint la nôtre
    D = min(a.duree, recup + 0.1)
    T = round(conv + D + RETOUR, 3)
    repos = garde_sol(cles_repos(f, ecu), f)
    ts = set(round(i * 0.025, 4) for i in range(int(T / 0.025) + 1))
    for t_ in a.cles["Root"][0]:
        if 0 <= t_ <= D:
            ts.add(round(conv + t_, 4))
    ts.add(T)
    ts = sorted(t for t in ts if t <= T + 1e-6)
    ecart = ecart_de(f)
    images = []
    debut = EF.vers_pantin(a.monde(0.0), haut_seul=haut, ecart=ecart)
    fin = EF.vers_pantin(a.monde(D), haut_seul=haut, ecart=ecart)
    for t in ts:
        if t < conv:
            u = lisse_(t / conv)
            k = {o: _melange_cle(repos[o], (v["rotation"], v["position"]), u) for o, v in debut.items()}
        elif t <= conv + D:
            p = EF.vers_pantin(a.monde(t - conv), haut_seul=haut, ecart=ecart)
            k = {o: (v["rotation"], v["position"]) for o, v in p.items()}
        else:
            u = lisse_((t - conv - D) / RETOUR)
            k = {o: _melange_cle((v["rotation"], v["position"]), repos[o], u) for o, v in fin.items()}
        if ecu:
            # (1.28.2, Antoine, 12 déc.) : le bras de l'écu ne suit plus le clip (il balayait l'écu devant le visage).
            # (1.28.4, Antoine, 12 déc. : « pendant les 3 coups d'épée, en fait, le bouclier est devant nous, donc ça marche
            # pas ») : il ne monte plus en garde non plus : il reste tenu sur le côté comme au repos, et suit le buste.
            for o in ("bras_gauche_haut", "bras_gauche_bas", "poing_gauche"):
                if o in k:
                    k[o] = repos[o]
            if "bras_gauche_haut" in k:
                r_, p_ = repos["bras_gauche_haut"]
                k["bras_gauche_haut"] = ((r_[0] + ECU_COUP_LEVE, r_[1], r_[2]), p_)
        images.append((t, garde_sol(k, f)))
    pistes = {}
    for o in images[0][1]:
        pistes[o] = {"rotation": Lin((t, k[o][0]) for t, k in images), "position": Lin((t, k[o][1]) for t, k in images)}
    an = _animation_mods(nom, T, "once", pistes)
    an["animators"]["effects"] = _effets([(conv + (antic + contact) / 2, "impact"), (min(T, conv + recup), "enchainer")])
    return _remplacer(an)


def lisse_(u):
    u = max(0.0, min(1.0, u))
    return u * u * (3 - 2 * u)


def generer_mods():
    seules = set(filter(None, _os.environ.get("ARMES_SEULES", "").split(",")))
    n0 = len(A)
    _TENUES_OBJET["arc"], _TENUES_OBJET["arbalete"] = gestes_tir_mods()
    for f, F in ARMES.items():
        if seules and f not in seules:
            continue
        for mv_ in MOUVEMENTS:
            variante_mods(mv_, f, f)
        for k, anim in enumerate(EF_COMBOS.get(f, []), 1):
            coup_ef("coup_%s_%d" % (f, k), f, anim, False)
            coup_ef("coup_%s_%d_haut" % (f, k), f, anim, True)
        if f in AVEC_ECU_BC:
            for mv_ in MOUVEMENTS:
                variante_mods(mv_, f + "_ecu", f, ecu=True)
            for k, anim in enumerate(EF_ECU.get(f, EF_COMBOS[f]), 1):
                coup_ef("coup_%s_ecu_%d" % (f, k), f, anim, False, ecu=True)
                coup_ef("coup_%s_ecu_%d_haut" % (f, k), f, anim, True, ecu=True)
    # un combo plus court que celui de 1.24.0 (hache : 2 coups comme Better Combat) : les anciens coups en trop disparaissent,
    # sinon Pantins.prochainCoup jouerait encore l'ancien 3e coup
    for f, F in ARMES.items():
        if seules and f not in seules:
            continue
        trop = set()
        for e, n in (("", len(EF_COMBOS.get(f, []))),
                     ("_ecu", len(EF_ECU.get(f, EF_COMBOS.get(f, []))) if f in AVEC_ECU_BC else 0)):
            for k in range(n + 1, 6):
                trop |= {"coup_%s%s_%d" % (f, e, k), "coup_%s%s_%d_haut" % (f, e, k)}
        A[:] = [a for a in A if a["name"] not in trop]
    for f in ARMES:
        if (not seules or f in seules) and ("mort_" + f) in BASE:
            mort_mods(f)
    degainer_tous_mods(seules)
    if not seules or "ecu" in seules:
        for mv_ in MOUVEMENTS:
            variante_mods(mv_, "ecu", "ecu", mains="g")
            variante_mods(mv_, "ecud", "ecud", mains="d")
    print("armes (mods) :", len(A) - n0, "ajoutées,", "coups repris d'Epic Fight, poses de Better Combat")




# ------------------------------------------------------------------ dégainer, rengainer (refaits le 8 déc., 4e retour :
# « quand je dégaine, mes bras font des trucs chelous ») : la main droite va chercher la poignée là où l'arme est rangée
# (mêmes calculs que Pantins.rangement), le buste tourne pour qu'elle y arrive sans tordre le bras (coude vers le bas et
# l'extérieur), l'arme sort dans son axe puis passe devant et finit dans la pose de repos de la famille.

INCLINAISON = {"lance": 62, "baton": 62, "hache": 40, "masse": 40, "focus": 30, "fronde": 25, "arbalete": -90}
LONGUEUR = {"epee": (26, 4), "rapiere": (29, 4), "espadon": (34, 8), "katana": (33, 6), "lance": (56, 9), "hast": (50, 19),
            "hache": (26, 5), "grandehache": (33, 14), "masse": (22, 5), "maillet": (28, 12), "fleau": (14, 3),
            "dague": (17, 3), "baton": (31, 17), "focus": (24, 5), "fronde": (25, 4), "arc": (32, 16), "arbalete": (18, 4),
            "livre": (10, 5), "katar": (16, 3)}
TETE_EN_HAUT = ("lance", "hast", "baton", "grandehache", "maillet", "focus")
DANS_LE_DOS = ("espadon", "lance", "hast", "grandehache", "maillet", "baton", "focus", "arc", "arbalete", "hache")


def _rot_vers(axe, plat_poing, vers, plat):
    """Comme Pantins.poing : rotation qui amène axe sur vers et plat_poing sur plat."""
    return BC.mm(_base(vers, plat), BC.tr(_base(axe, plat_poing)))


def rangement(f, lieu):
    """(prise, rotation du poing) de l'arme rangée, repère du modèle : Pantins.rangement (Java)."""
    e = _m.radians(INCLINAISON.get(f, -5))
    L, bk = LONGUEUR[f]
    axe = (0.0, _m.sin(e), -_m.cos(e))
    plat_poing = (0.0, 0.0, -1.0) if f == "arbalete" else _unite((-0.816, -0.572, 0.05)) if f == "arc" \
        else (0.0, _m.cos(e), _m.sin(e)) if f == "baton" else (1.0, 0.0, 0.0)
    if lieu in ("g", "d"):
        c = -1.0 if lieu == "g" else 1.0
        if f == "livre":
            # grimoire pendu à la ceinture, à plat contre la cuisse (Pantins.rangement)
            return (5.0 * c, 12.0, -0.5), _rot_vers(axe, plat_poing, _unite((0.05 * c, -1.0, 0.2)), (c, 0.0, 0.0))
        if f == "katana":
            return (3.2 * c, 14.6, -4.2), _rot_vers(axe, (0.0, 1.0, 0.0), _unite((0.32 * c, 0.02, 0.95)), (0.0, -1.0, 0.0))
        return (4.6 * c, 13.6, -3.0), _rot_vers(axe, plat_poing, _unite((0.1 * c, -0.66, 0.74)), (c, 0.0, 0.0))
    z = 4.3
    if f == "arbalete":
        vers = _unite((0.18, 0.98, 0.0))
        prise = BC.sub((0.0, 22.5, z + 0.6), tuple(v * (L - bk - 1) for v in vers))
        return prise, _rot_vers(axe, plat_poing, vers, (0.0, 0.0, 1.0))
    if f == "arc":
        # (1.26.2, Antoine : « faut juste qu'il flotte au niveau de derrière le dos […] là il tape le sol ») : plus haut (la prise
        # de l'arc n'est pas en son milieu), centré sur le dos, à 40°, un pixel plus loin du dos : rien sous y = 4
        a = _m.radians(40)
        return (-4.0, 26.5, z + 1.0), _rot_vers(axe, plat_poing, (_m.sin(a), _m.cos(a), 0.0), (0.0, 0.0, 1.0))
    if f == "hache":
        # (1.26.2, Antoine : « mets la tête vers le bas pour que ce soit plus logique ») : le manche en haut vers l'épaule
        # droite, à portée de main, le fer en bas à gauche
        a = _m.radians(35)
        haut = (_m.sin(a), _m.cos(a), 0.0)
        return BC.add((0.0, 16.5, z), tuple(v * (L / 2 - bk) for v in haut)), \
            _rot_vers(axe, plat_poing, tuple(-v for v in haut), (0.0, 0.0, 1.0))
    a = _m.radians(28 if L > 40 and f not in ("lance", "hast") else 38)
    haut = (_m.sin(a), _m.cos(a), 0.0)
    lc = L * _m.cos(a)
    y_bas = 17 - lc / 2 if lc <= 20 else max(8.0, 17 - lc / 2)
    if f == "espadon":
        y_bas = max(3.0, 30 - lc)
    if f in ("lance", "hast"):
        y_bas = 2.0
    if f in TETE_EN_HAUT and L <= 30 and f != "baton":
        y_bas = 16.0
    if f == "baton":
        y_bas = 5.0
    x_bas = 6.5 + _m.tan(a) * (y_bas - 28)
    bas = (x_bas, y_bas, z)
    if f in TETE_EN_HAUT:
        vers, prise = haut, BC.add(bas, tuple(v * bk for v in haut))
    else:
        vers, prise = tuple(-v for v in haut), BC.add(bas, tuple(v * (L - bk) for v in haut))
    return prise, _rot_vers(axe, plat_poing, vers, (0.0, 0.0, 1.0))


def _quat(m):
    t = m[0][0] + m[1][1] + m[2][2]
    if t > 0:
        s = _m.sqrt(t + 1.0) * 2
        return ((m[2][1] - m[1][2]) / s, (m[0][2] - m[2][0]) / s, (m[1][0] - m[0][1]) / s, 0.25 * s)
    if m[0][0] > m[1][1] and m[0][0] > m[2][2]:
        s = _m.sqrt(1.0 + m[0][0] - m[1][1] - m[2][2]) * 2
        return (0.25 * s, (m[0][1] + m[1][0]) / s, (m[0][2] + m[2][0]) / s, (m[2][1] - m[1][2]) / s)
    if m[1][1] > m[2][2]:
        s = _m.sqrt(1.0 + m[1][1] - m[0][0] - m[2][2]) * 2
        return ((m[0][1] + m[1][0]) / s, 0.25 * s, (m[1][2] + m[2][1]) / s, (m[0][2] - m[2][0]) / s)
    s = _m.sqrt(1.0 + m[2][2] - m[0][0] - m[1][1]) * 2
    return ((m[0][2] + m[2][0]) / s, (m[1][2] + m[2][1]) / s, 0.25 * s, (m[1][0] - m[0][1]) / s)


def _mat_q(q):
    x, y, z, w = q
    return [[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
            [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
            [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]


def _slerp(a, b, u):
    qa, qb = _quat(a), _quat(b)
    d = sum(x * y for x, y in zip(qa, qb))
    if d < 0:
        qb, d = tuple(-x for x in qb), -d
    if d > 0.9995:
        q = tuple(x + (y - x) * u for x, y in zip(qa, qb))
    else:
        th = _m.acos(d)
        s1, s2 = _m.sin((1 - u) * th) / _m.sin(th), _m.sin(u * th) / _m.sin(th)
        q = tuple(s1 * x + s2 * y for x, y in zip(qa, qb))
    n = _m.sqrt(sum(x * x for x in q))
    return _mat_q(tuple(x / n for x in q))


def _rot_chemin(rots, s):
    """Rotation le long d'une suite [(s, R)] : slerp adouci entre deux étapes."""
    if s <= rots[0][0]:
        return rots[0][1]
    for (s0, a), (s1, b) in zip(rots, rots[1:]):
        if s <= s1:
            u = (s - s0) / (s1 - s0) if s1 > s0 else 1.0
            return _slerp(a, b, u * u * (3 - 2 * u))
    return rots[-1][1]


def _monde_bras(cote, haut_k, bas_k, corps_haut=(0, 0, 0), pos_bras=(0, 0, 0)):
    """Poing (position, rotation de l'avant-bras) dans le repère du modèle, corps_bas droit."""
    Rh = BC.mat(corps_haut)
    piv_h = BC.PIVOT["corps_haut"]
    ep0 = BC.PIVOT["bras_%s_haut" % cote]
    ep = BC.add(piv_h, BC.mv(Rh, BC.add(BC.sub(ep0, piv_h), (-pos_bras[0], pos_bras[1], pos_bras[2]))))
    Ra = BC.mm(Rh, BC.mat(haut_k))
    coude = BC.add(ep, BC.mv(Ra, BC.sub(BC.PIVOT["bras_%s_bas" % cote], ep0)))
    Rb = BC.mm(Ra, BC.mat(bas_k))
    poing = BC.add(coude, BC.mv(Rb, BC.sub(BC.PIVOT["poing_" + cote], BC.PIVOT["bras_%s_bas" % cote])))
    return poing, Rb


def _tronc(ch):
    """Tour du buste réalisable sans tordre le tronc : penché de 6° au plus (corps_haut), tourné de 30° au plus (racine).
    Même repère que mat(ch) : la racine (lacet) puis le buste (tangage), autour d'axes qui passent tous par x = z = 0."""
    return (max(-6.0, min(6.0, ch[0])), max(-30.0, min(30.0, ch[1])), 0.0)


def _ik(cote, main, pole, corps_haut):
    return globals()["bras"](cote, main, pole, (0, 0, 0), corps_haut)



# (1.26.0, Antoine : « le bâton […] il est tenu mal, il est tenu dans le bras », « le sceptre est toujours mal tenu ») : le
# bras porte le bâton devant lui, coude plié, le bâton debout comme une canne de marche (le pied au-dessus du sol), le sceptre
# levé devant la poitrine, la tête penchée vers l'avant
# (1.28.2, Antoine, 12 déc. : « faudrait juste que je puisse pas mettre ma tête dedans ») : le haut du bâton penche un peu plus
# vers l'avant et l'extérieur : la crosse reste à 1,8 px au moins de la tête (0,3 avant), qui peut tourner sans y entrer
MAGIE_POSE = {"baton": ((-42.0, 0.0, 0.0), (-28.0, 0.0, 0.0), (0.12, 0.97, -0.22)),
              # (1.26.1, Antoine : « le sceptre […] il faut que ce soit à peu près tenu comme le bâton »)
              "focus": ((-42.0, 0.0, 0.0), (-28.0, 0.0, 0.0), (0.0, 0.996, -0.087))}


def pose_magie(f):
    """Clés (rotation, position) du bras droit et du poing pour tenir un bâton ou un sceptre debout, ou None."""
    if f not in MAGIE_POSE or f not in BOUTS:
        return None
    haut, bas, voulu = MAGIE_POSE[f]
    pts = BOUTS[f]
    tete = [p for p in pts if p[2] < -2.0]
    pied = [p for p in pts if p[2] >= -2.0]
    moy = lambda l: tuple(sum(p[i] for p in l) / len(l) for i in range(3))
    d = _unite(BC.sub(moy(tete), moy(pied)))
    Rb = BC.mm(BC.mat(haut), BC.mat(bas))
    dw = BC.mv(Rb, d)
    v = _unite(voulu)
    ax = (dw[1] * v[2] - dw[2] * v[1], dw[2] * v[0] - dw[0] * v[2], dw[0] * v[1] - dw[1] * v[0])
    n = _m.sqrt(sum(x * x for x in ax))
    ang = _m.atan2(n, sum(a * b for a, b in zip(dw, v)))
    Rm = _rot_axe(tuple(x / n for x in ax), ang) if n > 1e-9 else BC.mat((0.0, 0.0, 0.0))
    Q = BC.mm(BC.tr(Rb), BC.mm(Rm, Rb))
    C0_ = (0.0, 0.0, -2.0)
    w = BC.sub(C0_, BC.mv(Q, C0_))
    return {"bras_droit_haut": (haut, (0.0, 0.0, 0.0)), "bras_droit_bas": (bas, (0.0, 0.0, 0.0)),
            "poing_droit": (BC.euler(Q), (-w[0], w[1], w[2]))}



# (1.26.1, Antoine : « le katana […] quand je le laisse dans ma main, il est pas en position attaque, il est en position
# rengainée ») : le katana se tient à deux mains en garde (bras de « hold_longsword » d'Epic Fight), la lame pointée devant,
# vers la gorge de l'adversaire (garde du milieu)
GARDE = {"katana": ("hold_longsword", (-0.12, 0.42, -0.9))}


def pose_garde(f):
    if f not in GARDE or f not in BOUTS:
        return None
    anim, voulu = GARDE[f]
    p = EF.vers_pantin(EF.Anim(anim).monde(0.0))
    k = {o: (tuple(p[o]["rotation"]), tuple(p[o]["position"])) for o in
         ("bras_droit_haut", "bras_droit_bas", "bras_gauche_haut", "bras_gauche_bas", "poing_droit", "poing_gauche")}
    pts = BOUTS[f]
    pointe = [q for q in pts if q[2] < -2.0]
    d = _unite(BC.sub(tuple(sum(q[i] for q in pointe) / len(pointe) for i in range(3)), (0.0, 0.0, -2.0)))
    Pp, Rp = _monde(k, "poing_droit")
    dw = BC.mv(Rp, d)
    v = _unite(voulu)
    ax = (dw[1] * v[2] - dw[2] * v[1], dw[2] * v[0] - dw[0] * v[2], dw[0] * v[1] - dw[1] * v[0])
    n = _m.sqrt(sum(x * x for x in ax))
    if n > 1e-9:
        R2 = BC.mm(_rot_axe(tuple(x / n for x in ax), _m.atan2(n, sum(a * b for a, b in zip(dw, v)))), Rp)
        G = BC.add(Pp, BC.mv(Rp, (0.0, 0.0, -2.0)))
        Pb, Rb = _monde(k, "bras_droit_bas")
        pos = BC.sub(G, BC.mv(R2, (0.0, 0.0, -2.0)))
        loc = BC.sub(BC.mv(BC.tr(Rb), BC.sub(pos, Pb)), BC.sub(BC.PIVOT["poing_droit"], BC.PIVOT["bras_droit_bas"]))
        k["poing_droit"] = (BC.euler(BC.mm(BC.tr(Rb), R2)), (-loc[0], loc[1], loc[2]))
    return k


def pose_speciale(f):
    return pose_magie(f) or pose_garde(f)

def repos_famille(f):
    """Clés des bras et poings de la pose de repos de la famille (fin du dégainer)."""
    F = ARMES.get(f, {})
    k = {}
    if F.get("pose"):
        fixe, _ = _pose_bc_fixe(F["pose"], f)
        for o, v in fixe.items():
            k[o] = (tuple(v["rotation"]), tuple(v["position"]))
        k.update(pose_garde(f) or {})
        return garde_sol(k, f)
    h, b = tenue_du_jeu("repos", 0.0, "droit", f)
    k["bras_droit_haut"] = (h, (0.0, 0.0, 0.0))
    k["bras_droit_bas"] = (b, (0.0, 0.0, 0.0))
    pr = poing_repos(f)
    k["poing_droit"] = ((0.0, 0.0, 0.0), (0.0, 0.0, 0.0)) if pr is None else (tuple(pr["rotation"]), tuple(pr["position"]))
    k["bras_gauche_haut"] = (_val("repos", "bras_gauche_haut", "rotation", 0.0), (0.0, 0.0, 0.0))
    k["bras_gauche_bas"] = (_val("repos", "bras_gauche_bas", "rotation", 0.0), (0.0, 0.0, 0.0))
    pm = pose_speciale(f)
    if pm:
        k.update(pm)
    return k


def degainer_mods(f, lieu):
    prise, Rs = rangement(f, lieu)
    fin = repos_famille(f)
    T = 0.75 if f in ("espadon", "grandehache", "maillet", "hast", "lance", "baton") else 0.6
    # la main droite sur la poignée rangée : le poing est 2 px derrière le point de prise de l'objet
    p0 = BC.sub(prise, BC.mv(Rs, (0.0, 0.0, -2.0)))
    # poing et avant-bras à la fin (repos)
    pf, Rbf = _monde_bras("droit", fin["bras_droit_haut"][0], fin["bras_droit_bas"][0], pos_bras=fin["bras_droit_haut"][1])
    Rw_fin = BC.mm(Rbf, BC.mat(fin["poing_droit"][0]))
    if lieu == "g":
        # en travers : le buste tourne vers la gauche et se penche, la main passe devant le ventre
        tw = [(0.0, (8.0, 38.0, 0.0)), (0.3, (6.0, 26.0, 0.0)), (0.6, (0.0, 4.0, 0.0)), (1.0, (0.0, 0.0, 0.0))]
        mains = [(0.0, p0), (0.3, BC.add(p0, (2.5, 3.5, -3.5))), (0.6, (5.0, 20.0, -9.0))]
        pole = (0.4, -0.6, 0.7)
    elif lieu == "d":
        tw = [(0.0, (6.0, -14.0, 0.0)), (0.3, (4.0, -8.0, 0.0)), (0.6, (0.0, 0.0, 0.0)), (1.0, (0.0, 0.0, 0.0))]
        mains = [(0.0, p0), (0.3, BC.add(p0, (0.5, 3.5, -3.5))), (0.6, (6.5, 20.0, -8.5))]
        pole = (0.9, -0.4, 0.3)
    else:
        # dans le dos : la main passe par-dessus l'épaule droite et saisit le manche (ou la poignée) là où il passe près
        # de l'épaule ; l'arme glisse dans la main jusqu'à sa prise, monte, puis passe devant
        L, bk = LONGUEUR[f]
        vers = BC.mv(Rs, (0.0, _m.sin(_m.radians(INCLINAISON.get(f, -5))), -_m.cos(_m.radians(INCLINAISON.get(f, -5)))))
        cible = (6.0, 25.5, 3.0)
        lam = sum((c - p) * v for c, p, v in zip(cible, prise, vers))
        lam = max(-(L - bk) + 2.0, min(bk - 1.0, lam))
        main0 = BC.add(prise, tuple(v * lam for v in vers))
        p0 = BC.sub(main0, BC.mv(Rs, (0.0, 0.0, -2.0)))
        tw = [(0.0, (-4.0, -16.0, 0.0)), (0.3, (-3.0, -10.0, 0.0)), (0.6, (0.0, -2.0, 0.0)), (1.0, (0.0, 0.0, 0.0))]
        # (1.26.2, Antoine : « le bras, il fait un truc chelou […] pour les armes qui se rangent dans le dos ») : la main reste
        # près de l'épaule (au-dessus, puis devant le haut de la poitrine) au lieu de partir loin devant, bras tendu
        mains = [(0.0, p0), (0.3, (8.0, 28.5, 0.5)), (0.6, (7.5, 24.0, -5.0))]
        pole = (0.9, 0.3, 0.3)
    # l'arme : dans l'axe du fourreau au début, qui sort en glissant (même rotation), puis tourne vers la pose de repos
    # arme rangée pointe en bas dans le dos (épée à deux mains) : elle sort pointe en l'air avant de passer devant (sans
    # balayer le sol)
    R_haut = None
    if lieu == "dos" and f not in TETE_EN_HAUT and f not in ("arc", "arbalete"):
        e = _m.radians(INCLINAISON.get(f, -5))
        ax = (0.0, _m.sin(e), -_m.cos(e))
        # pointe vers l'arrière (derrière la tête, sans la traverser), puis en l'air, puis devant
        R_dos = _rot_vers(ax, (1.0, 0.0, 0.0), _unite((0.3, -0.35, 1.0)), (1.0, 0.0, 0.0))
        R_haut = _rot_vers(ax, (1.0, 0.0, 0.0), _unite((0.2, 1.0, 0.45)), (1.0, 0.0, 0.0))
        rots = [(0.0, Rs), (0.25, Rs), (0.4, R_dos), (0.55, R_haut), (1.0, Rw_fin)]
    else:
        rots = [(0.0, Rs), (0.3, Rs), (1.0, Rw_fin)]
    images = []
    ts = [round(i * 0.025, 4) for i in range(int(round(T / 0.025)) + 1)]
    for t in ts:
        s = t / T
        lis = lambda u: u * u * (3 - 2 * u)
        ch = _tronc(courbe(tw, s))
        # rotation de l'arme dans le monde
        Rw = _rot_chemin(rots, s)
        k = {}
        if s < 0.6:
            main = courbe(mains + [(1.0, pf)], s)
            h, b = _ik("droit", main, pole, ch)
            poing, Rb = _monde_bras("droit", h, b, ch)
            # le poing est là où la main voulait aller (écart de moins d'un pixel quand le buste a assez tourné)
            Rh = BC.mat(ch)
            d = BC.mv(BC.tr(Rb), BC.sub(main, poing))
            k["bras_droit_haut"] = (h, (0.0, 0.0, 0.0))
            k["bras_droit_bas"] = (b, (0.0, 0.0, 0.0))
            k["poing_droit"] = (BC.euler(BC.mm(BC.tr(Rb), Rw)), (-d[0], d[1], d[2]))
        else:
            # dernière part : on glisse des clés de la main (à 60 %) aux clés de repos, sans passer par l'IK
            if not hasattr(degainer_mods, "_cache") or degainer_mods._cache[0] != (f, lieu):
                main = courbe(mains + [(1.0, pf)], 0.6)
                ch6 = _tronc(courbe(tw, 0.6))
                h6, b6 = _ik("droit", main, pole, ch6)
                poing6, Rb6 = _monde_bras("droit", h6, b6, ch6)
                d6 = BC.mv(BC.tr(Rb6), BC.sub(main, poing6))
                Rw6 = _rot_chemin(rots, 0.6)
                degainer_mods._cache = ((f, lieu), h6, b6, BC.euler(BC.mm(BC.tr(Rb6), Rw6)), (-d6[0], d6[1], d6[2]))
            _, h6, b6, q6, w6 = degainer_mods._cache
            u = lis((s - 0.6) / 0.4)
            mel = lambda a, b_: tuple(x + (y - x) * u for x, y in zip(a, b_))
            h, b = mel(h6, fin["bras_droit_haut"][0]), mel(b6, fin["bras_droit_bas"][0])
            pb = mel((0, 0, 0), fin["bras_droit_haut"][1])
            k["bras_droit_haut"] = (h, pb)
            k["bras_droit_bas"] = (b, (0.0, 0.0, 0.0))
            # l'arme tourne DANS LE MONDE par le plus court chemin (slerp) : un mélange des angles du poignet la faisait
            # passer pointe en bas (lance, bâton : « rien ne touche le sol »)
            _, Rb = _monde_bras("droit", h, b, ch, pos_bras=pb)
            q = fin["poing_droit"][0] if s >= 1.0 - 1e-9 else BC.euler(BC.mm(BC.tr(Rb), Rw))
            k["poing_droit"] = (q, mel(w6, fin["poing_droit"][1]))
        # main gauche : détendue, rejoint sa place de repos (la poignée pour une arme à deux mains) à la fin
        g0 = (_val("repos", "bras_gauche_haut", "rotation", 0.0), (0.0, 0.0, 0.0))
        u2 = lis(max(0.0, min(1.0, (s - 0.55) / 0.45)))
        k["bras_gauche_haut"] = (tuple(x + (y - x) * u2 for x, y in zip(g0[0], fin["bras_gauche_haut"][0])),
                                 tuple(x * u2 for x in fin["bras_gauche_haut"][1]))
        gb0 = _val("repos", "bras_gauche_bas", "rotation", 0.0)
        k["bras_gauche_bas"] = (tuple(x + (y - x) * u2 for x, y in zip(gb0, fin["bras_gauche_bas"][0])), (0.0, 0.0, 0.0))
        # le buste se penche (6° au plus) ; il tourne avec tout le corps (racine), jamais sur le bassin
        k["corps_haut"] = ((ch[0], 0.0, 0.0), (0.0, 0.0, 0.0))
        k["racine"] = ((0.0, ch[1], 0.0), (0.0, 0.0, 0.0))
        k["tete"] = ((-0.5 * ch[0], -0.6 * ch[1], 0.0), (0.0, 0.0, 0.0))
        images.append((t, k))
    if hasattr(degainer_mods, "_cache"):
        del degainer_mods._cache
    hors_corps(images, f)
    pistes = {}
    for o in images[0][1]:
        pistes[o] = {"rotation": Lin((t, k[o][0]) for t, k in images), "position": Lin((t, k[o][1]) for t, k in images)}
    nom = "degainer_%s%s" % (f, "_droite" if lieu == "d" else "")
    # (1.26.2, Antoine : « à la dernière seconde, elle fait de la merde […] accompagne le mouvement jusqu'à la fin », « elles
    # font pas le même temps quand tu ranges et quand tu la mets, il faut gérer le truc ») : sortir et ranger sont le même
    # chemin, à la même vitesse, chacun avec sa main vide :
    #   dégainer = la main vide va jusqu'à l'arme rangée (le chemin du geste, à l'envers), « prendre », puis le geste ;
    #   rengainer = le geste à l'envers jusqu'au fourreau, « ranger », puis la main vide revient par le même chemin.
    # Pantins garde l'arme rangée jusqu'à « prendre » et dans la main jusqu'à « ranger ».
    A = 0.35
    pas = 0.025
    n = len(images) - 1

    def cle(s_):
        """Clés du geste à la fraction s_ (0 : main sur l'arme rangée, 1 : repos), entre deux images."""
        x = max(0.0, min(1.0, s_)) * n
        i = min(n - 1, int(x))
        u = x - i
        k0, k1 = images[i][1], images[i + 1][1]
        return {o: tuple(tuple(a_ + (b_ - a_) * u for a_, b_ in zip(k0[o][c], k1[o][c])) for c in (0, 1)) for o in k0}

    gauche0 = {o: images[0][1][o] for o in ("bras_gauche_haut", "bras_gauche_bas")}

    def main_vide(s_):
        k = cle(s_)
        k.update(gauche0)
        return k

    def ecrire(nom_, morceaux, evt):
        imgs = []
        t0 = 0.0
        for duree, f_ in morceaux:
            m_ = int(round(duree / pas))
            for i in range(m_ + (1 if f_ is morceaux[-1][1] else 0)):
                imgs.append((round(t0 + i * pas, 4), f_(i / m_)))
            t0 = round(t0 + m_ * pas, 4)
        p_ = {o: {"rotation": Lin((t, k[o][0]) for t, k in imgs), "position": Lin((t, k[o][1]) for t, k in imgs)}
              for o in imgs[0][1]}
        an = _animation_mods(nom_, t0, "once", p_)
        an["animators"]["effects"] = _effets([evt])
        return _remplacer(an)

    ecrire("rengainer_%s%s" % (f, "_droite" if lieu == "d" else ""),
           [(T, lambda u: cle(1.0 - u)), (A, lambda u: main_vide(u))], (T, "ranger"))
    return ecrire(nom, [(A, lambda u: main_vide(1.0 - u)), (T, lambda u: cle(u))], (A, "prendre"))


def rengainer_mods(lieu):
    """La main droite (vide : l'arme est déjà rangée) va jusqu'à la poignée rangée, puis revient."""
    # (1.26.0, Antoine : « faudrait faire un peu plus lentement rangée ») : 0,8 s au lieu de 0,5
    T = 0.8
    prise, Rs = rangement("epee" if lieu != "dos" else "lance", lieu)
    p0 = BC.sub(prise, BC.mv(Rs, (0.0, 0.0, -2.0)))
    tw = _tronc({"g": (6.0, 30.0, 0.0), "d": (4.0, -12.0, 0.0), "dos": (-5.0, -15.0, 0.0)}[lieu])
    pole = {"g": (0.4, -0.6, 0.7), "d": (0.9, -0.4, 0.3), "dos": (0.8, 0.2, 0.6)}[lieu]
    h0 = _val("repos", "bras_droit_haut", "rotation", 0.0)
    b0 = _val("repos", "bras_droit_bas", "rotation", 0.0)
    h1, b1 = _ik("droit", p0, pole, tw)
    images = []
    for i in range(int(round(T / 0.025)) + 1):
        t = round(i * 0.025, 4)
        s = t / T
        u = _m.sin(_m.pi * min(1.0, s / 0.9)) ** 2 if s < 0.9 else 0.0
        mel = lambda a, b_: tuple(x + (y - x) * u for x, y in zip(a, b_))
        images.append((t, {"bras_droit_haut": mel(h0, h1), "bras_droit_bas": mel(b0, b1),
                           "corps_haut": mel((0, 0, 0), (tw[0], 0.0, 0.0)), "racine": mel((0, 0, 0), (0.0, tw[1], 0.0))}))
    pistes = {o: {"rotation": Lin((t, k[o]) for t, k in images)} for o in images[0][1]}
    return _remplacer(_animation_mods("rengainer_%s" % lieu, T, "once", pistes))


def degainer_tous_mods(seules=()):
    for f in LONGUEUR:
        if f not in ARMES or (seules and f not in seules) or f == "katar":
            continue
        if f in DANS_LE_DOS:
            degainer_mods(f, "dos")
        else:
            degainer_mods(f, "g")
            degainer_mods(f, "d")
    for l_ in ("g", "d", "dos"):
        rengainer_mods(l_)

# Lecture des animations de Better Combat (format Emotecraft / playerAnimator) et passage sur le squelette du pantin.
#
# Les fichiers lus (outils/better_combat/*.json) viennent de Better Combat 1.20.1 de ZsoltMolnarrr (Daedelus pour les
# animations), sous licence GPL-3.0 : voir outils/better_combat/LICENCE.md. Les animations du pantin qui en sont tirées
# gardent cette licence.
#
# Ce module reproduit ce que fait le jeu avec ces fichiers, pour que le pantin bouge EXACTEMENT comme un joueur qui a le mod :
#   - playerAnimator (KeyframeAnimationPlayer) : chaque canal (pitch, yaw, roll, x, y, z) va d'une clé à l'autre avec
#     l'adoucissement de la clé d'AVANT ; avant la 1re clé il part de l'état courant (adoucissement INOUTSINE) ; après la
#     dernière il tient jusqu'à endTick, puis revient à l'état courant à stopTick ;
#   - « torso » des fichiers en version 1 = « body » : le corps ENTIER tourne autour d'un point à 0,7 bloc du sol
#     (PlayerRendererMixin) ; bras, jambes et tête sont des parties du modèle du jeu (pivots absolus en pixels) ;
#   - rightItem / leftItem : l'objet tourne et glisse dans la main après le placement du jeu (HeldItemMixin) ;
#   - Better Combat joue le coup avec une vitesse en trois temps (TransmissionSpeedModifier) : armé deux fois plus vite
#     jusqu'au coup (le quart de la recharge), puis deux fois moins vite, puis normal ; le corps du jeu (« torso ») reste
#     droit et la tête suit le regard (pitch désactivé).
import json
import math
import os

ICI = os.path.dirname(os.path.abspath(__file__))
DOSSIER = os.path.join(ICI, "better_combat")

# ------------------------------------------------------------------ adoucissements (Easing.java de playerAnimator)


def _ease(nom):
    n = (nom or "linear")
    if n == "step":
        return lambda f: 0.0
    if n[:4].upper() == "EASE":
        n = n[4:]
    n = n.upper()
    table = {
        "LINEAR": lambda f: f,
        "CONSTANT": lambda f: 0.0,
        "INSINE": lambda f: 1 - math.cos(f * math.pi / 2),
        "OUTSINE": lambda f: math.sin(f * math.pi / 2),
        "INOUTSINE": lambda f: -(math.cos(math.pi * f) - 1) / 2,
        "INQUAD": lambda f: f * f,
        "OUTQUAD": lambda f: 1 - (1 - f) * (1 - f),
        "INOUTQUAD": lambda f: 2 * f * f if f < 0.5 else 1 - (-2 * f + 2) ** 2 / 2,
        "INCUBIC": lambda f: f ** 3,
        "OUTCUBIC": lambda f: 1 - (1 - f) ** 3,
        "INOUTCUBIC": lambda f: 4 * f ** 3 if f < 0.5 else 1 - (-2 * f + 2) ** 3 / 2,
    }
    return table.get(n, table["LINEAR"])


INOUTSINE = _ease("INOUTSINE")
PARTIES = ("head", "body", "rightArm", "leftArm", "rightLeg", "leftLeg", "rightItem", "leftItem")
AXES = ("x", "y", "z", "pitch", "yaw", "roll")
# valeurs par défaut des parties (KeyframeAnimation.AnimationBuilder) : pivots du modèle du jeu, en pixels
DEFAUT = {"head": (0, 0, 0), "body": (0, 0, 0), "rightArm": (-5, 2, 0), "leftArm": (5, 2, 0), "rightLeg": (-1.9, 12, 0.1),
          "leftLeg": (1.9, 12, 0.1), "rightItem": (0, 0, 0), "leftItem": (0, 0, 0)}


class Anim:
    def __init__(self, nom):
        d = json.load(open(os.path.join(DOSSIER, nom + ".json"), encoding="utf-8"))
        e = d["emote"]
        self.nom = nom
        self.debut = int(e.get("beginTick", 0))
        self.fin = int(e.get("endTick", 0))
        self.arret = int(e.get("stopTick", self.fin))
        self.boucle = str(e.get("isLoop", "false")).lower() == "true"
        self.retour = int(e.get("returnTick", 0))
        deg = e.get("degrees", True)
        self.canaux = {}      # (partie, axe) → [(tick, valeur, ease)]
        for m in e["moves"]:
            tick = int(m["tick"])
            ease = _ease(m.get("easing", "linear"))
            tour = int(m.get("turn", 0))
            for p, v in m.items():
                if not isinstance(v, dict):
                    continue
                if p == "torso":       # version 1 : « torso » = le corps entier (« body »)
                    p = "body"
                for a, x in v.items():
                    if a not in AXES:
                        continue
                    x = float(x)
                    angle = a in ("pitch", "yaw", "roll")
                    if angle and deg:
                        x = math.radians(x)
                    lst = self.canaux.setdefault((p, a), [])
                    # comme addKeyFrame : après les clés de même tick déjà posées
                    i = len([k for k in lst if k[0] <= tick])
                    lst.insert(i, (tick, x, ease))
                    if angle and tour:
                        lst.insert(i + 1, (tick, x + 2 * math.pi * tour, ease))

    def a(self, partie):
        return any(p == partie for p, _ in self.canaux)

    def valeur(self, partie, axe, t, courant):
        """Valeur du canal au tick t (réel) ; courant = valeur de l'état courant (avant la 1re clé, après endTick)."""
        cles = self.canaux.get((partie, axe))
        if not cles:
            return courant
        if self.boucle:
            # poses en boucle : clés constantes chez Better Combat, la 1re suffit après le début
            if t >= cles[0][0]:
                return cles[-1][1] if t >= cles[-1][0] else _entre(cles, t)
        if t < cles[0][0]:
            av = (0, courant, INOUTSINE)
            ap = cles[0]
        elif t >= cles[-1][0]:
            dern = cles[-1]
            if t < self.fin:
                return dern[1]
            av = (max(self.fin, dern[0]), dern[1], dern[2])
            ap = (self.arret, courant, None)
            if t >= self.arret:
                return courant
        else:
            return _entre(cles, t)
        if ap[0] <= av[0]:
            return av[1]
        f = (t - av[0]) / (ap[0] - av[0])
        return av[1] + (ap[1] - av[1]) * av[2](max(0.0, min(1.0, f)))


def _entre(cles, t):
    i = max(k for k in range(len(cles)) if cles[k][0] <= t)
    av = cles[i]
    if i + 1 >= len(cles):
        return av[1]
    ap = cles[i + 1]
    if ap[0] == av[0]:
        return ap[1]
    f = (t - av[0]) / (ap[0] - av[0])
    return av[1] + (ap[1] - av[1]) * av[2](max(0.0, min(1.0, f)))


def miroir_nom(p):
    return {"rightArm": "leftArm", "leftArm": "rightArm", "rightLeg": "leftLeg", "leftLeg": "rightLeg",
            "rightItem": "leftItem", "leftItem": "rightItem"}.get(p, p)


def pose(anim, t, courant=None, miroir=False):
    """
    Pose Better Combat au tick t : {partie: [x, y, z, pitch, yaw, roll]} (pixels / blocs pour body, radians).
    courant : {partie: [...]} état courant (défauts du jeu si absent). miroir : coup de la main gauche (MirrorModifier).
    """
    res = {}
    for p in PARTIES:
        q = miroir_nom(p) if miroir else p
        cour = list((courant or {}).get(p) or (list(DEFAUT[p]) + [0.0, 0.0, 0.0]))
        if miroir:      # MirrorModifier : la valeur courante passe aussi par le miroir
            cour = [-cour[0], cour[1], cour[2], cour[3], -cour[4], -cour[5]]
        v = [anim.valeur(q, a, t, c) for a, c in zip(AXES, cour)]
        if miroir:
            v = [-v[0], v[1], v[2], v[3], -v[4], -v[5]]
        res[p] = v
    return res


# ------------------------------------------------------------------ vitesse du coup (Better Combat 1.20.1)

def tick_anim(anim, t, recharge, upswing=0.5, multiplicateur=0.5):
    """
    Tick de l'animation après t secondes d'un coup dont la recharge dure `recharge` secondes (20 / vitesse d'attaque).
    Le coup porte à upswing × multiplicateur de la recharge (le quart par défaut), où l'animation est à la moitié de endTick.
    """
    L = recharge * 20.0
    tt = t * 20.0
    s = anim.fin / L
    taux = upswing * multiplicateur
    v_armé = s / multiplicateur
    v_suite = s * (1 - upswing) if multiplicateur <= 0.5 else s * (upswing / (1 - upswing))
    if tt < L * taux:
        return v_armé * tt
    u1 = v_armé * L * taux
    if tt < L:
        return u1 + v_suite * (tt - L * taux)
    return u1 + v_suite * (L - L * taux) + s * (tt - L)


def duree_coup(anim, recharge, upswing=0.5, multiplicateur=0.5):
    """Secondes jusqu'à stopTick (le corps est revenu à l'état courant)."""
    lo, hi = 0.0, 10.0
    for _ in range(60):
        mi = (lo + hi) / 2
        if tick_anim(anim, mi, recharge, upswing, multiplicateur) >= anim.arret:
            hi = mi
        else:
            lo = mi
    return hi


# ------------------------------------------------------------------ algèbre

def rx(a):
    c, s = math.cos(a), math.sin(a)
    return [[1, 0, 0], [0, c, -s], [0, s, c]]


def ry(a):
    c, s = math.cos(a), math.sin(a)
    return [[c, 0, s], [0, 1, 0], [-s, 0, c]]


def rz(a):
    c, s = math.cos(a), math.sin(a)
    return [[c, -s, 0], [s, c, 0], [0, 0, 1]]


def mm(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def mv(a, v):
    return tuple(sum(a[i][k] * v[k] for k in range(3)) for i in range(3))


def tr(a):
    return [[a[j][i] for j in range(3)] for i in range(3)]


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def sub(a, b):
    return tuple(x - y for x, y in zip(a, b))


def mat(e):
    """Matrice d'une clé de rotation de Blockbench (degrés) : Rz(z) · Ry(-y) · Rx(-x)."""
    x, y, z = (math.radians(v) for v in e)
    return mm(rz(z), mm(ry(-y), rx(-x)))


def euler(m):
    b = math.asin(max(-1.0, min(1.0, -m[2][0])))
    a = math.atan2(m[2][1], m[2][2])
    c = math.atan2(m[1][0], m[0][0])
    return (-math.degrees(a), -math.degrees(b), math.degrees(c))


def rot_jeu(pitch, yaw, roll):
    """ModelPart / PoseStack : Rz(roll) · Ry(yaw) · Rx(pitch), repère où il est appliqué."""
    return mm(rz(roll), mm(ry(yaw), rx(pitch)))


# objet en main : rotation X -90°, Y 180° du jeu, passée dans le repère de Blockbench (Modeles.TENUE)
TENUE = mm(rz(math.pi), mm(rx(-math.pi / 2), ry(math.pi)))
TENUE_INV = tr(TENUE)
CENTRE_CORPS = (0.0, 11.2, 0.0)       # 0,7 bloc : le corps entier tourne autour (PlayerRendererMixin)

# squelette du pantin (pantin_mouvements.bbmodel) : pivots de repos
PIVOT = {"racine": (0, 0, 0), "corps_bas": (0, 12, 0), "corps_haut": (0, 18, 0), "tete": (0, 24, 0),
         "bras_droit_haut": (6, 22, 0), "bras_droit_bas": (6, 18, 0), "poing_droit": (6, 12, 0),
         "bras_gauche_haut": (-6, 22, 0), "bras_gauche_bas": (-6, 18, 0), "poing_gauche": (-6, 12, 0),
         "jambe_droite_haut": (2, 12, 0), "jambe_droite_bas": (2, 6, 0), "jambe_gauche_haut": (-2, 12, 0),
         "jambe_gauche_bas": (-2, 6, 0)}


def _depl(voulu, repos):
    """Clé de position de Blockbench (x inversé) qui amène le pivot de `repos` à `voulu` (repère du parent inchangé)."""
    d = sub(voulu, repos)
    return (-d[0], d[1], d[2])


def rot_affichage(r):
    """Rotation d'un réglage d'affichage d'objet (ItemTransform : rotationXYZ, degrés)."""
    return mm(rx(math.radians(r[0])), mm(ry(math.radians(r[1])), rz(math.radians(r[2]))))


def angles_jeu(R):
    """(pitch, yaw, roll) tels que R = Rz(roll) · Ry(yaw) · Rx(pitch) (radians)."""
    yaw = math.asin(max(-1.0, min(1.0, -R[2][0])))
    return math.atan2(R[2][1], R[2][2]), yaw, math.atan2(R[1][0], R[0][0])


# Les animations de Better Combat sont faites pour une arme tenue comme l'épée du jeu (affichage « handheld ») ; nos armes
# de la forge ont leur propre réglage en main (hache tête levée, lance relevée, bâton debout...). L'écart (rotation de notre
# réglage depuis celui de l'épée, autour du poing) est retiré pendant les poses et les coups : l'arme bouge alors comme
# chez Better Combat, et au repos à une main elle garde son propre réglage.
AFFICHAGE_EPEE = (-5.0, -90.0, 0.0)
POING_OBJET = (0.0, -2.0, 2.0)        # centre de la poignée dans le repère de l'objet en main (modèles de la forge)


def ecart_affichage(r):
    """Rotation X (repère de l'objet en main) telle que notre affichage = X · celui de l'épée."""
    return mm(rot_affichage(r), tr(rot_affichage(AFFICHAGE_EPEE)))


def vers_pantin(bc, haut_seul=False, ecart=None):
    """
    Pose Better Combat → clés du pantin {os: {"rotation": (x, y, z), "position": (x, y, z)}}.
    haut_seul : variante « en marchant » (les jambes ne sont pas touchées : elles gardent le pas).
    """
    res = {}
    b = bc["body"]
    R = rot_jeu(b[3], b[4], b[5])
    p = add(tuple(16.0 * c for c in b[:3]), sub(CENTRE_CORPS, mv(R, CENTRE_CORPS)))
    # (haut_seul : même chose, mais les jambes gardent le pas du mouvement en cours.) Le tronc reste d'un bloc : jamais de
    # torsion du haut sur le bas ni du bas sur les jambes (la taille du corps cousu s'ouvrirait, TestPantins « tronc rigide »)
    res["racine"] = {"rotation": euler(R), "position": (-p[0], p[1], p[2])}
    res["corps_bas"] = {"rotation": (0.0, 0.0, 0.0), "position": (0.0, 0.0, 0.0)}
    res["corps_haut"] = {"rotation": (0.0, 0.0, 0.0), "position": (0.0, 0.0, 0.0)}
    # bras : le cube du bras du jeu est décalé d'un pixel vers l'extérieur de son pivot ; celui du pantin est centré
    for cote, partie, ext in (("droit", "rightArm", 1.0), ("gauche", "leftArm", -1.0)):
        v = bc[partie]
        Ra = rot_jeu(-v[3], -v[4], v[5])     # repère du jeu (y en bas, x inversé) → Blockbench : pitch et yaw changent de signe
        piv_jeu = (-v[0], 24.0 - v[1], v[2])
        voulu = add(piv_jeu, mv(Ra, (ext, 0.0, 0.0)))
        res["bras_%s_haut" % cote] = {"rotation": (math.degrees(v[3]), math.degrees(v[4]), math.degrees(v[5])),
                                      "position": _depl(voulu, PIVOT["bras_%s_haut" % cote])}
        res["bras_%s_bas" % cote] = {"rotation": (0.0, 0.0, 0.0), "position": (0.0, 0.0, 0.0)}
        it = bc["rightItem" if cote == "droit" else "leftItem"]
        Ri = rot_jeu(it[3], it[4], it[5])
        pos_it = (it[0], it[1], it[2])
        if ecart is not None and cote == "droit":
            C = tr(ecart)          # on retire l'écart de notre réglage, autour de la poignée
            pos_it = add(pos_it, mv(Ri, sub(POING_OBJET, mv(C, POING_OBJET))))
            Ri = mm(Ri, C)
        Q = mm(TENUE, mm(Ri, TENUE_INV))
        w = sub(add((0.0, 0.0, -2.0), mv(TENUE, pos_it)), mv(Q, (0.0, 0.0, -2.0)))
        res["poing_" + cote] = {"rotation": euler(Q), "position": (-w[0], w[1], w[2])}
    if not haut_seul:
        for cote, partie in (("droite", "rightLeg"), ("gauche", "leftLeg")):
            v = bc[partie]
            piv_jeu = (-v[0], 24.0 - v[1], v[2])
            res["jambe_%s_haut" % cote] = {"rotation": (math.degrees(v[3]), math.degrees(v[4]), math.degrees(v[5])),
                                           "position": _depl(piv_jeu, PIVOT["jambe_%s_haut" % cote])}
            res["jambe_%s_bas" % cote] = {"rotation": (0.0, 0.0, 0.0), "position": (0.0, 0.0, 0.0)}
    h = bc["head"]
    # la tête suit le regard en hauteur (Better Combat coupe son pitch) ; Vorace ajoute le regard par-dessus
    res["tete"] = {"rotation": (0.0, math.degrees(h[4]), math.degrees(h[5])),
                   "position": _depl((-h[0], 24.0 - h[1], h[2]), PIVOT["tete"])}
    return res


def depuis_pantin_bras(rotation, position, cote):
    """Inverse de vers_pantin pour un bras : clés du pantin → valeurs du jeu [x, y, z, pitch, yaw, roll] (radians)."""
    ext = 1.0 if cote == "droit" else -1.0
    Ra = mat(rotation)
    piv = add(PIVOT["bras_%s_haut" % cote], (-position[0], position[1], position[2]))
    piv_jeu = sub(piv, mv(Ra, (ext, 0.0, 0.0)))
    return [-piv_jeu[0], 24.0 - piv_jeu[1], piv_jeu[2]] + [math.radians(c) for c in rotation]

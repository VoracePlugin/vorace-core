# Lecture des animations d'Epic Fight (armature « biped ») et passage sur le squelette du pantin.
#
# Les fichiers lus (outils/epic_fight/*.json) viennent d'Epic Fight 20.14.2 (Epic-Fight/epicfight, commit d4347c9), sous
# licence GPL-3.0 : voir outils/epic_fight/LICENCE.md. Les animations du pantin qui en sont tirées gardent cette licence.
#
# Ce que fait Epic Fight (JsonAssetLoader, RenderItemBase), reproduit ici :
#   - chaque articulation a, par clé, sa matrice locale 4×4 (lignes) dans le repère de Blender ; la racine (« Root ») est
#     passée dans le repère de Minecraft par une rotation de -90° autour de X (BLENDER_TO_MINECRAFT_COORD) ;
#   - entre deux clés : translation linéaire, rotation par slerp (JointTransform.interpolate) ;
#   - l'objet tenu est dessiné au repère de « Tool_R » · T(0, 0, -0,13) · Rx(-90°), puis avec le réglage d'affichage
#     « troisième personne, main droite » de l'objet (comme le jeu).
# Le repère du modèle d'Epic Fight (x à droite, y en haut, avant en -z, 1 bloc = 16 px) est celui du pantin, et le squelette
# au repos d'Epic Fight a les mêmes articulations que le pantin à un demi-pixel près (épaules en (±6 ; 22,3), hanches en
# (±2 ; 12,2), coudes en 17,5, genoux en 6,2) : on reprend les rotations de chaque os, et les positions des articulations.
import json
import math
import os

import numpy as np

import better_combat as BC

DOSSIER = os.path.join(os.path.dirname(os.path.abspath(__file__)), "epic_fight")
BLENDER_VERS_MC = np.array([[1, 0, 0, 0], [0, 0, 1, 0], [0, -1, 0, 0], [0, 0, 0, 1.0]])

# os du pantin ← articulation d'Epic Fight (Hand = avant-bras, Tool = objet tenu ; Leg = tibia)
OS = {"corps_bas": "Torso", "corps_haut": "Chest", "tete": "Head",
      "bras_droit_haut": "Arm_R", "bras_droit_bas": "Hand_R", "bras_gauche_haut": "Arm_L", "bras_gauche_bas": "Hand_L",
      "jambe_droite_haut": "Thigh_R", "jambe_droite_bas": "Leg_R", "jambe_gauche_haut": "Thigh_L", "jambe_gauche_bas": "Leg_L"}
PARENT = {"corps_bas": "racine", "corps_haut": "corps_bas", "tete": "corps_haut",
          "bras_droit_haut": "corps_haut", "bras_droit_bas": "bras_droit_haut",
          "bras_gauche_haut": "corps_haut", "bras_gauche_bas": "bras_gauche_haut",
          "jambe_droite_haut": "racine", "jambe_droite_bas": "jambe_droite_haut",
          "jambe_gauche_haut": "racine", "jambe_gauche_bas": "jambe_gauche_haut"}
OUTIL = {"droit": "Tool_R", "gauche": "Tool_L"}


def _q_de(m):
    t = m[0, 0] + m[1, 1] + m[2, 2]
    if t > 0:
        s = math.sqrt(t + 1.0) * 2
        q = ((m[2, 1] - m[1, 2]) / s, (m[0, 2] - m[2, 0]) / s, (m[1, 0] - m[0, 1]) / s, 0.25 * s)
    elif m[0, 0] > m[1, 1] and m[0, 0] > m[2, 2]:
        s = math.sqrt(1.0 + m[0, 0] - m[1, 1] - m[2, 2]) * 2
        q = (0.25 * s, (m[0, 1] + m[1, 0]) / s, (m[0, 2] + m[2, 0]) / s, (m[2, 1] - m[1, 2]) / s)
    elif m[1, 1] > m[2, 2]:
        s = math.sqrt(1.0 + m[1, 1] - m[0, 0] - m[2, 2]) * 2
        q = ((m[0, 1] + m[1, 0]) / s, 0.25 * s, (m[1, 2] + m[2, 1]) / s, (m[0, 2] - m[2, 0]) / s)
    else:
        s = math.sqrt(1.0 + m[2, 2] - m[0, 0] - m[1, 1]) * 2
        q = ((m[0, 2] + m[2, 0]) / s, (m[1, 2] + m[2, 1]) / s, 0.25 * s, (m[1, 0] - m[0, 1]) / s)
    q = np.array(q)
    return q / np.linalg.norm(q)


def _m_de(q):
    x, y, z, w = q
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def slerp(qa, qb, u):
    d = float(np.dot(qa, qb))
    if d < 0:
        qb, d = -qb, -d
    if d > 0.9995:
        q = qa + (qb - qa) * u
        return q / np.linalg.norm(q)
    th = math.acos(d)
    return (math.sin((1 - u) * th) * qa + math.sin(u * th) * qb) / math.sin(th)


def _decomposer(M):
    R = M[:3, :3].copy()
    for k in range(3):
        R[:, k] /= np.linalg.norm(R[:, k])
    return _q_de(R), M[:3, 3].copy()


class Armature:
    def __init__(self):
        d = json.load(open(os.path.join(DOSSIER, "_armature_biped.json")))
        self.local, self.parent, self.ordre = {}, {}, []

        def lire(n, par, racine):
            M = np.array(n["transform"], float).reshape(4, 4)
            if racine:
                M = BLENDER_VERS_MC @ M
            self.local[n["name"]] = M
            self.parent[n["name"]] = par
            self.ordre.append(n["name"])
            for c in n.get("children", []):
                lire(c, n["name"], False)

        for r in d["armature"]["hierarchy"]:
            lire(r, None, True)
        self.repos = self.monde(self.local)

    def monde(self, local):
        W = {}
        for j in self.ordre:
            p = self.parent[j]
            W[j] = local[j] if p is None else W[p] @ local[j]
        return W


ARMATURE = None


class Anim:
    """Une animation d'Epic Fight : matrices locales par articulation, interpolées comme le jeu."""

    def __init__(self, nom):
        global ARMATURE
        if ARMATURE is None:
            ARMATURE = Armature()
        self.nom = nom
        d = json.load(open(os.path.join(DOSSIER, nom + ".json")))
        self.cles = {}
        racine = True
        for e in d["animation"]:
            ts, cl = [], []
            for t, m in zip(e["time"], e["transform"]):
                if t < 0:
                    continue
                M = np.array(m, float).reshape(4, 4)
                if racine:
                    M = BLENDER_VERS_MC @ M
                ts.append(float(t))
                cl.append(_decomposer(M))
            self.cles[e["name"]] = (ts, cl)
            racine = False
        self.duree = max(ts[-1] for ts, _ in self.cles.values())

    def local(self, t):
        res = {}
        for j in ARMATURE.ordre:
            if j not in self.cles:
                res[j] = ARMATURE.local[j]
                continue
            ts, cl = self.cles[j]
            if t <= ts[0]:
                q, p = cl[0]
            elif t >= ts[-1]:
                q, p = cl[-1]
            else:
                k = max(i for i in range(len(ts)) if ts[i] <= t)
                u = (t - ts[k]) / (ts[k + 1] - ts[k]) if ts[k + 1] > ts[k] else 0.0
                q = slerp(cl[k][0], cl[k + 1][0], u)
                p = cl[k][1] + (cl[k + 1][1] - cl[k][1]) * u
            M = np.eye(4)
            M[:3, :3] = _m_de(q)
            M[:3, 3] = p
            res[j] = M
        return res

    def monde(self, t):
        return ARMATURE.monde(self.local(t))


def _rot(W, j):
    """Rotation de l'articulation depuis son repos (repère du modèle)."""
    R = W[j][:3, :3]
    R0 = ARMATURE.repos[j][:3, :3]
    return R @ R0.T


def _px(W, j):
    return W[j][:3, 3] * 16.0


def _vers_cle(R):
    return BC.euler([list(map(float, r)) for r in R])


def _depl_cle(Rpar, ppar_monde, piv, ppar_repos, voulu):
    """Clé de position (Blockbench) qui amène le pivot de l'os en `voulu` (pixels, monde), parent posé en (Rpar, ppar)."""
    d = Rpar.T @ (np.array(voulu) - np.array(ppar_monde)) - (np.array(piv) - np.array(ppar_repos))
    return (-float(d[0]), float(d[1]), float(d[2]))


TENUE = np.array(BC.TENUE)
C0 = np.array((0.0, 0.0, -2.0))


def vers_pantin(W, haut_seul=False, ecart=None, racine_xz=(0.0, 0.0), proportions=True):
    """
    Pose d'Epic Fight (matrices monde, repère du modèle, blocs) → clés du pantin.
    haut_seul : en marchant, les jambes gardent le pas ; la rotation du bassin passe sur corps_bas.
    racine_xz : déplacement horizontal de la racine (px) gardé (Epic Fight fait avancer le joueur ; ici le joueur ne bouge
    pas : l'appelant décide de ce qu'il en garde).
    """
    P = BC.PIVOT
    res = {}
    monde = {}           # os du pantin → (rotation monde, position monde du pivot)
    Rr = _rot(W, "Root")
    pr = _px(W, "Root")
    # tout le corps est recalé pour que le bassin soit au-dessus de racine_xz (Epic Fight déplace le joueur ; le pantin, lui,
    # reste sur place sauf ce que l'appelant garde)
    h0 = ARMATURE.repos["Root"][:3, 3] * 16.0
    if haut_seul:
        # en marchant : le bassin reste à sa hauteur (les jambes gardent le pas), seul le tour du corps est repris
        dec = pr - np.array([0.0, h0[1], 0.0])
        pos = np.array([0.0, h0[1], 0.0]) - Rr @ h0
    else:
        dec = np.array([pr[0] - racine_xz[0], 0.0, pr[2] - racine_xz[1]])
        # la racine du pantin est aux pieds, celle d'Epic Fight au bassin (12,2 px au repos)
        pos = np.array([racine_xz[0], pr[1], racine_xz[1]]) - Rr @ h0
    res["racine"] = {"rotation": _vers_cle(Rr), "position": (-float(pos[0]), float(pos[1]), float(pos[2]))}
    monde["racine"] = (Rr, pos)
    for o in ("corps_bas", "corps_haut", "tete", "bras_droit_haut", "bras_droit_bas", "bras_gauche_haut", "bras_gauche_bas",
              "jambe_droite_haut", "jambe_droite_bas", "jambe_gauche_haut", "jambe_gauche_bas"):
        if haut_seul and o.startswith("jambe"):
            continue
        j = OS[o]
        par = PARENT[o]
        Rp, pp = monde[par]
        R = _rot(W, j)
        voulu = _px(W, j) - dec
        d = _depl_cle(Rp, pp, P[o], P[par], voulu)
        if proportions:
            # les os d'Epic Fight n'ont pas tout à fait la longueur de ceux du pantin (un demi-pixel à un pixel) : on retire
            # l'écart du repos, pour que le pantin garde ses proportions
            d0 = _ECART_REPOS()[o]
            d = tuple(a - b for a, b in zip(d, d0))
        res[o] = {"rotation": _vers_cle(Rp.T @ R), "position": d}
        monde[o] = (R, voulu)
    # objets tenus : repère de dessin d'Epic Fight = celui du pantin (poing · T(c0) · TENUE)
    for cote in ("droit", "gauche"):
        E = W[OUTIL[cote]] @ _T((0, 0, -0.13)) @ _Rx4(-math.pi / 2)
        Re, te = E[:3, :3], E[:3, 3] * 16.0 - dec
        if ecart is not None and cote == "droit":
            C = np.array(BC.tr(ecart))
            g = np.array(BC.POING_OBJET)
            te = te + Re @ (g - C @ g)
            Re = Re @ C
        Rb, pb = monde["bras_%s_bas" % cote]
        Rl = Rb.T @ Re
        tl = Rb.T @ (te - pb)
        Q = Rl @ TENUE.T
        pp = np.array(P["poing_" + cote]) - np.array(P["bras_%s_bas" % cote])
        w = tl - pp - Q @ C0
        res["poing_" + cote] = {"rotation": _vers_cle(Q), "position": (-float(w[0]), float(w[1]), float(w[2]))}
    # la tête : Vorace ajoute le regard par-dessus ; on garde ce que l'animation lui fait faire par rapport au buste
    return res


_ECART = {}


def _ECART_REPOS():
    if not _ECART:
        k = vers_pantin(ARMATURE.repos, proportions=False)
        _ECART.update({o: v["position"] for o, v in k.items()})
    return _ECART


def _T(v):
    M = np.eye(4)
    M[:3, 3] = v
    return M


def _Rx4(a):
    M = np.eye(4)
    c, s = math.cos(a), math.sin(a)
    M[1, 1], M[1, 2], M[2, 1], M[2, 2] = c, -s, s, c
    return M

package fr.vorace.mod;

import fr.vorace.modeles.Animateur.Pose;
import fr.vorace.modeles.ModeleBB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Le corps d'un joueur dessiné par le mod avec son vrai skin, sur le squelette du pantin (os « peau_... » : tête, torse
 * en deux, bras et jambes en deux). Sans Minecraft : ici la géométrie (une boîte par os, ses zones dans le skin) et le
 * maillage d'une pose.
 *
 * <p>Les deux moitiés d'un membre (et du torse) partagent leur section à la jointure : au lieu de deux boîtes qui se
 * chevauchent ou s'écartent quand le coude plie, leurs quatre coins communs sont posés sur le plan qui coupe l'angle en
 * deux (coupe d'onglet). La peau reste fermée et garde son épaisseur, quel que soit l'angle.
 */
public final class Corps {

    private Corps() {}

    /** Seconde couche du skin : 0,5 pixel autour de la tête, 0,25 autour du reste (comme le jeu). */
    public static final float CHAPEAU = 0.5f, VESTE = 0.25f;

    /**
     * Une boîte du corps, dans le repère de son os (pixels, par rapport au pivot).
     *
     * @param base       zone du skin de la couche de base : u, v, largeur, épaisseur (pixels)
     * @param couche     zone de la seconde couche : u, v
     * @param r0         première ligne de la zone lue sur les côtés (0 : moitié du haut ; 6 : moitié du bas d'un membre)
     * @param rh         nombre de lignes lues sur les côtés
     * @param partenaire index de la boîte soudée à celle-ci (-1 : aucune)
     * @param jointEnHaut la jointure est le dessus de cette boîte (sinon son dessous)
     * @param bras       boîte d'un bras : la seule dessinée à la première personne
     */
    public record Boite(int os, float[] de, float[] a, int[] base, int[] couche, int r0, int rh, boolean dessus, boolean dessous,
                        float gonfle, int partenaire, boolean jointEnHaut, boolean bras) {}

    /** Les boîtes du corps pour les deux formes de skin : bras larges (4 pixels) et bras fins (3 pixels). */
    public record Peau(List<Boite> large, List<Boite> fin) {}

    /** Reçoit le maillage : un quadrilatère à la fois (coins dans l'ordre haut-gauche, haut-droit, bas-droit, bas-gauche de sa zone). */
    public interface Sortie {
        /** @param xyz 12 nombres (4 coins) ; u, v en fraction de la texture du skin ; n : normale vers l'extérieur */
        void quad(float[] xyz, float u0, float v0, float u1, float v1, Vector3f n, boolean couche);
    }

    // ------------------------------------------------------------------ géométrie (serveur : le squelette a ses cubes)

    private static int[] zoneBase(String nom, boolean fin) {
        int b = fin ? 3 : 4;
        if (nom.equals("tete")) return new int[]{0, 0, 8, 8};
        if (nom.startsWith("corps")) return new int[]{16, 16, 8, 4};
        if (nom.startsWith("bras_droit")) return new int[]{40, 16, b, 4};
        if (nom.startsWith("bras_gauche")) return new int[]{32, 48, b, 4};
        if (nom.startsWith("jambe_droite")) return new int[]{0, 16, 4, 4};
        return new int[]{16, 48, 4, 4};
    }

    private static int[] zoneCouche(String nom) {
        if (nom.equals("tete")) return new int[]{32, 0};
        if (nom.startsWith("corps")) return new int[]{16, 32};
        if (nom.startsWith("bras_droit")) return new int[]{40, 32};
        if (nom.startsWith("bras_gauche")) return new int[]{48, 48};
        if (nom.startsWith("jambe_droite")) return new int[]{0, 32};
        return new int[]{0, 48};
    }

    /**
     * Les boîtes du corps d'après le squelette du pantin (os « peau_... » avec leur cube). Un membre « x_haut » / « x_bas »
     * (et le torse) devient deux boîtes de même section, qui se touchent au pivot de l'os du bas (ou du haut du torse) :
     * le recouvrement des cubes du pantin (fait pour des morceaux rigides) disparaît, la jointure est soudée au dessin.
     */
    public static List<Boite> boites(ModeleBB squelette, boolean fin) {
        List<Boite> l = new ArrayList<>();
        if (squelette == null) return l;
        List<String> noms = new ArrayList<>();
        for (int k = 0; k < squelette.parties().size(); k++) {
            ModeleBB.Partie p = squelette.parties().get(k);
            String n = p.nom() == null ? "" : p.nom().toLowerCase(Locale.ROOT);
            if (!n.startsWith("peau_") || p.cubes().isEmpty()) continue;
            String nom = n.substring(5);
            ModeleBB.Cube c = p.cubes().get(0);
            // la boîte, en pixels du modèle
            double[] de = c.de().clone(), a = c.a().clone();
            boolean tete = nom.equals("tete"), bas = nom.endsWith("_bas"), haut = nom.endsWith("_haut");
            boolean bras = nom.startsWith("bras"), torse = nom.startsWith("corps");
            int autre = haut || bas ? indexOs(squelette, "peau_" + nom.substring(0, nom.length() - (haut ? 5 : 4)) + (haut ? "_bas" : "_haut")) : -1;
            boolean paire = autre >= 0 && !squelette.parties().get(autre).cubes().isEmpty();
            if (paire) {
                ModeleBB.Partie o = squelette.parties().get(autre);
                // la moitié du côté du tronc : le haut d'un membre, le bas du torse ; l'autre est l'os enfant
                boolean coteTronc = torse ? bas : haut;
                // même section pour les deux moitiés : celle de la moitié du côté du tronc
                ModeleBB.Cube ref = coteTronc ? c : o.cubes().get(0);
                de[0] = Math.round(ref.de()[0]); a[0] = Math.round(ref.a()[0]);
                de[2] = Math.round(ref.de()[2]); a[2] = Math.round(ref.a()[2]);
                // la jointure : le pivot de l'os enfant (le coude, le genou, la taille)
                double joint = (coteTronc ? o : p).pivot()[1];
                if (bas) { a[1] = joint; de[1] = Math.round(de[1]); }
                else { de[1] = joint; a[1] = Math.round(a[1]); }
            }
            if (fin && bras) {
                // bras fin : l'os garde sa place, la boîte perd son pixel extérieur (droite : +x, gauche : -x)
                if (nom.contains("droit")) a[0] -= (a[0] - de[0]) / 4; else de[0] += (a[0] - de[0]) / 4;
            }
            float[] fde = new float[3], fa = new float[3];
            for (int i = 0; i < 3; i++) {
                fde[i] = (float) (de[i] - p.pivot()[i]);
                fa[i] = (float) (a[i] - p.pivot()[i]);
            }
            int h = Math.round(fa[1] - fde[1]);
            // lignes du skin lues sur les côtés : la moitié du haut lit les premières, celle du bas les suivantes
            int r0 = paire && bas ? 12 - h : 0;
            l.add(new Boite(k, fde, fa, zoneBase(nom, fin), zoneCouche(nom), r0, h, true, true, tete ? CHAPEAU : VESTE, -1, bas, bras));
            noms.add(nom);
        }
        // partenaires : « x_haut » et « x_bas »
        List<Boite> r = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) {
            String nom = noms.get(i);
            int part = -1;
            if (nom.endsWith("_haut") || nom.endsWith("_bas")) {
                boolean haut = nom.endsWith("_haut");
                String voulu = nom.substring(0, nom.length() - (haut ? 5 : 4)) + (haut ? "_bas" : "_haut");
                part = noms.indexOf(voulu);
            }
            Boite b = l.get(i);
            // la jointure est le dessus de la moitié « bas », le dessous de la moitié « haut » ; pas de face à la jointure
            boolean jointEnHaut = nom.endsWith("_bas");
            boolean dessus = part < 0 || !jointEnHaut, dessous = part < 0 || jointEnHaut;
            r.add(new Boite(b.os(), b.de(), b.a(), b.base(), b.couche(), b.r0(), b.rh(), dessus, dessous, b.gonfle(), part, jointEnHaut, b.bras()));
        }
        return r;
    }

    private static int indexOs(ModeleBB m, String nom) {
        for (int k = 0; k < m.parties().size(); k++) if (nom.equalsIgnoreCase(m.parties().get(k).nom())) return k;
        return -1;
    }

    // ------------------------------------------------------------------ maillage d'une pose

    /** Les 8 coins d'une boîte : indice = (x haut ? 1 : 0) + (y haut ? 2 : 0) + (z haut ? 4 : 0). */
    static Vector3f[] coins(Boite b, float g, Pose p, float echelleOs, Vector3f avant) {
        Vector3f[] c = new Vector3f[8];
        boolean soudee = b.partenaire() >= 0;
        for (int i = 0; i < 8; i++) {
            boolean hx = (i & 1) != 0, hy = (i & 2) != 0, hz = (i & 4) != 0;
            // la seconde couche gonfle la boîte, sauf du côté de la jointure (les deux moitiés y partagent leur section)
            float gy = soudee && hy == b.jointEnHaut() ? 0f : g;
            Vector3f v = new Vector3f((hx ? b.a()[0] + g : b.de()[0] - g), (hy ? b.a()[1] + gy : b.de()[1] - gy), (hz ? b.a()[2] + g : b.de()[2] - g));
            v.div(16f).mul(p.echelle()).div(echelleOs);
            p.rotation().transform(v);
            c[i] = v.add(p.translation()).add(avant);
        }
        return c;
    }

    /** Soude deux boîtes à leur jointure : les quatre coins communs vont sur le plan qui coupe l'angle en deux. */
    static void souder(Vector3f[] parent, boolean parentJointEnHaut, Vector3f[] enfant, boolean enfantJointEnHaut) {
        int pj = parentJointEnHaut ? 2 : 0, po = parentJointEnHaut ? 0 : 2;
        int ej = enfantJointEnHaut ? 2 : 0, eo = enfantJointEnHaut ? 0 : 2;
        Vector3f centreP = new Vector3f(), boutP = new Vector3f(), centreE = new Vector3f(), boutE = new Vector3f();
        for (int i = 0; i < 4; i++) {
            int xz = (i & 1) | ((i & 2) << 1);
            centreP.add(parent[xz | pj]);
            boutP.add(parent[xz | po]);
            centreE.add(enfant[xz | ej]);
            boutE.add(enfant[xz | eo]);
        }
        centreP.div(4f); boutP.div(4f); centreE.div(4f); boutE.div(4f);
        // sens du membre : du bout du parent vers la jointure, puis de la jointure vers le bout de l'enfant
        Vector3f dp = new Vector3f(centreP).sub(boutP), de = new Vector3f(boutE).sub(centreE);
        float lp = dp.length(), le = de.length();
        boolean court = lp < 1e-5f || le < 1e-5f;
        if (!court) {
            dp.div(lp);
            de.div(le);
        }
        Vector3f n = new Vector3f(dp).add(de);
        float denom = court || n.length() < 0.05f ? 0f : dp.dot(new Vector3f(n).normalize());
        if (denom < 0.2f) {
            // membre replié presque à fond sur lui-même (plus de 156°) : pas de plan d'onglet utilisable. Les coins communs
            // vont à mi-chemin des deux moitiés : la peau reste fermée (avant, la jointure restait ouverte : un trou)
            for (int i = 0; i < 4; i++) {
                int xz = (i & 1) | ((i & 2) << 1);
                Vector3f w = new Vector3f(parent[xz | pj]).add(enfant[xz | ej]).mul(0.5f);
                parent[xz | pj] = w;
                enfant[xz | ej] = new Vector3f(w);
            }
            return;
        }
        n.normalize();
        Vector3f c = new Vector3f(centreP).add(centreE).mul(0.5f);
        float max = 0.75f * Math.min(lp, le);
        for (int i = 0; i < 4; i++) {
            int xz = (i & 1) | ((i & 2) << 1);
            Vector3f q = parent[xz | pj];
            float t = new Vector3f(c).sub(q).dot(n) / denom;
            t = Math.max(-max, Math.min(max, t));
            Vector3f w = new Vector3f(dp).mul(t).add(q);
            parent[xz | pj] = w;
            enfant[xz | ej] = new Vector3f(w);
        }
    }

    /**
     * Hanches : le haut de chaque cuisse est cousu au dessous du bassin. Les jambes ne sont pas les enfants du bassin dans le
     * squelette (elles partent de la racine) : quand le bassin tourne ou se penche pendant un coup (jusqu'à 45° dans les
     * combos), le dessous du bassin et le haut des cuisses s'écartaient (jusqu'à 5 pixels, mesuré sur toutes les animations
     * des classes) et le corps paraissait coupé à la taille. Les quatre coins du haut de la cuisse suivent maintenant le
     * bassin (là où ils sont au repos sous lui) ; le genou suit toujours la jambe, la cuisse s'étire entre les deux comme une
     * peau. Le dessus de la cuisse, collé au dessous du bassin, n'est plus dessiné.
     *
     * @param couche seconde couche du skin (boîtes gonflées)
     * @return pour chaque boîte, vrai si son dessus est cousu au bassin
     */
    static boolean[] hanches(List<Boite> boites, ModeleBB squelette, Pose[] poses, Vector3f[][] coins, boolean couche, Vector3f avant) {
        boolean[] cousue = new boolean[boites.size()];
        int bassin = indexOs(squelette, "peau_corps_bas");
        if (bassin < 0 || bassin >= poses.length || poses[bassin] == null) return cousue;
        ModeleBB.Partie pb = squelette.parties().get(bassin);
        float eb = (float) Math.max(1e-6, pb.echelle());
        Pose posB = poses[bassin];
        for (int i = 0; i < boites.size(); i++) {
            Boite b = boites.get(i);
            if (coins[i] == null || b.os() < 0 || b.os() >= squelette.parties().size()) continue;
            ModeleBB.Partie p = squelette.parties().get(b.os());
            String nom = p.nom() == null ? "" : p.nom().toLowerCase(Locale.ROOT);
            if (!nom.startsWith("peau_jambe") || !nom.endsWith("_haut")) continue;
            float g = couche ? b.gonfle() : 0f;
            // les quatre coins du dessus (y haut), au repos, dans le repère du bassin
            for (int k = 0; k < 8; k++) {
                if ((k & 2) == 0) continue;
                boolean hx = (k & 1) != 0, hz = (k & 4) != 0;
                double x = (hx ? b.a()[0] + g : b.de()[0] - g) + p.pivot()[0];
                double y = b.a()[1] + g + p.pivot()[1];
                double z = (hz ? b.a()[2] + g : b.de()[2] - g) + p.pivot()[2];
                Vector3f v = new Vector3f((float) (x - pb.pivot()[0]), (float) (y - pb.pivot()[1]), (float) (z - pb.pivot()[2]));
                v.div(16f).mul(posB.echelle()).div(eb);
                posB.rotation().transform(v);
                coins[i][k] = v.add(posB.translation()).add(avant);
            }
            cousue[i] = true;
        }
        return cousue;
    }

    /**
     * (mod 0.8.2) La cape du joueur (celle de son compte), dessinée par le mod sur son corps animé : le jeu ne dessine plus le
     * joueur, donc plus sa cape. Une plaque de 10 × 16 × 1 pixels accrochée en haut du dos (os « peau_corps_haut »), qui
     * suit le buste et se soulève comme celle du jeu. Zones d'une texture de cape du jeu (64 × 32).
     *
     * @param leve  angle vers l'arrière (degrés, comme le jeu : 6 au repos, plus en marchant ou en courant)
     * @param biais balancement de côté (degrés)
     * @return le nombre de faces (6), ou 0 sans buste dans le squelette
     */
    public static int cape(ModeleBB squelette, Pose[] poses, float leve, float biais, Sortie sortie) {
        int k = indexOs(squelette, "peau_corps_haut");
        if (k < 0 || k >= poses.length || poses[k] == null) return 0;
        ModeleBB.Partie p = squelette.parties().get(k);
        Pose pose = poses[k];
        float e = (float) Math.max(1e-6, p.echelle());
        // accroche : haut du dos (sommet du torse, au ras de sa face arrière), dans le repère de l'os
        double haut = 24, dos = 2.1;
        if (!p.cubes().isEmpty()) {
            haut = p.cubes().get(0).a()[1];
            dos = p.cubes().get(0).a()[2] + 0.05;
        }
        Vector3f accroche = new Vector3f((float) (0 - p.pivot()[0]), (float) (haut - p.pivot()[1]), (float) (dos - p.pivot()[2]));
        Quaternionf r = new Quaternionf().rotateZ((float) Math.toRadians(biais)).rotateX((float) -Math.toRadians(leve));
        // les six faces : coins (x, y, z de la plaque, accroche à l'origine) haut-gauche, haut-droit, bas-droit, bas-gauche de la
        // zone u0 v0 u1 v1, dans l'ordre que le jeu affiche vu de dehors (il cache les faces vues de dos). (0.8.6) Avant,
        // l'ordre était inversé : de dos, on voyait la face de dedans à travers la cape (essai en jeu avec une cape de contrôle :
        // le dedans rouge se voyait de dos), plus sombre : la cape paraissait dans l'ombre (retour d'Antoine)
        float[][][] faces = {
            {{5, 0, 1}, {-5, 0, 1}, {-5, -16, 1}, {5, -16, 1}},     // dehors (vu de dos)
            {{-5, 0, 0}, {5, 0, 0}, {5, -16, 0}, {-5, -16, 0}},     // dedans (contre le dos)
            {{5, 0, 0}, {-5, 0, 0}, {-5, 0, 1}, {5, 0, 1}},         // dessus
            {{5, -16, 1}, {-5, -16, 1}, {-5, -16, 0}, {5, -16, 0}}, // dessous
            {{5, 0, 0}, {5, 0, 1}, {5, -16, 1}, {5, -16, 0}},       // côté x+
            {{-5, 0, 1}, {-5, 0, 0}, {-5, -16, 0}, {-5, -16, 1}},   // côté x-
        };
        // (dehors et dedans : u de droite à gauche, sinon l'image de la cape était à l'envers vue de dos)
        float[][] zones = {{11, 1, 1, 17}, {22, 1, 12, 17}, {11, 0, 1, 1}, {21, 0, 11, 1}, {0, 1, 1, 17}, {11, 1, 12, 17}};
        float[] xyz = new float[12];
        Vector3f[] c = new Vector3f[4];
        for (int f = 0; f < 6; f++) {
            for (int s = 0; s < 4; s++) {
                Vector3f v = r.transform(new Vector3f(faces[f][s][0], faces[f][s][1], faces[f][s][2])).add(accroche);
                v.div(16f).mul(pose.echelle()).div(e);
                pose.rotation().transform(v);
                c[s] = v.add(pose.translation());
                xyz[s * 3] = c[s].x;
                xyz[s * 3 + 1] = c[s].y;
                xyz[s * 3 + 2] = c[s].z;
            }
            Vector3f n = new Vector3f(c[1]).sub(c[0]).cross(new Vector3f(c[3]).sub(c[0]));
            if (n.lengthSquared() > 1e-12f) n.normalize();
            sortie.quad(xyz, zones[f][0] / 64f, zones[f][1] / 32f, zones[f][2] / 64f, zones[f][3] / 32f, n, false);
        }
        return 6;
    }

    private static final int[][] FACES = {
        // coins (indices) dans l'ordre haut-gauche, haut-droit, bas-droit, bas-gauche de la zone du skin (voir PeauUV.carre)
        {3, 2, 0, 1},   // north (z bas) : lu depuis +x
        {6, 7, 5, 4},   // south (z haut) : lu depuis -x
        {7, 3, 1, 5},   // east (x haut) : lu depuis l'arrière
        {2, 6, 4, 0},   // west (x bas) : lu depuis l'avant
        {7, 6, 2, 3},   // up
        {5, 4, 0, 1},   // down
    };
    private static final float[][] NORMALES = {{0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    /**
     * Le maillage du corps dans une pose : pour chaque boîte, ses faces de base puis celles de la seconde couche.
     *
     * @param poses         pose de chaque os (Animateur.posesCompletes)
     * @param avant         décalage ajouté à tout (recul de la copie pour soi), ou null
     * @param seulementBras première personne : les bras seulement
     * @param secondeCouche dessine aussi la seconde couche du skin
     */
    public static int maillage(List<Boite> boites, ModeleBB squelette, Pose[] poses, Vector3f avant, boolean seulementBras, boolean secondeCouche,
                               Sortie sortie) {
        Vector3f dec = avant == null ? new Vector3f() : avant;
        int quads = 0;
        for (int couche = 0; couche < (secondeCouche ? 2 : 1); couche++) {
            Vector3f[][] coins = new Vector3f[boites.size()][];
            for (int i = 0; i < boites.size(); i++) {
                Boite b = boites.get(i);
                if (b.os() < 0 || b.os() >= poses.length || poses[b.os()] == null) continue;
                float e = (float) Math.max(1e-6, squelette.parties().get(b.os()).echelle());
                coins[i] = coins(b, couche == 0 ? 0f : b.gonfle(), poses[b.os()], e, dec);
            }
            boolean[] cousue = hanches(boites, squelette, poses, coins, couche == 1, dec);
            for (int i = 0; i < boites.size(); i++) {
                Boite b = boites.get(i);
                int p = b.partenaire();
                // une fois par paire : depuis la moitié la plus proche du tronc (celle dont la jointure n'est pas « en haut »
                // pour un membre ; pour le torse, le bas, dont la jointure est en haut)
                if (p <= i || p >= boites.size() || coins[i] == null || coins[p] == null) continue;
                Boite o = boites.get(p);
                boolean iParent = squelette.parties().get(o.os()).parent() == b.os() || !(squelette.parties().get(b.os()).parent() == o.os());
                if (iParent) souder(coins[i], b.jointEnHaut(), coins[p], o.jointEnHaut());
                else souder(coins[p], o.jointEnHaut(), coins[i], b.jointEnHaut());
            }
            float[] xyz = new float[12];
            Vector3f n = new Vector3f();
            for (int i = 0; i < boites.size(); i++) {
                Boite b = boites.get(i);
                if (coins[i] == null || (seulementBras && !b.bras())) continue;
                Quaternionf rot = poses[b.os()].rotation();
                int u = couche == 0 ? b.base()[0] : b.couche()[0], v = couche == 0 ? b.base()[1] : b.couche()[1];
                int l = b.base()[2], pr = b.base()[3];
                boolean soudee = b.partenaire() >= 0;
                for (int f = 0; f < 6; f++) {
                    if (f == 4 && (!b.dessus() || (soudee && b.jointEnHaut()) || cousue[i])) continue;
                    if (f == 5 && (!b.dessous() || (soudee && !b.jointEnHaut()))) continue;
                    float u0, v0, u1, v1;
                    switch (f) {
                        case 0 -> { u0 = u + pr; v0 = v + pr + b.r0(); u1 = u0 + l; v1 = v0 + b.rh(); }
                        case 1 -> { u0 = u + 2 * pr + l; v0 = v + pr + b.r0(); u1 = u0 + l; v1 = v0 + b.rh(); }
                        case 2 -> { u0 = u; v0 = v + pr + b.r0(); u1 = u0 + pr; v1 = v0 + b.rh(); }
                        case 3 -> { u0 = u + pr + l; v0 = v + pr + b.r0(); u1 = u0 + pr; v1 = v0 + b.rh(); }
                        case 4 -> { u0 = u + pr; v0 = v; u1 = u0 + l; v1 = v0 + pr; }
                        default -> { u0 = u + pr + l; v0 = v; u1 = u0 + l; v1 = v0 + pr; }
                    }
                    for (int s = 0; s < 4; s++) {
                        Vector3f c = coins[i][FACES[f][s]];
                        xyz[s * 3] = c.x;
                        xyz[s * 3 + 1] = c.y;
                        xyz[s * 3 + 2] = c.z;
                    }
                    rot.transform(n.set(NORMALES[f][0], NORMALES[f][1], NORMALES[f][2]));
                    sortie.quad(xyz, u0 / 64f, v0 / 64f, u1 / 64f, v1 / 64f, n, couche == 1);
                    quads++;
                }
            }
        }
        return quads;
    }
}

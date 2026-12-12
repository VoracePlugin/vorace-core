package fr.vorace.mod;

import fr.vorace.modeles.Animateur.Pose;
import fr.vorace.modeles.ModeleBB;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * (1.29.0 / mod 0.11.0) Ce que le mod sait en plus du squelette d'un mob pour le rendre plus vivant, sans Bukkit ni
 * Minecraft (compilé dans le plugin et dans le mod) :
 * <ul>
 *   <li><b>yeux</b> : les cubes « oeil_d », « eye_l », « yeux »... (point, couleur, taille), qui luisent doucement quand le mob
 *       a une cible ;</li>
 *   <li><b>jambes</b> : cuisse, tibia, pied (« right_thigh », « right_shin », « right_foot »...) et la hauteur de la semelle
 *       sous la cheville, pour poser les pieds sur les marches et les pentes ;</li>
 *   <li><b>petits</b> : les os dont les cubes sont minuscules (3 pixels au plus), pas dessinés de loin.</li>
 * </ul>
 * Le serveur le calcule une fois par modèle (il a les cubes et les textures) et l'envoie au mod ({@link Protocole#DETAILS}).
 */
public final class Details {

    private Details() {}

    /** Un œil : os qui le porte, centre (pixels absolus de Blockbench), couleur 0xRRGGBB, taille (pixels). */
    public record Oeil(int os, float x, float y, float z, int couleur, float taille) {}

    /** Une jambe : index des os de la cuisse, du tibia et du pied ; semelle = pixels entre la cheville (pivot du pied) et la plante. */
    public record Jambe(int cuisse, int tibia, int pied, float semelle) {}

    public record Info(List<Oeil> yeux, List<Jambe> jambes, int[] petits) {
        public static final Info VIDE = new Info(List.of(), List.of(), new int[0]);

        public boolean vide() { return yeux.isEmpty() && jambes.isEmpty() && petits.length == 0; }
    }

    /** Couleur moyenne d'un cube (lue dans la texture par le serveur), ou -1 si elle n'est pas connue. */
    public interface Teinte {
        int couleur(ModeleBB m, ModeleBB.Cube c);
    }

    /** Taille au-dessous de laquelle un os est un « petit » détail (pixels, plus grand côté de ses cubes). */
    static final double PETIT_PX = 3.0;

    private static final String[][] JAMBES = {
        {"right_thigh", "right_shin", "right_foot"}, {"left_thigh", "left_shin", "left_foot"},
        {"cuisse_droite", "tibia_droit", "pied_droit"}, {"cuisse_gauche", "tibia_gauche", "pied_gauche"},
        {"cuisse_d", "tibia_d", "pied_d"}, {"cuisse_g", "tibia_g", "pied_g"}};

    /** Vrai si ce nom de cube ou d'os désigne un œil (et pas son orbite, sa monture, une paupière...). */
    static boolean oeil(String nom) {
        if (nom == null) return false;
        String n = nom.toLowerCase(Locale.ROOT);
        if (!(n.contains("oeil") || n.contains("œil") || n.contains("eye") || n.contains("yeux") || n.contains("pupil") || n.contains("iris")))
            return false;
        for (String non : new String[]{"monture", "orbite", "socket", "brow", "sourcil", "paupiere", "paupière", "lid", "cerne"})
            if (n.contains(non)) return false;
        return true;
    }

    /** Calcule les détails d'un modèle complet (avec ses cubes). */
    public static Info calculer(ModeleBB m, Teinte teinte) {
        List<ModeleBB.Partie> parties = m.parties();
        List<Oeil> yeux = new ArrayList<>();
        List<Integer> petits = new ArrayList<>();
        boolean[] parents = new boolean[parties.size()];
        for (ModeleBB.Partie p : parties) if (p.parent() >= 0 && p.parent() < parents.length) parents[p.parent()] = true;
        for (int i = 0; i < parties.size(); i++) {
            ModeleBB.Partie p = parties.get(i);
            boolean osOeil = oeil(p.nom());
            double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (ModeleBB.Cube c : p.cubes()) {
                for (int k = 0; k < 3; k++) {
                    lo[k] = Math.min(lo[k], c.de()[k]);
                    hi[k] = Math.max(hi[k], c.a()[k]);
                }
                if (osOeil || oeil(c.nom())) {
                    double sx = c.a()[0] - c.de()[0], sy = c.a()[1] - c.de()[1], sz = c.a()[2] - c.de()[2];
                    int coul = teinte == null ? -1 : teinte.couleur(m, c);
                    yeux.add(new Oeil(i, (float) ((c.de()[0] + c.a()[0]) / 2), (float) ((c.de()[1] + c.a()[1]) / 2), (float) ((c.de()[2] + c.a()[2]) / 2),
                        coul < 0 ? 0xFFE6B0 : coul & 0xFFFFFF, (float) Math.max(sx, Math.max(sy, sz))));
                }
            }
            if (p.visible() && !parents[i]) {
                double taille = Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]));
                String n = p.nom() == null ? "" : p.nom().toLowerCase(Locale.ROOT);
                // seulement un bout (pas un cou ni une main qui portent d'autres os : on verrait un trou) ; une lumière
                // (« lum_ ») se voit de loin même petite, un œil aussi
                if (taille <= PETIT_PX && !n.startsWith("lum_") && !osOeil) petits.add(i);
            }
        }
        // deux cubes d'un même œil (la flamme et sa pointe, l'œil et sa lueur) : un seul, le plus grand, de la couleur la plus vive
        List<Oeil> uniques = new ArrayList<>();
        for (Oeil o : yeux) {
            int k = -1;
            for (int u = 0; u < uniques.size(); u++) {
                Oeil x = uniques.get(u);
                if (x.os() == o.os() && Math.abs(x.x() - o.x()) + Math.abs(x.y() - o.y()) + Math.abs(x.z() - o.z()) < 1.6f) { k = u; break; }
            }
            if (k < 0) { uniques.add(o); continue; }
            Oeil x = uniques.get(k);
            Oeil grand = o.taille() > x.taille() ? o : x;
            int vive = clarte(o.couleur()) > clarte(x.couleur()) ? o.couleur() : x.couleur();
            uniques.set(k, new Oeil(grand.os(), grand.x(), grand.y(), grand.z(), vive, grand.taille()));
        }
        yeux = uniques;
        // au plus 8 yeux (une araignée n'a pas besoin de 8 halos pour qu'on voie qu'elle vise)
        if (yeux.size() > 8) yeux = new ArrayList<>(yeux.subList(0, 8));
        List<Jambe> jambes = new ArrayList<>();
        for (String[] noms : JAMBES) {
            int c = index(m, noms[0]), t = index(m, noms[1]), pd = index(m, noms[2]);
            if (c < 0 || t < 0 || pd < 0) continue;
            if (parties.get(t).parent() != c || parties.get(pd).parent() != t) continue;
            double bas = Double.MAX_VALUE;
            for (ModeleBB.Cube cu : parties.get(pd).cubes()) bas = Math.min(bas, Math.min(cu.de()[1], cu.a()[1]));
            float semelle = bas == Double.MAX_VALUE ? 0f : (float) Math.max(0, parties.get(pd).pivot()[1] - bas);
            jambes.add(new Jambe(c, t, pd, semelle));
        }
        if (jambes.size() > 2) jambes = new ArrayList<>(jambes.subList(0, 2));
        int[] pt = new int[petits.size()];
        for (int k = 0; k < pt.length; k++) pt[k] = petits.get(k);
        return new Info(List.copyOf(yeux), List.copyOf(jambes), pt);
    }

    private static int clarte(int c) {
        return (c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255);
    }

    private static int index(ModeleBB m, String nom) {
        for (int i = 0; i < m.parties().size(); i++) if (nom.equalsIgnoreCase(m.parties().get(i).nom())) return i;
        return -1;
    }

    /**
     * Position (blocs, depuis l'origine du modèle, axes du monde) d'un point du modèle (pixels absolus de Blockbench) porté
     * par l'os de cette pose : le point suit l'os comme ses cubes.
     */
    public static Vector3f point(Pose p, ModeleBB.Partie partie, float x, float y, float z, Vector3f dest) {
        double[] pv = partie.pivot();
        float k = (float) (1.0 / 16.0 / Math.max(1e-6, partie.echelle()));
        return dest.set((float) (x - pv[0]), (float) (y - pv[1]), (float) (z - pv[2])).mul(p.echelle()).mul(k)
            .rotate(p.rotation()).add(p.translation());
    }

    /** Pour chaque os : lui-même et tous ses descendants (un parent est toujours avant ses enfants). */
    public static int[][] sousArbres(ModeleBB m) {
        int n = m.parties().size();
        List<List<Integer>> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(new ArrayList<>(List.of(i)));
        // du dernier au premier : chaque os s'ajoute à tous ses ancêtres
        for (int i = n - 1; i >= 0; i--) {
            int p = m.parties().get(i).parent();
            while (p >= 0) {
                l.get(p).add(i);
                p = m.parties().get(p).parent();
            }
        }
        int[][] r = new int[n][];
        for (int i = 0; i < n; i++) {
            r[i] = new int[l.get(i).size()];
            for (int k = 0; k < r[i].length; k++) r[i][k] = l.get(i).get(k);
        }
        return r;
    }

    /** Copie profonde de poses (pour les garder d'une image à l'autre sans qu'un calcul les change). */
    public static Pose[] copie(Pose[] poses) {
        Pose[] r = new Pose[poses.length];
        for (int k = 0; k < poses.length; k++) {
            Pose p = poses[k];
            if (p != null) r[k] = new Pose(new Vector3f(p.translation()), new Quaternionf(p.rotation()), new Vector3f(p.echelle()));
        }
        return r;
    }

    /** Tourne un os et ses descendants de {@code q} autour du point {@code centre} (blocs). */
    public static void tourner(Pose[] poses, int[] arbre, Vector3f centre, Quaternionf q) {
        for (int k : arbre) {
            Pose p = k < poses.length ? poses[k] : null;
            if (p == null) continue;
            p.translation().sub(centre).rotate(q).add(centre);
            p.rotation().premul(q);
        }
    }

    /** Déplace toutes les poses de {@code dy} blocs. */
    public static void monter(Pose[] poses, float dy) {
        for (Pose p : poses) if (p != null) p.translation().y += dy;
    }

    /**
     * Plie une jambe pour que sa cheville monte de {@code monte} blocs (ou descende, si négatif), la hanche ne bougeant pas :
     * le genou se plie dans le plan où il pliait déjà (vers l'avant du mob s'il était tendu), le pied garde son orientation.
     *
     * @return faux si la jambe n'a pas pu être pliée (os absents)
     */
    public static boolean plier(Pose[] poses, int[][] arbres, Jambe j, float monte, Vector3f devant) {
        if (j.cuisse() >= poses.length || j.tibia() >= poses.length || j.pied() >= poses.length) return false;
        Pose c = poses[j.cuisse()], t = poses[j.tibia()], p = poses[j.pied()];
        if (c == null || t == null || p == null || Math.abs(monte) < 1e-4f) return false;
        Vector3f h = new Vector3f(c.translation()), k = new Vector3f(t.translation()), f = new Vector3f(p.translation());
        float l1 = k.distance(h), l2 = f.distance(k);
        if (l1 < 1e-4f || l2 < 1e-4f) return false;
        Quaternionf piedAvant = new Quaternionf(p.rotation());
        Vector3f cible = new Vector3f(f).add(0f, monte, 0f);
        Vector3f hc = new Vector3f(cible).sub(h);
        float d = hc.length();
        float dmin = Math.abs(l1 - l2) + 1e-3f, dmax = l1 + l2 - 1e-3f;
        if (d < 1e-4f) return false;
        if (d > dmax) { hc.mul(dmax / d); d = dmax; cible.set(h).add(hc); }
        if (d < dmin) { hc.mul(dmin / d); d = dmin; cible.set(h).add(hc); }
        Vector3f u = new Vector3f(hc).div(d);
        // direction du genou : la part de (genou - hanche) hors de l'axe hanche-cheville ; tendue, vers l'avant du mob
        Vector3f hk = new Vector3f(k).sub(h);
        Vector3f v = new Vector3f(hk).sub(new Vector3f(u).mul(hk.dot(u)));
        if (v.lengthSquared() < 1e-6f) v.set(devant).sub(new Vector3f(u).mul(devant.dot(u)));
        if (v.lengthSquared() < 1e-6f) return false;
        v.normalize();
        float a = (l1 * l1 - l2 * l2 + d * d) / (2 * d);
        float hauteur = (float) Math.sqrt(Math.max(0, l1 * l1 - a * a));
        Vector3f genou = new Vector3f(h).add(new Vector3f(u).mul(a)).add(new Vector3f(v).mul(hauteur));
        // la cuisse tourne autour de la hanche pour porter le genou à sa place
        Quaternionf q1 = new Quaternionf().rotationTo(new Vector3f(k).sub(h).normalize(), new Vector3f(genou).sub(h).normalize());
        tourner(poses, arbres[j.cuisse()], h, q1);
        // puis le tibia autour du genou pour porter la cheville sur la cible
        Vector3f f1 = new Vector3f(poses[j.pied()].translation());
        Vector3f k1 = new Vector3f(poses[j.tibia()].translation());
        Quaternionf q2 = new Quaternionf().rotationTo(new Vector3f(f1).sub(k1).normalize(), new Vector3f(cible).sub(k1).normalize());
        tourner(poses, arbres[j.tibia()], k1, q2);
        // le pied garde l'orientation de l'animation (à plat)
        Quaternionf q3 = new Quaternionf(piedAvant).mul(new Quaternionf(poses[j.pied()].rotation()).invert());
        tourner(poses, arbres[j.pied()], new Vector3f(poses[j.pied()].translation()), q3);
        return true;
    }
}

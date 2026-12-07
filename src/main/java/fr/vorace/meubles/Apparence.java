package fr.vorace.meubles;

import fr.vorace.meubles.Geometrie.Point;

import java.util.Locale;

/**
 * L'apparence propre d'un meuble posé quand elle n'est pas celle de sa définition : un décor de la map (adopté) a souvent
 * été posé à une autre taille, tourné ou décalé. Elle suit l'objet quand on le prend (molette) ou qu'on le casse, puis le
 * meuble reposé la reprend : il garde sa taille.
 *
 * @param echelle    échelle x, y, z de l'ItemDisplay
 * @param translation translation x, y, z
 * @param gauche     rotation gauche (quaternion x, y, z, w)
 * @param droite     rotation droite (quaternion x, y, z, w)
 * @param affichage  ItemDisplayTransform (NONE, FIXED...)
 * @param decalage   place de l'ItemDisplay autour du centre de son bloc d'origine, dans le repère du modèle
 */
public record Apparence(float[] echelle, float[] translation, float[] gauche, float[] droite, String affichage, Point decalage) {

    private static final float EPS = 1e-3f;

    /** Vrai si c'est l'apparence qu'un meuble de cette taille et de ce décalage a déjà sans rien de plus. */
    public boolean commeDefinition(float taille, Point decalageDefinition) {
        for (float v : echelle) if (Math.abs(v - taille) > EPS) return false;
        for (float v : translation) if (Math.abs(v) > EPS) return false;
        if (!identite(gauche) || !identite(droite)) return false;
        if (!"NONE".equals(affichage)) return false;
        return Math.abs(decalage.x() - decalageDefinition.x()) < EPS && Math.abs(decalage.y() - decalageDefinition.y()) < EPS
            && Math.abs(decalage.z() - decalageDefinition.z()) < EPS;
    }

    private static boolean identite(float[] q) {
        // q et -q sont la même rotation
        return Math.abs(q[0]) < EPS && Math.abs(q[1]) < EPS && Math.abs(q[2]) < EPS && Math.abs(Math.abs(q[3]) - 1) < EPS;
    }

    public String ecrire() {
        return nombres(echelle) + ";" + nombres(translation) + ";" + nombres(gauche) + ";" + nombres(droite) + ";" + affichage
            + ";" + nombres(new float[]{(float) decalage.x(), (float) decalage.y(), (float) decalage.z()});
    }

    /** null si le texte est illisible. */
    public static Apparence lire(String texte) {
        if (texte == null) return null;
        try {
            String[] p = texte.split(";");
            if (p.length != 6) return null;
            float[] e = lireNombres(p[0], 3), t = lireNombres(p[1], 3), g = lireNombres(p[2], 4), d = lireNombres(p[3], 4), dec = lireNombres(p[5], 3);
            if (e == null || t == null || g == null || d == null || dec == null || p[4].isBlank()) return null;
            return new Apparence(e, t, g, d, p[4].trim().toUpperCase(Locale.ROOT), new Point(dec[0], dec[1], dec[2]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String nombres(float[] v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) {
            if (i > 0) b.append(',');
            b.append(Float.toString(v[i]));
        }
        return b.toString();
    }

    private static float[] lireNombres(String s, int n) {
        String[] p = s.split(",");
        if (p.length != n) return null;
        float[] r = new float[n];
        for (int i = 0; i < n; i++) {
            r[i] = Float.parseFloat(p[i].trim());
            if (!Float.isFinite(r[i])) return null;
        }
        return r;
    }
}

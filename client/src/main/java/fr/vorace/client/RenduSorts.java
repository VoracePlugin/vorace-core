package fr.vorace.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.vorace.mod.Protocole;
import fr.vorace.mod.Sorts;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Le dessin des sorts projetés (« Minecraft mais pas Minecraft ») : des formes en cubes nettes, comme le jeu, mais
 * faites de lumière, avec de la lueur, des étincelles carrées qui volent et retombent, et des éclats qui durent.
 *
 * <p>Deux passes à chaque image : d'abord le « voile » (couleurs posées par-dessus l'image, pas ajoutées : le sort garde sa
 * couleur en plein jour, sur le ciel clair), puis la « lueur » (couleurs ajoutées, comme l'éclair du jeu). Tout est recalculé
 * à chaque image à partir de l'instant et d'une graine propre au sort, à la position exacte du sort sur la ligne du serveur :
 * rien n'est gardé d'une image à l'autre.
 *
 * <ul>
 *   <li><b>foudre</b> (Javelot de foudre) : une pointe de javelot en lumière, suivie d'un vrai éclair en poutres (comme
 *       l'éclair de Minecraft, mais vivant : il change 25 fois par seconde, avec des branches), qui sème des étincelles
 *       carrées ; à l'impact, un flash, l'éclair qui reste et clignote deux fois, des arcs qui jaillissent, une onde de cubes
 *       au sol et une gerbe d'étincelles qui retombent ;</li>
 *   <li><b>faisceau</b> (Faisceau du Prêtre) : un rayon doré à cœur carré qui tourne sur lui-même, des cadres de lumière qui
 *       filent le long du rayon, des grains d'or en hélice, une étoile à quatre branches en tête ; à l'impact, une colonne de
 *       lumière qui monte, deux cadres au sol qui s'ouvrent en tournant, des rais et des grains d'or qui s'élèvent ;</li>
 *   <li>tout autre style : une boule de lumière qui laisse une traînée.</li>
 * </ul>
 */
final class RenduSorts {

    private static final int BLANC = 0xFFFFFF;
    /** Grossissement du dessin par rapport à la taille du sort dans config.yml (essai du 7 déc. : tout paraissait trop fin). */
    private static final float ECHELLE = 1.7f;
    /** Force des lueurs douces (halos, rubans) : basse, pour garder la lecture « pixels » de Minecraft (retour du 7 déc.). */
    private static final float DOUX = 0.5f;
    /** Lettres de la table d'enchantement (alphabet galactique), dessinées en pixels pour les cercles de runes. */
    private static final String[][] GLYPHES = {
        {"#..#", "#..#", "####", "...#", "...#"}, {".##.", "#...", "###.", "#..#", ".##."}, {"####", "#...", "#...", "#...", "####"},
        {"#.#.", "#.#.", "####", "..#.", "..#."}, {"####", "...#", ".##.", "#...", "####"}, {"#...", "#...", "####", "#..#", "#..#"},
        {"####", "#..#", "#..#", "#...", "#..."}, {"..#.", ".#.#", "#...", ".#.#", "..#."}, {"#..#", ".##.", ".##.", "#..#", "...."},
        {"###.", "..#.", ".###", "..#.", "###."}};
    /** Étincelles semées par l'éclair : une toutes les 28 ms, chacune vit 0,45 s. */
    private static final long SEME_NS = 28_000_000L;
    private static final double SEME_VIE = 0.45;

    private VertexConsumer c;
    private Matrix4f m;
    private double cx, cy, cz;
    private final Vector3f haut = new Vector3f(), gauche = new Vector3f();
    /** Passe en cours : true = voile (couleurs posées), false = lueur (couleurs ajoutées). */
    private boolean voile;
    long quads, dessinesEnTout;
    int dessines;

    void dessiner(WorldRenderContext contexte, Sorts sorts, long ns) {
        dessines = 0;
        if (sorts.vols().isEmpty()) return;
        PoseStack pile = contexte.matrixStack();
        MultiBufferSource tampons = contexte.consumers();
        if (pile == null || tampons == null) return;
        Camera camera = contexte.camera();
        Vec3 cam = camera.getPosition();
        cx = cam.x;
        cy = cam.y;
        cz = cam.z;
        haut.set(camera.getUpVector());
        gauche.set(camera.getLeftVector());
        m = pile.last().pose();
        // le jeu ne garde qu'un lot ouvert à la fois pour ces façons de dessiner : une passe entière par façon
        for (int passe = 0; passe < 2; passe++) {
            voile = passe == 0;
            c = tampons.getBuffer(voile ? RenduVorace.VOILE : RenduVorace.LUEUR);
            int n = 0;
            for (Sorts.Vol v : sorts.vols()) {
                double apres = v.apresFin(ns);
                if (apres > Sorts.APRES_NS / 1e9) continue;
                String style = v.style();
                solCercle(v, ns, apres);
                if (v.eclatSeul) impact(v, ns, apres, style);
                else if ("foudre".equals(style)) foudre(v, ns, apres);
                else if ("faisceau".equals(style)) faisceau(v, ns, apres);
                else if ("arc".equals(style)) arc(v, ns, apres);
                else if (!pixels(v, ns, apres, style)) orbe(v, ns, apres);
                n++;
            }
            if (!voile) dessines = n;
        }
        dessinesEnTout += dessines;
    }

    // ================================================================== foudre

    private void foudre(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille() * ECHELLE;
        int coul = v.sort.couleur();
        int vif = mel(coul, BLANC, 0.55f);
        double d = v.distance(ns);
        double age = (ns - v.departNs) / 1e9;
        depart(v, age, coul, false);

        // l'éclair : de 6 blocs derrière la tête jusqu'à elle ; après l'arrêt il reste, clignote deux fois et s'éteint
        double eclat = apres < 0 ? 1 : clignote(apres);
        if (eclat > 0 && d > 0.05) {
            double queue = Math.max(0, d - 6.0);
            double[] a = v.vue(queue), b = v.vue(d);
            long graine = v.graine + ns / 40_000_000L * 0x632BE59BD9B4E019L;
            int niveaux = (int) Math.max(3, Math.min(6, Math.ceil(Math.log((d - queue) / 0.25) / Math.log(2))));
            double[][] p = Sorts.eclair(graine, a, b, 0.36 * t + 0.1, niveaux);
            float[] alpha = new float[p.length];
            for (int i = 0; i < p.length; i++) alpha[i] = (float) (Math.pow(i / (double) (p.length - 1), 0.55) * eclat);
            double ep = apres < 0 ? 1 : 0.6 + 0.4 * eclat;
            eclairPlein(p, alpha, (float) (t * ep), coul, 1f);
            // des branches qui partent de l'éclair
            long s = graine;
            for (int k = 0; k < 4; k++) {
                s = s * 6364136223846793005L + 1442695040888963407L;
                int j = 1 + (int) ((s >>> 33) % Math.max(1, p.length - 2));
                double[] dir = hasard(s, v.dx, v.dy, v.dz, 1.0);
                double l = 0.5 + ((s >>> 20) & 0xFF) / 255.0 * 1.0;
                double[] fin = {p[j][0] + dir[0] * l, p[j][1] + dir[1] * l, p[j][2] + dir[2] * l};
                double[][] br = Sorts.eclair(s, p[j], fin, 0.2 * t + 0.05, 3);
                float[] ab = new float[br.length];
                for (int i = 0; i < br.length; i++) ab[i] = alpha[j] * (float) (1 - i / (double) (br.length - 1)) * 0.85f;
                eclairPlein(br, ab, t * 0.5f, coul, 0.8f);
            }
        }

        // les étincelles carrées semées le long du vol (elles vivent encore un peu après l'arrêt)
        long fin = v.finNs == Long.MAX_VALUE ? ns : Math.min(ns, v.finNs);
        for (long k = Math.max(0, (ns - v.departNs - (long) (SEME_VIE * 1e9)) / SEME_NS); v.departNs + k * SEME_NS <= fin; k++) {
            long quand = v.departNs + k * SEME_NS;
            double vie = (ns - quand) / 1e9;
            if (vie < 0 || vie > SEME_VIE) continue;
            double[] o = v.vue(v.distance(quand));
            long s = melange(v.graine ^ (k * 0xD1B54A32D192ED03L));
            etincelle(o, s, vie, SEME_VIE * (0.6 + 0.4 * hasard01(s, 9)), new double[]{0, 1, 0}, 1.6, 1.6, 5.0, 0.07 * t + 0.03,
                hasard01(s, 3) < 0.4 ? clairTon(coul) : sombreTon(coul), 1f);
        }

        if (apres < 0) {
            double[] h = v.vue(d);
            javelot(v, h, t, coul, ns);
        } else {
            impact(v, ns, apres, "foudre");
        }
    }

    /** La pointe : un fer de javelot en lumière (losange allongé), qui tourne, entouré de petits arcs. */
    private void javelot(Sorts.Vol v, double[] h, float t, int coul, long ns) {
        double temps = ns / 1e9;
        double[] dir = {v.dx, v.dy, v.dz};
        double rot = temps * 9 + (v.graine & 0xFF);
        double l = 0.85 * t + 0.15, r = 0.16 * t + 0.03;
        // le fer : deux pyramides dos à dos, la pointe devant
        losange(h, dir, l * 0.75, l * 0.35, r, rot, coul, 0.55f, BLANC, 0.9f);
        // la hampe de lumière, derrière
        double[] q = {h[0] - v.dx * l * 1.6, h[1] - v.dy * l * 1.6, h[2] - v.dz * l * 1.6};
        poutre(q, h, r * 0.35, rot, coul, 0.5f, true);
        poutre(q, h, r * 0.15, rot, BLANC, 0.9f, false);
        // la nuée de pixels qui entoure la pointe et s'étire derrière elle
        nuee(h, v.dx, v.dy, v.dz, 1.8 * t + 0.5, 0.32 * t + 0.06, 90, v.graine, temps, 0.035 * t + 0.012, mel(coul, BLANC, 0.3f), BLANC, 1f);
        // deux traînées de pixels en spirale derrière la pointe (des points espacés, comme dans Inferno)
        double[] u = perpendiculaire(v.dx, v.dy, v.dz), w = croix(v.dx, v.dy, v.dz, u);
        for (int fil = 0; fil < 2; fil++) {
            for (int i = 1; i <= 16; i++) {
                double di = i * 0.16;
                double ang = di * 3.2 - temps * 12 + fil * Math.PI;
                double rr = (0.12 + 0.06 * di) * t + 0.04;
                double[] qq = new double[3];
                for (int k = 0; k < 3; k++) qq[k] = h[k] - dir[k] * di + (u[k] * Math.cos(ang) + w[k] * Math.sin(ang)) * rr;
                float a = (float) (1 - i / 17.0);
                carre(qq, u, w, ang, 0.022 * t + 0.008, i % 4 == 0 ? BLANC : mel(coul, BLANC, 0.5f), 0.9f * a);
            }
        }
        float vac = 0.85f + 0.15f * (float) Math.sin(temps * 70 + v.graine);
        halo(h, 0.75 * t * vac, coul, 0.5f);
        halo(h, 0.25 * t, BLANC, 0.9f);
        // des arcs qui crépitent autour de la pointe
        long g = v.graine * 13 + ns / 35_000_000L * 0x632BE59BD9B4E019L;
        for (int i = 0; i < 3; i++) {
            long s = melange(g + i);
            double[] dd = hasard(s, -v.dx, -v.dy, -v.dz, 1.6);
            double ll = 0.3 + 0.45 * hasard01(s, 1);
            double[] f = {h[0] + dd[0] * ll, h[1] + dd[1] * ll, h[2] + dd[2] * ll};
            double[][] br = Sorts.eclair(s, h, f, 0.12 * ll, 2);
            eclairPlein(br, new float[]{0.9f, 0.7f, 0.5f, 0.3f, 0f}, t * 0.4f, coul, 0.7f);
        }
    }

    /** L'éclair après son arrêt : il reste 0,1 s, s'éteint, revient deux fois plus faible, puis s'éteint (≈ 0,45 s). */
    private static double clignote(double apres) {
        if (apres < 0.1) return 1;
        if (apres < 0.14) return 0.15;
        if (apres < 0.24) return 0.85;
        if (apres < 0.28) return 0.1;
        if (apres < 0.34) return 0.6;
        return Math.max(0, 0.6 * (1 - (apres - 0.34) / 0.12));
    }

    /** Un éclair plein : cœur blanc et gaine de couleur en poutres (des cubes, comme l'éclair du jeu), dans sa lueur. */
    private void eclairPlein(double[][] p, float[] alpha, float t, int coul, float force) {
        couches(p, alpha, t, coul, force);
        for (int i = 0; i + 1 < p.length; i++) {
            float a = (alpha[i] + alpha[i + 1]) / 2 * force;
            if (a <= 0.01f) continue;
            poutre(p[i], p[i + 1], 0.06 * t + 0.012, 0.785, coul, 0.45f * a, true);
            poutre(p[i], p[i + 1], 0.07 * t + 0.015, 0.785, coul, 0.5f * a, false);
            poutre(p[i], p[i + 1], 0.025 * t + 0.008, 0.785, BLANC, 0.95f * a, false);
        }
    }

    // ================================================================== faisceau

    private void faisceau(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille() * ECHELLE;
        int coul = v.sort.couleur();
        int clair = mel(coul, 0xFFF6D8, 0.6f);
        double d = v.distance(ns);
        double reste = apres < 0 ? 1 : Math.max(0, 1 - apres / 0.5);
        double temps = ns / 1e9;
        double age = (ns - v.departNs) / 1e9;
        depart(v, age, coul, true);
        if (reste > 0 && d > 0.05) {
            // le rayon, du départ à la tête, qui pulse doucement le long de sa longueur
            int n = Math.max(2, (int) Math.ceil(d / 0.4));
            double[][] p = new double[n + 1][];
            float[] alpha = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                double di = d * i / n;
                p[i] = v.vue(di);
                double entree = Math.min(1, di / 0.5);
                double pulse = 0.82 + 0.18 * Math.sin(temps * 18 - di * 2.2);
                alpha[i] = (float) (entree * pulse * Math.pow(reste, 1.2));
            }
            float w = (float) (t * (0.35 + 0.65 * reste));
            ruban(p, w * 0.75f, alpha, coul, 0.16f);
            ruban(p, w * 0.3f, alpha, coul, 0.45f);
            // le cœur : une poutre carrée qui tourne sur elle-même (nette, comme un bloc), dans une gaine plus large
            double a0 = Math.pow(reste, 1.2);
            double[] dep = v.vue(Math.min(d, 0.35)), tete = v.vue(d);
            double rot = temps * 5;
            poutre(dep, tete, 0.11 * w, rot, coul, (float) (0.35 * a0), true);
            poutre(dep, tete, 0.13 * w, rot, coul, (float) (0.4 * a0), false);
            poutre(dep, tete, 0.05 * w, -rot * 0.7, clair, (float) (0.95 * a0), false);
            // des cadres de lumière qui filent le long du rayon, du lanceur vers la cible
            double pas = 0.9, avance = (temps * 7.5) % pas;
            for (double di = avance; di < d - 0.1; di += pas) {
                double entree = Math.min(1, di / 0.8) * Math.min(1, (d - di) / 0.6);
                double taille = (0.16 + 0.05 * Math.sin(di * 3 + temps * 6)) * t * (0.6 + 0.4 * reste);
                cadre(v.vue(di), v.dx, v.dy, v.dz, taille, 0.785 + di * 0.9 - temps * 3, 0.018 * t + 0.006, clair,
                    (float) (0.8 * entree * a0));
            }
            // des grains d'or en hélice autour du rayon (de petits cubes)
            double[] u = perpendiculaire(v.dx, v.dy, v.dz), vv = croix(v.dx, v.dy, v.dz, u);
            double r = 0.22 * t * (0.5 + 0.5 * reste);
            int nm = (int) Math.min(60, d / 0.32);
            for (int fil = 0; fil < 2; fil++) {
                for (int i = 1; i <= nm; i++) {
                    double di = d * i / (nm + 1);
                    double ang = di * 2.4 - temps * 10 + fil * Math.PI;
                    double[] q = v.vue(di);
                    for (int k = 0; k < 3; k++) q[k] += (u[k] * Math.cos(ang) + vv[k] * Math.sin(ang)) * r;
                    float a = (float) (Math.min(1, di / 0.6) * a0);
                    cube(q, 0.035 * t + 0.01, melange(v.graine + i * 7L + fil), temps * 4, clair, 0.85f * a, false);
                    halo(q, 0.08 * t + 0.02, coul, 0.35f * a, 6);
                }
            }
        }
        // le cercle de runes devant le lanceur, face au rayon, tant que le rayon vit (il s'ouvre en 0,15 s)
        if (reste > 0) {
            double ouvre = Math.min(1, age / 0.15);
            double R = (0.7 * t + 0.35) * (0.6 + 0.4 * ouvre) * (0.85 + 0.15 * reste);
            // (7 déc.) au centre du cercle de départ, devant le torse : à la première personne il ne cache plus la vue
            R = Math.min(R, CERCLE_R0 + CERCLE_R1 * t) * echelleCercle(v);
            if (!v.drapeau("sans") && !v.drapeau("sol")) cercleMagique(centreCercle(v), v.dx, v.dy, v.dz, R, temps * 1.2, coul, clair, (float) (0.9 * ouvre * reste));
        }
        if (apres < 0) {
            double[] h = v.vue(d);
            // une pointe de lance en lumière en tête du rayon
            losange(h, new double[]{v.dx, v.dy, v.dz}, 0.7 * t + 0.1, 0.5 * t, 0.12 * t + 0.03, temps * 4, coul, 0.5f, 0xFFF6D8, 0.85f);
            halo(h, 0.7 * t, coul, 0.5f);
            halo(h, 0.24 * t, 0xFFF6D8, 0.95f);
            etoile(h, 0.9 * t + 0.2, 0.06 * t + 0.02, temps * 2.0, clair, 0.9f);
            cube(h, 0.09 * t + 0.02, v.graine, temps * 6, coul, 0.6f, true);
            cube(h, 0.09 * t + 0.02, v.graine, temps * 6, clair, 0.8f, false);
        } else {
            impact(v, ns, apres, "faisceau");
        }
    }

    // ================================================================== les autres sorts, en pixels (7 déc.)

    /** Styles dessinés par {@link #pixels} (en plus de foudre, faisceau et arc). */
    private static final java.util.Set<String> STYLES = java.util.Set.of("arcane", "rune", "esprit", "ombre", "eau", "feu", "glace",
        "sacre", "sceau", "roche", "vent", "meteore", "nuage");
    private static final int FEU_JAUNE = 0xFFE36A, FEU_ROUGE = 0xD8381C, FUMEE = 0x5E5A66, OS = 0xE8E2D0, ECUME = 0xEAF6FF, NEIGE = 0xF4FBFF;

    /**
     * Un sort en pixels, selon son style : une tête (forme propre au style), des pixels semés derrière elle qui montent,
     * tombent ou flottent comme le veut l'élément, puis l'impact du style. Faux pour un style inconnu.
     */
    private boolean pixels(Sorts.Vol v, long ns, double apres, String style) {
        if (!STYLES.contains(style)) return false;
        float t = v.sort.taille() * ECHELLE;
        int coul = v.sort.couleur(), clair = clairTon(coul), sombre = sombreTon(coul);
        double d = v.distance(ns), temps = ns / 1e9, age = (ns - v.departNs) / 1e9;
        double[] dir = {v.dx, v.dy, v.dz};
        depart(v, age, coul, "sceau".equals(style) || "rune".equals(style));
        // les pixels semés pendant le vol (ils vivent encore un peu après l'arrêt)
        switch (style) {
            case "feu" -> semer(v, ns, 18, 0.55, new double[]{0, 1, 0}, 0.8, 0.9, -1.2, 0.05 * t + 0.02, new int[]{FEU_JAUNE, coul, FEU_ROUGE, FUMEE});
            case "eau" -> semer(v, ns, 22, 0.5, new double[]{0, 1, 0}, 1.2, 1.0, 9.0, 0.04 * t + 0.015, new int[]{ECUME, clair, coul});
            case "glace" -> semer(v, ns, 26, 0.6, new double[]{0, -1, 0}, 1.3, 0.4, 1.5, 0.035 * t + 0.015, new int[]{NEIGE, clair});
            case "ombre" -> semer(v, ns, 20, 0.6, new double[]{0, -1, 0}, 1.4, 0.5, 0.8, 0.06 * t + 0.02, new int[]{sombre, mel(coul, 0, 0.6f), OS});
            case "esprit", "sacre" -> semer(v, ns, 26, 0.6, new double[]{0, 1, 0}, 0.9, 0.6, -0.5, 0.035 * t + 0.015, new int[]{clair, coul});
            case "roche" -> semer(v, ns, 30, 0.5, new double[]{0, 1, 0}, 1.2, 0.8, 9.0, 0.05 * t + 0.02, new int[]{0x8A8178, 0x5C554E, 0xB8A98F});
            case "vent" -> semer(v, ns, 14, 0.5, dir, 1.4, 1.2, -0.3, 0.035 * t + 0.015, new int[]{BLANC, clair, coul});
            case "meteore" -> semer(v, ns, 12, 0.7, new double[]{0, 1, 0}, 0.9, 1.0, -1.5, 0.07 * t + 0.03, new int[]{FEU_JAUNE, coul, FEU_ROUGE, FUMEE, FUMEE});
            case "nuage" -> { }
            default -> semer(v, ns, 26, 0.45, dir, 1.6, 0.6, 0.0, 0.035 * t + 0.015, new int[]{clair, coul, sombre});
        }
        if ("nuage".equals(style)) {
            nuage(v, ns, apres, t, coul, clair, sombre);
            return true;
        }
        if (apres >= 0) {
            impact(v, ns, apres, style);
            return true;
        }
        double[] h = v.vue(d);
        switch (style) {
            case "arcane" -> {
                losange(h, dir, 0.55 * t + 0.1, 0.3 * t, 0.13 * t + 0.03, temps * 8, coul, 0.6f, clair, 0.9f);
                nuee(h, v.dx, v.dy, v.dz, 1.2 * t + 0.3, 0.25 * t + 0.05, 50, v.graine, temps, 0.03 * t + 0.01, coul, clair, 1f);
                spirale(h, dir, t, temps, 12, clair, sombre);
                halo(h, 0.6 * t, coul, 0.5f);
            }
            case "rune" -> {
                // une lettre d'enchantement qui tourne sur elle-même, face à la caméra, dans sa nuée
                glyphe(h, (int) (v.graine >>> 40), 0.045 * t + 0.01, temps * 3, coul, clair, 1f);
                nuee(h, v.dx, v.dy, v.dz, 1.0 * t + 0.3, 0.3 * t + 0.05, 36, v.graine, temps, 0.025 * t + 0.01, coul, clair, 0.9f);
                halo(h, 0.6 * t, coul, 0.5f);
            }
            case "esprit" -> {
                // une boule de pixels et trois queues qui ondulent, comme une âme
                nuee(h, v.dx, v.dy, v.dz, 0.4 * t, 0.3 * t + 0.05, 40, v.graine, temps, 0.035 * t + 0.01, coul, clair, 1f);
                for (int q = 0; q < 3; q++) queue(v, h, t, temps, q, clair, coul);
                cube(h, 0.08 * t, v.graine, temps * 2, clair, 0.5f, true);
                halo(h, 0.7 * t, coul, 0.6f);
            }
            case "ombre" -> {
                // une boule de fumée noire en gros pixels (voile), des éclats d'os, une lueur de sa couleur au cœur
                for (int i = 0; i < 34; i++) {
                    long s = melange(v.graine + i * 31L);
                    double[] o = hasard(s, 0, 1, 0, Math.PI);
                    double r = (0.12 + 0.3 * hasard01(s, 1)) * t * (0.85 + 0.15 * Math.sin(temps * 9 + i));
                    double[] q = {h[0] + o[0] * r - v.dx * hasard01(s, 2) * 0.6 * t, h[1] + o[1] * r, h[2] + o[2] * r - v.dz * hasard01(s, 2) * 0.6 * t};
                    int c = i % 9 == 0 ? OS : i % 3 == 0 ? coul : sombre;
                    plaque(q, (0.05 + 0.04 * hasard01(s, 3)) * t, s, 0, c, 0.85f, true);
                    if (c != sombre) plaque(q, (0.04 + 0.03 * hasard01(s, 3)) * t, s, 0, c, 0.7f, false);
                }
                halo(h, 0.45 * t, coul, 0.5f);
            }
            case "eau" -> {
                // une grosse goutte (cube d'eau) qui tremble, entourée de gouttelettes
                cube(h, 0.14 * t, v.graine, temps * 3, coul, 0.55f, true);
                cube(h, 0.1 * t, v.graine + 1, -temps * 4, clair, 0.6f, false);
                nuee(h, v.dx, v.dy, v.dz, 0.9 * t + 0.2, 0.22 * t + 0.04, 30, v.graine, temps, 0.025 * t + 0.01, coul, ECUME, 0.9f);
                halo(h, 0.4 * t, coul, 0.35f);
            }
            case "feu" -> {
                // une boule de feu en pixels : cœur jaune, flammes orange, bord rouge, qui lèche vers l'arrière
                for (int i = 0; i < 60; i++) {
                    long s = melange(v.graine + i * 17L + ns / 70_000_000L * 7);
                    double f = hasard01(s, 1);
                    double[] o = hasard(s, 0, 1, 0, Math.PI);
                    double r = 0.28 * t * Math.sqrt(hasard01(s, 2));
                    double recul = f * f * 0.9 * t;
                    double[] q = {h[0] + o[0] * r * (1 - 0.4 * f) - v.dx * recul, h[1] + o[1] * r + f * 0.15 * t - v.dy * recul,
                        h[2] + o[2] * r * (1 - 0.4 * f) - v.dz * recul};
                    int c = r < 0.1 * t ? FEU_JAUNE : f < 0.5 ? coul : FEU_ROUGE;
                    plaque(q, (0.05 - 0.025 * f) * t + 0.01, s, 0, c, 0.6f, true);
                    plaque(q, (0.05 - 0.025 * f) * t + 0.01, s, 0, c, 0.9f * (float) (1 - 0.5 * f), false);
                }
                halo(h, 0.8 * t, coul, 0.6f);
            }
            case "glace" -> {
                // une lance de glace : long cristal, pointe devant, et des éclats de givre autour
                losange(h, dir, 0.8 * t + 0.1, 0.9 * t, 0.12 * t + 0.03, 0.3, coul, 0.55f, NEIGE, 0.85f);
                double[] u = perpendiculaire(v.dx, v.dy, v.dz);
                for (int i = 0; i < 4; i++) {
                    double[] b = {h[0] - v.dx * (0.3 + 0.15 * i) * t + u[0] * 0.08 * (i - 1.5) * t, h[1] - v.dy * (0.3 + 0.15 * i) * t + 0.05 * (i % 2) * t,
                        h[2] - v.dz * (0.3 + 0.15 * i) * t + u[2] * 0.08 * (i - 1.5) * t};
                    losange(b, dir, 0.25 * t, 0.15 * t, 0.05 * t, 0.785, coul, 0.5f, clair, 0.6f);
                }
                halo(h, 0.5 * t, clair, 0.45f);
            }
            case "sacre" -> {
                etoile(h, 0.8 * t + 0.15, 0.05 * t + 0.02, temps * 1.5, clair, 0.95f);
                nuee(h, v.dx, v.dy, v.dz, 1.0 * t + 0.3, 0.22 * t + 0.05, 40, v.graine, temps, 0.03 * t + 0.01, coul, clair, 1f);
                cube(h, 0.07 * t, v.graine, temps * 5, coul, 0.6f, true);
                cube(h, 0.07 * t, v.graine, temps * 5, clair, 0.85f, false);
                halo(h, 0.7 * t, coul, 0.55f);
            }
            case "sceau" -> {
                // un petit cercle de runes qui vole face à sa route, en tournant
                cercleRunes(h, v.dx, v.dy, v.dz, 0.35 * t + 0.15, temps * 4, (0.35 * t + 0.15) * 0.04, coul, clair, 1f);
                halo(h, 0.5 * t, coul, 0.45f);
            }
            case "vent" -> {
                // un croissant de vent en gros pixels pâles, couché en travers du chemin, qui s'élargit en avançant, et des
                // filets d'air qui tournent autour
                double ouvre = 0.5 + Math.min(1.5, d / 4.0);
                double[] u = perpendiculaire(v.dx, v.dy, v.dz), w2 = croix(v.dx, v.dy, v.dz, u);
                double[] lat = Math.abs(u[1]) < Math.abs(w2[1]) ? u : w2;
                for (int i = -9; i <= 9; i++) {
                    double f = i / 9.0, r = 0.9 * t * ouvre;
                    double recul = (1 - Math.cos(f * 1.25)) * 1.1 * t * ouvre;
                    for (int e = 0; e < 2; e++) {
                        double[] q = {h[0] + lat[0] * f * r - v.dx * (recul + e * 0.12 * t), h[1] + lat[1] * f * r - v.dy * (recul + e * 0.12 * t) + e * 0.06 * t,
                            h[2] + lat[2] * f * r - v.dz * (recul + e * 0.12 * t)};
                        int c = (i + e) % 3 == 0 ? BLANC : e == 0 ? clair : coul;
                        float a = (float) ((1 - 0.6 * Math.abs(f)) * (e == 0 ? 0.95 : 0.6));
                        plaque(q, (0.05 - 0.02 * Math.abs(f)) * t + 0.015, melange(v.graine + i * 5L + e), temps * 2, c, a, false);
                        if (e == 0) plaque(q, 0.045 * t, melange(v.graine + i), 0, coul, 0.35f * a, true);
                    }
                }
                for (int fil = 0; fil < 3; fil++) {
                    for (int i = 0; i < 10; i++) {
                        double f = i / 10.0, an = temps * 9 + fil * 2.1 - f * 3.5;
                        double r = (0.35 + 0.25 * fil) * t * ouvre;
                        double[] q = {h[0] - v.dx * f * 1.4 * t + (u[0] * Math.cos(an) + w2[0] * Math.sin(an)) * r,
                            h[1] - v.dy * f * 1.4 * t + (u[1] * Math.cos(an) + w2[1] * Math.sin(an)) * r,
                            h[2] - v.dz * f * 1.4 * t + (u[2] * Math.cos(an) + w2[2] * Math.sin(an)) * r};
                        plaque(q, 0.025 * t + 0.01, v.graine + fil * 31L + i, 0, i % 2 == 0 ? BLANC : clair, 0.8f * (float) (1 - f), false);
                    }
                }
            }
            case "meteore" -> {
                // un bloc de roche en cubes, enveloppé de flammes en pixels qui lèchent vers l'arrière, et une lueur de braise
                for (int i = 0; i < 9; i++) {
                    long s = melange(v.graine + i * 3L);
                    double[] o = hasard(s, 0, 1, 0, Math.PI);
                    double[] q = {h[0] + o[0] * 0.2 * t, h[1] + o[1] * 0.2 * t, h[2] + o[2] * 0.2 * t};
                    cube(q, (0.14 + 0.06 * hasard01(s, 1)) * t, s, temps * 2, i % 3 == 0 ? 0x5C554E : i % 3 == 1 ? 0x3E3834 : 0x8A8178, 0.97f, true);
                    if (i % 3 == 0) cube(q, 0.12 * t, s, temps * 2, FEU_ROUGE, 0.5f, false);
                }
                for (int i = 0; i < 80; i++) {
                    long s = melange(v.graine + i * 17L + ns / 60_000_000L * 7);
                    double f = hasard01(s, 1);
                    double[] o = hasard(s, 0, 1, 0, Math.PI);
                    double r = 0.5 * t * Math.sqrt(hasard01(s, 2)) * (1 + 0.6 * f);
                    double recul = f * f * 2.2 * t;
                    double[] q = {h[0] + o[0] * r - v.dx * recul, h[1] + o[1] * r - v.dy * recul, h[2] + o[2] * r - v.dz * recul};
                    int c = f < 0.25 ? FEU_JAUNE : f < 0.6 ? coul : f < 0.85 ? FEU_ROUGE : FUMEE;
                    plaque(q, (0.07 - 0.03 * f) * t + 0.015, s, 0, c, 0.65f, true);
                    if (c != FUMEE) plaque(q, (0.07 - 0.03 * f) * t + 0.015, s, 0, c, 0.9f * (float) (1 - 0.5 * f), false);
                }
                halo(h, 1.2 * t, coul, 0.6f);
            }
            case "roche" -> {
                if (v.drapeau("sol")) {
                    // (7 déc.) le pic qui sort de terre : une colonne de blocs de pierre qui s'affine du sol jusqu'à sa pointe
                    double[] b = v.vue(0);
                    double haut = Math.sqrt(sq(h[0] - b[0]) + sq(h[1] - b[1]) + sq(h[2] - b[2]));
                    int n = (int) Math.max(2, Math.ceil(haut / 0.16));
                    for (int i = 0; i <= n; i++) {
                        double f = i / (double) n;
                        double[] q = {b[0] + (h[0] - b[0]) * f, b[1] + (h[1] - b[1]) * f, b[2] + (h[2] - b[2]) * f};
                        double c = (0.42 - 0.32 * f) * t + 0.04;
                        long s = melange(v.graine + 50 + i);
                        cube(q, c, s, 0.25 * hasard01(s, 3), i % 3 == 0 ? 0xB8A98F : i % 2 == 0 ? 0x8A8178 : 0x5C554E, 0.97f, true);
                        if (i < n / 2) for (int k = 0; k < 3; k++) {
                            long s2 = melange(s + k);
                            double[] o = hasard(s2, 0, 1, 0, Math.PI);
                            double[] e = {q[0] + o[0] * c * 1.1, q[1] - 0.05, q[2] + o[2] * c * 1.1};
                            cube(e, c * 0.45, s2, 0, 0x5C554E, 0.95f, true);
                        }
                    }
                    break;
                }
                for (int i = 0; i < 5; i++) {
                    long s = melange(v.graine + i);
                    double[] o = hasard(s, 0, 1, 0, Math.PI);
                    double[] q = {h[0] + o[0] * 0.12 * t, h[1] + o[1] * 0.12 * t, h[2] + o[2] * 0.12 * t};
                    cube(q, (0.1 + 0.05 * hasard01(s, 1)) * t, s, temps * 3, i % 2 == 0 ? 0x8A8178 : 0x5C554E, 0.95f, true);
                }
            }
            default -> { }
        }
        return true;
    }

    /**
     * Un nuage d'orage posé (vitesse nulle, arrêté par le serveur à la fin du sort) : de gros pixels gris sombres en
     * galette qui tourne lentement, des éclairs de sa couleur qui courent dedans, une pluie de pixels ; il s'ouvre en 0,4 s
     * et s'efface en 0,6 s après son arrêt.
     */
    private void nuage(Sorts.Vol v, long ns, double apres, float t, int coul, int clair, int sombre) {
        double age = (ns - v.departNs) / 1e9, temps = ns / 1e9;
        double ouvre = Math.min(1, Math.max(0, age) / 0.4), ferme = apres < 0 ? 1 : Math.max(0, 1 - apres / 0.6);
        if (ferme <= 0) return;
        double[] c0 = v.vue(0);
        double R = (1.2 + 1.3 * t) * (0.5 + 0.5 * ouvre);
        float a = (float) (ouvre * ferme);
        for (int i = 0; i < 90; i++) {
            long s = melange(v.graine + i * 13L);
            double an = hasard01(s, 1) * Math.PI * 2 + temps * 0.25, r = R * Math.sqrt(hasard01(s, 2));
            double hh = (hasard01(s, 3) - 0.5) * 0.5 * t * (1 - r / R * 0.6);
            double[] q = {c0[0] + Math.cos(an) * r, c0[1] + hh, c0[2] + Math.sin(an) * r};
            int c = i % 7 == 0 ? 0x8E8A99 : i % 2 == 0 ? 0x4A4656 : 0x35323F;
            plaque(q, (0.16 + 0.1 * hasard01(s, 4)) * t, s, 0, c, 0.9f * a, true);
        }
        // des éclairs qui courent dans le nuage (lueur)
        long top = ns / 90_000_000L;
        for (int k = 0; k < 2; k++) {
            long s = melange(v.graine ^ (top * 31 + k));
            if (hasard01(s, 9) < 0.45) continue;
            double an = hasard01(s, 1) * Math.PI * 2, r = R * 0.7 * hasard01(s, 2);
            double[] a0 = {c0[0] + Math.cos(an) * r, c0[1] - 0.1 * t, c0[2] + Math.sin(an) * r};
            double an2 = an + 1 + hasard01(s, 3) * 2;
            double[] a1 = {c0[0] + Math.cos(an2) * R * 0.6, c0[1] - 0.15 * t, c0[2] + Math.sin(an2) * R * 0.6};
            double[][] pts = Sorts.eclair(s, a0, a1, 0.3 * t, 3);
            for (double[] q : pts) plaque(q, 0.04 * t + 0.01, s, 0, clair, 0.9f * a, false);
            halo(a0, 0.8 * t, coul, 0.3f * a);
        }
        // la pluie : des traits de pixels qui tombent
        for (int i = 0; i < 40; i++) {
            long s = melange(v.graine * 7 + i);
            double an = hasard01(s, 1) * Math.PI * 2, r = R * 0.85 * Math.sqrt(hasard01(s, 2));
            double chute = ((temps * (5 + 2 * hasard01(s, 3)) + hasard01(s, 4) * 3) % 3.0);
            double[] q = {c0[0] + Math.cos(an) * r, c0[1] - 0.2 - chute, c0[2] + Math.sin(an) * r};
            plaque(q, 0.02 * t + 0.008, s, 0, i % 3 == 0 ? clair : 0x9AB4D8, 0.7f * a * (float) (1 - chute / 3.0), false);
        }
    }

    /** L'impact d'un sort en pixels, selon l'élément (≈ 0,8 s). */
    private void impactPixels(Sorts.Vol v, double[] p, long ns, double apres, float t, double force, String style) {
        int coul = v.sort.couleur(), clair = clairTon(coul), sombre = sombreTon(coul);
        double temps = ns / 1e9;
        switch (style) {
            case "feu" -> {
                // explosion : boule qui gonfle, flammes qui jaillissent puis montent, fumée en gros pixels gris
                double k = Math.min(1, apres / 0.35);
                for (int i = 0; i < 70; i++) {
                    long s = melange(v.graine * 13 + i);
                    double[] o = hasard(s, 0, 1, 0, Math.PI);
                    double r = (0.3 + 1.6 * Math.sqrt(k) * hasard01(s, 1)) * t * force;
                    double vie = 0.4 + 0.4 * hasard01(s, 2);
                    if (apres > vie) continue;
                    double kk = apres / vie;
                    double[] q = {p[0] + o[0] * r, p[1] + Math.abs(o[1]) * r * 0.7 + kk * kk * 0.8, p[2] + o[2] * r};
                    int c = kk < 0.25 ? FEU_JAUNE : kk < 0.55 ? coul : kk < 0.75 ? FEU_ROUGE : FUMEE;
                    double ta = (0.06 + 0.05 * hasard01(s, 3)) * t * (1 - 0.4 * kk);
                    plaque(q, ta, s, 0, c, 0.75f * (float) (1 - kk * kk), true);
                    if (c != FUMEE) plaque(q, ta, s, 0, c, 0.9f * (float) (1 - kk), false);
                }
                anneauPlat(new double[]{p[0], p[1] - 0.2, p[2]}, 0.2 + 1.8 * Math.sqrt(k) * t, 0.4 + 2.0 * Math.sqrt(k) * t, 0.5 + 2.1 * Math.sqrt(k) * t, coul,
                    (float) (0.5 * (1 - k)));
            }
            case "eau" -> {
                // éclaboussure : une couronne de gouttes qui monte et retombe, un anneau d'eau au sol
                for (int i = 0; i < 40; i++) {
                    long s = melange(v.graine * 17 + i);
                    etincelle(p, s, apres, 0.55 + 0.2 * hasard01(s, 1), new double[]{0, 1, 0}, 0.9, 3.2 * force, 12.0, 0.04 * t + 0.015,
                        i % 4 == 0 ? ECUME : i % 2 == 0 ? clair : coul, 1f);
                }
                if (apres < 0.6) {
                    double k = apres / 0.6;
                    double r = (0.3 + 1.5 * Math.sqrt(k)) * t * force;
                    anneauPlat(new double[]{p[0], p[1] - 0.25, p[2]}, r * 0.8, r, r * 1.1, coul, (float) (0.6 * (1 - k)));
                    cercleDePixels(new double[]{p[0], p[1] - 0.24, p[2]}, r, 22, 0.03 * t + 0.01, ECUME, (float) (0.9 * (1 - k)));
                }
            }
            case "glace" -> {
                // éclats de glace (gros carrés) qui jaillissent, givre au sol en étoile
                for (int i = 0; i < 26; i++) {
                    long s = melange(v.graine * 19 + i);
                    etincelle(p, s, apres, 0.6, new double[]{-v.dx, 0.6, -v.dz}, 1.3, 2.6 * force, 8.0, 0.07 * t + 0.02, i % 3 == 0 ? NEIGE : clair, 1f);
                }
                if (apres < 0.7) {
                    double k = Math.min(1, apres / 0.15), f = 1 - Math.max(0, (apres - 0.3) / 0.4);
                    for (int b = 0; b < 6; b++) {
                        double an = b * Math.PI / 3 + v.graine % 5;
                        double l = (0.5 + 0.7 * (b % 2)) * t * force * k;
                        double[] a0 = {p[0], p[1] - 0.2, p[2]}, a1 = {p[0] + Math.cos(an) * l, p[1] - 0.2, p[2] + Math.sin(an) * l};
                        poutre(a0, a1, 0.05 * t, 0.785, coul, (float) (0.5 * f), true);
                        poutre(a0, a1, 0.05 * t, 0.785, NEIGE, (float) (0.6 * f), false);
                    }
                }
            }
            case "ombre" -> {
                // l'ombre se resserre (0,15 s) puis éclate en gros pixels sombres qui retombent ; des os volent
                if (apres < 0.15) {
                    double k = apres / 0.15;
                    for (int i = 0; i < 24; i++) {
                        long s = melange(v.graine * 23 + i);
                        double[] o = hasard(s, 0, 1, 0, Math.PI);
                        double r = (1 - k) * 1.2 * t * force;
                        plaque(new double[]{p[0] + o[0] * r, p[1] + o[1] * r, p[2] + o[2] * r}, 0.06 * t, s, 0, sombre, 0.8f, true);
                    }
                }
                for (int i = 0; i < 40; i++) {
                    long s = melange(v.graine * 29 + i);
                    etincelle(p, s, apres - 0.15, 0.6, new double[]{0, 1, 0}, 1.4, 2.8 * force, 5.0, 0.07 * t + 0.02, i % 7 == 0 ? OS : i % 2 == 0 ? sombre : coul, 1f);
                }
            }
            case "esprit" -> {
                // les âmes s'envolent en ondulant, un anneau pâle s'ouvre
                for (int i = 0; i < 18; i++) {
                    long s = melange(v.graine * 31 + i);
                    double vie = 0.6 + 0.2 * hasard01(s, 1);
                    if (apres > vie) continue;
                    double k = apres / vie, an = hasard01(s, 2) * Math.PI * 2;
                    double r = (0.2 + 0.6 * hasard01(s, 3)) * t * force + 0.15 * Math.sin(k * 8 + i);
                    double[] q = {p[0] + Math.cos(an) * r, p[1] + k * (0.8 + 1.2 * hasard01(s, 4)) * force, p[2] + Math.sin(an) * r};
                    plaque(q, 0.05 * t * (1 - 0.5 * k), s, 0, clair, 0.9f * (float) (1 - k), false);
                    plaque(q, 0.05 * t * (1 - 0.5 * k), s, 0, coul, 0.5f * (float) (1 - k), true);
                    halo(q, 0.15 * t, coul, 0.4f * (float) (1 - k), 6);
                }
                if (apres < 0.5) anneauFace(p, v.dx, v.dy, v.dz, 0.5 * t, (0.3 + 1.4 * apres) * t * force, (0.4 + 1.6 * apres) * t * force, coul,
                    (float) (0.5 * (1 - apres / 0.5)));
            }
            case "sacre" -> {
                // une croix de lumière qui se dresse, des grains d'or qui montent
                if (apres < 0.6) {
                    double k = apres / 0.6, a = Math.pow(1 - k, 1.3);
                    double hh = (0.6 + 1.6 * Math.min(1, apres / 0.12)) * t * force;
                    double[] b = {p[0], p[1] - 0.2, p[2]}, h = {p[0], p[1] + hh, p[2]};
                    poutre(b, h, 0.07 * t, 0.785, coul, (float) (0.5 * a), true);
                    poutre(b, h, 0.07 * t, 0.785, clair, (float) (0.8 * a), false);
                    double[] g0 = {p[0] - 0.45 * hh * -v.dz, p[1] + hh * 0.62, p[2] - 0.45 * hh * v.dx}, g1 = {p[0] + 0.45 * hh * -v.dz, p[1] + hh * 0.62, p[2] + 0.45 * hh * v.dx};
                    poutre(g0, g1, 0.07 * t, 0.785, coul, (float) (0.5 * a), true);
                    poutre(g0, g1, 0.07 * t, 0.785, clair, (float) (0.8 * a), false);
                }
                for (int i = 0; i < 24; i++) {
                    long s = melange(v.graine * 37 + i);
                    etincelle(p, s, apres, 0.7, new double[]{0, 1, 0}, 0.9, 1.6 * force, -0.5, 0.035 * t + 0.015, i % 2 == 0 ? clair : coul, 1f);
                }
            }
            case "rune", "sceau", "arcane" -> {
                // un cercle de runes s'ouvre au point touché, face au sort, et s'efface ; une gerbe de pixels
                if (apres < 0.6) {
                    double k = apres / 0.6;
                    double R = (0.4 + 0.9 * Math.sqrt(k)) * t * force * ("sceau".equals(style) ? 1.5 : 1.0);
                    cercleRunes(p, v.dx, v.dy, v.dz, R, temps * 2, R * 0.04, coul, clair, (float) Math.pow(1 - k, 1.2));
                }
                for (int i = 0; i < 28; i++) {
                    long s = melange(v.graine * 41 + i);
                    etincelle(p, s, apres, 0.5, new double[]{-v.dx, -v.dy, -v.dz}, 1.5, 2.6 * force, 3.0, 0.04 * t + 0.015, i % 3 == 0 ? clair : i % 3 == 1 ? coul : sombre, 1f);
                }
            }
            case "vent" -> {
                // le vent éclate : un anneau de pixels blancs qui s'ouvre au sol et des filets qui s'enroulent vers le haut
                if (apres < 0.6) {
                    double k = apres / 0.6, r = (0.4 + 2.2 * Math.sqrt(k)) * t * force;
                    cercleDePixels(new double[]{p[0], p[1] - 0.3, p[2]}, r, 30, 0.035 * t + 0.01, BLANC, (float) (0.9 * (1 - k)));
                    cercleDePixels(new double[]{p[0], p[1] + 0.2, p[2]}, r * 0.7, 22, 0.03 * t + 0.01, clair, (float) (0.7 * (1 - k)));
                }
                for (int i = 0; i < 30; i++) {
                    long s = melange(v.graine * 47 + i);
                    etincelle(p, s, apres, 0.6, new double[]{0, 1, 0}, 1.5, 2.6 * force, -0.8, 0.035 * t + 0.015, i % 2 == 0 ? BLANC : clair, 1f);
                }
            }
            case "meteore" -> {
                // le choc : l'explosion de feu en grand, des blocs de roche projetés, un cratère de braises
                impactPixels(v, p, ns, apres, t * 1.6f, force, "feu");
                impactPixels(v, p, ns, apres, t * 1.3f, force, "roche");
                if (apres < 0.8) {
                    double k = apres / 0.8;
                    cercleDePixels(new double[]{p[0], p[1] - 0.25, p[2]}, 1.3 * t, 34, 0.05 * t + 0.02, FEU_ROUGE, (float) (0.9 * (1 - k)));
                    cercleDePixels(new double[]{p[0], p[1] - 0.25, p[2]}, 0.8 * t, 24, 0.05 * t + 0.02, FEU_JAUNE, (float) (0.8 * (1 - k)));
                }
            }
            case "roche" -> {
                for (int i = 0; i < 30; i++) {
                    long s = melange(v.graine * 43 + i);
                    double vie = 0.7;
                    if (apres > vie) continue;
                    double[] d = hasard(s, 0, 1, 0, 1.1);
                    double vit = (2 + 2.5 * hasard01(s, 1)) * force;
                    double[] q = {p[0] + d[0] * vit * apres, p[1] + d[1] * vit * apres - 9 * apres * apres, p[2] + d[2] * vit * apres};
                    cube(q, (0.05 + 0.05 * hasard01(s, 2)) * t, s, apres * 6, i % 3 == 0 ? 0xB8A98F : i % 2 == 0 ? 0x8A8178 : 0x5C554E,
                        0.95f * (float) (1 - apres / vie), true);
                }
            }
            default -> { }
        }
    }

    /** Arc électrique : un éclair continu du lanceur jusqu'à la tête, plus fin et plus nerveux que le Javelot. */
    private void arc(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille() * ECHELLE;
        int coul = v.sort.couleur();
        double d = v.distance(ns), age = (ns - v.departNs) / 1e9;
        depart(v, age, coul, false);
        double eclat = apres < 0 ? 1 : clignote(apres);
        if (eclat > 0 && d > 0.05) {
            for (int b = 0; b < 2; b++) {
                long graine = v.graine + b * 977 + ns / 30_000_000L * 0x632BE59BD9B4E019L;
                int niveaux = (int) Math.max(3, Math.min(6, Math.ceil(Math.log(d / 0.25) / Math.log(2))));
                double[][] p = Sorts.eclair(graine, v.vue(0), v.vue(d), 0.25 * t + 0.08, niveaux);
                float[] alpha = new float[p.length];
                for (int i = 0; i < p.length; i++) alpha[i] = (float) (eclat * Math.min(1, i / 2.0) * (b == 0 ? 1 : 0.55));
                eclairPlein(p, alpha, t * (b == 0 ? 0.7f : 0.45f), coul, 1f);
            }
        }
        if (apres < 0) {
            double[] h = v.vue(d);
            halo(h, 0.5 * t, coul, 0.6f);
            nuee(h, v.dx, v.dy, v.dz, 0.4 * t, 0.2 * t, 20, v.graine, ns / 1e9, 0.03 * t, coul, clairTon(coul), 1f);
        } else {
            impact(v, ns, apres, "arc");
        }
    }

    private void impactArc(Sorts.Vol v, double[] p, long ns, double apres, float t, double force) {
        int coul = v.sort.couleur();
        if (apres < 0.45) {
            long graine = v.graine * 31 + ns / 40_000_000L * 0x632BE59BD9B4E019L;
            float a = (float) (1 - apres / 0.45);
            for (int i = 0; i < 5; i++) {
                long s = melange(graine + i);
                double[] dir = hasard(s, 0, 1, 0, Math.PI);
                double l = (0.4 + 0.7 * hasard01(s, 2)) * force;
                double[] fin = {p[0] + dir[0] * l, p[1] + dir[1] * l, p[2] + dir[2] * l};
                double[][] br = Sorts.eclair(graine + i, p, fin, 0.2 * l, 3);
                float[] ab = new float[br.length];
                for (int j = 0; j < br.length; j++) ab[j] = a * (float) (1 - 0.8 * j / (br.length - 1.0));
                eclairPlein(br, ab, t * 0.45f, coul, 0.9f);
            }
        }
        for (int i = 0; i < 20; i++) {
            long s = melange(v.graine * 3 + i);
            etincelle(p, s, apres, 0.45, new double[]{0, 1, 0}, 1.4, 2.4 * force, 9.0, 0.04 * t + 0.015, i % 3 == 0 ? clairTon(coul) : coul, 1f);
        }
    }

    /**
     * Les pixels semés derrière un sort en vol : un toutes les {@code periodeMs} ms, partant du point où était le sort,
     * dans la direction {@code dir} (écart en radians) ; gravité négative : il monte (feu, lumière).
     */
    private void semer(Sorts.Vol v, long ns, int periodeMs, double vie, double[] dir, double ecart, double vitesse, double gravite,
                       double taille, int[] couleurs) {
        long periode = periodeMs * 1_000_000L;
        long fin = v.finNs == Long.MAX_VALUE ? ns : Math.min(ns, v.finNs);
        for (long k = Math.max(0, (ns - v.departNs - (long) (vie * 1e9)) / periode); v.departNs + k * periode <= fin; k++) {
            long quand = v.departNs + k * periode;
            double age = (ns - quand) / 1e9;
            if (age < 0 || age > vie) continue;
            double[] o = v.vue(v.distance(quand));
            long s = melange(v.graine ^ (k * 0xD1B54A32D192ED03L));
            int c = couleurs[(int) (hasard01(s, 3) * couleurs.length) % couleurs.length];
            if (c == FUMEE || c == FEU_ROUGE) {
                // le feu : jaune qui devient orange, rouge, puis fumée en vieillissant
                double kk = age / vie;
                c = kk < 0.2 ? FEU_JAUNE : kk < 0.45 ? couleurs[1] : kk < 0.7 ? FEU_ROUGE : FUMEE;
            }
            etincelle(o, s, age, vie * (0.6 + 0.4 * hasard01(s, 9)), dir, ecart, vitesse, gravite, taille, c, 1f);
        }
    }

    /** Une spirale de pixels espacés derrière une tête (deux fils). */
    private void spirale(double[] h, double[] dir, float t, double temps, int n, int c1, int c2) {
        double[] u = perpendiculaire(dir[0], dir[1], dir[2]), w = croix(dir[0], dir[1], dir[2], u);
        for (int fil = 0; fil < 2; fil++) {
            for (int i = 1; i <= n; i++) {
                double di = i * 0.15, ang = di * 3.4 - temps * 12 + fil * Math.PI, rr = (0.1 + 0.05 * di) * t + 0.03;
                double[] q = new double[3];
                for (int k = 0; k < 3; k++) q[k] = h[k] - dir[k] * di + (u[k] * Math.cos(ang) + w[k] * Math.sin(ang)) * rr;
                carre(q, u, w, ang, 0.02 * t + 0.008, i % 3 == 0 ? c2 : c1, 0.9f * (float) (1 - i / (n + 1.0)));
            }
        }
    }

    /** Une queue d'âme qui ondule derrière la tête. */
    private void queue(Sorts.Vol v, double[] h, float t, double temps, int q, int c1, int c2) {
        double[] u = perpendiculaire(v.dx, v.dy, v.dz), w = croix(v.dx, v.dy, v.dz, u);
        double base = q * Math.PI * 2 / 3;
        for (int i = 1; i <= 12; i++) {
            double di = i * 0.13 * t + 0.05;
            double ang = base + Math.sin(temps * 7 + i * 0.6 + q) * 0.8;
            double rr = (0.08 + 0.025 * i) * t;
            double[] p = new double[3];
            for (int k = 0; k < 3; k++) p[k] = h[k] - (k == 0 ? v.dx : k == 1 ? v.dy : v.dz) * di + (u[k] * Math.cos(ang) + w[k] * Math.sin(ang)) * rr;
            float a = (float) (1 - i / 13.0);
            plaque(p, (0.035 - 0.0015 * i) * t + 0.008, v.graine + i, 0, i % 3 == 0 ? c2 : c1, 0.9f * a, false);
            plaque(p, (0.035 - 0.0015 * i) * t + 0.008, v.graine + i, 0, c2, 0.4f * a, true);
        }
    }

    /** Une lettre de la table d'enchantement en pixels, tournée vers la caméra puis tournée de rot dans ce plan. */
    private void glyphe(double[] p, int n, double px, double rot, int coul, int clair, float a) {
        String[] l = GLYPHES[Math.floorMod(n, GLYPHES.length)];
        double cs = Math.cos(rot), sn = Math.sin(rot);
        double[] x = {gauche.x * cs + haut.x * sn, gauche.y * cs + haut.y * sn, gauche.z * cs + haut.z * sn};
        double[] y = {-gauche.x * sn + haut.x * cs, -gauche.y * sn + haut.y * cs, -gauche.z * sn + haut.z * cs};
        double pas = px * 2;
        for (int row = 0; row < l.length; row++) {
            for (int col = 0; col < l[row].length(); col++) {
                if (l[row].charAt(col) != '#') continue;
                double dx = (l[row].length() / 2.0 - col - 0.5) * pas, dy = (l.length / 2.0 - row - 0.5) * pas;
                double[] q = {p[0] + x[0] * dx + y[0] * dy, p[1] + x[1] * dx + y[1] * dy, p[2] + x[2] * dx + y[2] * dy};
                plaque(q, px, n + row * 7L + col, 0, row == 0 ? clair : coul, 0.6f * a, true);
                plaque(q, px, n + row * 7L + col, 0, clair, 0.95f * a, false);
            }
        }
    }

    /** Un cercle de pixels à plat (horizontal). */
    private void cercleDePixels(double[] p, double r, int n, double px, int coul, float a) {
        double[] u = {1, 0, 0}, w = {0, 0, 1};
        for (int i = 0; i < n; i++) {
            double an = i * Math.PI * 2 / n;
            carre(sur(p, u, w, an, r), u, w, an, px, coul, a);
        }
    }

    // ================================================================== autres

    private void orbe(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille() * ECHELLE;
        int coul = v.sort.couleur();
        double d = v.distance(ns);
        if (apres < 0) {
            double queue = Math.max(0, d - 1.6);
            int n = 6;
            double[][] p = new double[n + 1][];
            float[] alpha = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                p[i] = v.vue(queue + (d - queue) * i / n);
                alpha[i] = (float) i / n;
            }
            ruban(p, 0.25f * t, alpha, coul, 0.45f);
            double[] h = v.vue(d);
            halo(h, 0.55 * t, coul, 0.6f);
            halo(h, 0.2 * t, BLANC, 0.9f);
            cube(h, 0.08 * t, v.graine, ns / 1e9 * 5, coul, 0.6f, true);
        } else {
            impact(v, ns, apres, "orbe");
        }
    }

    /** Rayon du cercle de départ : CERCLE_R0 + CERCLE_R1 × taille dessinée (blocs). */
    private static final double CERCLE_R0 = 0.3, CERCLE_R1 = 0.22;
    /** Le cercle de départ s'ouvre (0,15 s), tient, puis s'efface de CERCLE_TIENT à CERCLE_VIE secondes. */
    private static final double CERCLE_TIENT = 0.5, CERCLE_VIE = 0.8;

    /**
     * Le départ (7 déc., retours d'Antoine) : un cercle magique (runes et pentagramme en pixels) devant le torse du lanceur,
     * face au tir, d'où le sort sort ; un petit éclat à son centre au départ. Aucun pour un sort « +sol » (son cercle est
     * couché au sol, voir {@link #solCercle}) ou « +sans ».
     */
    private void depart(Sorts.Vol v, double age, int coul, boolean cadre) {
        if (age < 0 || v.drapeau("sans") || v.drapeau("sol")) return;
        float t = v.sort.taille() * ECHELLE;
        double[] p = centreCercle(v);
        if (age <= CERCLE_VIE && !"faisceau".equals(v.style())) {
            double ouvre = Math.min(1, age / 0.15), ferme = age < CERCLE_TIENT ? 1 : 1 - (age - CERCLE_TIENT) / (CERCLE_VIE - CERCLE_TIENT);
            double R = (CERCLE_R0 + CERCLE_R1 * t) * (0.6 + 0.4 * ouvre) * echelleCercle(v);
            cercleMagique(p, v.dx, v.dy, v.dz, R, age * 1.6, coul, clairTon(coul), (float) (0.95 * ouvre * ferme));
        }
        if (age > 0.3) return;
        double k = age / 0.3;
        t *= 0.6f;
        halo(p, (0.3 + 0.6 * k) * t, coul, (float) (0.7 * (1 - k)));
        halo(p, 0.2 * t * (1 - k), BLANC, (float) (0.9 * (1 - k)));
        if (cadre) {
            cadre(p, v.dx, v.dy, v.dz, (0.15 + 0.45 * Math.sqrt(k)) * t, 0.785 + age * 6, 0.02 * t + 0.006, mel(coul, BLANC, 0.5f),
                (float) (0.9 * (1 - k)));
        } else {
            for (int i = 0; i < 14; i++) {
                long s = melange(v.graine + 101 + i);
                etincelle(p, s, age, 0.3, new double[]{v.dx, v.dy, v.dz}, 1.5, 3.0, 2.0, 0.045 * t + 0.02, i % 3 == 0 ? clairTon(coul) : sombreTon(coul), 1f);
            }
            // des traits courbes en pixels qui jaillissent du départ (en éventail, vers l'avant)
            double[] u = perpendiculaire(v.dx, v.dy, v.dz), w = croix(v.dx, v.dy, v.dz, u);
            for (int b = 0; b < 5; b++) {
                long s = melange(v.graine + 301 + b);
                double an = hasard01(s, 1) * Math.PI * 2, courbe = (hasard01(s, 2) - 0.5) * 2.5;
                double longueur = (0.8 + 0.8 * hasard01(s, 3)) * Math.sqrt(k) * 1.6;
                for (int i = 0; i < 9; i++) {
                    double f = i / 8.0, l = longueur * f;
                    double lat = Math.sin(f * 1.6) * 0.5 * longueur;
                    double an2 = an + courbe * f;
                    double[] q = new double[3];
                    for (int c2 = 0; c2 < 3; c2++) {
                        double d = c2 == 0 ? v.dx : c2 == 1 ? v.dy : v.dz;
                        q[c2] = p[c2] + d * l * 0.8 + (u[c2] * Math.cos(an2) + w[c2] * Math.sin(an2)) * lat;
                    }
                    float a = (float) ((1 - k) * (0.3 + 0.7 * f));
                    carre(q, u, w, an2, 0.025 * t + 0.01, mel(coul, BLANC, 0.6f), 0.9f * a);
                }
            }
        }
    }

    /**
     * L'arrêt d'un sort, en entier (≈ 0,75 s) : flash et lueur, puis selon le style l'orage (arcs, onde de cubes, gerbe
     * d'étincelles) ou la lumière sacrée (colonne, cadres au sol, rais, grains qui montent).
     */
    private void impact(Sorts.Vol v, long ns, double apres, String style) {
        if (apres < 0) return;
        float t = Math.max(0.3f, v.sort.taille()) * ECHELLE;
        int coul = v.sort.couleur();
        int vif = mel(coul, BLANC, 0.55f);
        double[] p = v.eclatSeul ? new double[]{v.x, v.y, v.z} : v.vue(v.fin);
        // recule un peu vers le lanceur : l'éclat ne s'enfonce pas dans le mur ni dans la cible
        for (int k = 0; k < 3; k++) p[k] -= (k == 0 ? v.dx : k == 1 ? v.dy : v.dz) * 0.1;
        double force = v.genre == Protocole.FIN_PORTEE ? 0.45 : v.genre == Protocole.FIN_CIBLE ? 1.25 : 1.0;
        double temps = ns / 1e9;
        // flash blanc (0,12 s) puis lueur de couleur qui s'ouvre et s'éteint (0,6 s)
        double kf = Math.min(1, apres / 0.12);
        halo(p, (0.6 + 0.6 * kf) * t * force * 1.6, BLANC, (float) (0.95 * (1 - kf)));
        double k = Math.min(1, apres / 0.6);
        halo(p, (0.4 + 1.6 * Math.sqrt(k)) * t * force * 1.6, coul, (float) (0.7 * Math.pow(1 - k, 1.6)));
        if (v.genre == Protocole.FIN_PORTEE) {
            for (int i = 0; i < 8; i++) {
                long s = melange(v.graine * 7 + i);
                etincelle(p, s, apres, 0.5, new double[]{v.dx, v.dy, v.dz}, 1.4, 1.5, 3.0, 0.05 * t + 0.02, vif, 1f);
            }
            return;
        }
        if ("foudre".equals(style)) {
            // des arcs qui jaillissent du point touché, surtout vers l'arrière, renouvelés toutes les 40 ms, de plus en plus courts
            if (apres < 0.55) {
                long graine = v.graine * 31 + ns / 40_000_000L * 0x632BE59BD9B4E019L;
                double ka = apres / 0.55;
                float a = (float) (1 - ka);
                int n = apres < 0.2 ? 8 : 4;
                for (int i = 0; i < n; i++) {
                    long s = melange(graine + i);
                    double[] dir = hasard(s, -v.dx, -v.dy, -v.dz, 1.4);
                    double l = (0.6 + hasard01(s, 2) * 1.1) * (1.1 - 0.6 * ka) * force;
                    double[] fin = {p[0] + dir[0] * l, p[1] + dir[1] * l, p[2] + dir[2] * l};
                    double[][] br = Sorts.eclair(graine + i, p, fin, 0.22 * l, 3);
                    float[] ab = new float[br.length];
                    for (int j = 0; j < br.length; j++) ab[j] = a * (float) (1 - 0.8 * j / (br.length - 1.0));
                    eclairPlein(br, ab, t * 0.55f, coul, 0.9f);
                }
            }
            // une onde de cubes qui court au sol (à plat), puis s'éteint
            if (apres < 0.5) {
                double ko = apres / 0.5;
                double r = (0.3 + 2.0 * Math.sqrt(ko)) * t * force * 1.4;
                int n = 18;
                for (int i = 0; i < n; i++) {
                    double ang = i * Math.PI * 2 / n + (v.graine & 0xF) * 0.1;
                    double[] q = {p[0] + Math.cos(ang) * r, p[1] - 0.05 + 0.15 * Math.sin(ko * Math.PI), p[2] + Math.sin(ang) * r};
                    double ta = (0.09 * t + 0.03) * (1 - ko);
                    cube(q, ta, melange(v.graine + i), apres * 9, coul, (float) (0.6 * (1 - ko)), true);
                    cube(q, ta, melange(v.graine + i), apres * 9, vif, (float) (0.9 * (1 - ko)), false);
                }
                anneauPlat(p, r * 0.85, r, r * 1.08, coul, (float) (0.45 * (1 - ko)));
            }
            // la gerbe : des étincelles carrées qui jaillissent et retombent
            for (int i = 0; i < 40; i++) {
                long s = melange(v.graine * 3 + i);
                double[] dir = {-v.dx * 0.6, 0.8, -v.dz * 0.6};
                etincelle(p, s, apres - 0.02 * hasard01(s, 7), 0.45 + 0.3 * hasard01(s, 8), dir, 1.3, 3.2 * force, 9.0,
                    0.06 * t + 0.025, hasard01(s, 4) < 0.35 ? clairTon(coul) : (hasard01(s, 5) < 0.5 ? vif : sombreTon(coul)), 1f);
            }
            // l'électricité qui reste sur la cible : deux petits arcs qui sautent, jusqu'à la fin
            if (v.genre == Protocole.FIN_CIBLE && apres > 0.2 && (ns / 60_000_000L) % 3 != 0) {
                long g = v.graine * 5 + ns / 60_000_000L * 0x9E3779B97F4A7C15L;
                float a = (float) (1 - apres / (Sorts.APRES_NS / 1e9));
                for (int i = 0; i < 2; i++) {
                    long s = melange(g + i);
                    double[] o = {p[0] + (hasard01(s, 1) - 0.5) * 0.7, p[1] + (hasard01(s, 2) - 0.2) * 1.2, p[2] + (hasard01(s, 3) - 0.5) * 0.7};
                    double[] f = {o[0] + (hasard01(s, 4) - 0.5) * 0.8, o[1] + (hasard01(s, 5) - 0.5) * 0.8, o[2] + (hasard01(s, 6) - 0.5) * 0.8};
                    eclairPlein(Sorts.eclair(s, o, f, 0.15, 2), new float[]{a, a, a, a * 0.6f, 0}, t * 0.4f, coul, 0.8f);
                }
            }
        } else if ("faisceau".equals(style)) {
            int clair = mel(coul, 0xFFF6D8, 0.6f);
            // la colonne de lumière qui monte du point touché, puis s'amincit
            double kc = Math.min(1, apres / 0.7);
            double hauteur = (0.5 + 3.0 * Math.min(1, apres / 0.18)) * t * force * 1.3;
            float ac = (float) Math.pow(1 - kc, 1.3);
            double[] bas = {p[0], p[1] - 0.3, p[2]}, hautC = {p[0], p[1] + hauteur, p[2]};
            double lc = (0.35 + 0.25 * (1 - kc)) * t * force;
            ruban(ligne(bas, hautC, 6), (float) lc, degrade(7, ac), coul, 0.3f);
            ruban(ligne(bas, hautC, 6), (float) (lc * 0.35), degrade(7, ac), clair, 0.8f);
            poutre(bas, hautC, 0.12 * t * force * (1 - 0.6 * kc), temps * 4, coul, 0.45f * ac, true);
            poutre(bas, hautC, 0.12 * t * force * (1 - 0.6 * kc), temps * 4, clair, 0.7f * ac, false);
            // deux cadres au sol qui s'ouvrent en tournant en sens contraires
            if (apres < 0.6) {
                double kk = apres / 0.6;
                double r = (0.25 + 1.6 * Math.sqrt(kk)) * t * force * 1.3;
                float a = (float) Math.pow(1 - kk, 1.2);
                double[] sol = {p[0], p[1] - 0.25, p[2]};
                cadre(sol, 0, 1, 0, r, apres * 2.5, 0.03 * t + 0.01, clair, 0.9f * a);
                cadre(sol, 0, 1, 0, r * 0.7, 0.785 - apres * 3.5, 0.025 * t + 0.008, coul, 0.8f * a);
                cadre(sol, 0, 1, 0, r * 0.7, 0.785 - apres * 3.5, 0.03 * t + 0.01, coul, 0.35f * a, true);
            }
            // huit rais de lumière face au rayon
            if (apres < 0.4) {
                double ka = apres / 0.4;
                float a = (float) Math.pow(1 - ka, 1.3);
                double[] u = perpendiculaire(v.dx, v.dy, v.dz), vv = croix(v.dx, v.dy, v.dz, u);
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI / 4 + v.graine % 7 * 0.3;
                    double l0 = 0.12 * t, l1 = (0.4 + 1.1 * Math.sqrt(ka)) * t * force * 1.5;
                    double[][] rai = new double[3][];
                    for (int j = 0; j < 3; j++) {
                        double l = l0 + (l1 - l0) * j / 2;
                        rai[j] = new double[]{p[0] + (u[0] * Math.cos(ang) + vv[0] * Math.sin(ang)) * l,
                            p[1] + (u[1] * Math.cos(ang) + vv[1] * Math.sin(ang)) * l, p[2] + (u[2] * Math.cos(ang) + vv[2] * Math.sin(ang)) * l};
                    }
                    ruban(rai, 0.07f * t, new float[]{a, a * 0.7f, 0}, clair, 0.8f);
                }
            }
            // des grains d'or qui s'élèvent lentement en se balançant
            for (int i = 0; i < 28; i++) {
                long s = melange(v.graine * 11 + i);
                double vie = 0.5 + 0.25 * hasard01(s, 1), age = apres - 0.03 * i % 0.15;
                if (age < 0 || age > vie) continue;
                double kk = age / vie;
                double ang = hasard01(s, 2) * Math.PI * 2, r = (0.2 + 0.9 * hasard01(s, 3)) * t * force * (0.6 + 0.6 * kk);
                double[] q = {p[0] + Math.cos(ang + kk * 2) * r, p[1] - 0.2 + (0.4 + 1.6 * hasard01(s, 4)) * kk * force,
                    p[2] + Math.sin(ang + kk * 2) * r};
                float a = (float) (Math.min(1, age / 0.08) * (1 - kk));
                double ta = (0.045 * t + 0.015) * (1 - 0.5 * kk);
                cube(q, ta, s, age * 5, coul, 0.5f * a, true);
                cube(q, ta, s, age * 5, clair, 0.9f * a, false);
                halo(q, ta * 3, coul, 0.35f * a, 6);
            }
        } else if ("arc".equals(style)) {
            impactArc(v, p, ns, apres, t, force);
        } else if (STYLES.contains(style)) {
            impactPixels(v, p, ns, apres, t, force, style);
        } else {
            for (int i = 0; i < 12; i++) {
                long s = melange(v.graine * 7 + i);
                etincelle(p, s, apres, 0.55, new double[]{-v.dx, 0.5, -v.dz}, 1.4, 2.2, 6.0, 0.05 * t + 0.02, vif, 1f);
            }
        }
    }

    // ================================================================== formes

    /**
     * Une étincelle carrée : un petit cube de lumière qui jaillit dans une direction (écart en radians), ralentit, retombe
     * ({@code gravite} blocs/s²), tourne et rapetisse jusqu'à disparaître au bout de {@code vie} secondes.
     */
    private void etincelle(double[] o, long s, double age, double vie, double[] dir, double ecart, double vitesse, double gravite,
                           double taille, int coul, float force) {
        if (age < 0 || age > vie) return;
        double k = age / vie;
        double[] d = hasard(s, dir[0], dir[1], dir[2], ecart);
        double vit = vitesse * (0.45 + 0.75 * hasard01(s, 11));
        double parcours = vit * (1 - Math.exp(-3 * age)) / 3;
        double[] q = {o[0] + d[0] * parcours, o[1] + d[1] * parcours - gravite * age * age / 2, o[2] + d[2] * parcours};
        double ta = taille * (0.6 + 0.8 * hasard01(s, 12)) * Math.pow(1 - k, 0.6);
        float a = (float) ((1 - k * k) * force);
        double rot = age * (6 + 10 * hasard01(s, 13));
        plaque(q, ta, s, rot, coul, 0.65f * a, true);
        plaque(q, ta, s, rot, coul, 0.95f * a, false);
        halo(q, ta * 3.2, coul, 0.3f * a, 6);
    }

    /** Un carré plat de lumière (un « pixel », demi-côté r), tourné dans l'espace selon sa graine et l'angle ang. */
    private void plaque(double[] p, double r, long graine, double ang, int coul, float a, boolean pourVoile) {
        if (pourVoile != voile || a <= 0.004f || r <= 0) return;
        // comme les particules du jeu : un carré tourné vers la caméra, d'un nombre entier de pixels (1/16 de bloc)
        r = Math.max(1, Math.round(r * 32)) / 32.0;
        double xx = gauche.x * r, xy = gauche.y * r, xz = gauche.z * r, yx = haut.x * r, yy = haut.y * r, yz = haut.z * r;
        v(p[0] - xx - yx, p[1] - xy - yy, p[2] - xz - yz, coul, a);
        v(p[0] + xx - yx, p[1] + xy - yy, p[2] + xz - yz, coul, a);
        v(p[0] + xx + yx, p[1] + xy + yy, p[2] + xz + yz, coul, a);
        v(p[0] - xx + yx, p[1] - xy + yy, p[2] - xz + yz, coul, a);
        quads++;
    }

    /**
     * Une nuée de pixels autour d'un point qui file (comme le Mana Bolt d'Inferno) : dense et serrée à la tête, plus
     * large et plus rare derrière, sur {@code longueur} blocs ; chaque pixel tourne autour de l'axe et scintille.
     */
    private void nuee(double[] h, double dx, double dy, double dz, double longueur, double rayon, int n, long graine, double temps,
                      double taille, int coul, int coeur, float force) {
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx, dy, dz, u);
        for (int i = 0; i < n; i++) {
            long s = melange(graine + i * 0x9E3779B97F4A7C15L);
            double f = Math.pow(hasard01(s, 1), 1.6);
            double ang = hasard01(s, 2) * Math.PI * 2 + temps * (3 + 4 * hasard01(s, 3)) * (i % 2 == 0 ? 1 : -1);
            double r = rayon * (0.15 + 0.85 * hasard01(s, 4)) * (0.5 + 1.2 * f);
            double l = longueur * f;
            double[] q = new double[3];
            for (int k = 0; k < 3; k++) {
                double d = k == 0 ? dx : k == 1 ? dy : dz;
                q[k] = h[k] - d * l + (u[k] * Math.cos(ang) + w[k] * Math.sin(ang)) * r;
            }
            double sc = 0.55 + 0.45 * Math.sin(temps * (14 + 9 * hasard01(s, 5)) + i);
            float a = (float) ((1 - f) * sc * force);
            double ta = taille * (0.5 + hasard01(s, 6)) * (1 - 0.5 * f);
            int c = hasard01(s, 7) < 0.4 ? coeur : coul;
            plaque(q, ta, s, temps * 5, c, 0.55f * a, true);
            plaque(q, ta, s, temps * 5, c, 0.9f * a, false);
        }
    }

    /**
     * Le cercle magique d'un sort (7 déc.) : le cercle de runes en pixels et, dedans, un pentagramme en pixels (« le truc des
     * magiciens », demandé par Antoine le 3 déc.), de la couleur du sort.
     */
    private void cercleMagique(double[] p, double dx, double dy, double dz, double R, double rot, int coul, int clair, float a) {
        if (a <= 0.004f || R <= 0) return;
        double px = Math.max(1, Math.round(R * 0.034 * 32)) / 32.0;
        cercleRunes(p, dx, dy, dz, R, rot, px, coul, clair, a);
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx, dy, dz, u);
        double r = R * 0.6;
        for (int b = 0; b < 5; b++) {
            double a0 = -rot * 0.7 + Math.PI / 2 + b * Math.PI * 4 / 5, a1 = a0 + Math.PI * 4 / 5;
            double[] q0 = sur(p, u, w, a0, r), q1 = sur(p, u, w, a1, r);
            double l = Math.sqrt(sq(q1[0] - q0[0]) + sq(q1[1] - q0[1]) + sq(q1[2] - q0[2]));
            int n = (int) Math.max(4, Math.ceil(l / (px * 2.2)));
            for (int i = 0; i <= n; i++) {
                double f = i / (double) n;
                double[] q = {q0[0] + (q1[0] - q0[0]) * f, q0[1] + (q1[1] - q0[1]) * f, q0[2] + (q1[2] - q0[2]) * f};
                carre(q, u, w, 0, px, i % 3 == 0 ? clair : coul, a * 0.9f);
            }
        }
    }

    /**
     * Le cercle couché au sol d'un sort « +sol » (sort qui tombe du ciel, qui sort de terre, sort posé) : au plus bas de ses
     * deux bouts (son départ ou le bout de sa portée), il s'ouvre au lancer et s'efface après l'arrêt.
     */
    private void solCercle(Sorts.Vol v, long ns, double apres) {
        if (v.eclatSeul || !v.drapeau("sol")) return;
        double age = (ns - v.departNs) / 1e9;
        if (age < -0.2) return;
        double[] a0 = v.point(0), a1 = v.point(Math.max(0, v.sort.portee()));
        double[] g = a0[1] <= a1[1] ? a0 : a1;
        g = new double[]{g[0], g[1] + 0.06, g[2]};
        float t = v.sort.taille() * ECHELLE;
        double ouvre = Math.min(1, (age + 0.2) / 0.25), ferme = apres < 0 ? 1 : Math.max(0, 1 - apres / 0.6);
        double R = (0.55 + 0.45 * t) * (0.7 + 0.3 * ouvre);
        int coul = v.sort.couleur();
        cercleMagique(g, 0, 1, 0, R, age * 1.2, coul, clairTon(coul), (float) (0.95 * ouvre * ferme));
    }

    private static double sq(double x) {
        return x * x;
    }

    /**
     * Un cercle de runes en pixels, face à la direction (dx, dy, dz) : un anneau de points, des signes en petits carrés
     * entre deux anneaux, et un anneau intérieur qui tourne dans l'autre sens (comme les cercles d'Inferno).
     */
    private void cercleRunes(double[] p, double dx, double dy, double dz, double R, double rot, double px, int coul, int clair, float a) {
        if (a <= 0.004f || R <= 0) return;
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx, dy, dz, u);
        // anneau de points extérieur
        int n = 40;
        for (int i = 0; i < n; i++) {
            double an = rot + i * Math.PI * 2 / n;
            double[] q = sur(p, u, w, an, R);
            carre(q, u, w, an, px, clair, a);
        }
        // signes : les lettres de la table d'enchantement, en pixels, la tête vers l'extérieur
        for (int g = 0; g < 10; g++) {
            String[] l = GLYPHES[(int) (melange(0xBADC0DEL + g) >>> 33) % GLYPHES.length];
            double an = rot + g * Math.PI * 2 / 10;
            double[] radial = sur(new double[]{0, 0, 0}, u, w, an, 1), tang = sur(new double[]{0, 0, 0}, u, w, an + Math.PI / 2, 1);
            double pas = px * 2;
            double r0 = R * 0.79;
            for (int row = 0; row < l.length; row++) {
                for (int col = 0; col < l[row].length(); col++) {
                    if (l[row].charAt(col) != '#') continue;
                    double dr = (l.length / 2.0 - row - 0.5) * pas, dt = (col - l[row].length() / 2.0 + 0.5) * pas;
                    double[] q = {p[0] + radial[0] * (r0 + dr) + tang[0] * dt, p[1] + radial[1] * (r0 + dr) + tang[1] * dt,
                        p[2] + radial[2] * (r0 + dr) + tang[2] * dt};
                    carre(q, u, w, an, px, coul, a * 0.95f);
                }
            }
        }
        // anneau intérieur, sens contraire, en tirets
        int m = 24;
        for (int i = 0; i < m; i++) {
            if (i % 3 == 2) continue;
            double an = -rot * 1.6 + i * Math.PI * 2 / m;
            carre(sur(p, u, w, an, R * 0.55), u, w, an, px * 0.9, clair, a * 0.85f);
        }
        if (!voile) {
            anneauFace(p, dx, dy, dz, R * 0.92, R, R * 1.08, coul, 0.35f * a);
            anneauFace(p, dx, dy, dz, R * 0.5, R * 0.55, R * 0.6, coul, 0.25f * a);
        }
    }

    private static double[] sur(double[] p, double[] u, double[] w, double an, double r) {
        double c0 = Math.cos(an), s0 = Math.sin(an);
        return new double[]{p[0] + (u[0] * c0 + w[0] * s0) * r, p[1] + (u[1] * c0 + w[1] * s0) * r, p[2] + (u[2] * c0 + w[2] * s0) * r};
    }

    /** Un pixel carré posé dans le plan (u, w), tourné de an : voile puis lueur selon la passe. */
    private void carre(double[] q, double[] u, double[] w, double an, double r, int coul, float a) {
        double c0 = Math.cos(an), s0 = Math.sin(an);
        double[] x = {(u[0] * c0 + w[0] * s0) * r, (u[1] * c0 + w[1] * s0) * r, (u[2] * c0 + w[2] * s0) * r};
        double[] y = {(-u[0] * s0 + w[0] * c0) * r, (-u[1] * s0 + w[1] * c0) * r, (-u[2] * s0 + w[2] * c0) * r};
        float al = voile ? a * 0.5f : a;
        v(q[0] - x[0] - y[0], q[1] - x[1] - y[1], q[2] - x[2] - y[2], coul, al);
        v(q[0] + x[0] - y[0], q[1] + x[1] - y[1], q[2] + x[2] - y[2], coul, al);
        v(q[0] + x[0] + y[0], q[1] + x[1] + y[1], q[2] + x[2] + y[2], coul, al);
        v(q[0] - x[0] + y[0], q[1] - x[1] + y[1], q[2] - x[2] + y[2], coul, al);
        quads++;
        if (!voile) halo(q, r * 3, coul, a * 0.25f, 6);
    }

    /** Un anneau plat face à la direction (dx, dy, dz) : transparent en r0 et r2, plein en r1. Lueur seulement. */
    private void anneauFace(double[] p, double dx, double dy, double dz, double r0, double r1, double r2, int coul, float a) {
        if (voile || a <= 0.003f) return;
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx, dy, dz, u);
        int n = 32;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double[][] rs = {{r0, 0}, {r1, a}, {r2, 0}};
            for (int b = 0; b < 2; b++) {
                double[] p0 = sur(p, u, w, a0, rs[b][0]), p1 = sur(p, u, w, a0, rs[b + 1][0]);
                double[] p2 = sur(p, u, w, a1, rs[b + 1][0]), p3 = sur(p, u, w, a1, rs[b][0]);
                v(p0[0], p0[1], p0[2], coul, (float) rs[b][1]);
                v(p1[0], p1[1], p1[2], coul, (float) rs[b + 1][1]);
                v(p2[0], p2[1], p2[2], coul, (float) rs[b + 1][1]);
                v(p3[0], p3[1], p3[2], coul, (float) rs[b][1]);
                quads++;
            }
        }
    }

    /** Un cube de lumière (demi-côté {@code r}), tourné selon sa graine et l'angle {@code ang} ; {@code pourVoile} : passe voile. */
    private void cube(double[] p, double r, long graine, double ang, int coul, float a, boolean pourVoile) {
        if (pourVoile != voile || a <= 0.004f || r <= 0) return;
        double[] axe = hasard(graine, 0, 1, 0, Math.PI);
        double[] x = tourner(new double[]{r, 0, 0}, axe, ang + (graine & 0xFF) * 0.1);
        double[] y = tourner(new double[]{0, r, 0}, axe, ang + (graine & 0xFF) * 0.1);
        double[] z = tourner(new double[]{0, 0, r}, axe, ang + (graine & 0xFF) * 0.1);
        boite(p, x, y, z, coul, a);
    }

    /** Une poutre de section carrée (demi-côté {@code r}) de a à b, tournée de {@code rot} autour de son axe. */
    private void poutre(double[] a, double[] b, double r, double rot, int coul, float al, boolean pourVoile) {
        if (pourVoile != voile || al <= 0.004f || r <= 0) return;
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-6) return;
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx / l, dy / l, dz / l, u);
        double cs = Math.cos(rot), sn = Math.sin(rot);
        double[] x = new double[3], y = new double[3], z = {dx / 2, dy / 2, dz / 2};
        for (int k = 0; k < 3; k++) {
            x[k] = (u[k] * cs + w[k] * sn) * r;
            y[k] = (-u[k] * sn + w[k] * cs) * r;
        }
        boite(new double[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2}, x, y, z, coul, al);
    }

    /** Une boîte : centre et trois demi-axes ; ses six faces, de la même couleur. */
    private void boite(double[] p, double[] x, double[] y, double[] z, int coul, float a) {
        double[][] ax = {x, y, z};
        for (int f = 0; f < 3; f++) {
            double[] n = ax[f], e1 = ax[(f + 1) % 3], e2 = ax[(f + 2) % 3];
            for (int sg = -1; sg <= 1; sg += 2) {
                double ox = p[0] + n[0] * sg, oy = p[1] + n[1] * sg, oz = p[2] + n[2] * sg;
                v(ox - e1[0] - e2[0], oy - e1[1] - e2[1], oz - e1[2] - e2[2], coul, a);
                v(ox + e1[0] - e2[0], oy + e1[1] - e2[1], oz + e1[2] - e2[2], coul, a);
                v(ox + e1[0] + e2[0], oy + e1[1] + e2[1], oz + e1[2] + e2[2], coul, a);
                v(ox - e1[0] + e2[0], oy - e1[1] + e2[1], oz - e1[2] + e2[2], coul, a);
                quads++;
            }
        }
    }

    /** Un losange allongé (fer de lance) : pointe à {@code avant} devant p, talon à {@code arriere} derrière, demi-largeur r. */
    private void losange(double[] p, double[] dir, double avant, double arriere, double r, double rot, int coul, float aVoile,
                         int coeur, float aLueur) {
        double[] u = perpendiculaire(dir[0], dir[1], dir[2]), w = croix(dir[0], dir[1], dir[2], u);
        double cs = Math.cos(rot), sn = Math.sin(rot);
        double[][] bord = new double[4][];
        for (int i = 0; i < 4; i++) {
            double c0 = i == 0 ? cs : i == 1 ? -sn : i == 2 ? -cs : sn;
            double s0 = i == 0 ? sn : i == 1 ? cs : i == 2 ? -sn : -cs;
            bord[i] = new double[]{p[0] + (u[0] * c0 + w[0] * s0) * r, p[1] + (u[1] * c0 + w[1] * s0) * r, p[2] + (u[2] * c0 + w[2] * s0) * r};
        }
        double[] pointe = {p[0] + dir[0] * avant, p[1] + dir[1] * avant, p[2] + dir[2] * avant};
        double[] talon = {p[0] - dir[0] * arriere, p[1] - dir[1] * arriere, p[2] - dir[2] * arriere};
        float a = voile ? aVoile : aLueur;
        int coulFace = voile ? coul : coeur;
        for (int i = 0; i < 4; i++) {
            double[] b0 = bord[i], b1 = bord[(i + 1) % 4];
            // deux triangles en quads dégénérés (le quatrième sommet répète le premier)
            v(pointe[0], pointe[1], pointe[2], coulFace, a);
            v(b0[0], b0[1], b0[2], coulFace, a * 0.7f);
            v(b1[0], b1[1], b1[2], coulFace, a * 0.7f);
            v(pointe[0], pointe[1], pointe[2], coulFace, a);
            v(talon[0], talon[1], talon[2], coulFace, a * 0.5f);
            v(b1[0], b1[1], b1[2], coulFace, a * 0.7f);
            v(b0[0], b0[1], b0[2], coulFace, a * 0.7f);
            v(talon[0], talon[1], talon[2], coulFace, a * 0.5f);
            quads += 2;
        }
    }

    /** Un cadre carré de lumière (quatre poutres), face à la normale (nx, ny, nz), de demi-côté s, tourné de rot. */
    private void cadre(double[] p, double nx, double ny, double nz, double s, double rot, double ep, int coul, float a) {
        cadre(p, nx, ny, nz, s, rot, ep, coul, a, false);
    }

    private void cadre(double[] p, double nx, double ny, double nz, double s, double rot, double ep, int coul, float a, boolean pourVoile) {
        if (a <= 0.004f) return;
        double[] u = perpendiculaire(nx, ny, nz), w = croix(nx, ny, nz, u);
        double[][] coin = new double[4][];
        for (int i = 0; i < 4; i++) {
            double ang = rot + i * Math.PI / 2;
            double c0 = Math.cos(ang), s0 = Math.sin(ang);
            coin[i] = new double[]{p[0] + (u[0] * c0 + w[0] * s0) * s, p[1] + (u[1] * c0 + w[1] * s0) * s, p[2] + (u[2] * c0 + w[2] * s0) * s};
        }
        for (int i = 0; i < 4; i++) {
            poutre(coin[i], coin[(i + 1) % 4], ep, 0.785, coul, a, pourVoile);
            if (!pourVoile) halo(coin[i], ep * 5, coul, a * 0.4f, 6);
        }
    }

    /** Une étoile à quatre branches tournée vers la caméra (deux traits croisés qui s'effilent), tournée de rot. */
    private void etoile(double[] p, double l, double ep, double rot, int coul, float a) {
        if (voile) return;
        double cs = Math.cos(rot), sn = Math.sin(rot);
        for (int b = 0; b < 2; b++) {
            double c0 = b == 0 ? cs : -sn, s0 = b == 0 ? sn : cs;
            double ex = gauche.x * c0 + haut.x * s0, ey = gauche.y * c0 + haut.y * s0, ez = gauche.z * c0 + haut.z * s0;
            double[][] trait = {{p[0] - ex * l, p[1] - ey * l, p[2] - ez * l}, p, {p[0] + ex * l, p[1] + ey * l, p[2] + ez * l}};
            ruban(trait, (float) ep, new float[]{0, a, 0}, coul, 1f);
        }
    }

    /** Un trait de lumière en trois couches : grande lueur pâle, lueur, cœur blanc. */
    private void couches(double[][] p, float[] alpha, float t, int coul, float force) {
        ruban(p, 0.5f * t, alpha, coul, 0.16f * force);
        ruban(p, 0.17f * t, alpha, coul, 0.45f * force);
    }

    /**
     * Un ruban tourné vers la caméra le long d'une ligne brisée : opaque au milieu, transparent sur les bords
     * ({@code largeur} de chaque côté). Lueur seulement.
     */
    private void ruban(double[][] p, float largeur, float[] alpha, int coul, float force) {
        int n = p.length;
        if (voile || n < 2) return;
        force *= DOUX;
        double[][] cote = new double[n][];
        for (int i = 0; i < n; i++) {
            double[] a = p[Math.max(0, i - 1)], b = p[Math.min(n - 1, i + 1)];
            double tx = b[0] - a[0], ty = b[1] - a[1], tz = b[2] - a[2];
            double vx = cx - p[i][0], vy = cy - p[i][1], vz = cz - p[i][2];
            double sx = ty * vz - tz * vy, sy = tz * vx - tx * vz, sz = tx * vy - ty * vx;
            double l = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (l < 1e-9) {
                double[] q = perpendiculaire(tx, ty, tz);
                sx = q[0];
                sy = q[1];
                sz = q[2];
                l = 1;
            }
            cote[i] = new double[]{sx / l * largeur, sy / l * largeur, sz / l * largeur};
        }
        for (int i = 0; i + 1 < n; i++) {
            float a0 = alpha[i] * force, a1 = alpha[i + 1] * force;
            if (a0 <= 0.003f && a1 <= 0.003f) continue;
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                v(p[i][0] + cote[i][0] * sgn, p[i][1] + cote[i][1] * sgn, p[i][2] + cote[i][2] * sgn, coul, 0);
                v(p[i][0], p[i][1], p[i][2], coul, a0);
                v(p[i + 1][0], p[i + 1][1], p[i + 1][2], coul, a1);
                v(p[i + 1][0] + cote[i + 1][0] * sgn, p[i + 1][1] + cote[i + 1][1] * sgn, p[i + 1][2] + cote[i + 1][2] * sgn, coul, 0);
                quads++;
            }
        }
    }

    private void halo(double[] p, double r, int coul, float a) {
        halo(p, r, coul, a, 12);
    }

    /** Un halo tourné vers la caméra : plein au centre, qui s'efface jusqu'au bord (rayon r). Lueur seulement. */
    private void halo(double[] p, double r, int coul, float a, int n) {
        a *= DOUX;
        r *= 0.8;
        if (voile || a <= 0.003f || r <= 0) return;
        double ri = r * 0.38;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            v(p[0], p[1], p[2], coul, a);
            v(p[0] + (gauche.x * c0 + haut.x * s0) * ri, p[1] + (gauche.y * c0 + haut.y * s0) * ri, p[2] + (gauche.z * c0 + haut.z * s0) * ri, coul, a * 0.55f);
            v(p[0] + (gauche.x * c1 + haut.x * s1) * ri, p[1] + (gauche.y * c1 + haut.y * s1) * ri, p[2] + (gauche.z * c1 + haut.z * s1) * ri, coul, a * 0.55f);
            v(p[0], p[1], p[2], coul, a);
            v(p[0] + (gauche.x * c0 + haut.x * s0) * ri, p[1] + (gauche.y * c0 + haut.y * s0) * ri, p[2] + (gauche.z * c0 + haut.z * s0) * ri, coul, a * 0.55f);
            v(p[0] + (gauche.x * c0 + haut.x * s0) * r, p[1] + (gauche.y * c0 + haut.y * s0) * r, p[2] + (gauche.z * c0 + haut.z * s0) * r, coul, 0);
            v(p[0] + (gauche.x * c1 + haut.x * s1) * r, p[1] + (gauche.y * c1 + haut.y * s1) * r, p[2] + (gauche.z * c1 + haut.z * s1) * r, coul, 0);
            v(p[0] + (gauche.x * c1 + haut.x * s1) * ri, p[1] + (gauche.y * c1 + haut.y * s1) * ri, p[2] + (gauche.z * c1 + haut.z * s1) * ri, coul, a * 0.55f);
            quads += 2;
        }
    }

    /** Un anneau à plat (horizontal) : transparent en r0 et r2, plein en r1. Lueur seulement. */
    private void anneauPlat(double[] p, double r0, double r1, double r2, int coul, float a) {
        if (voile || a <= 0.003f) return;
        int n = 32;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double[][] rs = {{r0, 0}, {r1, a}, {r2, 0}};
            for (int b = 0; b < 2; b++) {
                double ra = rs[b][0], rb = rs[b + 1][0];
                float aa = (float) rs[b][1], ab = (float) rs[b + 1][1];
                v(p[0] + Math.cos(a0) * ra, p[1], p[2] + Math.sin(a0) * ra, coul, aa);
                v(p[0] + Math.cos(a0) * rb, p[1], p[2] + Math.sin(a0) * rb, coul, ab);
                v(p[0] + Math.cos(a1) * rb, p[1], p[2] + Math.sin(a1) * rb, coul, ab);
                v(p[0] + Math.cos(a1) * ra, p[1], p[2] + Math.sin(a1) * ra, coul, aa);
                quads++;
            }
        }
    }

    /** Un sommet : position (monde), couleur, opacité ; tout s'efface tout près de la caméra (le sort part devant l'œil). */
    private void v(double x, double y, double z, int coul, float a) {
        double dx = x - cx, dy = y - cy, dz = z - cz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double pres = Math.max(0, Math.min(1, (dist - 0.35) / 1.05));
        pres = pres * pres * (3 - 2 * pres);
        float alpha = (float) Math.max(0, Math.min(1, a * pres));
        c.addVertex(m, (float) dx, (float) dy, (float) dz).setColor((coul >> 16) & 0xFF, (coul >> 8) & 0xFF, coul & 0xFF, (int) (alpha * 255));
    }

    // ================================================================== petits calculs

    /**
     * Centre du cercle de départ. À la première personne (le lanceur regarde depuis ses yeux), le cercle du torse
     * (0,6 bloc devant, 0,45 sous les yeux) remplissait le bas de l'écran : on le pousse un peu plus loin et plus bas,
     * et {@link #echelleCercle} le rétrécit, pour qu'il se lise en bas de la vue sans la cacher.
     */
    private double[] centreCercle(Sorts.Vol v) {
        double[] p = v.vue(0);
        if (proche(v)) {
            p[0] += v.dx * PREMIERE_AVANCE;
            p[1] += v.dy * PREMIERE_AVANCE - PREMIERE_BAISSE;
            p[2] += v.dz * PREMIERE_AVANCE;
        }
        return p;
    }

    private double echelleCercle(Sorts.Vol v) {
        return proche(v) ? PREMIERE_ECHELLE : 1;
    }

    /** Réglages du cercle vu à la première personne. */
    private static final double PREMIERE_AVANCE = 0.55, PREMIERE_BAISSE = 0.15, PREMIERE_ECHELLE = 0.55;

    /** Le départ du sort est tout près de la caméra : c'est le lanceur qui regarde à la première personne. */
    private boolean proche(Sorts.Vol v) {
        double dx = v.x - cx, dy = v.y - cy, dz = v.z - cz;
        return dx * dx + dy * dy + dz * dz < 1.6 * 1.6;
    }

    private static double[][] ligne(double[] a, double[] b, int n) {
        double[][] p = new double[n + 1][];
        for (int i = 0; i <= n; i++) {
            double f = i / (double) n;
            p[i] = new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
        }
        return p;
    }

    /** n opacités qui partent de a et s'effacent vers le haut (le bas un peu adouci). */
    private static float[] degrade(int n, float a) {
        float[] r = new float[n];
        for (int i = 0; i < n; i++) {
            double f = i / (double) (n - 1);
            r[i] = (float) (a * Math.min(1, f * 4 + 0.3) * (1 - f));
        }
        return r;
    }

    /** Rotation de p autour de l'axe unitaire k, d'un angle a (Rodrigues). */
    private static double[] tourner(double[] p, double[] k, double a) {
        double cs = Math.cos(a), sn = Math.sin(a);
        double dot = k[0] * p[0] + k[1] * p[1] + k[2] * p[2];
        double[] kp = croixBrut(k, p);
        return new double[]{p[0] * cs + kp[0] * sn + k[0] * dot * (1 - cs), p[1] * cs + kp[1] * sn + k[1] * dot * (1 - cs),
            p[2] * cs + kp[2] * sn + k[2] * dot * (1 - cs)};
    }

    private static double[] croixBrut(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** Mélange de bits (splitmix64) : une graine bien dispersée. */
    private static long melange(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Un nombre entre 0 et 1, fixe pour (graine, k). */
    private static double hasard01(long s, int k) {
        return (melange(s + k * 0x632BE59BD9B4E019L) >>> 11) * 0x1.0p-53;
    }

    /** Une direction au hasard autour de (dx, dy, dz), écartée de l'ordre de {@code ecart} (radians). */
    private static double[] hasard(long s, double dx, double dy, double dz, double ecart) {
        double n0 = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (n0 < 1e-9) {
            dx = 0;
            dy = 1;
            dz = 0;
        } else {
            dx /= n0;
            dy /= n0;
            dz /= n0;
        }
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx, dy, dz, u);
        double a = ((s >>> 8) & 0xFFFF) / 65535.0 * Math.PI * 2;
        double e = ((s >>> 24) & 0xFFFF) / 65535.0 * ecart;
        double x = dx * Math.cos(e) + (u[0] * Math.cos(a) + w[0] * Math.sin(a)) * Math.sin(e);
        double y = dy * Math.cos(e) + (u[1] * Math.cos(a) + w[1] * Math.sin(a)) * Math.sin(e);
        double z = dz * Math.cos(e) + (u[2] * Math.cos(a) + w[2] * Math.sin(a)) * Math.sin(e);
        double l = Math.sqrt(x * x + y * y + z * z);
        return l < 1e-9 ? new double[]{dx, dy, dz} : new double[]{x / l, y / l, z / l};
    }

    private static double[] perpendiculaire(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-9) return new double[]{1, 0, 0};
        double[] r = Math.abs(y / l) < 0.9 ? croix(x / l, y / l, z / l, new double[]{0, 1, 0}) : croix(x / l, y / l, z / l, new double[]{1, 0, 0});
        double n = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
        return new double[]{r[0] / n, r[1] / n, r[2] / n};
    }

    private static double[] croix(double x, double y, double z, double[] b) {
        double[] r = {y * b[2] - z * b[1], z * b[0] - x * b[2], x * b[1] - y * b[0]};
        double n = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
        return n < 1e-12 ? r : new double[]{r[0] / n, r[1] / n, r[2] / n};
    }

    /** Les trois tons d'un sort, comme une particule du jeu : sombre, couleur, clair. */
    private static int sombreTon(int c) {
        return mel(c, 0x000000, 0.35f);
    }

    private static int clairTon(int c) {
        return mel(c, BLANC, 0.65f);
    }

    private static int mel(int a, int b, float f) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int g = (int) (((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = (int) ((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return (r << 16) | (g << 8) | bl;
    }
}

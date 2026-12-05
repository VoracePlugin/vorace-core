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
 * Le dessin des sorts projetés (1.21.0) : de la lumière, pas des objets. Chaque sort est fait de rubans tournés vers la
 * caméra (cœur blanc, lueurs de sa couleur, bords qui s'effacent), de halos et d'anneaux, en couleurs ajoutées à l'image ;
 * tout est recalculé à chaque image, à la position exacte du sort sur la ligne du serveur.
 *
 * <ul>
 *   <li><b>foudre</b> : un vrai éclair, en zigzag qui change 22 fois par seconde, avec des branches, derrière une tête
 *       éblouissante ; à l'impact, un éclat et des arcs qui jaillissent ;</li>
 *   <li><b>faisceau</b> : un rayon de lumière continu du lanceur à sa tête, enroulé de deux fils de lumière ; à l'impact,
 *       un anneau qui s'ouvre et des rais, puis le rayon s'amincit et s'éteint ;</li>
 *   <li>tout autre style : une boule de lumière qui laisse une traînée.</li>
 * </ul>
 */
final class RenduSorts {

    private static final int BLANC = 0xFFFFFF;

    private VertexConsumer c;
    private Matrix4f m;
    private double cx, cy, cz;
    private final Vector3f haut = new Vector3f(), gauche = new Vector3f();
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
        c = tampons.getBuffer(RenduVorace.LUEUR);
        for (Sorts.Vol v : sorts.vols()) {
            double apres = v.apresFin(ns);
            if (apres > Sorts.APRES_NS / 1e9) continue;
            String style = v.sort.style();
            if (v.eclatSeul) impact(v, ns, apres, style);
            else if ("foudre".equals(style)) foudre(v, ns, apres);
            else if ("faisceau".equals(style)) faisceau(v, ns, apres);
            else orbe(v, ns, apres);
            dessines++;
        }
        dessinesEnTout += dessines;
        if (tampons instanceof MultiBufferSource.BufferSource b) b.endBatch(RenduVorace.LUEUR);
    }

    // ================================================================== styles

    private void foudre(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille();
        int coul = v.sort.couleur();
        double d = v.distance(ns);
        double extinction = apres < 0 ? 1 : Math.max(0, 1 - apres / 0.16);
        if (extinction > 0 && d > 0.05) {
            // l'éclair : de 4,5 blocs derrière la tête jusqu'à elle ; son dessin change toutes les 45 ms
            double queue = Math.max(0, d - 4.5);
            double[] a = v.point(queue), b = v.point(d);
            long graine = v.graine + ns / 45_000_000L * 0x632BE59BD9B4E019L;
            int niveaux = (int) Math.max(3, Math.min(6, Math.ceil(Math.log((d - queue) / 0.22) / Math.log(2))));
            double[][] p = Sorts.eclair(graine, a, b, 0.32 * t + 0.08, niveaux);
            float[] alpha = new float[p.length];
            for (int i = 0; i < p.length; i++) alpha[i] = (float) (Math.pow(i / (double) (p.length - 1), 0.6) * extinction);
            couches(p, alpha, t, coul, 1f);
            // des branches qui partent de l'éclair
            long s = graine;
            for (int k = 0; k < 3; k++) {
                s = s * 6364136223846793005L + 1442695040888963407L;
                int j = 1 + (int) ((s >>> 33) % Math.max(1, p.length - 2));
                double[] dep = p[j];
                double[] dir = hasard(s, v.dx, v.dy, v.dz, 0.9);
                double l = 0.45 + ((s >>> 20) & 0xFF) / 255.0 * 0.9;
                double[] fin = {dep[0] + dir[0] * l, dep[1] + dir[1] * l, dep[2] + dir[2] * l};
                double[][] br = Sorts.eclair(s, dep, fin, 0.18 * t + 0.04, 3);
                float[] ab = new float[br.length];
                for (int i = 0; i < br.length; i++) ab[i] = alpha[j] * (float) (1 - i / (double) (br.length - 1)) * 0.8f;
                couches(br, ab, t * 0.55f, coul, 0.8f);
            }
        }
        if (apres < 0) {
            // la tête : éblouissante, elle vacille
            double[] h = v.point(d);
            float vac = 0.85f + 0.15f * (float) Math.sin(ns / 1e9 * 70 + v.graine);
            halo(h, 0.62 * t * vac, coul, 0.55f);
            halo(h, 0.22 * t, BLANC, 0.95f);
        } else {
            impact(v, ns, apres, "foudre");
        }
    }

    private void faisceau(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille();
        int coul = v.sort.couleur();
        double d = v.distance(ns);
        double reste = apres < 0 ? 1 : Math.max(0, 1 - apres / 0.38);
        double temps = ns / 1e9;
        if (reste > 0 && d > 0.05) {
            // le rayon, du départ à la tête, coupé tous les 0,4 bloc (il pulse doucement le long de sa longueur)
            int n = Math.max(2, (int) Math.ceil(d / 0.4));
            double[][] p = new double[n + 1][];
            float[] alpha = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                double di = d * i / n;
                p[i] = v.point(di);
                double entree = Math.min(1, di / 0.5);
                double pulse = 0.82 + 0.18 * Math.sin(temps * 18 - di * 2.2);
                alpha[i] = (float) (entree * pulse * Math.pow(reste, 1.4));
            }
            float w = (float) (t * (0.35 + 0.65 * reste));
            ruban(p, w * 0.6f, alpha, coul, 0.15f);
            ruban(p, w * 0.24f, alpha, coul, 0.5f);
            ruban(p, w * 0.07f, alpha, 0xFFF6D8, 0.95f);
            // deux fils de lumière enroulés autour du rayon, qui avancent
            double[] u = perpendiculaire(v.dx, v.dy, v.dz), vv = croix(v.dx, v.dy, v.dz, u);
            double r = 0.17 * t * (0.5 + 0.5 * reste);
            for (int fil = 0; fil < 2; fil++) {
                int nm = (int) Math.min(80, d / 0.3);
                for (int i = 1; i <= nm; i++) {
                    double di = d * i / (nm + 1);
                    double ang = di * 2.6 - temps * 11 + fil * Math.PI;
                    double[] q = v.point(di);
                    for (int k = 0; k < 3; k++) q[k] += (u[k] * Math.cos(ang) + vv[k] * Math.sin(ang)) * r;
                    halo(q, 0.07 * t + 0.02, mel(coul, BLANC, 0.5f), (float) (0.55 * Math.min(1, di / 0.6) * reste), 6);
                }
            }
        }
        if (apres < 0) {
            double[] h = v.point(d);
            halo(h, 0.6 * t, coul, 0.55f);
            halo(h, 0.2 * t, 0xFFF6D8, 0.95f);
        } else {
            impact(v, ns, apres, "faisceau");
        }
    }

    private void orbe(Sorts.Vol v, long ns, double apres) {
        float t = v.sort.taille();
        int coul = v.sort.couleur();
        double d = v.distance(ns);
        if (apres < 0) {
            double queue = Math.max(0, d - 1.6);
            int n = 6;
            double[][] p = new double[n + 1][];
            float[] alpha = new float[n + 1];
            for (int i = 0; i <= n; i++) {
                p[i] = v.point(queue + (d - queue) * i / n);
                alpha[i] = (float) i / n;
            }
            ruban(p, 0.25f * t, alpha, coul, 0.45f);
            double[] h = v.point(d);
            halo(h, 0.55 * t, coul, 0.6f);
            halo(h, 0.2 * t, BLANC, 0.9f);
        } else {
            impact(v, ns, apres, "orbe");
        }
    }

    /** L'arrêt d'un sort : éclat de lumière, et selon le style des arcs (foudre) ou un anneau et des rais (faisceau). */
    private void impact(Sorts.Vol v, long ns, double apres, String style) {
        if (apres < 0) return;
        float t = Math.max(0.3f, v.sort.taille());
        int coul = v.sort.couleur();
        double[] p = v.eclatSeul ? new double[]{v.x, v.y, v.z} : v.point(v.fin);
        // recule un peu vers le lanceur : l'éclat ne s'enfonce pas dans le mur ni dans la cible
        for (int k = 0; k < 3; k++) p[k] -= (k == 0 ? v.dx : k == 1 ? v.dy : v.dz) * 0.08;
        double force = v.genre == Protocole.FIN_PORTEE ? 0.45 : v.genre == Protocole.FIN_CIBLE ? 1.25 : 1.0;
        double k = Math.min(1, apres / 0.32);
        double eteint = Math.pow(1 - k, 2);
        halo(p, (0.35 + 1.5 * k) * t * force * 1.6, coul, (float) (0.75 * eteint));
        halo(p, 0.45 * t * force * (1 - k), BLANC, (float) (0.9 * (1 - k)));
        if (v.genre == Protocole.FIN_PORTEE) return;
        if ("foudre".equals(style) && apres < 0.3) {
            // des arcs qui jaillissent du point touché, surtout vers l'arrière, qui changent toutes les 40 ms
            long graine = v.graine * 31 + ns / 40_000_000L * 0x632BE59BD9B4E019L;
            float a = (float) (1 - apres / 0.3);
            for (int i = 0; i < 7; i++) {
                long s = v.graine * 0x9E3779B97F4A7C15L + i * 0xBF58476D1CE4E5B9L;
                double[] dir = hasard(s, -v.dx, -v.dy, -v.dz, 1.25);
                double l = (0.55 + ((s >>> 24) & 0xFF) / 255.0 * 0.95) * (0.55 + 0.6 * k) * force;
                double[] fin = {p[0] + dir[0] * l, p[1] + dir[1] * l, p[2] + dir[2] * l};
                double[][] br = Sorts.eclair(graine + i, p, fin, 0.22 * l, 3);
                float[] ab = new float[br.length];
                for (int j = 0; j < br.length; j++) ab[j] = a * (float) (1 - 0.8 * j / (br.length - 1.0));
                couches(br, ab, t * 0.6f, coul, 0.9f);
            }
        } else if ("faisceau".equals(style) && apres < 0.38) {
            // un anneau qui s'ouvre face au rayon, et huit rais de lumière
            double ka = apres / 0.38;
            float a = (float) Math.pow(1 - ka, 1.3);
            double r = (0.2 + 1.25 * Math.sqrt(ka)) * t * force * 1.8;
            anneau(p, v.dx, v.dy, v.dz, r * 0.78, r, r * 1.12, coul, 0.6f * a);
            anneau(p, v.dx, v.dy, v.dz, r * 0.9, r * 0.97, r * 1.03, BLANC, 0.5f * a);
            double[] u = perpendiculaire(v.dx, v.dy, v.dz), vv = croix(v.dx, v.dy, v.dz, u);
            for (int i = 0; i < 8; i++) {
                double ang = i * Math.PI / 4 + v.graine % 7 * 0.3;
                double l0 = 0.12 * t, l1 = (0.35 + 1.0 * Math.sqrt(ka)) * t * force * 1.5;
                double[][] rai = new double[3][];
                for (int j = 0; j < 3; j++) {
                    double l = l0 + (l1 - l0) * j / 2;
                    rai[j] = new double[]{p[0] + (u[0] * Math.cos(ang) + vv[0] * Math.sin(ang)) * l,
                        p[1] + (u[1] * Math.cos(ang) + vv[1] * Math.sin(ang)) * l, p[2] + (u[2] * Math.cos(ang) + vv[2] * Math.sin(ang)) * l};
                }
                ruban(rai, 0.07f * t, new float[]{a, a * 0.7f, 0}, mel(coul, BLANC, 0.4f), 0.8f);
            }
        }
    }

    // ================================================================== formes

    /** Un trait de lumière en trois couches : grande lueur pâle, lueur, cœur blanc. */
    private void couches(double[][] p, float[] alpha, float t, int coul, float force) {
        ruban(p, 0.42f * t, alpha, coul, 0.16f * force);
        ruban(p, 0.15f * t, alpha, coul, 0.5f * force);
        ruban(p, 0.035f * t + 0.012f, alpha, BLANC, 0.95f * force);
    }

    /**
     * Un ruban tourné vers la caméra le long d'une ligne brisée : opaque au milieu, transparent sur les bords
     * ({@code largeur} de chaque côté).
     */
    private void ruban(double[][] p, float largeur, float[] alpha, int coul, float force) {
        int n = p.length;
        if (n < 2) return;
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

    /** Un halo tourné vers la caméra : plein au centre, qui s'efface jusqu'au bord (rayon r). */
    private void halo(double[] p, double r, int coul, float a, int n) {
        if (a <= 0.003f || r <= 0) return;
        double ri = r * 0.38;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            // centre -> anneau intérieur
            v(p[0], p[1], p[2], coul, a);
            v(p[0] + (gauche.x * c0 + haut.x * s0) * ri, p[1] + (gauche.y * c0 + haut.y * s0) * ri, p[2] + (gauche.z * c0 + haut.z * s0) * ri, coul, a * 0.55f);
            v(p[0] + (gauche.x * c1 + haut.x * s1) * ri, p[1] + (gauche.y * c1 + haut.y * s1) * ri, p[2] + (gauche.z * c1 + haut.z * s1) * ri, coul, a * 0.55f);
            v(p[0], p[1], p[2], coul, a);
            // anneau intérieur -> bord
            v(p[0] + (gauche.x * c0 + haut.x * s0) * ri, p[1] + (gauche.y * c0 + haut.y * s0) * ri, p[2] + (gauche.z * c0 + haut.z * s0) * ri, coul, a * 0.55f);
            v(p[0] + (gauche.x * c0 + haut.x * s0) * r, p[1] + (gauche.y * c0 + haut.y * s0) * r, p[2] + (gauche.z * c0 + haut.z * s0) * r, coul, 0);
            v(p[0] + (gauche.x * c1 + haut.x * s1) * r, p[1] + (gauche.y * c1 + haut.y * s1) * r, p[2] + (gauche.z * c1 + haut.z * s1) * r, coul, 0);
            v(p[0] + (gauche.x * c1 + haut.x * s1) * ri, p[1] + (gauche.y * c1 + haut.y * s1) * ri, p[2] + (gauche.z * c1 + haut.z * s1) * ri, coul, a * 0.55f);
            quads += 2;
        }
    }

    /** Un anneau plat face à la direction (dx, dy, dz) : transparent en r0 et r2, plein en r1. */
    private void anneau(double[] p, double dx, double dy, double dz, double r0, double r1, double r2, int coul, float a) {
        if (a <= 0.003f) return;
        double[] u = perpendiculaire(dx, dy, dz), w = croix(dx, dy, dz, u);
        int n = 28;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double[] e0 = {u[0] * Math.cos(a0) + w[0] * Math.sin(a0), u[1] * Math.cos(a0) + w[1] * Math.sin(a0), u[2] * Math.cos(a0) + w[2] * Math.sin(a0)};
            double[] e1 = {u[0] * Math.cos(a1) + w[0] * Math.sin(a1), u[1] * Math.cos(a1) + w[1] * Math.sin(a1), u[2] * Math.cos(a1) + w[2] * Math.sin(a1)};
            double[][] rs = {{r0, 0}, {r1, a}, {r2, 0}};
            for (int b = 0; b < 2; b++) {
                double ra = rs[b][0], rb = rs[b + 1][0];
                float aa = (float) rs[b][1], ab = (float) rs[b + 1][1];
                v(p[0] + e0[0] * ra, p[1] + e0[1] * ra, p[2] + e0[2] * ra, coul, aa);
                v(p[0] + e0[0] * rb, p[1] + e0[1] * rb, p[2] + e0[2] * rb, coul, ab);
                v(p[0] + e1[0] * rb, p[1] + e1[1] * rb, p[2] + e1[2] * rb, coul, ab);
                v(p[0] + e1[0] * ra, p[1] + e1[1] * ra, p[2] + e1[2] * ra, coul, aa);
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

    /** Une direction au hasard autour de (dx, dy, dz), écartée de l'ordre de {@code ecart} (radians). */
    private static double[] hasard(long s, double dx, double dy, double dz, double ecart) {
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

    private static int mel(int a, int b, float f) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int g = (int) (((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = (int) ((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return (r << 16) | (g << 8) | bl;
    }
}

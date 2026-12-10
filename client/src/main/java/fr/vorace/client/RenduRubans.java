package fr.vorace.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.vorace.mod.Protocole;
import fr.vorace.mod.Rubans;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * (1.28.0) Les traînées des coups, dessinées en lumière (retour d'Antoine du 10 déc. : « refais-les avec les trucs du mod, avec
 * des lumières un peu jolies, mais garde le blanc »). Un ruban lisse, fait de petits quadrilatères le long du chemin de la
 * lame : il naît là où la lame passe, plus fort vers la pointe, avec un fil de lumière vive sur le bord extérieur ; chaque
 * morceau s'éteint en {@link Protocole.Ruban#vie()} secondes, le plus ancien d'abord. Deux passes comme les sorts : un voile
 * pâle (le ruban se voit sur le ciel clair), puis la lueur ajoutée (il brille la nuit).
 */
final class RenduRubans {

    /** Tranches sur la largeur du ruban (du dedans vers le bord) : le dégradé vient de leurs couleurs. */
    private static final int BANDES = 5;
    /** Sous-pas entre deux pas reçus (courbe plus lisse). */
    private static final int SOUS = 3;

    private VertexConsumer c;
    private Matrix4f m;
    private double cx, cy, cz;
    private boolean voile;
    int dessines;

    void dessiner(WorldRenderContext contexte, Rubans rubans, long ns) {
        dessines = 0;
        List<Rubans.Trace> traces = rubans.actives(ns);
        if (traces.isEmpty()) return;
        PoseStack pile = contexte.matrixStack();
        MultiBufferSource tampons = contexte.consumers();
        if (pile == null || tampons == null) return;
        Vec3 cam = contexte.camera().getPosition();
        cx = cam.x;
        cy = cam.y;
        cz = cam.z;
        m = pile.last().pose();
        for (int passe = 0; passe < 2; passe++) {
            voile = passe == 0;
            c = tampons.getBuffer(voile ? RenduVorace.VOILE : RenduVorace.LUEUR);
            for (Rubans.Trace t : traces) ruban(t, ns);
        }
        dessines = traces.size();
    }

    private void ruban(Rubans.Trace t, long ns) {
        Protocole.Ruban r = t.ruban();
        int n = r.pas();
        float[] p = r.points();
        int coeur = r.coeur(), bord = r.bord();
        // points lissés (Catmull-Rom) : SOUS sous-pas entre deux pas reçus
        int total = (n - 1) * SOUS + 1;
        double[][] dedans = new double[total][], dehors = new double[total][];
        double[] eclat = new double[total];
        for (int k = 0; k < total; k++) {
            int i = Math.min(n - 2, k / SOUS);
            double u = k == total - 1 ? 1 : (k - i * SOUS) / (double) SOUS;
            dedans[k] = spline(p, n, i, u, 0, r);
            dehors[k] = spline(p, n, i, u, 3, r);
            double e0 = t.eclat(i, ns), e1 = t.eclat(i + 1, ns);
            eclat[k] = e0 + (e1 - e0) * u;
        }
        for (int k = 0; k < total - 1; k++) {
            double a0 = eclat[k], a1 = eclat[k + 1];
            if (a0 <= 0.003 && a1 <= 0.003) continue;
            // le ruban s'affine au tout début du coup (la lame vient de partir)
            double f0 = Math.min(1, 0.35 + k / (double) total * 2.2), f1 = Math.min(1, 0.35 + (k + 1) / (double) total * 2.2);
            for (int b = 0; b < BANDES; b++) {
                double g0 = b / (double) BANDES, g1 = (b + 1) / (double) BANDES;
                double[] p00 = entre(dedans[k], dehors[k], 1 - f0 + f0 * g0), p01 = entre(dedans[k], dehors[k], 1 - f0 + f0 * g1);
                double[] p10 = entre(dedans[k + 1], dehors[k + 1], 1 - f1 + f1 * g0), p11 = entre(dedans[k + 1], dehors[k + 1], 1 - f1 + f1 * g1);
                // plus fort vers la pointe ; voile pâle et discret, lueur plus vive
                double fort0 = 0.10 + 0.90 * Math.pow(g0, 1.5), fort1 = 0.10 + 0.90 * Math.pow(g1, 1.5);
                double mult = voile ? 0.42 : 0.75;
                int col0 = mel(coeur, bord, (float) g0), col1 = mel(coeur, bord, (float) g1);
                v(p00, col0, (float) (a0 * fort0 * mult));
                v(p10, col0, (float) (a1 * fort0 * mult));
                v(p11, col1, (float) (a1 * fort1 * mult));
                v(p01, col1, (float) (a0 * fort1 * mult));
            }
            // fil de lumière vive sur le bord extérieur (la lueur seulement)
            if (!voile) {
                double[] e0 = dehors[k], e1 = dehors[k + 1];
                double[] i0 = entre(dedans[k], dehors[k], 0.93), i1 = entre(dedans[k + 1], dehors[k + 1], 0.93);
                v(i0, 0xFFFFFF, (float) (a0 * 0.9));
                v(i1, 0xFFFFFF, (float) (a1 * 0.9));
                v(e1, 0xFFFFFF, (float) (a1 * 0.9));
                v(e0, 0xFFFFFF, (float) (a0 * 0.9));
            }
        }
    }

    /** Point (monde) d'une spline de Catmull-Rom passant par les pas reçus ; off : 0 dedans, 3 dehors. */
    private static double[] spline(float[] p, int n, int i, double u, int off, Protocole.Ruban r) {
        int i0 = Math.max(0, i - 1), i1 = i, i2 = Math.min(n - 1, i + 1), i3 = Math.min(n - 1, i + 2);
        double[] out = new double[3];
        double u2 = u * u, u3 = u2 * u;
        for (int a = 0; a < 3; a++) {
            double q0 = p[i0 * 6 + off + a], q1 = p[i1 * 6 + off + a], q2 = p[i2 * 6 + off + a], q3 = p[i3 * 6 + off + a];
            out[a] = 0.5 * (2 * q1 + (-q0 + q2) * u + (2 * q0 - 5 * q1 + 4 * q2 - q3) * u2 + (-q0 + 3 * q1 - 3 * q2 + q3) * u3);
        }
        out[0] += r.x();
        out[1] += r.y();
        out[2] += r.z();
        return out;
    }

    private static double[] entre(double[] a, double[] b, double f) {
        return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
    }

    private static int mel(int a, int b, float f) {
        int r = (int) (((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f);
        int g = (int) (((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f);
        int bl = (int) ((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * f);
        return (r << 16) | (g << 8) | bl;
    }

    /** Un sommet ; s'efface tout près de la caméra (à la première personne, la traînée ne cache pas la vue). */
    private void v(double[] p, int coul, float a) {
        double dx = p[0] - cx, dy = p[1] - cy, dz = p[2] - cz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double pres = Math.max(0, Math.min(1, (dist - 0.25) / 0.6));
        float alpha = (float) Math.max(0, Math.min(1, a * pres));
        c.addVertex(m, (float) dx, (float) dy, (float) dz).setColor((coul >> 16) & 0xFF, (coul >> 8) & 0xFF, coul & 0xFF, (int) (alpha * 255));
    }
}

package fr.vorace.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.vorace.mod.Protocole;
import fr.vorace.mod.Signaux;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * (0.11.0) Ce que le mod dessine en plus pour les mobs : les zones de leurs attaques annoncées au sol et la lueur de leurs
 * yeux quand ils ont une cible.
 *
 * <p>Les zones sont faites de carreaux d'un quart de bloc (4 pixels de Minecraft), posés sur le dessus de chaque bloc : elles
 * épousent les marches et les dalles, nettes comme le jeu. Le bord est franc dès le début (on voit tout de suite où ne pas
 * être), l'intérieur se remplit du centre (ou du mob, pour un cône ou une ligne) vers le bord en damier léger, avec un front
 * plus clair ; quand le coup tombe, la zone éclate d'un flash bref ; une attaque annulée s'efface.
 *
 * <p>Les yeux : deux carrés de lumière face à la caméra (un cœur, un halo trois fois plus grand et bien plus pâle), de la
 * couleur de l'œil lue dans sa texture. Discrets : ils ne cachent jamais l'œil, ils le font juste briller.
 */
final class RenduMobs {

    /** Taille d'un carreau des zones (blocs) : 4 pixels de Minecraft. */
    static final float CARREAU = 0.25f;

    /** Une lueur d'œil à dessiner à cette image. */
    record Lueur(double x, double y, double z, int couleur, float taille, float force) {}

    final List<Lueur> lueurs = new ArrayList<>();
    /** Dessus du sol de chaque colonne de blocs sous une zone (par zone), lu une fois. */
    private final Map<Integer, Map<Long, Float>> sols = new HashMap<>();
    long carreaux, zonesDessinees;

    private VertexConsumer c;
    private Matrix4f m;
    private double cx, cy, cz;

    void dessiner(WorldRenderContext contexte, Signaux signaux, ClientLevel monde, long ns) {
        PoseStack pile = contexte.matrixStack();
        MultiBufferSource tampons = contexte.consumers();
        if (pile == null || tampons == null || monde == null) {
            lueurs.clear();
            return;
        }
        Camera camera = contexte.camera();
        Vec3 cam = camera.getPosition();
        cx = cam.x;
        cy = cam.y;
        cz = cam.z;
        m = pile.last().pose();
        // oublie le sol des zones finies
        if (!sols.isEmpty() && sols.size() > signaux.liste().size()) {
            java.util.Set<Integer> vivants = new java.util.HashSet<>();
            for (Signaux.Signal z : signaux.liste()) vivants.add(z.id);
            sols.keySet().retainAll(vivants);
        }
        if (!signaux.liste().isEmpty()) {
            // d'abord le voile (couleurs posées, la zone garde sa couleur en plein jour), puis la lueur (couleurs ajoutées)
            c = tampons.getBuffer(RenduVorace.VOILE);
            for (Signaux.Signal z : signaux.liste()) zone(z, monde, ns, true);
            c = tampons.getBuffer(RenduVorace.LUEUR);
            for (Signaux.Signal z : signaux.liste()) zone(z, monde, ns, false);
        }
        if (!lueurs.isEmpty()) {
            c = tampons.getBuffer(RenduVorace.LUEUR);
            Vector3f haut = new Vector3f(camera.getUpVector()), gauche = new Vector3f(camera.getLeftVector());
            for (Lueur l : lueurs) oeil(l, haut, gauche);
            lueurs.clear();
        }
    }

    // ------------------------------------------------------------------ yeux

    private void oeil(Lueur l, Vector3f haut, Vector3f gauche) {
        // un peu vers la caméra : la lueur passe devant la surface de l'œil, mais reste cachée par la tête vue de dos
        double vx = cx - l.x(), vy = cy - l.y(), vz = cz - l.z();
        double d = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (d < 1e-3) return;
        double k = Math.min(0.1, d * 0.5) / d;
        double x = l.x() + vx * k, y = l.y() + vy * k, z = l.z() + vz * k;
        // (0.11.1) plus visible : un cœur plus grand et plus fort, un halo plus large
        float coeur = Math.max(0.1f, l.taille() * 1.8f);
        int col = eclaircir(l.couleur(), 0.3f);
        carre(x, y, z, coeur, haut, gauche, col, 0.9f * l.force());
        carre(x, y, z, coeur * 2f, haut, gauche, col, 0.35f * l.force());
        carre(x, y, z, coeur * 4f, haut, gauche, col, 0.14f * l.force());
    }

    private void carre(double x, double y, double z, float cote, Vector3f haut, Vector3f gauche, int coul, float alpha) {
        float h = cote / 2f;
        float ax = (float) (x - cx), ay = (float) (y - cy), az = (float) (z - cz);
        float gx = gauche.x * h, gy = gauche.y * h, gz = gauche.z * h, hx = haut.x * h, hy = haut.y * h, hz = haut.z * h;
        sommet(ax + gx + hx, ay + gy + hy, az + gz + hz, coul, alpha);
        sommet(ax + gx - hx, ay + gy - hy, az + gz - hz, coul, alpha);
        sommet(ax - gx - hx, ay - gy - hy, az - gz - hz, coul, alpha);
        sommet(ax - gx + hx, ay - gy + hy, az - gz + hz, coul, alpha);
    }

    /** Couleur rapprochée du blanc de {@code part} (0 à 1). */
    static int eclaircir(int c, float part) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        r += (int) ((255 - r) * part);
        g += (int) ((255 - g) * part);
        b += (int) ((255 - b) * part);
        return r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ zones annoncées

    private void zone(Signaux.Signal z, ClientLevel monde, long ns, boolean voile) {
        double apres = z.apresFin(ns);
        float p = z.progres(ns);
        float eclat = 0f, efface = 1f;
        if (apres >= 0) {
            if (z.frappe) eclat = (float) Math.max(0, 1 - apres * 1e9 / Signaux.ECLAT_NS);
            else efface = (float) Math.max(0, 1 - apres * 1e9 / Signaux.EFFACE_NS);
            if (z.frappe) efface = eclat;
        }
        if (efface <= 0f) return;
        if (!voile) zonesDessinees++;
        // carreaux alignés sur la grille du monde (4 pixels), dans la boîte de la zone
        double portee = z.rayon + (z.forme == Protocole.LIGNE ? z.largeur : 0) + CARREAU;
        int ix0 = (int) Math.floor((z.x - portee) / CARREAU), ix1 = (int) Math.ceil((z.x + portee) / CARREAU);
        int iz0 = (int) Math.floor((z.z - portee) / CARREAU), iz1 = (int) Math.ceil((z.z + portee) / CARREAU);
        if ((long) (ix1 - ix0) * (iz1 - iz0) > 40_000) return;   // une zone démesurée : rien plutôt qu'un jeu figé
        Map<Long, Float> sol = sols.computeIfAbsent(z.id, k -> new HashMap<>());
        double demiAngle = Math.toRadians(Math.max(1, Math.min(360, z.largeur)) / 2);
        float bordLarg = Math.max(CARREAU * 1.01f, Math.min(0.4f, z.rayon * 0.12f));
        // battement léger du bord pendant le signal (plus rapide à la fin)
        float bat = (float) (0.85 + 0.15 * Math.sin(ns / 1e9 * (6 + 10 * p)));
        int coul = z.couleur, clair = eclaircir(z.couleur, 0.2f);
        for (int ix = ix0; ix < ix1; ix++) {
            for (int iz = iz0; iz < iz1; iz++) {
                double px = (ix + 0.5) * CARREAU, pz = (iz + 0.5) * CARREAU;
                double rx = px - z.x, rz = pz - z.z;
                double f;      // place dans la zone, du départ (0) au bord (1)
                boolean bord;
                if (z.forme == Protocole.CONE) {
                    double d = Math.sqrt(rx * rx + rz * rz);
                    if (d > z.rayon) continue;
                    double a = d < 1e-6 ? 0 : Math.acos(Math.max(-1, Math.min(1, (rx * z.dx + rz * z.dz) / d)));
                    if (a > demiAngle) continue;
                    f = d / z.rayon;
                    bord = d > z.rayon - bordLarg || (d > 0.3 && d * Math.sin(demiAngle - a) < bordLarg && demiAngle < Math.PI - 1e-3);
                } else if (z.forme == Protocole.LIGNE) {
                    double le = rx * z.dx + rz * z.dz, tr = Math.abs(-rx * z.dz + rz * z.dx);
                    double demi = Math.max(CARREAU, z.largeur / 2);
                    if (le < 0 || le > z.rayon || tr > demi) continue;
                    f = le / z.rayon;
                    bord = le > z.rayon - bordLarg || tr > demi - bordLarg || le < bordLarg;
                } else {
                    double d = Math.sqrt(rx * rx + rz * rz);
                    if (d > z.rayon) continue;
                    f = d / z.rayon;
                    bord = d > z.rayon - bordLarg;
                }
                float y = dessus(monde, sol, px, z.y, pz);
                if (Float.isNaN(y)) continue;
                boolean plein = f <= p;
                boolean front = plein && f > p - 0.1 && p < 1f;
                boolean damier = ((ix + iz) & 1) == 0;
                float a;
                int col;
                if (voile) {
                    // le voile : le bord franc, l'intérieur pâle avant d'être rempli, puis plein en damier léger
                    col = coul;
                    a = bord ? 0.8f * bat : plein ? (damier ? 0.46f : 0.38f) : 0.12f;
                    a *= efface;
                } else {
                    // la lueur : le bord, le front qui avance, l'éclat du coup
                    col = clair;
                    a = (bord ? 0.28f * bat : 0f) + (front ? 0.22f : 0f) + eclat * (damier ? 0.75f : 0.6f);
                    a *= efface;
                }
                if (a <= 0.004f) continue;
                carreau(px, y + 0.015 + (bord ? 0.004 : 0), pz, col, a);
            }
        }
    }

    /** Carreau couché au sol (un quart de bloc, centré en px, pz). */
    private void carreau(double px, double y, double pz, int coul, float alpha) {
        float h = CARREAU / 2f;
        float x0 = (float) (px - h - cx), x1 = (float) (px + h - cx), z0 = (float) (pz - h - cz), z1 = (float) (pz + h - cz), yy = (float) (y - cy);
        sommet(x0, yy, z0, coul, alpha);
        sommet(x0, yy, z1, coul, alpha);
        sommet(x1, yy, z1, coul, alpha);
        sommet(x1, yy, z0, coul, alpha);
        carreaux++;
    }

    private void sommet(float x, float y, float z, int coul, float alpha) {
        c.addVertex(m, x, y, z).setColor((coul >> 16) & 0xFF, (coul >> 8) & 0xFF, coul & 0xFF, (int) (Math.max(0, Math.min(1, alpha)) * 255));
    }

    /**
     * Dessus du sol sous le point (px, pz) près de la hauteur {@code y} de la zone : le premier bloc solide en descendant
     * depuis un bloc et demi au-dessus, jusqu'à deux blocs et demi en dessous (NaN : le vide). Lu une fois par colonne.
     */
    private static float dessus(ClientLevel monde, Map<Long, Float> sol, double px, double y, double pz) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        long cle = ((long) bx << 32) ^ (bz & 0xFFFFFFFFL);
        Float lu = sol.get(cle);
        if (lu != null) return lu;
        float res = Float.NaN;
        int haut = (int) Math.floor(y + 1.0), bas = (int) Math.floor(y - 2.5);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean libreAuDessus = false;   // un bloc pris dans un mur (plein au-dessus) n'est pas un sol
        for (int by = haut + 1; by >= bas; by--) {
            pos.set(bx, by, bz);
            BlockState b = monde.getBlockState(pos);
            VoxelShape forme = b.isAir() ? null : b.getCollisionShape(monde, pos);
            boolean vide = forme == null || forme.isEmpty();
            if (!vide && by <= haut && libreAuDessus) {
                res = (float) (by + forme.max(Direction.Axis.Y));
                break;
            }
            libreAuDessus = vide || forme.max(Direction.Axis.Y) < 0.99;
        }
        sol.put(cle, res);
        return res;
    }
}

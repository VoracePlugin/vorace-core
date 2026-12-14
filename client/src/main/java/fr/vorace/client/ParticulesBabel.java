package fr.vorace.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.vorace.mod.Protocole;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * (0.12.0) Les effets maison de Babel : aucune particule de Minecraft dans le combat. Chaque particule que le serveur
 * envoie (coups critiques, balayages, cœurs noirs, fumée, cœurs, end_rod…) et les coups critiques du jeu sont remplacés par
 * un effet de notre catalogue, dessiné par le mod dans la DA des sorts : pixels de 1/16 de bloc tournés vers la caméra,
 * couleurs franches qui changent par paliers, lueur douce pour ce qui brille.
 *
 * <p>Le catalogue (planche : https://claude.ai/artifact/22rvvATgNaAwAcaRJoG83v) : étincelle, impact, balayage, blessure,
 * sang, onde, éclats de sol, poussière, fumée, lueur, rage, soin, braise, âme, arcane, givre, arc électrique, pétales,
 * éclaboussure, déflagration, bénédiction, poudre colorée.
 *
 * <p>Les particules du décor que le jeu fait lui-même (torches, pluie, blocs cassés, course) ne passent pas par ici. Une
 * particule du serveur d'une sorte que le catalogue ne connaît pas reste celle du jeu.
 */
final class ParticulesBabel {

    /** Grains vivants au plus (au-delà, les nouveaux sont ignorés). */
    private static final int MAX = 6000;
    /** Un pixel de Minecraft, en blocs. */
    private static final double PX = 1 / 16.0;

    /** Motifs en pixels (« # » plein), dessinés face à la caméra. */
    private static final String[][] MOTIFS = {
        {".#.#.", "#####", "#####", ".###.", "..#.."},          // 0 cœur
        {".#.", "###", ".#."},                                     // 1 croix
        {"#.#.#", ".###.", "##.##", ".###.", "#.#.#"},           // 2 flocon
        {"##.##", "#...#", ".....", "#...#", "##.##"},           // 3 rage (veine)
        {"..#..", "..#..", "##.##", "..#..", "..#.."},           // 4 étoile
        // 5-12 : runes (lettres de la table d'enchantement)
        {"#..#", "#..#", "####", "...#", "...#"}, {".##.", "#...", "###.", "#..#", ".##."}, {"####", "#...", "#...", "#...", "####"},
        {"#.#.", "#.#.", "####", "..#.", "..#."}, {"####", "...#", ".##.", "#...", "####"}, {"#...", "#...", "####", "#..#", "#..#"},
        {"####", "#..#", "#..#", "#...", "#..."}, {"..#.", ".#.#", "#...", ".#.#", "..#."}};
    private static final int COEUR = 0, CROIX = 1, FLOCON = 2, RAGE = 3, ETOILE = 4, RUNE = 5;

    // palettes (du début à la fin de la vie du grain)
    private static final int[] CHAUD = {0xFFFFFF, 0xFFF1A8, 0xFFB02E, 0xC4501A};
    private static final int[] MAGIQUE = {0xFFFFFF, 0xC8F0FF, 0x6CC8FF, 0x2A6FD0};
    private static final int[] IMPACT = {0xFFFFFF, 0xFFE08A, 0xFF9A3C};
    private static final int[] ARGENT = {0xFFFFFF, 0xD8E4F0, 0x8FA2B6};
    private static final int[] ARGENT_DOS = {0x9FB3C8, 0x5A6A7C};
    private static final int[] BLESSURE = {0xD0202A, 0x8A0F18, 0x4A080C};
    private static final int[] SANG = {0xFF2A2A, 0xB3121C, 0x7A0A12};
    private static final int[] POUSSIERE = {0xD8D2C6, 0xB5AFA4, 0x8E8A82};
    private static final int[] FUMEE = {0x55524E, 0x3E3C39, 0x2A2927};
    private static final int[] LUEUR = {0xFFFFFF, 0xFFF4C2, 0xFFD56A};
    private static final int[] BRAISE = {0xFFF3B0, 0xFFB32E, 0xF05A1A, 0x9A2A12, 0x4A3A34};
    private static final int[] AME = {0xE0FFFF, 0x5EE6F0, 0x2A8FB8, 0x1A3E66};
    private static final int[] ARCANE = {0xB38CFF, 0xD9C2FF, 0xFFFFFF};
    private static final int[] SORCIERE = {0x9B5BFF, 0x6A2FD0, 0x3A1A80};
    private static final int[] GIVRE = {0xFFFFFF, 0xBFE8FF, 0x7CC4F0};
    private static final int[] FOUDRE = {0xFFFFFF, 0x9CF2FF};
    private static final int[] PETALES = {0xFFB7D0, 0xFF8FB6, 0xE06A96};
    private static final int[] EAU = {0xD8F4FF, 0x5CB8FF, 0x2A6FD0};
    private static final int[] DEFLAGRATION = {0xFFFFFF, 0xFFE08A, 0xFF8A2A, 0xB8321A, 0x4A2A22};
    private static final int[] OR = {0xFFFFFF, 0xFFE36A, 0xFFB52A};
    private static final int[] SOIN_COEUR = {0xFF6B8A, 0xFF3D6A, 0xC22A50};
    private static final int[] SOIN_CROIX = {0x7DFF8A, 0x3CC85A};
    private static final int[] ROUGE = {0xFF3030};

    /** Un grain : un pixel (ou un motif) qui vit quelques dixièmes de seconde. */
    static final class Grain {
        double x, y, z, vx, vy, vz;
        float g, fr;                 // gravité (blocs/s², négative vers le bas) ; freinage (par seconde)
        float vie, age, deb;         // durée de vie, âge, attente avant d'apparaître (s)
        float t0 = 2, t1 = 2;        // taille au début et à la fin, en pixels de 1/16
        float pal = 0.3f;            // part de la fin de vie où le grain s'efface
        float rebond = -1;           // < 0 : traverse le sol ; sinon rebondit (part de la vitesse gardée)
        float balance = Float.NaN;   // phase d'un balancement de côté (pétales, cœurs, flocons)
        float tour;                  // vitesse de rotation (fumée)
        float echelle = 1;           // taille d'une case des motifs, en pixels
        int[] cols;
        int motif = -1;
        int zig;                     // graine d'un arc électrique (0 : aucun)
        boolean lum, plat, scint, flaque, pose, bat;
    }

    private final List<Grain> grains = new ArrayList<>();
    private final Random alea = new Random();
    private final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
    /** Dernières veines de rage montrées (x, y, z, instant) : pas deux au même endroit en même temps. */
    private final List<double[]> rages = new ArrayList<>();
    private long dernierNs;
    /** Remplacement des particules en marche (/voracemod particules). */
    boolean actif = true;
    long remplacees, grainsEnTout, quads;

    int vivants() {
        return grains.size();
    }

    void vider() {
        grains.clear();
        rages.clear();
        ultimes.clear();
    }

    // ================================================================== ce qui arrive du jeu

    /**
     * Une particule envoyée par le serveur (même sens que dans le jeu : {@code nombre} = 0, une seule particule lancée à la
     * vitesse (dx, dy, dz) × vitesse ; sinon {@code nombre} particules dispersées de (dx, dy, dz) autour du point).
     *
     * @return vrai si le catalogue la remplace (le jeu ne la dessine pas)
     */
    boolean duServeur(ClientLevel monde, ParticleOptions o, double x, double y, double z, double dx, double dy, double dz, double vitesse, int nombre) {
        if (!actif || monde == null) return false;
        ParticleType<?> t = o.getType();
        int n = Math.min(nombre <= 0 ? 1 : nombre, 400);
        boolean seule = nombre <= 0;
        // la vitesse d'une particule seule (comme le jeu) ; sinon une vitesse au hasard d'ampleur « vitesse »
        double[] p = new double[6];
        if (t == ParticleTypes.EXPLOSION_EMITTER) {
            deflagration(monde, x, y, z);
        } else if (t == ParticleTypes.EXPLOSION) {
            for (int i = 0; i < Math.min(n, 6); i++) {
                placer(p, x, y, z, dx, dy, dz, vitesse, seule);
                impact(p[0], p[1], p[2], i == 0);
            }
        } else if (t == ParticleTypes.FLASH) {
            flash(x, y, z, 10, 20, 0.1f, IMPACT);
        } else if (t == ParticleTypes.SWEEP_ATTACK) {
            for (int i = 0; i < Math.min(n, 12); i++) {
                placer(p, x, y, z, dx, dy, dz, vitesse, seule);
                balayage(monde, p[0], p[1], p[2]);
            }
        } else {
            boolean connu = true;
            for (int i = 0; i < n && connu; i++) {
                placer(p, x, y, z, dx, dy, dz, vitesse, seule);
                connu = un(monde, o, t, p, seule, i, n);
            }
            if (!connu) return false;
        }
        remplacees++;
        return true;
    }

    /** Un émetteur du jeu posé sur une entité : coup critique (le jeu en sème autour d'elle pendant 3 tics), totem. */
    boolean surEntite(Entity e, ParticleOptions o) {
        if (!actif || e == null) return false;
        ParticleType<?> t = o.getType();
        AABB b = e.getBoundingBox();
        Vec3 c = b.getCenter();
        if (t == ParticleTypes.CRIT || t == ParticleTypes.ENCHANTED_HIT) {
            etincelle(c.x, c.y + b.getYsize() * 0.1, c.z, t == ParticleTypes.CRIT ? CHAUD : MAGIQUE, 14);
        } else if (t == ParticleTypes.TOTEM_OF_UNDYING) {
            benediction(c.x, b.minY, c.z, 40);
        } else {
            return false;
        }
        remplacees++;
        return true;
    }

    /** La bouffée de fumée du jeu quand un mob meurt. */
    boolean mort(Entity e) {
        if (!actif || e == null) return false;
        AABB b = e.getBoundingBox();
        for (int i = 0; i < 10; i++) {
            Grain g = grain(b.minX + alea.nextDouble() * b.getXsize(), b.minY + alea.nextDouble() * b.getYsize(), b.minZ + alea.nextDouble() * b.getZsize());
            if (g == null) break;
            g.vx = e(-0.6, 0.6); g.vy = e(0.2, 0.8); g.vz = e(-0.6, 0.6); g.fr = 3;
            g.vie = (float) e(0.6, 0.9); g.t0 = 2; g.t1 = 6; g.cols = POUSSIERE; g.pal = 0.7f;
        }
        return true;
    }

    /** Place la particule i comme le jeu : p = position (0-2) et vitesse en blocs/s (3-5). */
    private void placer(double[] p, double x, double y, double z, double dx, double dy, double dz, double vitesse, boolean seule) {
        if (seule) {
            p[0] = x; p[1] = y; p[2] = z;
            // le jeu : vitesse en blocs par tic
            p[3] = dx * vitesse * 20; p[4] = dy * vitesse * 20; p[5] = dz * vitesse * 20;
        } else {
            p[0] = x + alea.nextGaussian() * dx;
            p[1] = y + alea.nextGaussian() * dy;
            p[2] = z + alea.nextGaussian() * dz;
            p[3] = alea.nextGaussian() * vitesse * 20;
            p[4] = alea.nextGaussian() * vitesse * 20;
            p[5] = alea.nextGaussian() * vitesse * 20;
        }
    }

    /** Une particule ordinaire du serveur, remplacée grain par grain. Faux si sa sorte n'est pas au catalogue. */
    private boolean un(ClientLevel monde, ParticleOptions o, ParticleType<?> t, double[] p, boolean seule, int i, int n) {
        double x = p[0], y = p[1], z = p[2];
        if (t == ParticleTypes.CRIT || t == ParticleTypes.ENCHANTED_HIT) {
            int[] pal = t == ParticleTypes.CRIT ? CHAUD : MAGIQUE;
            for (int k = 0; k < 2; k++) {
                Grain g = grain(x, y, z);
                if (g == null) return true;
                double[] d = sphere(e(2, 5));
                g.vx = d[0]; g.vy = d[1] + 1; g.vz = d[2]; g.g = -14; g.fr = 3;
                g.vie = (float) e(0.25, 0.5); g.t0 = (float) e(1, 2); g.t1 = 1; g.cols = pal; g.lum = true;
            }
        } else if (t == ParticleTypes.DAMAGE_INDICATOR) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = e(-1.5, 1.5); g.vy = e(0.5, 3); g.vz = e(-1.5, 1.5); g.g = -12;
            g.vie = (float) e(0.4, 0.65); g.t0 = 2; g.t1 = 1; g.cols = BLESSURE; g.rebond = 0.2f;
        } else if (t == ParticleTypes.CLOUD || t == ParticleTypes.POOF) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = seule ? p[3] : e(-0.6, 0.6); g.vy = (seule ? p[4] : 0) + e(0.2, 0.6); g.vz = seule ? p[5] : e(-0.6, 0.6); g.fr = 3;
            g.vie = (float) e(0.6, 0.9); g.t0 = 2; g.t1 = 6; g.cols = POUSSIERE; g.pal = 0.7f;
        } else if (t == ParticleTypes.SMOKE || t == ParticleTypes.LARGE_SMOKE) {
            boolean grosse = t == ParticleTypes.LARGE_SMOKE;
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = e(-0.3, 0.3); g.vy = e(0.8, 1.4); g.vz = e(-0.3, 0.3); g.fr = 1;
            g.vie = (float) e(0.9, 1.3); g.t0 = grosse ? 4 : 3; g.t1 = grosse ? 9 : 7; g.cols = FUMEE; g.pal = 0.8f; g.tour = (float) e(-3, 3);
        } else if (t == ParticleTypes.END_ROD) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = p[3] * 0.5 + e(-0.15, 0.15); g.vy = p[4] * 0.5 + e(0.3, 0.8); g.vz = p[5] * 0.5 + e(-0.15, 0.15); g.fr = 1.5f;
            g.vie = (float) e(0.8, 1.4); g.t0 = 1.5f; g.t1 = 1; g.cols = LUEUR; g.lum = true; g.scint = true;
        } else if (t == ParticleTypes.ANGRY_VILLAGER) {
            rage(x, y, z);
        } else if (t == ParticleTypes.HEART || t == ParticleTypes.HAPPY_VILLAGER) {
            boolean coeur = t == ParticleTypes.HEART;
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vy = 0.7; g.vie = 1.1f; g.t0 = g.t1 = 1; g.motif = coeur ? COEUR : CROIX; g.cols = coeur ? SOIN_COEUR : SOIN_CROIX;
            g.lum = true; g.balance = (float) e(0, 6); g.deb = coeur ? i * 0.08f : 0; g.echelle = 1.2f;
        } else if (t == ParticleTypes.FLAME || t == ParticleTypes.LAVA || t == ParticleTypes.SOUL || t == ParticleTypes.SOUL_FIRE_FLAME) {
            boolean ame = t == ParticleTypes.SOUL || t == ParticleTypes.SOUL_FIRE_FLAME;
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = e(-0.2, 0.2); g.vy = e(0.8, 1.6); g.vz = e(-0.2, 0.2);
            g.vie = (float) e(0.5, 0.8); g.t0 = 2; g.t1 = 1; g.cols = ame ? AME : BRAISE; g.lum = true;
            if (ame) g.balance = (float) e(0, 6);
            if (t == ParticleTypes.LAVA) { g.vy = e(2, 4); g.g = -9; g.vx = e(-1, 1); g.vz = e(-1, 1); }
        } else if (t == ParticleTypes.ENCHANT || t == ParticleTypes.WITCH || t == ParticleTypes.PORTAL || t == ParticleTypes.REVERSE_PORTAL) {
            // une rune qui part d'un peu plus loin et converge vers le point
            double[] d = sphere(e(1, 1.5));
            Grain g = grain(x + d[0], y + d[1] * 0.8, z + d[2]);
            if (g == null) return true;
            g.vx = -d[0] * 1.6; g.vy = -d[1] * 1.3; g.vz = -d[2] * 1.6; g.fr = 1.2f;
            g.vie = 0.7f; g.t0 = g.t1 = 1; g.motif = RUNE + alea.nextInt(8); g.cols = t == ParticleTypes.ENCHANT ? ARCANE : SORCIERE; g.lum = true;
            g.deb = (float) e(0, 0.2);
        } else if (t == ParticleTypes.SNOWFLAKE) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vy = -0.6; g.vie = 1.4f; g.t0 = g.t1 = 1; g.motif = FLOCON; g.cols = GIVRE; g.lum = true; g.balance = (float) e(0, 6);
        } else if (t == ParticleTypes.ELECTRIC_SPARK) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vie = 0.16f; g.t0 = g.t1 = 1; g.cols = FOUDRE; g.lum = true; g.zig = 1 + alea.nextInt(1 << 20); g.deb = (float) e(0, 0.1);
        } else if (t == ParticleTypes.CHERRY_LEAVES) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = 0.3; g.vy = -0.45; g.vie = 1.6f; g.t0 = g.t1 = 2; g.cols = PETALES; g.balance = (float) e(0, 6);
        } else if (t == ParticleTypes.SPLASH) {
            for (int k = 0; k < 2; k++) {
                Grain g = grain(x, y, z);
                if (g == null) return true;
                g.vx = e(-1.5, 1.5); g.vy = e(3, 5); g.vz = e(-1.5, 1.5); g.g = -16;
                g.vie = 0.8f; g.t0 = 2; g.t1 = 1; g.cols = EAU; g.lum = true;
            }
        } else if (t == ParticleTypes.TOTEM_OF_UNDYING || t == ParticleTypes.WAX_OFF || t == ParticleTypes.WAX_ON || t == ParticleTypes.FIREWORK) {
            Grain g = grain(x, y, z);
            if (g == null) return true;
            g.vx = e(-1.2, 1.2); g.vy = e(2, 4.5); g.vz = e(-1.2, 1.2); g.g = -9; g.fr = 1.5f;
            g.vie = (float) e(0.8, 1.2); g.t0 = (float) e(1, 2); g.t1 = 1; g.cols = OR; g.lum = true; g.scint = true;
            if (i == 0) etoile(x, y + 0.5, z);
        } else if (t == ParticleTypes.DUST || t == ParticleTypes.DUST_COLOR_TRANSITION) {
            int coul;
            float taille;
            if (o instanceof DustParticleOptions d) {
                coul = rgb(d.getColor());
                taille = d.getScale();
            } else if (o instanceof DustColorTransitionOptions d) {
                coul = rgb(d.getFromColor());
                taille = d.getScale();
            } else {
                coul = 0xFFFFFF;
                taille = 1;
            }
            poudre(x, y, z, coul, taille);
        } else if (t == ParticleTypes.BLOCK && o instanceof BlockParticleOption b) {
            eclatDeBloc(monde, b.getState(), x, y, z);
        } else {
            return false;
        }
        return true;
    }

    // ================================================================== le catalogue

    /** Étincelle : gerbe de pixels chauds qui part et retombe, avec un éclair bref au centre. */
    void etincelle(double x, double y, double z, int[] pal, int n) {
        flash(x, y, z, 6, 2, 0.09f, new int[]{0xFFFFFF});
        for (int i = 0; i < n; i++) {
            Grain g = grain(x, y, z);
            if (g == null) return;
            double[] d = sphere(e(3, 7));
            g.vx = d[0]; g.vy = d[1] * 0.8 + 1.5; g.vz = d[2]; g.g = -14; g.fr = 3;
            g.vie = (float) e(0.25, 0.5); g.t0 = (float) e(1, 2); g.t1 = 1; g.cols = pal; g.lum = true;
        }
    }

    /** Un éclair carré bref, qui grossit (ou rétrécit) de t0 à t1 pixels. */
    private void flash(double x, double y, double z, float t0, float t1, float vie, int[] pal) {
        Grain g = grain(x, y, z);
        if (g == null) return;
        g.vie = vie; g.t0 = t0; g.t1 = t1; g.cols = pal; g.lum = true; g.pal = 0.5f;
    }

    /** Impact : flash carré, anneau de pixels qui s'ouvre, poussière. */
    void impact(double x, double y, double z, boolean poussiere) {
        flash(x, y, z, 4, 14, 0.12f, new int[]{0xFFFFFF, 0xFFF1A8});
        for (int i = 0; i < 20; i++) {
            Grain g = grain(x, y, z);
            if (g == null) return;
            double[] d = sphere(5);
            g.vx = d[0]; g.vy = d[1]; g.vz = d[2]; g.fr = 7;
            g.vie = 0.32f; g.t0 = 2; g.t1 = 1; g.cols = IMPACT; g.lum = true;
        }
        if (!poussiere) return;
        for (int i = 0; i < 6; i++) {
            Grain g = grain(x + e(-0.3, 0.3), y + e(-0.3, 0.3), z + e(-0.3, 0.3));
            if (g == null) return;
            g.vx = e(-0.6, 0.6); g.vy = e(0.2, 0.8); g.vz = e(-0.6, 0.6); g.fr = 2;
            g.vie = (float) e(0.5, 0.8); g.t0 = 2; g.t1 = 5; g.cols = POUSSIERE; g.deb = 0.08f; g.pal = 0.6f;
        }
    }

    /**
     * Balayage : un croissant de pixels argent qui se dessine de droite à gauche devant le joueur le plus proche (le jeu
     * pose son balayage devant celui qui frappe).
     */
    void balayage(ClientLevel monde, double x, double y, double z) {
        Player j = monde.getNearestPlayer(x, y, z, 4, false);
        double fx, fz;
        if (j != null && (Math.abs(x - j.getX()) + Math.abs(z - j.getZ())) > 0.05) {
            fx = x - j.getX();
            fz = z - j.getZ();
        } else {
            double a = alea.nextDouble() * Math.PI * 2;
            fx = Math.cos(a);
            fz = Math.sin(a);
        }
        double l = Math.sqrt(fx * fx + fz * fz);
        fx /= l;
        fz /= l;
        double px = -fz, pz = fx;   // de côté
        int n = 14;
        for (int i = 0; i < n; i++) {
            double s = 1 - 2.0 * i / (n - 1);   // de 1 (droite) à -1 (gauche)
            double cx = x + px * s * 0.95 - fx * s * s * 0.45, cy = y + s * 0.12, cz = z + pz * s * 0.95 - fz * s * s * 0.45;
            for (int k = 0; k < 2; k++) {
                double r = k == 0 ? 0 : -0.1;
                Grain g = grain(cx + fx * r, cy, cz + fz * r);
                if (g == null) return;
                g.vx = -px * 0.6; g.vz = -pz * 0.6;
                g.vie = 0.22f; g.deb = i / (float) (n - 1) * 0.12f; g.t0 = k == 0 ? 2 : 1; g.t1 = 1;
                g.cols = k == 0 ? ARGENT : ARGENT_DOS; g.lum = k == 0;
            }
        }
    }

    /** Sang : gouttes qui tombent et font une petite flaque au sol. */
    void sang(double x, double y, double z, int n) {
        for (int i = 0; i < n; i++) {
            Grain g = grain(x + e(-0.15, 0.15), y + e(-0.2, 0.2), z + e(-0.15, 0.15));
            if (g == null) return;
            g.vx = e(-0.8, 0.8); g.vy = e(0, 1.8); g.vz = e(-0.8, 0.8); g.g = -16;
            g.vie = 1; g.t0 = g.t1 = 2; g.cols = SANG; g.rebond = 0; g.flaque = true; g.deb = (float) e(0, 0.25);
        }
    }

    /** Onde : cubes qui courent en cercle au sol autour du point et s'éteignent. */
    void onde(double x, double y, double z, double rayon, int[] pal) {
        int n = (int) Math.max(16, Math.min(64, rayon * 14));
        double v = rayon * 5 / (1 - Math.exp(-5 * 0.55));   // freinage 5 : arrive au rayon en fin de vie
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            Grain g = grain(x, y + 0.06, z);
            if (g == null) return;
            g.vx = Math.cos(a) * v; g.vz = Math.sin(a) * v; g.fr = 5;
            g.vie = 0.55f; g.t0 = 2; g.t1 = 1; g.cols = pal; g.lum = true; g.plat = true;
        }
    }

    /** Déflagration : boule de pixels blancs-orange, anneau au sol, fumée qui reste. */
    void deflagration(ClientLevel monde, double x, double y, double z) {
        flash(x, y + 0.9, z, 8, 28, 0.14f, new int[]{0xFFFFFF, 0xFFE7A0});
        for (int i = 0; i < 40; i++) {
            Grain g = grain(x, y + 0.9, z);
            if (g == null) return;
            double[] d = sphere(e(2, 6));
            g.vx = d[0]; g.vy = d[1] * 0.8 + 1; g.vz = d[2]; g.g = -6; g.fr = 3;
            g.vie = (float) e(0.35, 0.7); g.t0 = (float) e(2, 4); g.t1 = 1; g.cols = DEFLAGRATION; g.lum = true;
        }
        onde(x, sol(monde, x, y, z), z, 3, new int[]{0xFFD08A, 0xFF7A2A});
        for (int i = 0; i < 12; i++) {
            Grain g = grain(x + e(-0.7, 0.7), y + e(0.4, 1.4), z + e(-0.7, 0.7));
            if (g == null) return;
            g.vx = e(-0.5, 0.5); g.vy = e(0.4, 0.9); g.vz = e(-0.5, 0.5); g.fr = 1;
            g.vie = (float) e(1, 1.5); g.t0 = 4; g.t1 = 9; g.cols = FUMEE; g.pal = 0.8f; g.deb = (float) e(0.1, 0.25); g.tour = (float) e(-2, 2);
        }
    }

    /** Rage : une veine rouge qui bat deux fois (jamais deux au même endroit en même temps). */
    void rage(double x, double y, double z) {
        long ici = System.nanoTime();
        rages.removeIf(r -> ici - (long) r[3] > 400_000_000L);
        for (double[] r : rages) {
            double dx = r[0] - x, dy = r[1] - y, dz = r[2] - z;
            if (dx * dx + dy * dy + dz * dz < 1.5 * 1.5) return;
        }
        rages.add(new double[]{x, y, z, ici});
        Grain g = grain(x, y, z);
        if (g == null) return;
        g.vie = 0.9f; g.t0 = g.t1 = 1; g.motif = RAGE; g.cols = ROUGE; g.lum = true; g.bat = true; g.echelle = 1.6f;
    }

    /** Étoile dorée qui scintille (bénédiction). */
    private void etoile(double x, double y, double z) {
        Grain g = grain(x + e(-0.4, 0.4), y + e(0, 0.6), z + e(-0.4, 0.4));
        if (g == null) return;
        g.vie = 0.5f; g.t0 = g.t1 = 1; g.motif = ETOILE; g.cols = new int[]{0xFFFFFF, 0xFFE36A}; g.lum = true; g.deb = (float) e(0.1, 0.4);
    }

    /** Bénédiction : gerbe dorée qui jaillit autour du corps et retombe en scintillant. */
    void benediction(double x, double y, double z, int n) {
        for (int i = 0; i < n; i++) {
            Grain g = grain(x + e(-0.3, 0.3), y + 0.4, z + e(-0.3, 0.3));
            if (g == null) return;
            g.vx = e(-1.5, 1.5); g.vy = e(4, 6.5); g.vz = e(-1.5, 1.5); g.g = -9; g.fr = 1.5f;
            g.vie = (float) e(0.8, 1.2); g.t0 = (float) e(1, 2); g.t1 = 1; g.cols = OR; g.lum = true; g.scint = true; g.deb = (float) e(0, 0.15);
        }
        for (int i = 0; i < 4; i++) etoile(x, y + 1.4, z);
    }

    /** Poudre colorée : un carré de la couleur demandée (rouge franc : une goutte de sang). */
    void poudre(double x, double y, double z, int coul, float taille) {
        int r = (coul >> 16) & 0xFF, v = (coul >> 8) & 0xFF, b = coul & 0xFF;
        Grain g = grain(x, y, z);
        if (g == null) return;
        if (r > 110 && v < 60 && b < 60) {
            // du sang : il tombe et fait une flaque
            g.vx = e(-0.3, 0.3); g.vy = e(-0.2, 0.6); g.vz = e(-0.3, 0.3); g.g = -12;
            g.vie = 1; g.t0 = g.t1 = Math.max(1, Math.round(taille * 1.5f)); g.cols = new int[]{coul, mel(coul, 0x200000, 0.4f)};
            g.rebond = 0; g.flaque = true;
            return;
        }
        g.vx = e(-0.2, 0.2); g.vy = e(-0.1, 0.3); g.vz = e(-0.2, 0.2);
        g.vie = (float) e(0.7, 1.1); g.t0 = Math.max(1, Math.round(taille * 2)); g.t1 = 1; g.cols = new int[]{coul}; g.pal = 0.4f;
    }

    /** Éclat de sol : un cube à la couleur du bloc touché, qui saute et rebondit. */
    void eclatDeBloc(ClientLevel monde, BlockState etat, double x, double y, double z) {
        mp.set(x, y, z);
        int coul;
        try {
            coul = etat.getMapColor(monde, mp).col;
        } catch (RuntimeException ex) {
            coul = 0x808080;
        }
        if (coul == 0) coul = 0x808080;
        Grain g = grain(x, y, z);
        if (g == null) return;
        g.vx = e(-1.5, 1.5); g.vy = e(2, 5); g.vz = e(-1.5, 1.5); g.g = -18;
        g.vie = (float) e(0.7, 1.1); g.t0 = (float) e(2, 3.5); g.t1 = 2;
        g.cols = new int[]{mel(coul, alea.nextBoolean() ? 0xFFFFFF : 0x000000, (float) e(0, 0.2))}; g.rebond = 0.35f; g.pal = 0.2f;
    }


    // ================================================================== les grands effets (ultimes)

    /** Un grand effet en cours (ultime) : son message, son point (qui suit l'entité), son âge. */
    static final class Ultime {
        final Protocole.Effet e;
        double x, y, z;
        float age, emis;
        final long graine;
        int etape;
        /** Couleur du sol sous l'effet (éclats du Colosse). */
        int sol = 0x808080;
        /** Fissures du Colosse : pour chacune, les points (x, z) relatifs au centre. */
        double[][][] fissures;

        Ultime(Protocole.Effet e, long graine) {
            this.e = e;
            this.graine = graine;
            x = e.x();
            y = e.y();
            z = e.z();
        }

        float duree() {
            return Math.max(0.05f, e.duree());
        }

        float rayon() {
            return Math.max(0.5f, e.rayon());
        }
    }

    private final List<Ultime> ultimes = new ArrayList<>();
    long ultimesEnTout;

    /** Un grand effet arrive du serveur. */
    void recevoir(Protocole.Effet e, ClientLevel monde) {
        if (!actif || ultimes.size() >= 32) return;
        Ultime u = new Ultime(e, alea.nextLong());
        if (monde != null) {
            if (e.entite() < 0) u.y = sol(monde, u.x, u.y + 0.6, u.z);
            mp.set(u.x, u.y - 0.5, u.z);
            try {
                int c = monde.getBlockState(mp).getMapColor(monde, mp).col;
                if (c != 0) u.sol = c;
            } catch (RuntimeException ex) {
                // couleur par défaut
            }
        }
        ultimes.add(u);
        ultimesEnTout++;
    }

    /** Fait vivre un grand effet pendant dt : il suit son entité et sème ses grains. Faux quand il est fini. */
    private boolean pas(Ultime u, ClientLevel monde, float dt) {
        if (u.e.entite() >= 0 && monde != null) {
            Entity en = monde.getEntity(u.e.entite());
            if (en != null) {
                u.x = en.getX();
                u.y = en.getY();
                u.z = en.getZ();
            }
        }
        float avant = u.age;
        u.age += dt;
        return switch (u.e.nom()) {
            case "aube" -> aube(u, avant, dt);
            case "colosse" -> colosse(u, monde, avant, dt);
            case "tempete" -> tempete(u, avant, dt);
            case "avatar" -> avatar(u, avant, dt);
            default -> false;
        };
    }

    /** Vrai une seule fois, quand l'âge passe l'instant t. */
    private static boolean passe(Ultime u, float avant, float t) {
        return avant < t && u.age >= t;
    }

    /** Combien de grains semer à cette image pour en avoir {@code parSeconde}. */
    private static int debit(Ultime u, float dt, float parSeconde) {
        u.emis += dt * parSeconde;
        int n = (int) u.emis;
        u.emis -= n;
        return n;
    }

    // ---- Pilier de l'Aube : cercle de runes dorées pendant l'incantation, puis une colonne de lumière qui s'abat

    private static final int[] AUBE = {0xFFFFFF, 0xFFF1B0, 0xFFD24A};

    private boolean aube(Ultime u, float avant, float dt) {
        float d = u.duree(), r = u.rayon();
        if (u.age < d) {
            for (int i = debit(u, dt, 45); i > 0; i--) {
                double a = alea.nextDouble() * Math.PI * 2;
                Grain g = grain(u.x + Math.cos(a) * r, u.y + 0.05, u.z + Math.sin(a) * r);
                if (g == null) break;
                g.vy = e(0.6, 1.4); g.vie = (float) e(0.6, 1); g.t0 = 1.5f; g.t1 = 1; g.cols = LUEUR; g.lum = true; g.scint = true;
            }
        }
        if (passe(u, avant, d)) {
            flash(u.x, u.y + 1, u.z, 10, 40, 0.18f, new int[]{0xFFFFFF, 0xFFF1B0});
            onde(u.x, u.y, u.z, r * 1.2, AUBE);
            for (int i = 0; i < 70; i++) {
                double a = alea.nextDouble() * Math.PI * 2, rr = Math.sqrt(alea.nextDouble()) * r;
                Grain g = grain(u.x + Math.cos(a) * rr, u.y + e(0, 2), u.z + Math.sin(a) * rr);
                if (g == null) break;
                g.vy = e(2, 6); g.fr = 1.2f; g.vie = (float) e(0.9, 1.6); g.t0 = (float) e(1, 2.5); g.t1 = 1; g.cols = AUBE; g.lum = true; g.scint = true;
            }
            for (int i = 0; i < 24; i++) {
                Grain g = grain(u.x, u.y + 0.3, u.z);
                if (g == null) break;
                double[] s = sphere(e(4, 8));
                g.vx = s[0]; g.vy = Math.abs(s[1]) + 2; g.vz = s[2]; g.g = -10; g.fr = 1;
                g.vie = (float) e(0.6, 1); g.t0 = 2; g.t1 = 1; g.cols = OR; g.lum = true;
            }
        }
        if (u.age > d && u.age < d + 1.1f) {
            // grains qui montent le long de la colonne
            for (int i = debit(u, dt, 60); i > 0; i--) {
                double a = alea.nextDouble() * Math.PI * 2, rr = r * 0.3 * Math.sqrt(alea.nextDouble());
                Grain g = grain(u.x + Math.cos(a) * rr, u.y + e(0, 6), u.z + Math.sin(a) * rr);
                if (g == null) break;
                g.vy = e(4, 9); g.vie = (float) e(0.4, 0.8); g.t0 = 1.5f; g.t1 = 1; g.cols = AUBE; g.lum = true;
            }
        }
        return u.age < d + 1.5f;
    }

    // ---- Frappe du colosse : le sol se brise (fissures qui rougeoient), ondes, éclats du sol, poussière

    private static final int[] COLOSSE_ONDE = {0xFFFFFF, 0xFFE6B0, 0xC9A06A};
    private static final int[] BRUN = {0xB59A78, 0x8D7658, 0x5E4E3A};

    private boolean colosse(Ultime u, ClientLevel monde, float avant, float dt) {
        float r = u.rayon();
        if (u.fissures == null) {
            Random h = new Random(u.graine);
            int n = 9 + h.nextInt(4);
            u.fissures = new double[n][][];
            for (int k = 0; k < n; k++) {
                double a = (k + h.nextDouble() * 0.6) * Math.PI * 2 / n, l = r * (0.65 + h.nextDouble() * 0.4);
                int pas = (int) Math.max(6, l * 6);
                double[][] pts = new double[pas + 1][2];
                double x = 0, z = 0;
                for (int i = 0; i <= pas; i++) {
                    pts[i][0] = x;
                    pts[i][1] = z;
                    double b = a + (h.nextDouble() - 0.5) * 1.1;
                    x += Math.cos(b) * l / pas;
                    z += Math.sin(b) * l / pas;
                }
                u.fissures[k] = pts;
            }
        }
        if (u.etape == 0) {
            u.etape = 1;
            flash(u.x, u.y + 0.4, u.z, 12, 44, 0.16f, new int[]{0xFFFFFF, 0xFFF1C0});
            onde(u.x, u.y, u.z, r, COLOSSE_ONDE);
            for (int i = 0; i < 60; i++) {
                double a = alea.nextDouble() * Math.PI * 2, rr = alea.nextDouble() * r * 0.7;
                Grain g = grain(u.x + Math.cos(a) * rr, u.y + 0.15, u.z + Math.sin(a) * rr);
                if (g == null) break;
                g.vx = Math.cos(a) * e(1, 4); g.vy = e(3, 8); g.vz = Math.sin(a) * e(1, 4); g.g = -20;
                g.vie = (float) e(0.9, 1.4); g.t0 = (float) e(2, 4.5); g.t1 = 2; g.rebond = 0.3f; g.pal = 0.2f;
                g.cols = new int[]{mel(u.sol, alea.nextBoolean() ? 0xFFFFFF : 0x000000, (float) e(0, 0.25))};
            }
            for (int i = 0; i < 36; i++) {
                double a = i * Math.PI * 2 / 36;
                Grain g = grain(u.x + Math.cos(a) * 0.6, u.y + 0.2, u.z + Math.sin(a) * 0.6);
                if (g == null) break;
                g.vx = Math.cos(a) * e(4, 7); g.vy = e(0.3, 1); g.vz = Math.sin(a) * e(4, 7); g.fr = 2.2f;
                g.vie = (float) e(0.9, 1.4); g.t0 = 3; g.t1 = 8; g.cols = POUSSIERE; g.pal = 0.7f;
            }
            for (int i = 0; i < 14; i++) {
                Grain g = grain(u.x + e(-0.5, 0.5), u.y + 0.3, u.z + e(-0.5, 0.5));
                if (g == null) break;
                g.vx = e(-0.4, 0.4); g.vy = e(1.5, 3.5); g.vz = e(-0.4, 0.4); g.fr = 1.5f;
                g.vie = (float) e(1, 1.6); g.t0 = 4; g.t1 = 10; g.cols = BRUN; g.pal = 0.8f; g.tour = (float) e(-2, 2);
            }
        }
        if (passe(u, avant, 0.12f)) onde(u.x, u.y, u.z, r * 0.6, BRUN);
        if (passe(u, avant, 0.25f)) onde(u.x, u.y, u.z, r * 1.15, new int[]{0xFFE6B0, 0xC9A06A});
        return u.age < Math.max(1.8f, u.duree());
    }

    // ---- Tempête de lames : trois croissants d'acier qui tournent autour de lui, un tourbillon de vent, la poussière

    private boolean tempete(Ultime u, float avant, float dt) {
        float r = u.rayon(), d = u.duree();
        if (u.age < d) {
            // le vent qui tourne et monte
            for (int i = debit(u, dt, 70); i > 0; i--) {
                double a = alea.nextDouble() * Math.PI * 2, rr = e(0.4, r * 0.9);
                Grain g = grain(u.x + Math.cos(a) * rr, u.y + e(0, 0.4), u.z + Math.sin(a) * rr);
                if (g == null) break;
                double v = e(5, 9);
                g.vx = -Math.sin(a) * v + Math.cos(a) * 0.8; g.vy = e(1.5, 3.5); g.vz = Math.cos(a) * v + Math.sin(a) * 0.8; g.fr = 2;
                g.vie = (float) e(0.35, 0.6); g.t0 = (float) e(1, 2); g.t1 = 1; g.pal = 0.5f;
                g.cols = alea.nextInt(3) == 0 ? ARGENT : new int[]{0xE6E2DA, 0xB8B3AA, 0x8E8A82};
                g.lum = g.cols == ARGENT;
            }
            // la traînée des croissants : des étincelles d'acier qui restent un instant derrière les lames
            double ang = u.age * Math.PI * 2 * 3;
            for (int k = 0; k < 3; k++) {
                double a = ang + k * Math.PI * 2 / 3;
                for (int j = 0; j < 2; j++) {
                    double b = a - j * 0.12;
                    Grain g = grain(u.x + Math.cos(b) * r * 0.75, u.y + 1 + Math.sin(b * 2 + k) * 0.15, u.z + Math.sin(b) * r * 0.75);
                    if (g == null) break;
                    g.vie = 0.18f; g.t0 = 2; g.t1 = 1; g.cols = ARGENT; g.lum = true;
                }
            }
            if (avant == 0 || (int) (avant / 0.12f) != (int) (u.age / 0.12f)) {
                for (int i = 0; i < 3; i++) {
                    double a = alea.nextDouble() * Math.PI * 2;
                    Grain g = grain(u.x + Math.cos(a) * 0.5, u.y + 0.05, u.z + Math.sin(a) * 0.5);
                    if (g == null) break;
                    g.vx = Math.cos(a) * e(1.5, 3); g.vy = e(0.2, 0.6); g.vz = Math.sin(a) * e(1.5, 3); g.fr = 3;
                    g.vie = (float) e(0.5, 0.8); g.t0 = 2; g.t1 = 5; g.cols = POUSSIERE; g.pal = 0.7f;
                }
            }
        }
        return u.age < d + 0.3f;
    }

    // ---- Avatar du sang : éclat rouge, cercle de sang sous ses pieds, puis une aura de braises rouges et noires

    private static final int[] SANG_VIF = {0xFF5050, 0xFF1E1E, 0xA00010, 0x3A0006};

    private boolean avatar(Ultime u, float avant, float dt) {
        float d = Math.max(1.2f, u.duree());
        if (u.etape == 0) {
            u.etape = 1;
            flash(u.x, u.y + 1.1, u.z, 10, 34, 0.16f, new int[]{0xFFFFFF, 0xFF6060});
            onde(u.x, u.y, u.z, 3.5, new int[]{0xFF6060, 0xFF1E1E, 0x8A0010});
            for (int i = 0; i < 40; i++) {
                Grain g = grain(u.x, u.y + 1.1, u.z);
                if (g == null) break;
                double[] s = sphere(e(3, 7));
                g.vx = s[0]; g.vy = s[1] * 0.7 + 1.5; g.vz = s[2]; g.g = -12; g.fr = 1.5f;
                g.vie = (float) e(0.5, 0.9); g.t0 = (float) e(2, 3); g.t1 = 1; g.cols = SANG_VIF; g.rebond = 0; g.flaque = true;
            }
            sang(u.x, u.y + 1.3, u.z, 10);
        }
        // l'aura : braises rouges et noires qui montent autour de lui, plus fortes au début
        float force = u.age < 1.2f ? 90 : 22;
        for (int i = debit(u, dt, force); i > 0; i--) {
            double a = alea.nextDouble() * Math.PI * 2, rr = e(0.25, 0.6);
            Grain g = grain(u.x + Math.cos(a) * rr, u.y + e(0, 1.9), u.z + Math.sin(a) * rr);
            if (g == null) break;
            g.vx = Math.cos(a) * 0.2; g.vy = e(0.8, 1.8); g.vz = Math.sin(a) * 0.2;
            g.vie = (float) e(0.4, 0.8); g.t0 = (float) e(1, 2); g.t1 = 1; g.cols = SANG_VIF; g.lum = alea.nextInt(4) != 0;
        }
        return u.age < d;
    }

    // ---- dessin des grands effets (ce qui n'est pas fait de grains : cercles, colonne, fissures)

    private void dessiner(Ultime u) {
        float t = u.age, d = u.duree(), r = u.rayon();
        switch (u.e.nom()) {
            case "aube" -> {
                // cercle de runes : il monte en 0,25 s, tourne, brille fort à l'impact puis s'efface en 1 s
                float a = t < d ? Math.min(1, t / 0.25f) : Math.max(0, 1 - (t - d) / 1.1f);
                if (t >= d && t < d + 0.15f) a = 1.6f;
                double y = u.y + 0.04;
                anneau(u.x, y, u.z, r, (int) (r * 22), 1.5, t * 0.4, 0xFFD24A, a);
                anneau(u.x, y, u.z, r - 0.18, (int) (r * 16), 1, -t * 0.4, 0xFFF1B0, a * 0.8f);
                runes(u.x, y, u.z, r * 0.78, 12, -t * 0.6, 0xFFE08A, a);
                cadre(u.x, y, u.z, r * 0.5, t * 0.9, 0xFFF1B0, a);
                cadre(u.x, y, u.z, r * 0.5, t * 0.9 + Math.PI / 4, 0xFFD24A, a * 0.8f);
                if (!voile) halo(u.x, y + 0.1, u.z, r * 0.6, 0xFFD24A, a * 0.3f);
                // l'Épée de l'Aube : une épée de lumière qui tombe du ciel et se plante au centre (0,3 s avant l'impact)
                if (t >= d - 0.3f && t < d + 1.6f) {
                    float chute = Math.max(0, (d - t) / 0.3f);
                    float ae = t < d + 1.2f ? 1 : Math.max(0, 1 - (t - d - 1.2f) / 0.4f);
                    epee(u.x, u.y - 0.35 + 12 * chute * chute, u.z, Math.max(1, r * 0.55), ae);
                }
                if (t >= d) {
                    // la colonne : elle tombe du ciel en 0,1 s, reste, puis s'amincit et s'éteint
                    float k = t - d;
                    double bas = u.y + Math.max(0, 16 * (1 - k / 0.1));
                    float fin = k < 0.8f ? 1 : Math.max(0, 1 - (k - 0.8f) / 0.5f);
                    double l = Math.min(1.4, r * 0.35) * (0.85 + 0.15 * Math.sin(k * 40)) * (0.4 + 0.6 * fin);
                    colonne(u.x, bas, u.y + 16, u.z, l * 2.2, 0xFFD24A, 0.22f * fin);
                    colonne(u.x, bas, u.y + 16, u.z, l, 0xFFF1B0, 0.6f * fin);
                    colonne(u.x, bas, u.y + 16, u.z, l * 0.35, 0xFFFFFF, 0.95f * fin);
                    // cadres de lumière qui montent le long de la colonne
                    for (int i = 0; i < 5; i++) {
                        double h = ((k * 6 + i * 2.4) % 12);
                        cadre(u.x, u.y + h, u.z, l * 1.3, k * 3 + i, 0xFFF1B0, fin * (float) (1 - h / 12));
                    }
                }
            }
            case "colosse" -> {
                // les fissures : sombres, avec un cœur qui rougeoit puis s'éteint ; tout s'efface à la fin
                float a = t < 1.2f ? 1 : Math.max(0, 1 - (t - 1.2f) / 0.6f);
                float braise = Math.max(0, 1 - t / 0.9f);
                float ouvre = Math.min(1, t / 0.12f);
                if (u.fissures == null) return;
                for (double[][] f : u.fissures) {
                    int n = (int) Math.ceil(f.length * ouvre);
                    for (int i = 0; i + 1 < n; i++) {
                        double[] p0 = f[i], p1 = f[i + 1];
                        float ep = (float) (1 - i / (double) f.length);
                        for (int s = 0; s < 3; s++) {
                            double q = s / 3.0, x = u.x + p0[0] + (p1[0] - p0[0]) * q, z = u.z + p0[1] + (p1[1] - p0[1]) * q;
                            if (voile) plat(x, u.y + 0.03, z, PX * (1 + ep * 1.5), 0x1A140E, a * 0.9f);
                            else if (braise > 0) plat(x, u.y + 0.035, z, PX * (0.5 + ep), mel(0xFF7A2A, 0xFFE6B0, braise), braise * ep);
                        }
                    }
                }
            }
            case "tempete" -> {
                // trois croissants d'acier qui tournent (3 tours par seconde), chacun penché à sa façon
                float a = Math.min(1, t / 0.15f) * (t < d ? 1 : Math.max(0, 1 - (t - d) / 0.3f));
                double ang = t * Math.PI * 2 * 3;
                for (int k = 0; k < 3; k++) {
                    double a0 = ang + k * Math.PI * 2 / 3;
                    for (int i = 0; i < 12; i++) {
                        double b = a0 - i * 0.07, h = u.y + 1 + Math.sin(b * 2 + k) * 0.15 + (k - 1) * 0.25;
                        double rr = r * 0.75 - Math.abs(i - 4) * 0.015;
                        float al = a * (1 - i / 12f);
                        face(u.x + Math.cos(b) * rr, h, u.z + Math.sin(b) * rr, PX * (i < 3 ? 1.2 : 0.8), 0, i < 2 ? 0xFFFFFF : 0xC8D6E4, voile ? al * 0.5f : al);
                    }
                }
                anneau(u.x, u.y + 0.04, u.z, r, (int) (r * 18), 1, -t * 2, 0xB8B3AA, a * 0.5f);
            }
            case "avatar" -> {
                // cercle de sang sous ses pieds : vif 1,2 s puis il reste à peine, en battant, jusqu'à la fin
                float a = t < 1.2f ? Math.min(1, t / 0.15f) : 0.25f + 0.15f * (float) Math.sin(t * 6);
                if (t > d - 0.5f) a *= Math.max(0, (d - t) / 0.5f);
                double y = u.y + 0.04;
                anneau(u.x, y, u.z, 1.6, 34, 1.5, t * 1.5, 0xFF1E1E, a);
                runes(u.x, y, u.z, 1.25, 8, -t * 2, 0xFF5050, a);
                cadre(u.x, y, u.z, 0.75, t * 3, 0xA00010, a);
                if (!voile) halo(u.x, y + 0.1, u.z, 1.4, 0xFF1E1E, a * 0.3f);
            }
            default -> { }
        }
    }

    /** n pixels à plat sur un cercle (taille en pixels de 1/16), tourné de rot. */
    private void anneau(double x, double y, double z, double r, int n, double taille, double rot, int coul, float a) {
        if (a <= 0.01f) return;
        n = Math.max(8, n);
        for (int i = 0; i < n; i++) {
            double b = rot + i * Math.PI * 2 / n;
            plat(x + Math.cos(b) * r, y, z + Math.sin(b) * r, PX * taille / 2, coul, voile ? Math.min(1, a) * 0.5f : Math.min(1, a));
        }
    }

    /** Un cadre carré à plat (demi-côté r), en pixels espacés de 2/16, tourné de rot. */
    private void cadre(double x, double y, double z, double r, double rot, int coul, float a) {
        if (a <= 0.01f || r <= 0) return;
        double cs = Math.cos(rot), sn = Math.sin(rot);
        int n = (int) Math.max(2, r * 8);
        for (int cote = 0; cote < 4; cote++) {
            for (int i = 0; i < n; i++) {
                double s = -r + 2 * r * i / n, px, pz;
                switch (cote) {
                    case 0 -> { px = s; pz = -r; }
                    case 1 -> { px = r; pz = s; }
                    case 2 -> { px = -s; pz = r; }
                    default -> { px = -r; pz = -s; }
                }
                plat(x + px * cs - pz * sn, y, z + px * sn + pz * cs, PX * 0.6, coul, voile ? Math.min(1, a) * 0.5f : Math.min(1, a));
            }
        }
    }

    /** n runes en pixels couchées au sol sur un cercle, lisibles de l'extérieur, tournées de rot. */
    private void runes(double x, double y, double z, double r, int n, double rot, int coul, float a) {
        if (a <= 0.01f) return;
        double cas = PX * 1.4;
        for (int k = 0; k < n; k++) {
            double b = rot + k * Math.PI * 2 / n;
            double cx0 = x + Math.cos(b) * r, cz0 = z + Math.sin(b) * r;
            double tx = -Math.sin(b), tz = Math.cos(b), rx = Math.cos(b), rz = Math.sin(b);   // tangente, rayon
            String[] m = MOTIFS[RUNE + (int) ((k * 7 + 3) % 8)];
            int h = m.length, w = m[0].length();
            for (int j = 0; j < h; j++) {
                for (int i = 0; i < w; i++) {
                    if (m[j].charAt(i) != '#') continue;
                    double u0 = (i - (w - 1) / 2.0) * cas, v0 = -(j - (h - 1) / 2.0) * cas;
                    plat(cx0 + tx * u0 + rx * v0, y, cz0 + tz * u0 + rz * v0, cas / 2, coul, voile ? Math.min(1, a) * 0.5f : Math.min(1, a));
                }
            }
        }
    }

    /** Une colonne verticale de lumière face à la caméra (de y0 à y1, large de l), lueur seulement. */
    private void colonne(double x, double y0, double y1, double z, double l, int coul, float a) {
        if (voile || a <= 0.01f || y1 <= y0) return;
        double dx = x - cx, dz = z - cz, n = Math.sqrt(dx * dx + dz * dz);
        double rx = n < 1e-4 ? 1 : -dz / n * l / 2, rz = n < 1e-4 ? 0 : dx / n * l / 2;
        // en tranches, transparente aux deux bouts
        int tranches = 8;
        for (int i = 0; i < tranches; i++) {
            double ya = y0 + (y1 - y0) * i / tranches, yb = y0 + (y1 - y0) * (i + 1) / tranches;
            float aa = a * bout(i / (float) tranches), ab = a * bout((i + 1) / (float) tranches);
            v(x - rx, ya, z - rz, coul, aa);
            v(x + rx, ya, z + rz, coul, aa);
            v(x + rx, yb, z + rz, coul, ab);
            v(x - rx, yb, z - rz, coul, ab);
            quads++;
        }
    }

    /** L'Épée de l'Aube : une épée de lumière pointe en bas (pointe en y), face à la caméra, longue de 4,6 × e blocs. */
    private void epee(double x, double y, double z, double e, float a) {
        if (a <= 0.01f) return;
        double lame = 3.2 * e;
        // la pointe en trois marches, puis la lame
        double[][] pieces = {
            {0, 0.2, 0.12}, {0.2, 0.4, 0.26}, {0.4, 0.6, 0.36}, {0.6, lame / e, 0.44},       // lame (bas, haut, largeur) en unités de e
            {lame / e, lame / e + 0.25, 1.5},                                                 // garde
            {lame / e + 0.25, lame / e + 1.1, 0.18},                                          // poignée
            {lame / e + 1.1, lame / e + 1.4, 0.36}};                                          // pommeau
        for (int i = 0; i < pieces.length; i++) {
            double y0 = y + pieces[i][0] * e, y1 = y + pieces[i][1] * e, w = pieces[i][2] * e;
            int bord = i < 4 ? 0xFFD24A : 0xE0A030, coeur = i < 4 ? 0xFFFFFF : 0xFFE6A0;
            rect(x, y0, y1, z, w, bord, voile ? a * 0.55f : a * 0.7f);
            rect(x, y0, y1, z, w * 0.45, coeur, voile ? a * 0.6f : a);
        }
        if (!voile) halo(x, y + lame * 0.5, z, 1.6 * e, 0xFFD24A, a * 0.35f);
    }

    /** Un rectangle vertical face à la caméra (de y0 à y1, large de w). */
    private void rect(double x, double y0, double y1, double z, double w, int coul, float a) {
        if (a <= 0.01f || y1 <= y0) return;
        double dx = x - cx, dz = z - cz, n = Math.sqrt(dx * dx + dz * dz);
        double rx = n < 1e-4 ? w / 2 : -dz / n * w / 2, rz = n < 1e-4 ? 0 : dx / n * w / 2;
        v(x - rx, y0, z - rz, coul, a);
        v(x + rx, y0, z + rz, coul, a);
        v(x + rx, y1, z + rz, coul, a);
        v(x - rx, y1, z - rz, coul, a);
        quads++;
    }

    private static float bout(float f) {
        return Math.min(1, Math.min(f * 8, (1 - f) * 2.5f));
    }

    // ================================================================== vie des grains

    private Grain grain(double x, double y, double z) {
        if (grains.size() >= MAX) return null;
        Grain g = new Grain();
        g.x = x;
        g.y = y;
        g.z = z;
        g.vie = 0.5f;
        g.cols = new int[]{0xFFFFFF};
        grains.add(g);
        grainsEnTout++;
        return g;
    }

    private void avancer(ClientLevel monde, float dt) {
        for (Iterator<Grain> it = grains.iterator(); it.hasNext(); ) {
            Grain g = it.next();
            if (g.deb > 0) {
                g.deb -= dt;
                if (g.deb > 0) continue;
            }
            g.age += dt;
            if (g.age >= g.vie) {
                it.remove();
                continue;
            }
            if (g.pose) continue;
            g.vy += g.g * dt;
            if (g.fr > 0) {
                double f = Math.exp(-g.fr * dt);
                g.vx *= f;
                g.vy *= f;
                g.vz *= f;
            }
            if (!Float.isNaN(g.balance)) {
                double b = Math.sin(g.age * 5 + g.balance) * 0.6 * dt;
                g.x += b;
                g.z += b * 0.5;
            }
            double ny = g.y + g.vy * dt;
            g.x += g.vx * dt;
            g.z += g.vz * dt;
            if (g.rebond >= 0 && g.vy < 0 && monde != null) {
                double s = solSous(monde, g.x, g.y, g.z);
                if (!Double.isNaN(s) && ny < s + 0.02) {
                    ny = s + 0.02;
                    if (g.flaque) {
                        // la goutte s'écrase : elle reste à plat et s'étale un peu
                        g.pose = true;
                        g.plat = true;
                        g.vx = g.vy = g.vz = 0;
                        g.t0 = g.t1;
                        g.t1 = g.t1 + 2;
                        g.age = 0;
                        g.vie = 0.9f;
                    } else {
                        g.vy = -g.vy * g.rebond;
                        g.vx *= 0.6;
                        g.vz *= 0.6;
                    }
                }
            }
            g.y = ny;
        }
    }

    /** Le dessus du sol sous ce point (dans le même bloc ou celui d'en dessous), ou NaN. */
    private double solSous(ClientLevel monde, double x, double y, double z) {
        for (int k = 0; k < 2; k++) {
            mp.set(Math.floor(x), Math.floor(y) - k, Math.floor(z));
            BlockState s = monde.getBlockState(mp);
            if (s.isAir()) continue;
            VoxelShape forme = s.getCollisionShape(monde, mp);
            if (forme.isEmpty()) continue;
            double haut = mp.getY() + forme.max(net.minecraft.core.Direction.Axis.Y);
            if (haut <= y + 0.05) return haut;
        }
        return Double.NaN;
    }

    /** Le dessus du sol sous un point (jusqu'à 4 blocs plus bas), ou y. */
    private double sol(ClientLevel monde, double x, double y, double z) {
        for (int k = 0; k < 4; k++) {
            double s = solSous(monde, x, y - k, z);
            if (!Double.isNaN(s)) return s;
        }
        return y;
    }

    // ================================================================== dessin

    private VertexConsumer c;
    private Matrix4f m;
    private double cx, cy, cz;
    private final Vector3f haut = new Vector3f(), gauche = new Vector3f();
    private boolean voile;

    void dessiner(WorldRenderContext contexte, ClientLevel monde, long ns) {
        float dt = dernierNs == 0 ? 0 : (float) Math.max(0, Math.min(0.05, (ns - dernierNs) / 1e9));
        dernierNs = ns;
        if (grains.isEmpty() && ultimes.isEmpty()) return;
        for (Iterator<Ultime> it = ultimes.iterator(); it.hasNext(); ) {
            Ultime u = it.next();
            if (!pas(u, monde, dt)) it.remove();
        }
        avancer(monde, dt);
        PoseStack pile = contexte.matrixStack();
        MultiBufferSource tampons = contexte.consumers();
        if (pile == null || tampons == null || (grains.isEmpty() && ultimes.isEmpty())) return;
        Camera camera = contexte.camera();
        Vec3 cam = camera.getPosition();
        cx = cam.x;
        cy = cam.y;
        cz = cam.z;
        haut.set(camera.getUpVector());
        gauche.set(camera.getLeftVector());
        m = pile.last().pose();
        for (int passe = 0; passe < 2; passe++) {
            voile = passe == 0;
            c = tampons.getBuffer(voile ? RenduVorace.VOILE : RenduVorace.LUEUR);
            for (Ultime u : ultimes) dessiner(u);
            for (Grain g : grains) {
                if (g.deb > 0) continue;
                if (!voile && !g.lum) continue;
                dessiner(g, monde);
            }
        }
    }

    private void dessiner(Grain g, ClientLevel monde) {
        float k = Math.min(1, g.age / g.vie);
        int ci = Math.min(g.cols.length - 1, (int) (k * g.cols.length));
        int coul = g.cols[ci];
        float a = k > 1 - g.pal ? (1 - k) / g.pal : 1;
        if (g.scint) a *= Math.sin(g.age * 28 + g.x * 40) > 0 ? 1 : 0.55f;
        if (a <= 0.01f) return;
        if (!g.lum && monde != null) {
            // ce qui ne brille pas prend la lumière du lieu (la fumée ne luit pas dans le noir)
            mp.set(g.x, g.y, g.z);
            int l = monde.getMaxLocalRawBrightness(mp);
            coul = mel(0, coul, 0.3f + 0.7f * l / 15f);
        }
        float al = voile && g.lum ? a * 0.5f : a;
        double s = (g.t0 + (g.t1 - g.t0) * k) * PX;
        if (g.motif >= 0) {
            float e = g.echelle;
            if (g.bat) e *= 1 + (float) Math.max(0, Math.sin(Math.min(1, g.age / 0.7) * Math.PI * 2)) * 0.4f;
            motif(MOTIFS[g.motif], g.x, g.y, g.z, e * PX, coul, al);
            if (!voile) halo(g.x, g.y, g.z, e * PX * 4, coul, a * 0.25f);
        } else if (g.zig != 0) {
            long graine = g.zig * 0x9E3779B97F4A7C15L + (long) (g.age / 0.04);
            double x = g.x, y = g.y, z = g.z;
            double ang = (graine & 0xFFFF) / 65536.0 * Math.PI * 2;
            for (int i = 0; i < 9; i++) {
                graine = graine * 6364136223846793005L + 1442695040888963407L;
                double an = ang + (((graine >>> 33) & 0xFF) / 255.0 - 0.5) * 1.6;
                x += (gauche.x * Math.cos(an) + haut.x * Math.sin(an)) * PX * 1.3;
                y += (gauche.y * Math.cos(an) + haut.y * Math.sin(an)) * PX * 1.3;
                z += (gauche.z * Math.cos(an) + haut.z * Math.sin(an)) * PX * 1.3;
                face(x, y, z, PX / 2, 0, coul, al);
            }
            if (!voile) halo(g.x, g.y, g.z, PX * 8, coul, a * 0.3f);
        } else if (g.plat) {
            plat(g.x, g.y, g.z, s / 2, coul, al);
            if (!voile && g.lum) halo(g.x, g.y + 0.02, g.z, s * 1.5, coul, a * 0.25f);
        } else {
            double rot = g.tour != 0 ? Math.round(g.age * g.tour * 4) / 4.0 : 0;
            face(g.x, g.y, g.z, s / 2, rot, coul, al);
            if (!voile && g.lum) halo(g.x, g.y, g.z, s * 1.5, coul, a * 0.25f);
        }
    }

    /** Un motif en pixels face à la caméra, centré sur le point ; case = taille d'une case (blocs). */
    private void motif(String[] lignes, double x, double y, double z, double cas, int coul, float a) {
        int h = lignes.length, w = lignes[0].length();
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                if (lignes[j].charAt(i) != '#') continue;
                double u = -(i - (w - 1) / 2.0) * cas, v = -(j - (h - 1) / 2.0) * cas;
                face(x + gauche.x * u + haut.x * v, y + gauche.y * u + haut.y * v, z + gauche.z * u + haut.z * v, cas / 2, 0, coul, a);
            }
        }
    }

    /** Un carré face à la caméra (demi-côté r), tourné de rot. */
    private void face(double x, double y, double z, double r, double rot, int coul, float a) {
        double cs = Math.cos(rot) * r, sn = Math.sin(rot) * r;
        double ux = gauche.x * cs + haut.x * sn, uy = gauche.y * cs + haut.y * sn, uz = gauche.z * cs + haut.z * sn;
        double wx = -gauche.x * sn + haut.x * cs, wy = -gauche.y * sn + haut.y * cs, wz = -gauche.z * sn + haut.z * cs;
        v(x - ux - wx, y - uy - wy, z - uz - wz, coul, a);
        v(x + ux - wx, y + uy - wy, z + uz - wz, coul, a);
        v(x + ux + wx, y + uy + wy, z + uz + wz, coul, a);
        v(x - ux + wx, y - uy + wy, z - uz + wz, coul, a);
        quads++;
    }

    /** Un carré à plat (horizontal). */
    private void plat(double x, double y, double z, double r, int coul, float a) {
        v(x - r, y, z - r, coul, a);
        v(x + r, y, z - r, coul, a);
        v(x + r, y, z + r, coul, a);
        v(x - r, y, z + r, coul, a);
        quads++;
    }

    /** Un halo doux face à la caméra (lueur seulement). */
    private void halo(double x, double y, double z, double r, int coul, float a) {
        if (a <= 0.003f || r <= 0) return;
        int n = 6;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            v(x, y, z, coul, a);
            v(x, y, z, coul, a);
            v(x + (gauche.x * c0 + haut.x * s0) * r, y + (gauche.y * c0 + haut.y * s0) * r, z + (gauche.z * c0 + haut.z * s0) * r, coul, 0);
            v(x + (gauche.x * c1 + haut.x * s1) * r, y + (gauche.y * c1 + haut.y * s1) * r, z + (gauche.z * c1 + haut.z * s1) * r, coul, 0);
            quads++;
        }
    }

    private void v(double x, double y, double z, int coul, float a) {
        double dx = x - cx, dy = y - cy, dz = z - cz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double pres = Math.max(0, Math.min(1, (dist - 0.25) / 0.6));
        float alpha = (float) Math.max(0, Math.min(1, a * pres));
        c.addVertex(m, (float) dx, (float) dy, (float) dz).setColor((coul >> 16) & 0xFF, (coul >> 8) & 0xFF, coul & 0xFF, (int) (alpha * 255));
    }

    // ================================================================== petits outils

    private double e(double a, double b) {
        return a + (b - a) * alea.nextDouble();
    }

    /** Une direction au hasard sur la sphère, de longueur l. */
    private double[] sphere(double l) {
        double u = alea.nextDouble() * 2 - 1, a = alea.nextDouble() * Math.PI * 2, r = Math.sqrt(1 - u * u);
        return new double[]{Math.cos(a) * r * l, u * l, Math.sin(a) * r * l};
    }

    private static int rgb(Vector3f c) {
        int r = (int) Math.max(0, Math.min(255, c.x() * 255)), v = (int) Math.max(0, Math.min(255, c.y() * 255)), b = (int) Math.max(0, Math.min(255, c.z() * 255));
        return r << 16 | v << 8 | b;
    }

    private static int mel(int a, int b, float f) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int v = (int) (((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = (int) ((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return r << 16 | v << 8 | bl;
    }
}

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
 * un effet de notre catalogue, dessiné par le mod.
 *
 * <p>DA « lumière nette » (14 déc., après le refus des carrés de pixels) : des formes lisses et lumineuses comme dans SAO et
 * INFERNO, avec très peu d'éléments : traits blancs effilés, éclats de verre qui tournent, entailles rouges sur la cible,
 * croissants lisses, anneaux fins, flash en étoile, flammes en losanges, bouffées à facettes, signes tracés au trait (rage,
 * soin, runes, flocons). Planche : https://claude.ai/artifact/22rvvATgNaAwAcaRJoG83v.
 *
 * <p>Les particules du décor que le jeu fait lui-même (torches, pluie, blocs cassés, course) ne passent pas par ici. Une
 * particule du serveur d'une sorte que le catalogue ne connaît pas reste celle du jeu.
 */
final class ParticulesBabel {

    /** Formes vivantes au plus (au-delà, les nouvelles sont ignorées). */
    private static final int MAX = 3000;

    // les formes
    private static final int TRAIT = 0, ECLAT = 1, LIGNE = 2, ANNEAU = 3, ETOILE = 4, BOUFFEE = 5, FLAMME = 6, TRACE = 7,
        ZIG = 8, ARC = 9;

    /** Signes tracés au trait, dans un carré de -1 à 1 (y vers le bas, comme sur la planche). */
    private static final float[][][] RAGE = {
        {{-1, -.2f}, {-.35f, -.35f}, {-.2f, -1}}, {{1, -.2f}, {.35f, -.35f}, {.2f, -1}},
        {{-1, .2f}, {-.35f, .35f}, {-.2f, 1}}, {{1, .2f}, {.35f, .35f}, {.2f, 1}}};
    private static final float[][][] CROIX = {{{0, -1}, {0, 1}}, {{-1, 0}, {1, 0}}};
    private static final float[][][] FLOCON = {{{0, -1}, {0, 1}}, {{-.87f, -.5f}, {.87f, .5f}}, {{-.87f, .5f}, {.87f, -.5f}},
        {{0, -.6f}, {-.2f, -.8f}}, {{0, -.6f}, {.2f, -.8f}}, {{0, .6f}, {-.2f, .8f}}, {{0, .6f}, {.2f, .8f}}};
    private static final float[][][] COEUR = {{{0, .9f}, {-.9f, 0}, {-.9f, -.5f}, {-.45f, -.9f}, {0, -.5f}, {.45f, -.9f},
        {.9f, -.5f}, {.9f, 0}, {0, .9f}}};
    private static final float[][][][] RUNES = {
        {{{-.6f, -1}, {-.6f, 1}}, {{-.6f, -.2f}, {.6f, -1}}, {{-.6f, -.2f}, {.6f, 1}}},
        {{{0, -1}, {0, 1}}, {{0, -1}, {.6f, -.4f}, {0, .2f}}},
        {{{-.6f, 1}, {-.6f, -1}, {.6f, -1}, {.6f, 1}}, {{-.6f, 0}, {.6f, 0}}},
        {{{-.6f, -1}, {.6f, 1}}, {{.6f, -1}, {-.6f, 1}}, {{0, -1}, {0, 1}}},
        {{{-.6f, -1}, {.6f, -1}}, {{0, -1}, {0, 1}}, {{-.6f, 1}, {.6f, 1}}},
        {{{-.6f, 1}, {0, -1}, {.6f, 1}}, {{-.3f, .2f}, {.3f, .2f}}}};

    /** Une forme qui vit quelques dixièmes de seconde. */
    static final class Grain {
        int forme;
        double x, y, z, vx, vy, vz;
        float g, fr;                 // gravité (blocs/s², négative vers le bas) ; freinage (par seconde)
        float vie = 0.5f, age, deb;  // durée de vie, âge, attente avant d'apparaître (s)
        float s0 = 0.1f, s1 = 0.1f;  // taille au début et à la fin (blocs)
        float l = 0.5f;              // longueur (traits, entailles, zigzags)
        float w = 0.04f;             // épaisseur des traits (blocs)
        float a = 1;                 // opacité de base
        int c = 0xFFFFFF, c2 = 0x9FD8FF, c3 = -1;
        float rebond = -1;           // < 0 : traverse le sol ; sinon rebondit (part de la vitesse gardée)
        float balance = Float.NaN;   // phase d'un balancement de côté
        float rot, vr;               // rotation (éclats, bouffées, angle des entailles)
        float devant;                // avancée vers la caméra (pour sortir du corps de la cible)
        double ax, ay, az, bx, by, bz;   // éclat : axe et 1er vecteur ; arc : avant et côté ; trait : direction de repli
        float r0, r1;                // anneau : rayons ; arc : angles
        float[][][] pts;             // signe tracé
        int zig;
        boolean lum = true, plat, scint, tache, pose, bat;
    }

    private final List<Grain> grains = new ArrayList<>();
    private final Random alea = new Random();
    private final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
    /** Derniers effets uniques montrés (sorte, x, y, z, instant) : pas deux au même endroit en même temps. */
    private final List<double[]> recents = new ArrayList<>();
    private long dernierNs;
    /** Remplacement des particules en marche (/voracemod particules). */
    boolean actif = true;
    long remplacees, grainsEnTout, quads;

    int vivants() {
        return grains.size();
    }

    void vider() {
        grains.clear();
        recents.clear();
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
        double[] p = new double[6];
        if (t == ParticleTypes.EXPLOSION_EMITTER) {
            deflagration(monde, x, y, z);
        } else if (t == ParticleTypes.EXPLOSION) {
            for (int i = 0; i < Math.min(n, 3); i++) {
                placer(p, x, y, z, dx, dy, dz, vitesse, seule);
                explosion(p[0], p[1], p[2], i == 0);
            }
        } else if (t == ParticleTypes.FLASH) {
            etoile(x, y, z, 1.4f, 0.16f, 0xFFFFFF, 0xBFE4FF, 0.3f);
        } else if (t == ParticleTypes.SWEEP_ATTACK) {
            if (!deja(1, x, y, z, 0.6, 100)) balayage(monde, x, y, z);
        } else if (t == ParticleTypes.CRIT || t == ParticleTypes.ENCHANTED_HIT) {
            // un seul effet pour tout le paquet, au milieu
            if (!deja(2, x, y, z, 0.8, 120)) {
                if (t == ParticleTypes.CRIT) critique(monde, x, y, z);
                else touche(monde, x, y, z);
            }
        } else if (t == ParticleTypes.DAMAGE_INDICATOR) {
            if (!deja(3, x, y, z, 1, 150)) coupure(x, y, z, n >= 4);
        } else if (t == ParticleTypes.ANGRY_VILLAGER) {
            if (!deja(4, x, y, z, 1.5, 400)) rage(x, y, z);
        } else if (t == ParticleTypes.TOTEM_OF_UNDYING || t == ParticleTypes.WAX_OFF || t == ParticleTypes.WAX_ON || t == ParticleTypes.FIREWORK) {
            if (!deja(5, x, y, z, 1, 200)) benediction(x, y - 0.6, z, Math.min(14, Math.max(6, n)));
        } else {
            // une forme par particule, avec un plafond par paquet (moins mais mieux)
            int plafond = plafond(t);
            if (plafond == 0) return false;
            int m = Math.min(n, plafond);
            for (int i = 0; i < m; i++) {
                placer(p, x, y, z, dx, dy, dz, vitesse, seule);
                un(monde, o, t, p, seule, i, m);
            }
            if (t == ParticleTypes.SPLASH) anneau(x, y, z, 0.1f, 0.8f, 0.035f, 0.4f, 0x9FD8FF, true);
            if (t == ParticleTypes.BLOCK && n >= 4) bouffee(x, y, z, 0, 0.2, 0, 0xCFC8BC, 0.35f, 0.2f, 0.9f, 0.9f);
        }
        remplacees++;
        return true;
    }

    /** Combien de formes au plus pour un paquet de cette sorte (0 : sorte inconnue, le jeu la garde). */
    private static int plafond(ParticleType<?> t) {
        if (t == ParticleTypes.CLOUD || t == ParticleTypes.POOF) return 6;
        if (t == ParticleTypes.SMOKE || t == ParticleTypes.LARGE_SMOKE) return 7;
        if (t == ParticleTypes.END_ROD) return 9;
        if (t == ParticleTypes.HEART || t == ParticleTypes.HAPPY_VILLAGER) return 5;
        if (t == ParticleTypes.FLAME || t == ParticleTypes.LAVA) return 9;
        if (t == ParticleTypes.SOUL || t == ParticleTypes.SOUL_FIRE_FLAME) return 8;
        if (t == ParticleTypes.ENCHANT || t == ParticleTypes.WITCH || t == ParticleTypes.PORTAL || t == ParticleTypes.REVERSE_PORTAL) return 7;
        if (t == ParticleTypes.SNOWFLAKE) return 8;
        if (t == ParticleTypes.ELECTRIC_SPARK) return 4;
        if (t == ParticleTypes.CHERRY_LEAVES) return 9;
        if (t == ParticleTypes.SPLASH) return 9;
        if (t == ParticleTypes.DUST || t == ParticleTypes.DUST_COLOR_TRANSITION) return 10;
        if (t == ParticleTypes.BLOCK) return 12;
        return 0;
    }

    /** Un émetteur du jeu posé sur une entité : coup critique (le jeu en sème autour d'elle pendant 3 tics), totem. */
    boolean surEntite(Entity e, ParticleOptions o) {
        if (!actif || e == null) return false;
        ParticleType<?> t = o.getType();
        AABB b = e.getBoundingBox();
        Vec3 c = b.getCenter();
        ClientLevel monde = e.level() instanceof ClientLevel cl ? cl : null;
        if (t == ParticleTypes.CRIT || t == ParticleTypes.ENCHANTED_HIT) {
            if (monde == null) return false;
            double y = c.y + b.getYsize() * 0.1;
            if (!deja(2, c.x, y, c.z, 0.8, 120)) {
                if (t == ParticleTypes.CRIT) critique(monde, c.x, y, c.z);
                else touche(monde, c.x, y, c.z);
            }
        } else if (t == ParticleTypes.TOTEM_OF_UNDYING) {
            benediction(c.x, b.minY, c.z, 14);
        } else {
            return false;
        }
        remplacees++;
        return true;
    }

    /** La bouffée de fumée du jeu quand un mob meurt : quelques bouffées pâles, discrètes. */
    boolean mort(Entity e) {
        if (!actif || e == null) return false;
        AABB b = e.getBoundingBox();
        for (int i = 0; i < 5; i++) {
            bouffee(b.minX + alea.nextDouble() * b.getXsize(), b.minY + alea.nextDouble() * b.getYsize() * 0.6, b.minZ + alea.nextDouble() * b.getZsize(),
                e(-0.5, 0.5), e(0.2, 0.6), e(-0.5, 0.5), 0xCFC8BC, 0.45f, 0.12f, 0.4f, (float) e(0.7, 0.9));
        }
        return true;
    }

    /** Place la particule i comme le jeu : p = position (0-2) et vitesse en blocs/s (3-5). */
    private void placer(double[] p, double x, double y, double z, double dx, double dy, double dz, double vitesse, boolean seule) {
        if (seule) {
            p[0] = x; p[1] = y; p[2] = z;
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

    /** Une particule ordinaire du serveur (sorte connue de {@link #plafond}). */
    private void un(ClientLevel monde, ParticleOptions o, ParticleType<?> t, double[] p, boolean seule, int i, int n) {
        double x = p[0], y = p[1], z = p[2];
        if (t == ParticleTypes.CLOUD || t == ParticleTypes.POOF) {
            bouffee(x, y, z, seule ? p[3] : e(-0.8, 0.8), (seule ? p[4] : 0) + e(0.2, 0.6), seule ? p[5] : e(-0.8, 0.8),
                0xCFC8BC, 0.55f, 0.12f, 0.4f, (float) e(0.7, 0.9)).deb = (float) e(0, 0.12);
        } else if (t == ParticleTypes.SMOKE || t == ParticleTypes.LARGE_SMOKE) {
            boolean grosse = t == ParticleTypes.LARGE_SMOKE;
            Grain g = bouffee(x, y, z, e(-0.2, 0.2), e(0.8, 1.3), e(-0.2, 0.2), 0x3A3836, 0.7f, grosse ? 0.25f : 0.15f, grosse ? 0.65f : 0.5f, (float) e(1, 1.4));
            g.fr = 0.8f;
            g.vr = (float) e(-2, 2);
            g.deb = (float) e(0, 0.3);
        } else if (t == ParticleTypes.END_ROD) {
            Grain g = etoile(x, y, z, (float) e(0.25, 0.45), (float) e(0.7, 1.1), 0xFFFFFF, 0xFFE08A, 0);
            if (g == null) return;
            g.vx = p[3] * 0.3; g.vy = p[4] * 0.3 + e(0.3, 0.7); g.vz = p[5] * 0.3; g.fr = 1.5f;
            g.scint = true; g.deb = (float) e(0, 0.3);
        } else if (t == ParticleTypes.HEART || t == ParticleTypes.HAPPY_VILLAGER) {
            boolean coeur = t == ParticleTypes.HEART;
            Grain g = trace(x, y, z, coeur ? COEUR : CROIX, coeur ? 0.14f : 0.12f, coeur ? 0xFF7A9A : 0x7DFFA0, 0.035f, 1.1f);
            if (g == null) return;
            g.vy = 0.7; g.balance = (float) e(0, 6); g.deb = i * 0.12f;
        } else if (t == ParticleTypes.FLAME || t == ParticleTypes.LAVA) {
            Grain g = flamme(x, y, z, (float) e(0.15, 0.28), 0xFFF2B0, 0xFF7A1A, 0xA01E10);
            if (g == null) return;
            g.vx = e(-0.15, 0.15); g.vy = e(1, 1.8); g.vz = e(-0.15, 0.15); g.deb = (float) e(0, 0.3);
            if (t == ParticleTypes.LAVA) { g.vy = e(2, 4); g.g = -9; g.vx = e(-1, 1); g.vz = e(-1, 1); }
        } else if (t == ParticleTypes.SOUL || t == ParticleTypes.SOUL_FIRE_FLAME) {
            Grain g = flamme(x, y, z, (float) e(0.14, 0.24), 0xE8FFFF, 0x3EC8E0, 0x123A66);
            if (g == null) return;
            g.vy = e(0.7, 1.2); g.balance = (float) e(0, 6); g.deb = (float) e(0, 0.3);
        } else if (t == ParticleTypes.ENCHANT || t == ParticleTypes.WITCH || t == ParticleTypes.PORTAL || t == ParticleTypes.REVERSE_PORTAL) {
            // une rune qui part d'un peu plus loin et converge vers le point
            double[] d = sphere(e(1.1, 1.6));
            Grain g = trace(x + d[0], y + d[1] * 0.8, z + d[2], RUNES[alea.nextInt(RUNES.length)], 0.12f,
                t == ParticleTypes.ENCHANT ? 0xC6A2FF : 0x9B5BFF, 0.03f, 0.7f);
            if (g == null) return;
            g.vx = -d[0] * 1.4; g.vy = -d[1] * 1.1; g.vz = -d[2] * 1.4; g.deb = (float) e(0, 0.3);
        } else if (t == ParticleTypes.SNOWFLAKE) {
            if (i % 2 == 0) {
                Grain g = trace(x, y, z, FLOCON, 0.13f, 0xCFF0FF, 0.03f, 1.4f);
                if (g == null) return;
                g.vy = -0.5; g.balance = (float) e(0, 6); g.deb = (float) e(0, 0.4);
            } else {
                Grain g = eclat(x, y, z, e(-1, 1), e(0, 1), e(-1, 1), (float) e(0.08, 0.12), 0xFFFFFF, 0x8FD0FF, true);
                if (g == null) return;
                g.g = -4; g.vie = 0.8f; g.deb = (float) e(0, 0.4);
            }
        } else if (t == ParticleTypes.ELECTRIC_SPARK) {
            Grain g = grain(ZIG, x, y, z);
            if (g == null) return;
            g.vie = 0.14f; g.l = (float) e(0.5, 0.9); g.rot = (float) e(0, Math.PI * 2); g.zig = 1 + alea.nextInt(1 << 20);
            g.deb = i * 0.09f; g.c = 0xFFFFFF; g.c2 = 0x7FE8FF;
        } else if (t == ParticleTypes.CHERRY_LEAVES) {
            Grain g = eclat(x, y, z, 0.3, -0.4, 0.1, (float) e(0.07, 0.1), 0xFFD0E0, 0xE0709A, false);
            if (g == null) return;
            g.g = 0; g.fr = 0; g.vie = 1.6f; g.vr = 3; g.balance = (float) e(0, 6); g.rebond = -1; g.deb = (float) e(0, 0.6);
        } else if (t == ParticleTypes.SPLASH) {
            double a = e(0, Math.PI * 2), h = e(1, 2.5);
            Grain g = eclat(x, y, z, Math.cos(a) * h, e(3, 5), Math.sin(a) * h, (float) e(0.06, 0.1), 0xE8F8FF, 0x3A8AD8, true);
            if (g == null) return;
            g.g = -16; g.vie = 0.8f;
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
        }
    }

    /** Vrai si un effet de cette sorte vient d'être montré près d'ici (dans les {@code ms} dernières millisecondes). */
    private boolean deja(int sorte, double x, double y, double z, double dist, long ms) {
        long ici = System.nanoTime();
        recents.removeIf(r -> ici - (long) r[4] > 600_000_000L);
        for (double[] r : recents) {
            if ((int) r[0] != sorte || ici - (long) r[4] > ms * 1_000_000L) continue;
            double dx = r[1] - x, dy = r[2] - y, dz = r[3] - z;
            if (dx * dx + dy * dy + dz * dz < dist * dist) return true;
        }
        recents.add(new double[]{sorte, x, y, z, ici});
        return false;
    }

    // ================================================================== le catalogue

    /** Touche : flash en étoile, traits blancs qui jaillissent à l'opposé de celui qui frappe, deux éclats. */
    void touche(ClientLevel monde, double x, double y, double z) {
        etoile(x, y, z, 0.8f, 0.14f, 0xFFFFFF, 0xBFE4FF, 0.45f);
        double[] f = loinDuJoueur(monde, x, y, z);
        for (int i = 0; i < 7; i++) {
            double[] d = cone(f, 1.0, e(6, 11));
            trait(x, y, z, d[0], d[1], d[2], (float) e(0.16, 0.26), (float) e(0.35, 0.6), (float) e(0.03, 0.045), 0xFFFFFF, 0x9FD8FF).devant = 0.4f;
        }
        for (int i = 0; i < 2; i++) {
            double[] d = cone(f, 1.2, e(1.5, 3));
            Grain g = eclat(x, y, z, d[0], d[1] + 1, d[2], (float) e(0.1, 0.15), 0xFFFFFF, 0x7FC8FF, true);
            if (g != null) g.devant = 0.4f;
        }
    }

    /** Coup critique : flash plus grand, anneau fin face à la caméra, traits dorés tout autour. */
    void critique(ClientLevel monde, double x, double y, double z) {
        etoile(x, y, z, 1.25f, 0.18f, 0xFFFFFF, 0xFFE3A0, 0.45f);
        Grain r = anneau(x, y, z, 0.1f, 1f, 0.045f, 0.32f, 0xFFF1C8, false);
        if (r != null) r.devant = 0.45f;
        double[] f = loinDuJoueur(monde, x, y, z);
        for (int i = 0; i < 11; i++) {
            double[] d = cone(f, 2.2, e(7, 12));
            trait(x, y, z, d[0], d[1], d[2], (float) e(0.18, 0.3), (float) e(0.4, 0.7), (float) e(0.035, 0.055), 0xFFFFFF, 0xFFC860).devant = 0.4f;
        }
    }

    /** Coupure : une entaille rouge lumineuse en travers de la cible, en diagonale, qui s'efface ; une 2e si gros coup. */
    void coupure(double x, double y, double z, boolean double_) {
        float ang = (float) ((alea.nextBoolean() ? 1 : -1) * e(0.35, 0.75));
        ligne(x, y, z, ang, 1.4f, 0.07f, 0);
        if (double_) ligne(x, y - 0.3, z, -ang * 0.7f, 1.0f, 0.05f, 0.12f);
    }

    private void ligne(double x, double y, double z, float ang, float l, float w, float deb) {
        Grain g = grain(LIGNE, x, y, z);
        if (g == null) return;
        g.rot = ang; g.l = l; g.w = w; g.vie = 0.45f; g.c = 0xFF2A3A; g.devant = 0.5f; g.deb = deb;
    }

    /**
     * Balayage : un croissant lisse blanc-bleu autour de celui qui frappe (le jeu pose son balayage devant lui), plein une
     * image, qui s'amincit en trait et s'efface.
     */
    void balayage(ClientLevel monde, double x, double y, double z) {
        Player j = monde.getNearestPlayer(x, y, z, 4, false);
        double fx, fz, ox, oz;
        if (j != null && (Math.abs(x - j.getX()) + Math.abs(z - j.getZ())) > 0.05) {
            fx = x - j.getX();
            fz = z - j.getZ();
            ox = j.getX();
            oz = j.getZ();
        } else {
            double a = alea.nextDouble() * Math.PI * 2;
            fx = Math.cos(a);
            fz = Math.sin(a);
            ox = x - fx;
            oz = z - fz;
        }
        double l = Math.sqrt(fx * fx + fz * fz);
        fx /= l;
        fz /= l;
        double t = e(-0.25, 0.25), ct = Math.cos(t), st = Math.sin(t);
        Grain g = grain(ARC, ox, y, oz);
        if (g == null) return;
        g.ax = fx; g.ay = 0; g.az = fz;
        g.bx = -fz * ct; g.by = st; g.bz = fx * ct;
        boolean sens = alea.nextBoolean();
        g.r0 = sens ? -1.3f : 1.3f; g.r1 = -g.r0;
        g.s0 = 1.6f; g.w = 0.35f; g.vie = 0.35f; g.c = 0xFFFFFF; g.c2 = 0x8FC4FF;
    }

    /** Sang : gouttes en facettes rouge sombre qui retombent et laissent une tache. */
    void sang(double x, double y, double z, int n) {
        for (int i = 0; i < n; i++) {
            double a = e(0, Math.PI * 2), h = e(0.5, 2.5);
            Grain g = eclat(x + e(-0.1, 0.1), y + e(-0.15, 0.15), z + e(-0.1, 0.1), Math.cos(a) * h, e(0.5, 2.5), Math.sin(a) * h,
                (float) e(0.07, 0.12), 0xFF5A5A, 0x7A0610, false);
            if (g == null) return;
            g.g = -14; g.vie = 1; g.rebond = 0; g.tache = true; g.deb = (float) e(0, 0.15);
        }
    }

    /** Onde : un anneau fin qui court au ras du sol, un second plus pâle derrière, des traits qui filent au sol. */
    void onde(double x, double y, double z, double rayon, int c, int c2) {
        anneau(x, y + 0.05, z, 0.2f, (float) rayon, 0.06f, 0.55f, c, true);
        Grain b = anneau(x, y + 0.05, z, 0.2f, (float) rayon * 0.8f, 0.035f, 0.6f, c2, true);
        if (b != null) b.deb = 0.07f;
        int n = (int) Math.max(8, Math.min(16, rayon * 4));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + e(-0.2, 0.2), v = rayon * e(2, 3);
            trait(x + Math.cos(a) * 0.3, y + 0.08, z + Math.sin(a) * 0.3, Math.cos(a) * v, e(0.5, 1.5), Math.sin(a) * v, 0.3f, 0.4f, 0.035f, c, c2);
        }
    }

    /** Déflagration : flash, sphère de traits orange, anneaux, éclats, fumée sombre qui reste. */
    void deflagration(ClientLevel monde, double x, double y, double z) {
        double yc = y + 0.9, s = sol(monde, x, y, z);
        etoile(x, yc, z, 2.4f, 0.22f, 0xFFFFFF, 0xFFC070, 0.3f);
        anneau(x, yc, z, 0.2f, 1.8f, 0.07f, 0.35f, 0xFFD090, false);
        anneau(x, s + 0.05, z, 0.2f, 3f, 0.06f, 0.5f, 0xFFB060, true);
        for (int i = 0; i < 22; i++) {
            double[] d = sphere(e(6, 12));
            trait(x, yc, z, d[0], d[1] * 0.8, d[2], (float) e(0.2, 0.35), (float) e(0.5, 0.9), (float) e(0.045, 0.065), 0xFFF2C0, 0xFF7A2A);
        }
        for (int i = 0; i < 6; i++) {
            Grain g = eclat(x, yc, z, e(-3, 3), e(1, 4), e(-3, 3), (float) e(0.1, 0.16), 0xFFE0A0, 0xC04A1A, true);
            if (g != null) g.rebond = 0.3f;
        }
        for (int i = 0; i < 7; i++) {
            Grain g = bouffee(x + e(-0.6, 0.6), y + e(0.4, 1.2), z + e(-0.6, 0.6), e(-0.3, 0.3), e(0.4, 0.8), e(-0.3, 0.3),
                0x2E2B29, 0.75f, 0.25f, 0.65f, (float) e(1.1, 1.5));
            if (g == null) break;
            g.fr = 0.8f; g.deb = (float) e(0.1, 0.25); g.vr = (float) e(-1.5, 1.5);
        }
    }

    /** Petite explosion : flash, quelques traits chauds, une bouffée. */
    void explosion(double x, double y, double z, boolean fumee) {
        etoile(x, y, z, 1.1f, 0.16f, 0xFFFFFF, 0xFFC070, 0.2f);
        for (int i = 0; i < 8; i++) {
            double[] d = sphere(e(5, 9));
            trait(x, y, z, d[0], d[1], d[2], (float) e(0.18, 0.28), (float) e(0.4, 0.7), 0.045f, 0xFFF2C0, 0xFF7A2A);
        }
        if (fumee) {
            for (int i = 0; i < 2; i++) {
                Grain g = bouffee(x + e(-0.3, 0.3), y, z + e(-0.3, 0.3), 0, e(0.4, 0.8), 0, 0x2E2B29, 0.7f, 0.2f, 0.55f, 1.1f);
                if (g != null) g.deb = 0.1f;
            }
        }
    }

    /** Rage : la marque de colère en traits rouges nets, qui bat deux fois au-dessus de la tête. */
    void rage(double x, double y, double z) {
        Grain g = trace(x, y, z, RAGE, 0.22f, 0xFF3A3A, 0.05f, 0.9f);
        if (g != null) g.bat = true;
    }

    /** Bénédiction : traits dorés qui montent autour du corps, quelques étoiles. */
    void benediction(double x, double y, double z, int n) {
        for (int i = 0; i < n; i++) {
            Grain g = trait(x + e(-0.45, 0.45), y + e(0, 0.6), z + e(-0.45, 0.45), 0, e(4, 7), 0, (float) e(0.4, 0.7), (float) e(0.4, 0.8), 0.035f, 0xFFF6D0, 0xFFC84A);
            if (g == null) return;
            g.fr = 2; g.deb = (float) e(0, 0.3);
        }
        for (int i = 0; i < 4; i++) {
            Grain g = etoile(x + e(-0.5, 0.5), y + e(1.2, 2.2), z + e(-0.5, 0.5), (float) e(0.3, 0.5), 0.4f, 0xFFFFFF, 0xFFE08A, 0);
            if (g != null) g.deb = (float) e(0.2, 0.6);
        }
    }

    /** Poudre colorée : un petit losange de la couleur demandée (rouge franc : une goutte de sang). */
    void poudre(double x, double y, double z, int coul, float taille) {
        int r = (coul >> 16) & 0xFF, v = (coul >> 8) & 0xFF, b = coul & 0xFF;
        if (r > 110 && v < 60 && b < 60) {
            Grain g = eclat(x, y, z, e(-0.3, 0.3), e(-0.2, 0.6), e(-0.3, 0.3), (float) Math.max(0.05, 0.06 * taille), mel(coul, 0xFFFFFF, 0.3f), mel(coul, 0x200000, 0.5f), false);
            if (g == null) return;
            g.g = -12; g.vie = 1; g.rebond = 0; g.tache = true;
            return;
        }
        Grain g = eclat(x, y, z, e(-0.2, 0.2), e(-0.1, 0.3), e(-0.2, 0.2), (float) (e(0.05, 0.08) * Math.max(0.6, Math.min(2, taille))), 0xFFFFFF, coul, true);
        if (g == null) return;
        g.g = 0; g.fr = 0; g.vr = 2; g.vie = (float) e(0.7, 1.1); g.rebond = -1;
    }

    /** Éclat de sol : un vrai petit morceau du bloc (sa couleur), qui saute et rebondit, sans lumière. */
    void eclatDeBloc(ClientLevel monde, BlockState etat, double x, double y, double z) {
        mp.set(x, y, z);
        int coul;
        try {
            coul = etat.getMapColor(monde, mp).col;
        } catch (RuntimeException ex) {
            coul = 0x808080;
        }
        if (coul == 0) coul = 0x808080;
        morceau(x, y, z, e(-1.5, 1.5), e(2, 5), e(-1.5, 1.5), coul);
    }

    private void morceau(double x, double y, double z, double vx, double vy, double vz, int coul) {
        Grain g = eclat(x, y, z, vx, vy, vz, (float) e(0.1, 0.18), mel(coul, 0xFFFFFF, 0.25f), mel(coul, 0x000000, 0.4f), false);
        if (g == null) return;
        g.g = -20; g.vie = (float) e(0.8, 1.2); g.rebond = 0.3f;
    }

    // ---------------------------------------------------------------- fabriques de formes

    private Grain trait(double x, double y, double z, double vx, double vy, double vz, float vie, float l, float w, int c, int c2) {
        Grain g = grain(TRAIT, x, y, z);
        if (g == null) return new Grain();
        g.vx = vx; g.vy = vy; g.vz = vz; g.fr = 4; g.vie = vie; g.l = l; g.w = w; g.c = c; g.c2 = c2;
        double n = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (n > 1e-6) { g.ax = vx / n; g.ay = vy / n; g.az = vz / n; } else g.ay = 1;
        return g;
    }

    private Grain eclat(double x, double y, double z, double vx, double vy, double vz, float s, int c, int c2, boolean lum) {
        Grain g = grain(ECLAT, x, y, z);
        if (g == null) return null;
        g.vx = vx; g.vy = vy; g.vz = vz; g.g = -9; g.fr = 1.5f; g.vie = 0.8f; g.s0 = g.s1 = s; g.c = c; g.c2 = c2; g.lum = lum;
        g.rebond = 0.3f; g.rot = (float) e(0, Math.PI * 2); g.vr = (float) e(5, 10) * (alea.nextBoolean() ? 1 : -1);
        double[] a = sphere(1);
        g.ax = a[0]; g.ay = a[1]; g.az = a[2];
        // un vecteur perpendiculaire à l'axe
        double px = -a[2], py = 0, pz = a[0];
        if (Math.abs(a[1]) > 0.9) { px = 1; py = 0; pz = 0; }
        double cx = a[1] * pz - a[2] * py, cy = a[2] * px - a[0] * pz, cz = a[0] * py - a[1] * px;
        double n = Math.sqrt(cx * cx + cy * cy + cz * cz);
        g.bx = cx / n; g.by = cy / n; g.bz = cz / n;
        return g;
    }

    private Grain anneau(double x, double y, double z, float r0, float r1, float w, float vie, int c, boolean plat) {
        Grain g = grain(ANNEAU, x, y, z);
        if (g == null) return null;
        g.r0 = r0; g.r1 = r1; g.w = w; g.vie = vie; g.c = c; g.plat = plat;
        return g;
    }

    private Grain etoile(double x, double y, double z, float s, float vie, int c, int c2, float devant) {
        Grain g = grain(ETOILE, x, y, z);
        if (g == null) return null;
        g.s0 = s; g.vie = vie; g.c = c; g.c2 = c2; g.devant = devant;
        return g;
    }

    private Grain bouffee(double x, double y, double z, double vx, double vy, double vz, int c, float a, float s0, float s1, float vie) {
        Grain g = grain(BOUFFEE, x, y, z);
        if (g == null) return new Grain();
        g.vx = vx; g.vy = vy; g.vz = vz; g.fr = 2; g.c = c; g.a = a; g.s0 = s0; g.s1 = s1; g.vie = vie; g.lum = false;
        g.rot = (float) e(0, Math.PI);
        return g;
    }

    private Grain flamme(double x, double y, double z, float s, int c, int c2, int c3) {
        Grain g = grain(FLAMME, x, y, z);
        if (g == null) return null;
        g.s0 = s; g.vie = (float) e(0.5, 0.7); g.c = c; g.c2 = c2; g.c3 = c3;
        return g;
    }

    private Grain trace(double x, double y, double z, float[][][] pts, float s, int c, float w, float vie) {
        Grain g = grain(TRACE, x, y, z);
        if (g == null) return null;
        g.pts = pts; g.s0 = s; g.c = c; g.w = w; g.vie = vie;
        return g;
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

    /** Fait vivre un grand effet pendant dt : il suit son entité et sème ses formes. Faux quand il est fini. */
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
            case "colosse" -> colosse(u, avant);
            case "tempete" -> tempete(u, avant, dt);
            case "avatar" -> avatar(u, dt);
            default -> false;
        };
    }

    /** Vrai une seule fois, quand l'âge passe l'instant t. */
    private static boolean passe(Ultime u, float avant, float t) {
        return avant < t && u.age >= t;
    }

    /** Combien de formes semer à cette image pour en avoir {@code parSeconde}. */
    private static int debit(Ultime u, float dt, float parSeconde) {
        u.emis += dt * parSeconde;
        int n = (int) u.emis;
        u.emis -= n;
        return n;
    }

    // ---- Pilier de l'Aube : cercle de runes dorées pendant l'incantation, l'épée de lumière, puis la colonne

    private static final int OR = 0xFFD24A, OR_PALE = 0xFFF1B0;

    private boolean aube(Ultime u, float avant, float dt) {
        float d = u.duree(), r = u.rayon();
        if (u.age < d) {
            // de fines étoiles montent du cercle
            for (int i = debit(u, dt, 10); i > 0; i--) {
                double a = alea.nextDouble() * Math.PI * 2;
                Grain g = etoile(u.x + Math.cos(a) * r, u.y + 0.1, u.z + Math.sin(a) * r, (float) e(0.18, 0.3), (float) e(0.7, 1), 0xFFFFFF, 0xFFE08A, 0);
                if (g == null) break;
                g.vy = e(0.6, 1.2); g.scint = true;
            }
        }
        if (passe(u, avant, d)) {
            etoile(u.x, u.y + 1, u.z, 2.6f, 0.22f, 0xFFFFFF, 0xFFE3A0, 0);
            onde(u.x, u.y, u.z, r * 1.2, 0xFFF1C8, OR);
            for (int i = 0; i < 18; i++) {
                double a = alea.nextDouble() * Math.PI * 2, rr = Math.sqrt(alea.nextDouble()) * r * 0.8;
                Grain g = trait(u.x + Math.cos(a) * rr, u.y + e(0, 1), u.z + Math.sin(a) * rr, 0, e(6, 11), 0, (float) e(0.5, 0.9), (float) e(0.6, 1.2), 0.04f, 0xFFF6D0, 0xFFC84A);
                g.fr = 1.5f; g.deb = (float) e(0, 0.2);
            }
            for (int i = 0; i < 14; i++) {
                double a = alea.nextDouble() * Math.PI * 2, rr = Math.sqrt(alea.nextDouble()) * r;
                Grain g = etoile(u.x + Math.cos(a) * rr, u.y + e(0.5, 3), u.z + Math.sin(a) * rr, (float) e(0.25, 0.45), (float) e(0.8, 1.4), 0xFFFFFF, 0xFFE08A, 0);
                if (g == null) break;
                g.vy = e(1, 2.5); g.scint = true; g.deb = (float) e(0.1, 0.5);
            }
        }
        return u.age < d + 1.6f;
    }

    // ---- Frappe du colosse : le sol se brise (fissures qui rougeoient), ondes, morceaux du sol, poussière

    private boolean colosse(Ultime u, float avant) {
        float r = u.rayon();
        if (u.fissures == null) {
            Random h = new Random(u.graine);
            int n = 9 + h.nextInt(4);
            u.fissures = new double[n][][];
            for (int k = 0; k < n; k++) {
                double a = (k + h.nextDouble() * 0.6) * Math.PI * 2 / n, l = r * (0.65 + h.nextDouble() * 0.4);
                int pas = (int) Math.max(6, l * 4);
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
            etoile(u.x, u.y + 0.5, u.z, 2.2f, 0.2f, 0xFFFFFF, 0xFFE6B0, 0);
            onde(u.x, u.y, u.z, r, 0xFFFFFF, 0xFFE6B0);
            for (int i = 0; i < 24; i++) {
                double a = alea.nextDouble() * Math.PI * 2, rr = alea.nextDouble() * r * 0.7;
                morceau(u.x + Math.cos(a) * rr, u.y + 0.15, u.z + Math.sin(a) * rr, Math.cos(a) * e(1, 4), e(3, 8), Math.sin(a) * e(1, 4), u.sol);
            }
            for (int i = 0; i < 14; i++) {
                double a = i * Math.PI * 2 / 14 + e(-0.1, 0.1);
                Grain g = bouffee(u.x + Math.cos(a) * 0.6, u.y + 0.2, u.z + Math.sin(a) * 0.6, Math.cos(a) * e(4, 7), e(0.3, 1), Math.sin(a) * e(4, 7),
                    0xCFC8BC, 0.5f, 0.2f, 0.7f, (float) e(0.9, 1.4));
                g.fr = 2.2f;
            }
            for (int i = 0; i < 6; i++) {
                Grain g = bouffee(u.x + e(-0.5, 0.5), u.y + 0.3, u.z + e(-0.5, 0.5), e(-0.3, 0.3), e(1.2, 2.5), e(-0.3, 0.3),
                    0x6E5E4A, 0.6f, 0.25f, 0.7f, (float) e(1, 1.5));
                g.fr = 1.5f; g.vr = (float) e(-2, 2);
            }
        }
        if (passe(u, avant, 0.12f)) anneau(u.x, u.y + 0.05, u.z, 0.2f, r * 0.6f, 0.05f, 0.5f, 0xC9A06A, true);
        if (passe(u, avant, 0.25f)) anneau(u.x, u.y + 0.05, u.z, 0.3f, r * 1.15f, 0.04f, 0.6f, 0xFFE6B0, true);
        return u.age < Math.max(1.8f, u.duree());
    }

    // ---- Tempête de lames : trois croissants d'acier qui tournent autour de lui, le vent, la poussière

    private boolean tempete(Ultime u, float avant, float dt) {
        float r = u.rayon(), d = u.duree();
        if (u.age < d) {
            // le vent : traits fins qui tournent et montent
            for (int i = debit(u, dt, 22); i > 0; i--) {
                double a = alea.nextDouble() * Math.PI * 2, rr = e(0.5, r * 0.9), v = e(6, 9);
                Grain g = trait(u.x + Math.cos(a) * rr, u.y + e(0.1, 1.6), u.z + Math.sin(a) * rr, -Math.sin(a) * v, e(0.5, 1.5), Math.cos(a) * v,
                    (float) e(0.2, 0.32), (float) e(0.5, 0.9), 0.025f, 0xFFFFFF, 0xB8C8D8);
                g.fr = 2;
            }
            if (avant == 0 || (int) (avant / 0.15f) != (int) (u.age / 0.15f)) {
                for (int i = 0; i < 2; i++) {
                    double a = alea.nextDouble() * Math.PI * 2;
                    bouffee(u.x + Math.cos(a) * 0.5, u.y + 0.1, u.z + Math.sin(a) * 0.5, Math.cos(a) * e(1.5, 3), e(0.2, 0.6), Math.sin(a) * e(1.5, 3),
                        0xCFC8BC, 0.45f, 0.12f, 0.45f, (float) e(0.5, 0.8));
                }
            }
        }
        return u.age < d + 0.3f;
    }

    // ---- Avatar du sang : éclat rouge, cercle de sang sous ses pieds, puis une aura de flammes rouges et noires

    private boolean avatar(Ultime u, float dt) {
        float d = Math.max(1.2f, u.duree());
        if (u.etape == 0) {
            u.etape = 1;
            etoile(u.x, u.y + 1.1, u.z, 2.2f, 0.2f, 0xFFFFFF, 0xFF6060, 0);
            onde(u.x, u.y, u.z, 3.5, 0xFF6060, 0xFF1E1E);
            for (int i = 0; i < 10; i++) {
                double[] s = sphere(e(5, 9));
                trait(u.x, u.y + 1.1, u.z, s[0], s[1] * 0.7 + 1, s[2], (float) e(0.2, 0.3), (float) e(0.5, 0.8), 0.045f, 0xFFD0D0, 0xFF1E1E);
            }
            sang(u.x, u.y + 1.2, u.z, 12);
        }
        // l'aura : flammes rouges qui montent autour de lui, plus fortes au début
        float force = u.age < 1.2f ? 30 : 8;
        if (u.age < d - 0.2f) {
            for (int i = debit(u, dt, force); i > 0; i--) {
                double a = alea.nextDouble() * Math.PI * 2, rr = e(0.3, 0.6);
                Grain g = flamme(u.x + Math.cos(a) * rr, u.y + e(0, 1.6), u.z + Math.sin(a) * rr, (float) e(0.1, 0.18), 0xFFC0C0, 0xFF1E1E, 0x3A0006);
                if (g == null) break;
                g.vy = e(0.8, 1.6); g.balance = (float) e(0, 6);
            }
        }
        return u.age < d;
    }

    // ---- dessin des grands effets (ce qui n'est pas fait de formes : cercles, épée, colonne, fissures, croissants)

    private void dessiner(Ultime u) {
        float t = u.age, d = u.duree(), r = u.rayon();
        switch (u.e.nom()) {
            case "aube" -> {
                // cercle de runes : il monte en 0,25 s, tourne, brille fort à l'impact puis s'efface en 1 s
                float a = t < d ? Math.min(1, t / 0.25f) : Math.max(0, 1 - (t - d) / 1.1f);
                if (t >= d && t < d + 0.15f) a = 1;
                double y = u.y + 0.04;
                cercleSol(u.x, y, u.z, r, 0.06, OR, a);
                cercleSol(u.x, y, u.z, r - 0.2, 0.03, OR_PALE, a * 0.8f);
                runesSol(u.x, y, u.z, r * 0.8 - 0.1, 12, -t * 0.6, 0.12, 0.025, 0xFFE08A, a);
                cadreSol(u.x, y, u.z, r * 0.5, t * 0.9, 0.035, OR_PALE, a);
                cadreSol(u.x, y, u.z, r * 0.5, t * 0.9 + Math.PI / 4, 0.03, OR, a * 0.8f);
                if (!voile) halo(u.x, y + 0.1, u.z, r * 0.5, OR, a * 0.15f);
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
                    double l = Math.min(1.4, r * 0.35) * (0.92 + 0.08 * Math.sin(k * 30)) * (0.4 + 0.6 * fin);
                    colonne(u.x, bas, u.y + 16, u.z, l * 2.2, OR, 0.2f * fin);
                    colonne(u.x, bas, u.y + 16, u.z, l, OR_PALE, 0.55f * fin);
                    colonne(u.x, bas, u.y + 16, u.z, l * 0.3, 0xFFFFFF, 0.95f * fin);
                    // anneaux fins qui montent le long de la colonne
                    for (int i = 0; i < 4; i++) {
                        double h = ((k * 5 + i * 3) % 12);
                        cercleSol(u.x, u.y + h, u.z, l * 0.9, 0.035, OR_PALE, fin * (float) (1 - h / 12));
                    }
                }
            }
            case "colosse" -> {
                // les fissures : sombres, avec un cœur qui rougeoie puis s'éteint ; tout s'efface à la fin
                float a = t < 1.2f ? 1 : Math.max(0, 1 - (t - 1.2f) / 0.6f);
                float braise = Math.max(0, 1 - t / 0.9f);
                float ouvre = Math.min(1, t / 0.12f);
                if (u.fissures == null) return;
                for (double[][] f : u.fissures) {
                    int n = (int) Math.ceil(f.length * ouvre);
                    for (int i = 0; i + 1 < n; i++) {
                        double[] p0 = f[i], p1 = f[i + 1];
                        double e0 = 1 - i / (double) f.length, e1 = 1 - (i + 1) / (double) f.length;
                        double x0 = u.x + p0[0], z0 = u.z + p0[1], x1 = u.x + p1[0], z1 = u.z + p1[1], y = u.y + 0.03;
                        if (voile) {
                            rubanN(x0, y, z0, x1, y, z1, 0, 1, 0, 0.12 * e0, 0.12 * e1, 0x1A140E, a * 0.9f, 0x1A140E, a * 0.9f);
                        } else if (braise > 0) {
                            int cc = mel(0xFF7A2A, 0xFFE6B0, braise);
                            rubanN(x0, y + 0.005, z0, x1, y + 0.005, z1, 0, 1, 0, 0.2 * e0, 0.2 * e1, 0xFF5A1A, braise * 0.25f, 0xFF5A1A, braise * 0.25f);
                            rubanN(x0, y + 0.01, z0, x1, y + 0.01, z1, 0, 1, 0, 0.05 * e0, 0.05 * e1, cc, braise, cc, braise);
                        }
                    }
                }
            }
            case "tempete" -> {
                // trois croissants d'acier lisses qui tournent (3 tours par seconde), chacun penché à sa façon
                float a = Math.min(1, t / 0.15f) * (t < d ? 1 : Math.max(0, 1 - (t - d) / 0.3f));
                double ang = t * Math.PI * 2 * 3;
                for (int k = 0; k < 3; k++) {
                    double tete = ang + k * Math.PI * 2 / 3, pente = (k - 1) * 0.18;
                    double ct = Math.cos(pente), st = Math.sin(pente);
                    // repère : avant = x, côté = z penché
                    arc(u.x, u.y + 1 + (k - 1) * 0.2, u.z, 1, 0, 0, 0, st, ct, r * 0.8, tete - 1.5, tete, 0.32, 0xFFFFFF, 0xA8C4E0, a, voile ? 0.4f : 1);
                }
                cercleSol(u.x, u.y + 0.04, u.z, r, 0.03, 0xB8B3AA, a * 0.4f);
            }
            case "avatar" -> {
                // cercle de sang sous ses pieds : vif 1,2 s puis il reste à peine, en battant, jusqu'à la fin
                float a = t < 1.2f ? Math.min(1, t / 0.15f) : 0.3f + 0.15f * (float) Math.sin(t * 6);
                if (t > d - 0.5f) a *= Math.max(0, (d - t) / 0.5f);
                double y = u.y + 0.04;
                cercleSol(u.x, y, u.z, 1.6, 0.06, 0xFF1E1E, a);
                cercleSol(u.x, y, u.z, 1.42, 0.025, 0xFF5050, a * 0.8f);
                runesSol(u.x, y, u.z, 1.15, 8, -t * 2, 0.11, 0.025, 0xFF5050, a);
                cadreSol(u.x, y, u.z, 0.7, t * 3, 0.035, 0xC0101E, a);
                if (!voile) halo(u.x, y + 0.1, u.z, 1.2, 0xFF1E1E, a * 0.15f);
            }
            default -> { }
        }
    }

    /** Un cercle fin à plat (rayon r, épaisseur w), avec sa lueur. */
    private void cercleSol(double x, double y, double z, double r, double w, int coul, float a) {
        if (a <= 0.01f || r <= 0) return;
        anneauDessin(x, y, z, 1, 0, 0, 0, 0, 1, r, w, coul, a);
    }

    /** Un cadre carré à plat (demi-côté r), en traits fins, tourné de rot. */
    private void cadreSol(double x, double y, double z, double r, double rot, double w, int coul, float a) {
        if (a <= 0.01f || r <= 0) return;
        double[][] coins = new double[4][2];
        for (int i = 0; i < 4; i++) {
            double b = rot + Math.PI / 4 + i * Math.PI / 2, rr = r * Math.sqrt(2);
            coins[i][0] = x + Math.cos(b) * rr;
            coins[i][1] = z + Math.sin(b) * rr;
        }
        for (int i = 0; i < 4; i++) {
            double[] p = coins[i], q = coins[(i + 1) % 4];
            trait2(p[0], y, p[1], q[0], y, q[1], true, w, coul, a);
        }
    }

    /** n runes tracées au sol sur un cercle, lisibles de l'extérieur, tournées de rot. */
    private void runesSol(double x, double y, double z, double r, int n, double rot, double s, double w, int coul, float a) {
        if (a <= 0.01f) return;
        for (int k = 0; k < n; k++) {
            double b = rot + k * Math.PI * 2 / n;
            double cx0 = x + Math.cos(b) * r, cz0 = z + Math.sin(b) * r;
            double tx = -Math.sin(b), tz = Math.cos(b), rx = Math.cos(b), rz = Math.sin(b);   // tangente, rayon
            float[][][] rune = RUNES[(k * 7 + 3) % RUNES.length];
            for (float[][] ligne : rune) {
                for (int i = 0; i + 1 < ligne.length; i++) {
                    double u0 = ligne[i][0] * s, v0 = -ligne[i][1] * s, u1 = ligne[i + 1][0] * s, v1 = -ligne[i + 1][1] * s;
                    trait2(cx0 + tx * u0 + rx * v0, y, cz0 + tz * u0 + rz * v0, cx0 + tx * u1 + rx * v1, y, cz0 + tz * u1 + rz * v1, true, w, coul, a);
                }
            }
        }
    }

    /** Un trait net entre deux points (à plat ou face à la caméra) : lueur large et pâle, cœur fin et franc. */
    private void trait2(double x0, double y0, double z0, double x1, double y1, double z1, boolean plat, double w, int coul, float a) {
        if (plat) {
            if (voile) {
                rubanN(x0, y0, z0, x1, y1, z1, 0, 1, 0, w, w, coul, a * 0.5f, coul, a * 0.5f);
            } else {
                rubanN(x0, y0 + 0.002, z0, x1, y1 + 0.002, z1, 0, 1, 0, w * 3, w * 3, coul, a * 0.25f, coul, a * 0.25f);
                rubanN(x0, y0 + 0.004, z0, x1, y1 + 0.004, z1, 0, 1, 0, w, w, mel(coul, 0xFFFFFF, 0.35f), a, mel(coul, 0xFFFFFF, 0.35f), a);
            }
        } else {
            if (voile) {
                ruban(x0, y0, z0, x1, y1, z1, w, w, coul, a * 0.4f, coul, a * 0.4f);
            } else {
                ruban(x0, y0, z0, x1, y1, z1, w * 2.6, w * 2.6, coul, a * 0.3f, coul, a * 0.3f);
                ruban(x0, y0, z0, x1, y1, z1, w * 0.4, w * 0.4, 0xFFFFFF, a * 0.85f, 0xFFFFFF, a * 0.85f);
                ruban(x0, y0, z0, x1, y1, z1, w, w, coul, a, coul, a);
            }
        }
    }

    /** Une colonne verticale de lumière face à la caméra (de y0 à y1, large de l), lueur seulement. */
    private void colonne(double x, double y0, double y1, double z, double l, int coul, float a) {
        if (voile || a <= 0.01f || y1 <= y0) return;
        double dx = x - cx, dz = z - cz, n = Math.sqrt(dx * dx + dz * dz);
        double rx = n < 1e-4 ? 1 : -dz / n * l / 2, rz = n < 1e-4 ? 0 : dx / n * l / 2;
        int tranches = 8;
        for (int i = 0; i < tranches; i++) {
            double ya = y0 + (y1 - y0) * i / tranches, yb = y0 + (y1 - y0) * (i + 1) / tranches;
            float aa = a * bout(i / (float) tranches), ab = a * bout((i + 1) / (float) tranches);
            // bords transparents : deux moitiés, du centre (plein) au bord (rien)
            v(x - rx, ya, z - rz, coul, 0);
            v(x, ya, z, coul, aa);
            v(x, yb, z, coul, ab);
            v(x - rx, yb, z - rz, coul, 0);
            v(x, ya, z, coul, aa);
            v(x + rx, ya, z + rz, coul, 0);
            v(x + rx, yb, z + rz, coul, 0);
            v(x, yb, z, coul, ab);
            quads += 2;
        }
    }

    /** L'Épée de l'Aube : une épée de lumière pointe en bas (pointe en y), face à la caméra, aux formes lisses. */
    private void epee(double x, double y, double z, double e, float a) {
        if (a <= 0.01f) return;
        double dx = x - cx, dz = z - cz, n = Math.sqrt(dx * dx + dz * dz);
        double sx = n < 1e-4 ? 1 : -dz / n, sz = n < 1e-4 ? 0 : dx / n;   // côté, face à la caméra
        double lame = 3.2 * e, w = 0.22 * e;
        float av = voile ? 0.45f : 1;
        // la lame : pointe effilée puis lame droite, bord doré et cœur blanc
        for (int k = 0; k < 2; k++) {
            double l = k == 0 ? w : w * 0.4;
            int coul = k == 0 ? OR : 0xFFFFFF;
            float al = (k == 0 ? 0.7f : 1) * a * av;
            quad(x, y, z, x, y, z, x + sx * l, y + 0.6 * e, z + sz * l, x - sx * l, y + 0.6 * e, z - sz * l, coul, al);
            quad(x - sx * l, y + 0.6 * e, z - sz * l, x + sx * l, y + 0.6 * e, z + sz * l, x + sx * l, y + lame, z + sz * l, x - sx * l, y + lame, z - sz * l, coul, al);
        }
        // garde en losange allongé, poignée, pommeau
        double g = y + lame + 0.12 * e;
        quad(x - sx * 0.75 * e, g, z - sz * 0.75 * e, x, g - 0.14 * e, z, x + sx * 0.75 * e, g, z + sz * 0.75 * e, x, g + 0.14 * e, z, 0xFFE6A0, a * 0.9f * av);
        double gw = 0.08 * e;
        quad(x - sx * gw, g, z - sz * gw, x + sx * gw, g, z + sz * gw, x + sx * gw, g + 0.85 * e, z + sz * gw, x - sx * gw, g + 0.85 * e, z - sz * gw, 0xE0A030, a * 0.8f * av);
        double p = g + 0.95 * e;
        quad(x - sx * 0.16 * e, p, z - sz * 0.16 * e, x, p - 0.16 * e, z, x + sx * 0.16 * e, p, z + sz * 0.16 * e, x, p + 0.16 * e, z, 0xFFE6A0, a * av);
        if (!voile) halo(x, y + lame * 0.5, z, 1.4 * e, OR, a * 0.3f);
    }

    private static float bout(float f) {
        return Math.min(1, Math.min(f * 8, (1 - f) * 2.5f));
    }

    // ================================================================== vie des formes

    private Grain grain(int forme, double x, double y, double z) {
        if (grains.size() >= MAX) return null;
        Grain g = new Grain();
        g.forme = forme;
        g.x = x;
        g.y = y;
        g.z = z;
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
            g.rot += g.vr * dt;
            if (g.pose) continue;
            g.vy += g.g * dt;
            if (g.fr > 0) {
                double f = Math.exp(-g.fr * dt);
                g.vx *= f;
                g.vy *= f;
                g.vz *= f;
            }
            if (!Float.isNaN(g.balance)) {
                double b = Math.sin(g.age * 4 + g.balance) * 0.5 * dt;
                g.x += b;
                g.z += b * 0.5;
            }
            double ny = g.y + g.vy * dt;
            g.x += g.vx * dt;
            g.z += g.vz * dt;
            if (g.rebond >= 0 && g.vy < 0 && monde != null) {
                double s = solSous(monde, g.x, g.y, g.z);
                if (!Double.isNaN(s) && ny < s + 0.03) {
                    ny = s + 0.03;
                    if (g.tache) {
                        // la goutte s'écrase : elle reste à plat, s'étale un peu et s'efface
                        g.pose = true;
                        g.vx = g.vy = g.vz = 0;
                        g.age = 0;
                        g.vie = 1.2f;
                        ny = s + 0.012;
                    } else {
                        g.vy = -g.vy * g.rebond;
                        g.vx *= 0.5;
                        g.vz *= 0.5;
                        g.vr *= 0.5f;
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
    /** Passe en cours : voile (mélange ordinaire, pour les fonds clairs et ce qui ne brille pas) ou lueur (ajoutée). */
    private boolean voile;
    private ClientLevel mondeDessin;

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
        mondeDessin = monde;
        for (int passe = 0; passe < 2; passe++) {
            voile = passe == 0;
            c = tampons.getBuffer(voile ? RenduVorace.VOILE : RenduVorace.LUEUR);
            for (Ultime u : ultimes) dessiner(u);
            for (Grain g : grains) {
                if (g.deb > 0 || g.age <= 0) continue;
                boolean lum = g.lum && !g.pose;
                if (!voile && !lum) continue;
                dessiner(g, lum);
            }
        }
    }

    private static float ease(float k) {
        float u = 1 - k;
        return 1 - u * u * u;
    }

    /** Une forme. Lumineuse : lueur ajoutée (passe lueur) et cœur discret dans la passe voile ; sinon voile seulement. */
    private void dessiner(Grain g, boolean lum) {
        float k = Math.min(1, g.age / g.vie);
        float fade = k > 0.65f ? (1 - k) / 0.35f : 1;
        float av = voile && lum ? 0.4f : 1;     // dans le voile, une forme lumineuse ne pose qu'un cœur pâle
        boolean lueur = !voile;
        double x = g.x, y = g.y, z = g.z;
        if (g.devant > 0) {
            double dx = cx - x, dy = cy - y, dz = cz - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > 1e-4) {
                double p = Math.min(g.devant, d * 0.5) / d;
                x += dx * p;
                y += dy * p;
                z += dz * p;
            }
        }
        switch (g.forme) {
            case TRAIT -> {
                double vx = g.vx, vy = g.vy, vz = g.vz, n = Math.sqrt(vx * vx + vy * vy + vz * vz);
                if (n < 0.3) { vx = g.ax; vy = g.ay; vz = g.az; n = 1; }
                double l = g.l * (1 - k * 0.6);
                double tx = x - vx / n * l, ty = y - vy / n * l, tz = z - vz / n * l;
                if (lueur) ruban(x, y, z, tx, ty, tz, g.w * 2.4, g.w * 0.6, g.c2, 0.45f * fade, g.c2, 0);
                ruban(x, y, z, tx, ty, tz, g.w * 0.8, 0, g.c, fade * av, g.c, 0);
            }
            case ECLAT -> {
                double s = g.s0;
                if (g.pose) {
                    // tache au sol : un hexagone plat qui s'étale un peu
                    double r = s * (1.1 + 0.4 * Math.min(1, k * 4));
                    for (int i = 0; i < 6; i++) {
                        double a0 = g.rot * 0.2 + i * Math.PI / 3, a1 = a0 + Math.PI / 3;
                        double sy = i % 2 == 0 ? 1 : 0.75;
                        quad(x, y, z, x, y, z, x + Math.cos(a0) * r, y, z + Math.sin(a0) * r * sy, x + Math.cos(a1) * r, y, z + Math.sin(a1) * r * sy,
                            eclaire(g.c2, x, y, z), 0.85f * fade);
                    }
                    return;
                }
                // triangle de verre qui tourne dans un plan qui bascule
                double rot = g.rot, b = rot * 0.7, cb = Math.cos(b), sb = Math.sin(b);
                double e1x = g.bx * cb + g.ax * sb, e1y = g.by * cb + g.ay * sb, e1z = g.bz * cb + g.az * sb;
                // e2 = axe × e1
                double e2x = g.ay * e1z - g.az * e1y, e2y = g.az * e1x - g.ax * e1z, e2z = g.ax * e1y - g.ay * e1x;
                double[] ang = {rot, rot + 2.3, rot + 4};
                double[] ray = {s, s * 0.6, s * 0.75};
                double[] p = new double[9];
                for (int i = 0; i < 3; i++) {
                    double ca = Math.cos(ang[i]) * ray[i], sa = Math.sin(ang[i]) * ray[i] * (i == 0 ? 0.9 : 0.6);
                    p[i * 3] = x + e1x * ca + e2x * sa;
                    p[i * 3 + 1] = y + e1y * ca + e2y * sa;
                    p[i * 3 + 2] = z + e1z * ca + e2z * sa;
                }
                int c0 = g.c, c1 = g.c2;
                if (!lum) {
                    c0 = eclaire(c0, x, y, z);
                    c1 = eclaire(c1, x, y, z);
                }
                float al = fade * av;
                v(p[0], p[1], p[2], c0, al);
                v(p[3], p[4], p[5], c1, al * (lum ? 0.75f : 1));
                v(p[6], p[7], p[8], c1, al * (lum ? 0.75f : 1));
                v(p[6], p[7], p[8], c1, al * (lum ? 0.75f : 1));
                quads++;
                if (lueur) halo(x, y, z, s * 2.2, g.c2, 0.3f * fade);
            }
            case LIGNE -> {
                double l = g.l * (0.85 + 0.15 * ease(Math.min(1, k * 4))), w = g.w * (1 - k * 0.7);
                double ca = Math.cos(g.rot), sa = Math.sin(g.rot);
                double ux = gauche.x * ca + haut.x * sa, uy = gauche.y * ca + haut.y * sa, uz = gauche.z * ca + haut.z * sa;
                double ax = x + ux * l / 2, ay = y + uy * l / 2, az = z + uz * l / 2, bx = x - ux * l / 2, by = y - uy * l / 2, bz = z - uz * l / 2;
                if (lueur) {
                    ruban(bx, by, bz, x, y, z, 0, w * 2.8, g.c, 0, g.c, 0.6f * fade);
                    ruban(x, y, z, ax, ay, az, w * 2.8, 0, g.c, 0.6f * fade, g.c, 0);
                }
                ruban(bx, by, bz, x, y, z, 0, w, g.c, fade * av, g.c, fade * av);
                ruban(x, y, z, ax, ay, az, w, 0, g.c, fade * av, g.c, fade * av);
                float co = fade * (k < 0.25f ? 1 : 0.6f) * av;
                ruban(bx, by, bz, x, y, z, 0, w * 0.4, 0xFFE0E0, co, 0xFFE0E0, co);
                ruban(x, y, z, ax, ay, az, w * 0.4, 0, 0xFFE0E0, co, 0xFFE0E0, co);
            }
            case ARC -> {
                // croissant : plein les premières images, puis il s'amincit en trait
                float ep = (float) (g.w * (k < 0.12f ? 1 : Math.max(0.08, 1 - (k - 0.12) / 0.6)));
                float montre = Math.min(1, k / 0.15f);
                double a1 = g.r0 + (g.r1 - g.r0) * ease(montre);
                arc(x, y, z, g.ax, g.ay, g.az, g.bx, g.by, g.bz, g.s0, g.r0, a1, ep, g.c, g.c2, fade, av);
            }
            case ANNEAU -> {
                double r = g.r0 + (g.r1 - g.r0) * ease(k), w = g.w * (1 - k * 0.6);
                if (g.plat) {
                    anneauDessinBrut(x, y, z, 1, 0, 0, 0, 0, 1, r, w, g.c, fade * av, lueur);
                } else {
                    anneauDessinBrut(x, y, z, gauche.x, gauche.y, gauche.z, haut.x, haut.y, haut.z, r, w, g.c, fade * av, lueur);
                }
            }
            case ETOILE -> {
                double s = g.s0 * (g.scint ? (0.6 + 0.4 * Math.abs(Math.sin(g.age * 9 + g.x * 7))) : (1 - k * 0.5));
                if (lueur) halo(x, y, z, s * 0.8, g.c2, 0.5f * fade);
                float al = fade * av;
                losange(x, y, z, s, s * 0.07, 0, g.c, al);
                losange(x, y, z, s * 0.07, s, 0, g.c, al);
                losange(x, y, z, s * 0.45, s * 0.05, Math.PI / 4, g.c, al * 0.8f);
                losange(x, y, z, s * 0.45, s * 0.05, -Math.PI / 4, g.c, al * 0.8f);
            }
            case BOUFFEE -> {
                double s = g.s0 + (g.s1 - g.s0) * ease(k);
                float al = g.a * (1 - k);
                double rot = g.rot;
                int coul = eclaire(g.c, x, y, z);
                double[] px = new double[6], py = new double[6];
                for (int i = 0; i < 6; i++) {
                    double a = rot + i * Math.PI / 3;
                    px[i] = Math.cos(a) * s;
                    py[i] = Math.sin(a) * s * 0.85;
                }
                for (int i = 0; i < 6; i++) {
                    int j = (i + 1) % 6;
                    // facettes : le haut plus clair, le bas plus sombre
                    double milieu = (py[i] + py[j]) / 2 / Math.max(1e-4, s);
                    float f = (float) Math.min(1.2, 0.8 + 0.35 * milieu);
                    int cf = f >= 1 ? mel(coul, 0xFFFFFF, f - 1) : mel(0, coul, f);
                    double ix = x - gauche.x * px[i] + haut.x * py[i], iy = y - gauche.y * px[i] + haut.y * py[i], iz = z - gauche.z * px[i] + haut.z * py[i];
                    double jx = x - gauche.x * px[j] + haut.x * py[j], jy = y - gauche.y * px[j] + haut.y * py[j], jz = z - gauche.z * px[j] + haut.z * py[j];
                    quad(x, y, z, x, y, z, ix, iy, iz, jx, jy, jz, cf, al);
                }
            }
            case FLAMME -> {
                double s = g.s0 * (1 - k * 0.7), h = s * 2.2;
                int coeur = k < 0.3f ? g.c : k < 0.65f ? g.c2 : g.c3;
                if (lueur) {
                    flammeForme(x, y, z, s * 0.55, h, s * 0.5, g.c2, 0.8f * fade);
                    halo(x, y + h * 0.2, z, s * 1.4, g.c2, 0.25f * fade);
                }
                flammeForme(x, y, z, s * 0.25, h * 0.7, s * 0.25, coeur, fade * av);
            }
            case TRACE -> {
                double s = g.s0;
                if (g.bat) {
                    double b = Math.sin(Math.min(1, g.age / 0.7) * Math.PI * 2);
                    s *= 1 + Math.max(0, b) * 0.35;
                }
                for (float[][] ligne : g.pts) {
                    for (int i = 0; i + 1 < ligne.length; i++) {
                        // x à droite (= -gauche), y vers le bas (= -haut)
                        double u0 = ligne[i][0] * s, v0 = ligne[i][1] * s, u1 = ligne[i + 1][0] * s, v1 = ligne[i + 1][1] * s;
                        double x0 = x - gauche.x * u0 - haut.x * v0, y0 = y - gauche.y * u0 - haut.y * v0, z0 = z - gauche.z * u0 - haut.z * v0;
                        double x1 = x - gauche.x * u1 - haut.x * v1, y1 = y - gauche.y * u1 - haut.y * v1, z1 = z - gauche.z * u1 - haut.z * v1;
                        trait2(x0, y0, z0, x1, y1, z1, false, g.w, g.c, fade);
                    }
                }
            }
            case ZIG -> {
                long graine = g.zig * 0x9E3779B97F4A7C15L + (long) (g.age / 0.04);
                double px = x, py = y, pz = z;
                double seg = g.l / 7;
                for (int i = 0; i < 7; i++) {
                    graine = graine * 6364136223846793005L + 1442695040888963407L;
                    double an = g.rot + (((graine >>> 33) & 0xFF) / 255.0 - 0.5) * 1.4;
                    double nx = px + (gauche.x * Math.cos(an) + haut.x * Math.sin(an)) * seg;
                    double ny = py + (gauche.y * Math.cos(an) + haut.y * Math.sin(an)) * seg;
                    double nz = pz + (gauche.z * Math.cos(an) + haut.z * Math.sin(an)) * seg;
                    if (lueur) ruban(px, py, pz, nx, ny, nz, 0.05, 0.05, g.c2, fade, g.c2, fade);
                    ruban(px, py, pz, nx, ny, nz, 0.02, 0.02, g.c, fade * av, g.c, fade * av);
                    px = nx;
                    py = ny;
                    pz = nz;
                }
            }
            default -> { }
        }
    }

    /** Un croissant lisse : arc de rayon R dans le plan (avant, côté), de l'angle a0 à a1, effilé aux deux bouts. */
    private void arc(double x, double y, double z, double fx, double fy, double fz, double sx, double sy, double sz, double R,
                     double a0, double a1, double ep, int c, int c2, float fade, float av) {
        int n = 32;
        for (int i = 0; i < n; i++) {
            double f0 = i / (double) n, f1 = (i + 1) / (double) n;
            double b0 = a0 + (a1 - a0) * f0, b1 = a0 + (a1 - a0) * f1;
            double e0 = ep * Math.pow(Math.sin(Math.PI * Math.min(1, f0 * 1.05)), 0.7);
            double e1 = ep * Math.pow(Math.sin(Math.PI * Math.min(1, f1 * 1.05)), 0.7);
            float al0 = fade * (float) (0.35 + 0.65 * f0), al1 = fade * (float) (0.35 + 0.65 * f1);
            double d0x = fx * Math.cos(b0) + sx * Math.sin(b0), d0y = fy * Math.cos(b0) + sy * Math.sin(b0), d0z = fz * Math.cos(b0) + sz * Math.sin(b0);
            double d1x = fx * Math.cos(b1) + sx * Math.sin(b1), d1y = fy * Math.cos(b1) + sy * Math.sin(b1), d1z = fz * Math.cos(b1) + sz * Math.sin(b1);
            if (!voile) {
                v(x + d0x * R, y + d0y * R, z + d0z * R, c2, al0 * 0.55f);
                v(x + d1x * R, y + d1y * R, z + d1z * R, c2, al1 * 0.55f);
                v(x + d1x * (R - e1), y + d1y * (R - e1), z + d1z * (R - e1), c2, 0);
                v(x + d0x * (R - e0), y + d0y * (R - e0), z + d0z * (R - e0), c2, 0);
                quads++;
            }
            double k0 = R - e0 * 0.25, k1 = R - e1 * 0.25;
            v(x + d0x * R, y + d0y * R, z + d0z * R, c, al0 * av);
            v(x + d1x * R, y + d1y * R, z + d1z * R, c, al1 * av);
            v(x + d1x * k1, y + d1y * k1, z + d1z * k1, c, al1 * av * 0.6f);
            v(x + d0x * k0, y + d0y * k0, z + d0z * k0, c, al0 * av * 0.6f);
            quads++;
        }
    }

    /** Un anneau fin dans le plan (e1, e2), avec sa lueur dans la passe lueur. */
    private void anneauDessin(double x, double y, double z, double e1x, double e1y, double e1z, double e2x, double e2y, double e2z,
                              double r, double w, int coul, float a) {
        anneauDessinBrut(x, y, z, e1x, e1y, e1z, e2x, e2y, e2z, r, w, coul, voile ? a * 0.45f : a, !voile);
    }

    private void anneauDessinBrut(double x, double y, double z, double e1x, double e1y, double e1z, double e2x, double e2y, double e2z,
                                  double r, double w, int coul, float a, boolean lueur) {
        if (a <= 0.01f || r <= 0) return;
        int n = (int) Math.max(24, Math.min(96, r * 24));
        double gw = lueur ? w * 3 : 0;
        for (int i = 0; i < n; i++) {
            double b0 = i * Math.PI * 2 / n, b1 = (i + 1) * Math.PI * 2 / n;
            double c0 = Math.cos(b0), s0 = Math.sin(b0), c1 = Math.cos(b1), s1 = Math.sin(b1);
            double d0x = e1x * c0 + e2x * s0, d0y = e1y * c0 + e2y * s0, d0z = e1z * c0 + e2z * s0;
            double d1x = e1x * c1 + e2x * s1, d1y = e1y * c1 + e2y * s1, d1z = e1z * c1 + e2z * s1;
            if (lueur) {
                // lueur : du trait vers l'extérieur et vers l'intérieur, en fondu
                double ro = r + gw / 2, ri = Math.max(0, r - gw / 2);
                v(x + d0x * r, y + d0y * r, z + d0z * r, coul, a * 0.35f);
                v(x + d1x * r, y + d1y * r, z + d1z * r, coul, a * 0.35f);
                v(x + d1x * ro, y + d1y * ro, z + d1z * ro, coul, 0);
                v(x + d0x * ro, y + d0y * ro, z + d0z * ro, coul, 0);
                v(x + d0x * ri, y + d0y * ri, z + d0z * ri, coul, 0);
                v(x + d1x * ri, y + d1y * ri, z + d1z * ri, coul, 0);
                v(x + d1x * r, y + d1y * r, z + d1z * r, coul, a * 0.35f);
                v(x + d0x * r, y + d0y * r, z + d0z * r, coul, a * 0.35f);
                quads += 2;
            }
            double ro = r + w / 2, ri = Math.max(0, r - w / 2);
            int cc = lueur ? mel(coul, 0xFFFFFF, 0.3f) : coul;
            v(x + d0x * ri, y + d0y * ri, z + d0z * ri, cc, a);
            v(x + d1x * ri, y + d1y * ri, z + d1z * ri, cc, a);
            v(x + d1x * ro, y + d1y * ro, z + d1z * ro, cc, a);
            v(x + d0x * ro, y + d0y * ro, z + d0z * ro, cc, a);
            quads++;
        }
    }

    /** Un losange face à la caméra : demi-largeur a (de côté), demi-hauteur b, tourné de rot. */
    private void losange(double x, double y, double z, double a, double b, double rot, int coul, float al) {
        double cr = Math.cos(rot), sr = Math.sin(rot);
        // u = droite tournée, w = haut tourné
        double ux = -gauche.x * cr + haut.x * sr, uy = -gauche.y * cr + haut.y * sr, uz = -gauche.z * cr + haut.z * sr;
        double wx = gauche.x * sr + haut.x * cr, wy = gauche.y * sr + haut.y * cr, wz = gauche.z * sr + haut.z * cr;
        v(x - ux * a, y - uy * a, z - uz * a, coul, al);
        v(x - wx * b, y - wy * b, z - wz * b, coul, al);
        v(x + ux * a, y + uy * a, z + uz * a, coul, al);
        v(x + wx * b, y + wy * b, z + wz * b, coul, al);
        quads++;
    }

    /** Une flamme en losange : pointe haute h, demi-largeur l, pointe basse b (face à la caméra, debout). */
    private void flammeForme(double x, double y, double z, double l, double h, double b, int coul, float a) {
        // debout : le haut du monde, le côté face à la caméra
        double dx = x - cx, dz = z - cz, n = Math.sqrt(dx * dx + dz * dz);
        double sx = n < 1e-4 ? -gauche.x : -dz / n, sz = n < 1e-4 ? -gauche.z : dx / n;
        v(x, y + h, z, coul, a * 0.6f);
        v(x + sx * l, y, z + sz * l, coul, a);
        v(x, y - b, z, coul, a);
        v(x - sx * l, y, z - sz * l, coul, a);
        quads++;
    }

    /** Un ruban face à la caméra du point 0 au point 1, épaisseur w0 → w1, couleur et opacité à chaque bout. */
    private void ruban(double x0, double y0, double z0, double x1, double y1, double z1, double w0, double w1, int c0, float a0, int c1, float a1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double mx = (x0 + x1) / 2 - cx, my = (y0 + y1) / 2 - cy, mz = (z0 + z1) / 2 - cz;
        // côté = direction × (vers la caméra)
        double sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        double n = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (n < 1e-9) return;
        sx /= n;
        sy /= n;
        sz /= n;
        bande(x0, y0, z0, x1, y1, z1, sx, sy, sz, w0, w1, c0, a0, c1, a1);
    }

    /** Un ruban couché dans le plan perpendiculaire à N (N = haut : à plat sur le sol). */
    private void rubanN(double x0, double y0, double z0, double x1, double y1, double z1, double nx, double ny, double nz,
                        double w0, double w1, int c0, float a0, int c1, float a1) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double sx = dy * nz - dz * ny, sy = dz * nx - dx * nz, sz = dx * ny - dy * nx;
        double n = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (n < 1e-9) return;
        sx /= n;
        sy /= n;
        sz /= n;
        bande(x0, y0, z0, x1, y1, z1, sx, sy, sz, w0, w1, c0, a0, c1, a1);
    }

    private void bande(double x0, double y0, double z0, double x1, double y1, double z1, double sx, double sy, double sz,
                       double w0, double w1, int c0, float a0, int c1, float a1) {
        if (a0 <= 0.003f && a1 <= 0.003f) return;
        double h0 = w0 / 2, h1 = w1 / 2;
        v(x0 - sx * h0, y0 - sy * h0, z0 - sz * h0, c0, a0);
        v(x0 + sx * h0, y0 + sy * h0, z0 + sz * h0, c0, a0);
        v(x1 + sx * h1, y1 + sy * h1, z1 + sz * h1, c1, a1);
        v(x1 - sx * h1, y1 - sy * h1, z1 - sz * h1, c1, a1);
        quads++;
    }

    private void quad(double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2,
                      double x3, double y3, double z3, int coul, float a) {
        if (a <= 0.003f) return;
        v(x0, y0, z0, coul, a);
        v(x1, y1, z1, coul, a);
        v(x2, y2, z2, coul, a);
        v(x3, y3, z3, coul, a);
        quads++;
    }

    /** Un halo doux face à la caméra (lueur seulement). */
    private void halo(double x, double y, double z, double r, int coul, float a) {
        if (a <= 0.003f || r <= 0) return;
        int n = 8;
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

    /** Ce qui ne brille pas prend la lumière du lieu (la fumée ne luit pas dans le noir). */
    private int eclaire(int coul, double x, double y, double z) {
        if (mondeDessin == null) return coul;
        mp.set(x, y, z);
        int l = mondeDessin.getMaxLocalRawBrightness(mp);
        return mel(0, coul, 0.3f + 0.7f * l / 15f);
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

    /** La direction qui s'éloigne du joueur le plus proche (celui qui frappe), un peu vers le haut. */
    private double[] loinDuJoueur(ClientLevel monde, double x, double y, double z) {
        Player j = monde == null ? null : monde.getNearestPlayer(x, y, z, 6, false);
        if (j == null) return new double[]{0, 1, 0};
        double dx = x - j.getX(), dy = y - j.getEyeY(), dz = z - j.getZ(), n = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (n < 1e-3) return new double[]{0, 1, 0};
        return new double[]{dx / n, dy / n + 0.3, dz / n};
    }

    /** Une direction autour de f (écart « ouverture »), de longueur l. */
    private double[] cone(double[] f, double ouverture, double l) {
        double[] s = sphere(ouverture);
        double x = f[0] + s[0], y = f[1] + s[1], z = f[2] + s[2], n = Math.sqrt(x * x + y * y + z * z);
        if (n < 1e-6) return sphere(l);
        return new double[]{x / n * l, y / n * l, z / n * l};
    }

    private static int rgb(Vector3f c) {
        int r = (int) Math.max(0, Math.min(255, c.x() * 255)), v = (int) Math.max(0, Math.min(255, c.y() * 255)), b = (int) Math.max(0, Math.min(255, c.z() * 255));
        return r << 16 | v << 8 | b;
    }

    private static int mel(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        int r = (int) (((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int v = (int) (((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = (int) ((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return r << 16 | v << 8 | bl;
    }
}

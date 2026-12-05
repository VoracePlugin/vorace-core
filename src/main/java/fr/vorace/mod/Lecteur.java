package fr.vorace.mod;

import fr.vorace.mod.Protocole.CoucheImage;
import fr.vorace.mod.Protocole.Image;
import fr.vorace.mod.Protocole.Liaison;
import fr.vorace.mod.Protocole.Pantin;
import fr.vorace.modeles.Animateur;
import fr.vorace.modeles.Animateur.Pose;
import fr.vorace.modeles.ModeleBB;
import fr.vorace.modeles.ModeleBB.Animation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Le cœur du mod client, sans Minecraft : il reçoit les messages de Vorace ({@link Protocole}) et calcule, à chaque image de
 * l'écran, la transformation de chaque entité d'affichage des modèles animés.
 *
 * Entre deux images du serveur (une tous les 1 à 4 tics), le temps de chaque animation continue d'avancer ici, à sa vitesse :
 * la pose est donc recalculée exactement sur la courbe de l'animation, 60 fois par seconde ou plus, et tous les morceaux
 * d'un modèle sortent du même calcul au même instant (ils ne se décollent plus les uns des autres). Les poids des fondus et
 * les angles (corps, tête) sont adoucis vers la dernière valeur reçue.
 */
public final class Lecteur {

    /** Ce que le mod sait du monde du jeu. */
    public interface Monde {
        /** Lacet du regard de l'entité à cet instant (degrés du jeu), ou NaN si elle n'est pas là. */
        float regard(int entite);

        /** Hauteur de la boîte de l'entité (blocs), ou NaN si elle n'est pas là. */
        float hauteur(int entite);
    }

    /** Reçoit la transformation d'une entité d'affichage (les objets passés sont réutilisés : les copier pour les garder). */
    public interface Poseur {
        void poser(int entite, Vector3f translation, Quaternionf gauche, Vector3f echelle, Quaternionf droite);
    }

    /** Au-delà de ce temps sans image du serveur (ns), le modèle n'est plus piloté : le jeu reprend les poses du serveur. */
    static final long PERIME_NS = 1_500_000_000L;
    /** Avance maximale du temps d'une animation sans nouvelle image (secondes). */
    static final double AVANCE_MAX = 0.6;
    /** Écart (secondes) entre le temps prévu ici et celui du serveur au-delà duquel on se recale d'un coup. */
    static final double ECART_SAUT = 0.12;
    /** Temps caractéristique (secondes) de l'adoucissement des poids et des angles. */
    static final double DOUCEUR = 0.045;

    private final Map<Integer, ModeleBB> squelettes = new HashMap<>();
    private final Map<Integer, Animation> animations = new HashMap<>();
    private final Map<Integer, Instance> instances = new HashMap<>();
    private long dernierDessinNs;
    private int piloteesDerniereImage;
    private boolean exact;

    /**
     * Mode de vérification : aucun adoucissement, chaque image du serveur est prise telle quelle. Sert aux essais qui
     * comparent les transformations calculées ici à celles que le serveur donne à ses entités.
     */
    public void exact(boolean oui) { exact = oui; }

    private static final class Couche {
        int anim;
        boolean partielle;
        /** Temps de l'animation à l'instant {@link #recuNs}, et sa vitesse (secondes d'animation par seconde). */
        double temps;
        float vitesse;
        long recuNs;
        float poids, poidsCible;
    }

    private static final class Instance {
        Pantin pantin;
        final Map<Integer, Liaison> liaisons = new HashMap<>();
        List<Couche> couches = new ArrayList<>();
        long derniereImageNs = Long.MIN_VALUE / 2;
        boolean premiere = true;
        float yaw, teteYaw, tetePitch, leve, inclinaison, ecartCorps, siege;
        float yawCible, teteYawCible, tetePitchCible, leveCible, inclinaisonCible, ecartCorpsCible;
        boolean aRegard;
        /** Fin d'un arrêt sur l'impact (ns) : jusque-là le temps des animations n'avance pas. */
        long finGelNs = Long.MIN_VALUE / 2;
    }

    /** Oublie tout (déconnexion). */
    public void vider() {
        squelettes.clear();
        animations.clear();
        instances.clear();
    }

    public int modeles() { return instances.size(); }
    public int animations() { return animations.size(); }
    /** Nombre de modèles pilotés à la dernière image dessinée. */
    public int pilotes() { return piloteesDerniereImage; }

    /** Vrai si cette entité d'affichage appartient à un modèle connu. */
    public boolean connue(int entite) {
        for (Instance i : instances.values()) if (i.liaisons.containsKey(entite)) return true;
        return false;
    }

    // ------------------------------------------------------------------ réception

    /**
     * Traite un message du serveur.
     * @param maintenantNs horloge (System.nanoTime) à l'arrivée du message
     */
    public void recevoir(byte[] message, long maintenantNs) throws IOException {
        switch (Protocole.type(message)) {
            case Protocole.SQUELETTE -> {
                Map.Entry<Integer, ModeleBB> e = Protocole.lireSquelette(message);
                squelettes.put(e.getKey(), e.getValue());
            }
            case Protocole.ANIMATION -> {
                Map.Entry<Integer, Animation> e = Protocole.lireAnimation(message);
                animations.put(e.getKey(), e.getValue());
            }
            case Protocole.PANTIN -> {
                Pantin p = Protocole.lirePantin(message);
                Instance i = instances.computeIfAbsent(p.instance(), k -> new Instance());
                i.pantin = p;
                // les entités d'affichage ont changé : on ne garde que les liaisons de celles qui existent encore
                java.util.Set<Integer> gardees = new java.util.HashSet<>();
                for (int e : p.entites()) gardees.add(e);
                i.liaisons.keySet().retainAll(gardees);
            }
            case Protocole.LIAISONS -> {
                Map.Entry<Integer, List<Liaison>> e = Protocole.lireLiaisons(message);
                Instance i = instances.get(e.getKey());
                if (i != null) for (Liaison l : e.getValue()) i.liaisons.put(l.entite(), l);
            }
            case Protocole.IMAGES -> {
                for (Image im : Protocole.lireImages(message)) {
                    Instance i = instances.get(im.instance());
                    if (i != null) image(i, im, maintenantNs);
                }
            }
            case Protocole.FIN -> instances.remove(Protocole.lireFin(message));
            case Protocole.GEL -> {
                int[] g = Protocole.lireGel(message);
                Instance i = instances.get(g[0]);
                if (i != null) geler(i, g[1], maintenantNs);
            }
            default -> { /* message d'une version plus récente : ignoré */ }
        }
    }

    private void image(Instance i, Image im, long ns) {
        boolean reprise = i.premiere || ns - i.derniereImageNs > PERIME_NS;
        List<Couche> nouvelles = new ArrayList<>(im.couches().size());
        for (int k = 0; k < im.couches().size(); k++) {
            CoucheImage c = im.couches().get(k);
            // la même couche qu'à l'image d'avant (même animation, même rôle) : son temps continue, corrigé en douceur
            Couche avant = null;
            if (!reprise) {
                for (Couche a : i.couches) {
                    if (a.anim == c.anim() && a.partielle == c.partielle() && !nouvelles.contains(a)) { avant = a; break; }
                }
            }
            Couche n = avant != null ? avant : new Couche();
            if (avant == null) {
                n.anim = c.anim();
                n.partielle = c.partielle();
                n.temps = c.temps();
                n.poids = c.poids();
            } else {
                double prevu = temps(i, n, ns);
                double ecart = c.temps() - prevu;
                Animation a = animations.get(n.anim);
                // animation en boucle : le serveur a pu repartir au début pendant que le temps d'ici dépasse la fin (ou l'inverse)
                if (a != null && a.duree() > 0 && Math.abs(ecart) > a.duree() / 2) ecart -= Math.rint(ecart / a.duree()) * a.duree();
                n.temps = exact || Math.abs(ecart) > ECART_SAUT ? c.temps() : prevu + ecart * 0.35;
            }
            n.recuNs = ns;
            n.vitesse = c.vitesse();
            n.poidsCible = c.poids();
            nouvelles.add(n);
        }
        i.couches = nouvelles;
        i.yawCible = im.yaw();
        i.teteYawCible = im.teteYaw();
        i.tetePitchCible = im.tetePitch();
        i.leveCible = im.leve();
        i.inclinaisonCible = im.inclinaison();
        i.siege = im.siege();
        i.aRegard = !Float.isNaN(im.regard());
        i.ecartCorpsCible = i.aRegard ? enDegres(im.yaw() - im.regard()) : 0f;
        if (reprise || exact) {
            i.yaw = i.yawCible;
            i.teteYaw = i.teteYawCible;
            i.tetePitch = i.tetePitchCible;
            i.leve = i.leveCible;
            i.inclinaison = i.inclinaisonCible;
            i.ecartCorps = i.ecartCorpsCible;
            for (Couche c : nouvelles) c.poids = c.poidsCible;
            i.finGelNs = Long.MIN_VALUE / 2;
        }
        i.premiere = false;
        i.derniereImageNs = ns;
    }

    /** Arrêt sur l'impact : les animations restent où elles en sont pendant {@code tics}. */
    private void geler(Instance i, int tics, long ns) {
        for (Couche c : i.couches) {
            c.temps = temps(i, c, ns);
            c.recuNs = ns;
        }
        i.finGelNs = ns + tics * 50_000_000L;
        // le serveur n'envoie pas d'image pendant l'arrêt : le modèle reste piloté jusqu'à la reprise
        i.derniereImageNs = Math.max(i.derniereImageNs, i.finGelNs);
    }

    /** Temps de l'animation d'une couche à l'instant ns. */
    private static double temps(Instance i, Couche c, long ns) {
        long depuis = Math.max(c.recuNs, i.finGelNs);
        double dt = Math.max(0, (ns - depuis) / 1e9);
        return c.temps + Math.min(dt, AVANCE_MAX) * c.vitesse;
    }

    // ------------------------------------------------------------------ dessin

    /**
     * Calcule l'image de tous les modèles pilotés et donne la transformation de chacune de leurs entités d'affichage.
     * @param maintenantNs horloge (System.nanoTime) de l'image de l'écran
     */
    public void dessiner(long maintenantNs, Monde monde, Poseur poseur) {
        double dt = dernierDessinNs == 0 ? 0 : Math.min(0.25, Math.max(0, (maintenantNs - dernierDessinNs) / 1e9));
        dernierDessinNs = maintenantNs;
        float k = (float) (1 - Math.exp(-dt / DOUCEUR));
        Vector3f t = new Vector3f(), e = new Vector3f();
        Quaternionf g = new Quaternionf();
        int pilotees = 0;
        for (Iterator<Instance> it = instances.values().iterator(); it.hasNext(); ) {
            Instance i = it.next();
            if (i.pantin == null || i.premiere || maintenantNs - i.derniereImageNs > PERIME_NS) continue;
            ModeleBB m = squelettes.get(i.pantin.modele());
            if (m == null) continue;
            // adoucissement vers les dernières valeurs reçues
            i.yaw += enDegres(i.yawCible - i.yaw) * k;
            i.teteYaw += (i.teteYawCible - i.teteYaw) * k;
            i.tetePitch += (i.tetePitchCible - i.tetePitch) * k;
            i.leve += (i.leveCible - i.leve) * k;
            i.inclinaison += (i.inclinaisonCible - i.inclinaison) * k;
            i.ecartCorps += enDegres(i.ecartCorpsCible - i.ecartCorps) * k;
            List<Animateur.Couche> couches = new ArrayList<>(i.couches.size());
            boolean complet = true;
            for (Couche c : i.couches) {
                c.poids += (c.poidsCible - c.poids) * k;
                Animation a = c.anim < 0 ? null : animations.get(c.anim);
                if (c.anim >= 0 && a == null) { complet = false; break; }   // animation pas encore reçue
                couches.add(new Animateur.Couche(a, temps(i, c, maintenantNs), c.poids, c.partielle));
            }
            if (!complet) continue;
            // pantin d'un joueur : son corps suit son regard tel qu'on le voit ici (sans attendre le serveur), avec l'écart
            // corps / regard que le serveur a décidé
            float yaw = i.yaw;
            if (i.aRegard && i.pantin.entiteBase() >= 0) {
                float regard = monde.regard(i.pantin.entiteBase());
                if (!Float.isNaN(regard)) yaw = regard + i.ecartCorps;
            }
            float taille = i.pantin.taille();
            Pose[] poses = Animateur.posesCompletes(m, couches, yaw, taille, i.teteYaw, i.tetePitch, i.leve);
            if (Math.abs(i.inclinaison) > 0.01f) poses = pencher(poses, i.inclinaison, yaw, taille);
            float siege = i.siege;
            if (siege != 0f && i.pantin.entiteBase() >= 0) {
                float h = monde.hauteur(i.pantin.entiteBase());
                if (!Float.isNaN(h)) siege = h;
            }
            for (Liaison l : i.liaisons.values()) {
                if (l.os() < 0 || l.os() >= poses.length || poses[l.os()] == null) continue;
                Protocole.poser(l, poses[l.os()], Protocole.avant(l.drapeaux(), siege, i.pantin.recul(), yaw), t, g, e);
                poseur.poser(l.entite(), t, g, e, l.droite());
            }
            pilotees++;
        }
        piloteesDerniereImage = pilotees;
    }

    /**
     * Penche le corps entier autour de la place du joueur (nage, vol) : même calcul que Vorace (Modeles.Instance.pencher).
     */
    public static Pose[] pencher(Pose[] poses, float degres, float yaw, float taille) {
        double r = Math.toRadians(yaw);
        Vector3f devant = new Vector3f((float) -Math.sin(r), 0f, (float) Math.cos(r));
        Vector3f axe = new Vector3f(0f, 1f, 0f).cross(devant).normalize();
        Quaternionf q = new Quaternionf().rotateAxis((float) Math.toRadians(degres), axe);
        Vector3f centre = new Vector3f(0f, 5f / 16f * taille, 0f);
        Pose[] res = new Pose[poses.length];
        for (int k = 0; k < poses.length; k++) {
            Pose p = poses[k];
            if (p == null) continue;
            res[k] = new Pose(new Vector3f(p.translation()).sub(centre).rotate(q).add(centre), new Quaternionf(q).mul(p.rotation()), p.echelle());
        }
        return res;
    }

    /** Angle ramené entre -180 et 180 degrés. */
    public static float enDegres(float a) {
        a %= 360f;
        if (a >= 180f) a -= 360f;
        if (a < -180f) a += 360f;
        return a;
    }
}

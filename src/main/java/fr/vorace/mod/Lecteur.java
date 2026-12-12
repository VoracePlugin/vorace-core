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

        /**
         * (0.8.4) Ce que le jeu calcule lui-même pour cette entité à cet instant : {lacet du corps, lacet de la tête, tangage de
         * la tête} (degrés du jeu), ou null. Le corps et la tête d'un joueur qui marche suivent alors exactement ceux du
         * jeu, image par image, au lieu des valeurs du serveur qui arrivent en retard (la tête « sautait » en tournant).
         */
        default float[] corpsTete(int entite) {
            return null;
        }

        /** (1.21.0) Le joueur de ce jeu : {x, y, z de l'œil, direction du regard}, ou null. */
        default double[] oeil() {
            return null;
        }

        /** (1.21.0) Entité du joueur de ce jeu, ou -1. */
        default int moi() {
            return -1;
        }

        /**
         * (1.21.0) Premier obstacle sur un segment (bloc, ou créature autre que le joueur de ce jeu, boîte grossie de
         * {@code rayon}) : {distance depuis le début, {@link Protocole#FIN_BLOC} ou {@link Protocole#FIN_CIBLE}}, ou null.
         */
        default double[] obstacle(double x, double y, double z, double dx, double dy, double dz, double longueur, double rayon) {
            return null;
        }
    }

    /** Reçoit la transformation d'une entité d'affichage (les objets passés sont réutilisés : les copier pour les garder). */
    public interface Poseur {
        void poser(int entite, Vector3f translation, Quaternionf gauche, Vector3f echelle, Quaternionf droite);

        /**
         * Un morceau d'un pantin dessiné par le mod (pas d'entité d'affichage dans le jeu) : à dessiner soi-même, avec cette
         * transformation, à la place d'un passager du porteur (ou à la place donnée, s'il n'est pas porté).
         */
        default void dessiner(Trace morceau, Vector3f translation, Quaternionf gauche, Vector3f echelle, Quaternionf droite) {}

        /**
         * Le corps d'un joueur à dessiner avec son vrai skin ({@link Corps#maillage}) : la pose de chaque os du squelette, dans
         * le repère du joueur (origine à ses pieds).
         *
         * @param modele clé du squelette ({@link #squelette}, {@link #peau})
         * @param base   entité du joueur
         * @param recul  décalage de la copie que le joueur voit de lui-même à la première personne (déjà tourné)
         * @param place  place du modèle s'il n'est pas porté par le joueur (caméra de cinéma), sinon null
         * @param teinte 0 : aucune, 1 : éclair blanc, 2 : rouge des dégâts
         */
        default void corps(int instance, int modele, int base, Pose[] poses, Vector3f recul, double[] place, int teinte) {}
    }

    /** Un morceau à dessiner par le mod lui-même (l'objet est réutilisé d'un appel à l'autre). */
    public static final class Trace {
        /** Numéro du morceau (entité du serveur, absente du jeu), numéro de son objet ({@link #objet}), réglage d'affichage. */
        public int entite, objet, contexte;
        /** {@link Protocole#SOI}, {@link Protocole#PORTE}, {@link Protocole#PREMIERE}. */
        public int drapeaux;
        /** Entité qui porte le modèle (le joueur), ou -1. */
        public int base;
        public boolean lumiere;
        /** Porté par le joueur : le morceau se pose sur lui, au sommet de sa boîte (comme un passager). */
        public boolean porte;
        /** Non porté : le modèle suit son entité de base si le jeu la connaît (un mob) ; sinon il est à la place x, y, z. */
        public boolean suitBase;
        /** Place du modèle quand le morceau n'est pas porté (NaN si elle n'est pas connue). */
        public double x, y, z;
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
    /** Corps des joueurs : les boîtes de chaque squelette de pantin (par clé de squelette). */
    private final Map<Integer, Corps.Peau> peaux = new HashMap<>();
    /** Objets des morceaux dessinés par le mod, tels que le serveur les a écrits. */
    private final Map<Integer, byte[]> objets = new HashMap<>();
    private final Trace trace = new Trace();
    private long dernierDessinNs;
    private int piloteesDerniereImage;
    private boolean exact;

    /**
     * Mode de vérification : aucun adoucissement, chaque image du serveur est prise telle quelle. Sert aux essais qui
     * comparent les transformations calculées ici à celles que le serveur donne à ses entités.
     */
    public void exact(boolean oui) { exact = oui; }

    /** Sans réponse du serveur au bout de ce temps (ns), un coup prédit s'efface. */
    static final long PREDICTION_NS = 700_000_000L;
    /** Avance maximale gardée sur le serveur après la confirmation d'un coup prédit (secondes). */
    static final double AVANCE_PREDITE = 0.6;
    /** Après la réponse du serveur, la main et le corps du jeu restent cachés ce temps (ns) : le temps qu'il les cache lui-même. */
    static final long CACHE_APRES_NS = 400_000_000L;

    /** Coups annoncés par le serveur ({@link Protocole#PREVU}), en temps d'ici. */
    private static final class Annonce {
        int instance, drapeaux;
        long memoireNs;
        /** {animation, début (ns), fin (ns, Long.MAX_VALUE : sans limite)} */
        final List<long[]> coups = new ArrayList<>();
        /** Le sort que lance chaque coup (null : aucun). */
        final List<Protocole.Sort> sorts = new ArrayList<>();
    }

    /** (1.21.0) Les sorts projetés dessinés par le mod. */
    private final Sorts sorts = new Sorts();
    /** (1.28.0) Les traînées des coups dessinées par le mod. */
    private final Rubans rubans = new Rubans();

    public Rubans rubans() {
        return rubans;
    }
    /** Entité du joueur de ce jeu (vue au dernier dessin). */
    private int moi = -1;

    public Sorts sorts() {
        return sorts;
    }

    /** Un coup parti ici au clic, avant la réponse du serveur. */
    private static final class Prediction {
        int instance, anim;
        long departNs;
        /** Le serveur a dit qu'il joue cette animation ({@link Protocole#DEPART}) : elle sera dans sa prochaine image. */
        boolean suivie;
    }

    private Annonce annonce;
    private Prediction prediction;
    /**
     * Coup parti ici dont le serveur a donné le départ, mais pas encore l'image, quand un clic suivant est déjà retenu
     * (rafale) : il reste dessiné d'ici et sera confirmé par son image.
     */
    private Prediction aConfirmer;
    /** Fin (ns) du temps pendant lequel la main et le corps du jeu restent cachés chez le joueur. */
    private long cacheJusquA = Long.MIN_VALUE / 2;
    private int predites, confirmees, abandonnees, corrigees;
    private double derniereAvance;

    private static final class Couche {
        int anim;
        boolean partielle;
        /** Temps de l'animation à l'instant {@link #recuNs}, et sa vitesse (secondes d'animation par seconde). */
        double temps;
        float vitesse;
        long recuNs;
        float poids, poidsCible;
        /** Avance (secondes) gardée sur le temps du serveur : animation partie ici au clic, avant sa réponse. */
        double avance;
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
        /** Part (0 à 1) du corps et de la tête pris au jeu plutôt qu'au serveur (mouvements de tous les jours). */
        float local;
        /** Dernières valeurs du jeu {corps, tête, tangage} (pour quitter ce mode en douceur). */
        float[] jeu;
        /** Fin d'un arrêt sur l'impact (ns) : jusque-là le temps des animations n'avance pas. */
        long finGelNs = Long.MIN_VALUE / 2;
        /** En veille : entités cachées par le serveur, plus d'images ; seul un coup prédit le pilote. */
        boolean veille;
        /** Pilotée à la dernière image dessinée. */
        boolean pilotee;
        /** Pantin dessiné par le mod : ses morceaux (par numéro d'entité du serveur) ; vide : entités d'affichage du jeu. */
        final Map<Integer, Protocole.Morceau> morceaux = new HashMap<>();
        /** Place du modèle quand il n'est pas porté par son joueur : la dernière reçue, celle d'avant, et quand. */
        double[] place, placeAvant;
        long placeNs, placeDureeNs;
        /** Le mod dessine le corps du joueur avec son vrai skin ; teinte du corps. */
        boolean corps;
        int teinte;
    }

    /** Le squelette de cette clé, ou null. */
    public ModeleBB squelette(int modele) {
        return squelettes.get(modele);
    }

    /** Les boîtes du corps pour ce squelette, ou null si elles ne sont pas arrivées. */
    public Corps.Peau peau(int modele) {
        return peaux.get(modele);
    }

    /** L'objet numéro {@code id} tel que le serveur l'a écrit (ItemStack.serializeAsBytes), ou null. */
    public byte[] objet(int id) {
        return objets.get(id);
    }

    /** Oublie tout (déconnexion). */
    public void vider() {
        sorts.vider();
        rubans.vider();
        squelettes.clear();
        animations.clear();
        instances.clear();
        objets.clear();
        peaux.clear();
        annonce = null;
        prediction = null;
        aConfirmer = null;
        cacheJusquA = Long.MIN_VALUE / 2;
    }

    // ------------------------------------------------------------------ coups prédits

    /**
     * Le joueur clique (attaque). Si le serveur a annoncé le coup que ce clic donnera, son animation part ici tout de suite.
     * @param surBloc le clic vise un bloc (il mine)
     * @return vrai si un coup est parti (ou partira : clic retenu juste avant le début de sa fenêtre)
     */
    public boolean clic(long ns, boolean surBloc) {
        Annonce a = annonce;
        if (a == null || (surBloc && (a.drapeaux & Protocole.PAS_SUR_BLOC) != 0)) return false;
        Instance i = instances.get(a.instance);
        if (i == null || i.pantin == null || !squelettes.containsKey(i.pantin.modele()) || i.liaisons.isEmpty()) return false;
        for (int k = 0; k < a.coups.size(); k++) {
            long[] c = a.coups.get(k);
            // la mémoire de clic ne vaut que pour le premier coup de l'annonce (la suite du combo en cours)
            if (ns < c[1] - (k == 0 ? a.memoireNs : 0) || ns > c[2] || !animations.containsKey((int) c[0])) continue;
            Prediction p = new Prediction();
            p.instance = a.instance;
            p.anim = (int) c[0];
            p.departNs = Math.max(ns, c[1]);
            if (prediction != null && prediction.suivie) aConfirmer = prediction;
            prediction = p;
            annonce = null;   // une annonce sert pour un seul clic : le serveur annonce la suite après chaque coup
            predites++;
            // le sort de ce coup part aussi d'ici, quand le geste le lance
            if (k < a.sorts.size() && a.sorts.get(k) != null) sorts.predire(p.departNs, a.sorts.get(k));
            return true;
        }
        return false;
    }

    /** Vrai tant que la main et le corps du jeu doivent rester cachés chez le joueur (coup prédit en cours). */
    public boolean cacheJoueur(long ns) {
        Prediction p = prediction;
        return aConfirmer != null || (p != null && ns >= p.departNs && ns - p.departNs <= PREDICTION_NS) || ns < cacheJusquA;
    }

    /**
     * Mouvements de tous les jours du pantin permanent (modèle des mouvements : repos, marche, course, saut, nage, objet tenu,
     * manger, viser, coup de bras du jeu...). Pendant ces mouvements-là, à la première personne, le joueur garde la main du
     * jeu (objets, carte, blocs comme d'habitude) ; seule une autre animation (compétence, combo, emote) montre les bras du corps.
     */
    static final java.util.Set<String> MOUVEMENTS = java.util.Set.of("repos", "marche", "course", "recul", "pas_droite", "pas_gauche",
        "accroupi", "accroupi_marche", "saut", "chute", "planer", "planer_avance", "nage", "ramper", "echelle", "assis", "dormir", "vol",
        "vrille", "tenir", "tenir_deux", "tenir_arme", "tenir_arme_deux", "tenir_deux_arme", "tenir_armes", "geste_main", "coup_arme",
        "coup_hache", "coup_poing", "manger", "boire", "viser_arc", "viser_arc_tenu", "tir_arc", "charger_arbalete", "viser_arbalete",
        "garde_bouclier", "viser_trident", "longue_vue", "cor", "brosse", "degat", "idle", "walk", "run", "mort");

    /** Mouvements du corps entier du pantin permanent (toujours sous ses autres gestes). */
    static final java.util.Set<String> DEPLACEMENTS = java.util.Set.of("repos", "marche", "course", "recul", "pas_droite", "pas_gauche",
        "accroupi", "accroupi_marche", "saut", "chute", "planer", "planer_avance", "nage", "ramper", "echelle", "assis", "dormir", "vol",
        "vrille", "idle", "walk", "run", "mort");

    /**
     * Mouvements debout où le corps et la tête d'un joueur se comportent comme dans le jeu (le jeu les calcule de son côté :
     * ils sont pris tels quels) ; « tenir… » : la main qui tient un objet ne change rien au corps.
     */
    static final java.util.Set<String> DEBOUT = java.util.Set.of("repos", "marche", "course", "recul", "pas_droite", "pas_gauche",
        "accroupi", "accroupi_marche", "saut", "chute", "idle", "walk", "run", "tenir", "tenir_deux", "tenir_arme",
        "tenir_arme_deux", "tenir_deux_arme", "tenir_armes");

    static boolean debout(String nom) {
        if (nom == null) return true;
        String n = nom.toLowerCase(java.util.Locale.ROOT).replaceAll("_(combat|blesse)$", "");
        if (n.endsWith("_gauche") && !n.equals("pas_gauche")) n = n.substring(0, n.length() - 7);
        return DEBOUT.contains(n) || n.startsWith("tenir_deux_mains") || (racine(n) instanceof String r && DEBOUT.contains(r));
    }

    /**
     * (1.23.0) Mouvement de base d'une variante selon l'arme tenue ou la posture : « marche_lance_ecu » → « marche »,
     * « accroupi_marche_epee » → « accroupi_marche » (le plus long début connu, coupé à un « _ »). Null si aucun.
     */
    static String racine(String n) {
        String mieux = null;
        for (int u = n.indexOf('_'); u > 0; u = n.indexOf('_', u + 1)) {
            String debut = n.substring(0, u);
            // la suite est un seul mot (posture, famille d'arme), avec « _ecu » au plus : « chute_du_titan » n'en est pas une
            if (MOUVEMENTS.contains(debut) && n.substring(u + 1).matches("[a-z0-9]+(_ecu)?")) mieux = debut;
        }
        return mieux;
    }

    /** (1.23.0) Coup du combo d'une arme (« coup_epee_2 », « coup_lance_ecu_1_haut »). */
    static boolean coupArme(String n) {
        return n.startsWith("coup_") && n.matches("coup_[a-z]+(_ecu)?_[0-9]+(_haut)?");
    }

    /**
     * (1.26.0, retour d'Antoine du 8 déc. : « les animations quand tu switches en première personne entre armé et pas armé, faut
     * les enlever ») : sortir ou ranger son arme se voit en F5, mais à la première personne c'est la main du jeu.
     */
    static boolean rangerArme(String n) {
        return n.startsWith("degainer_") || n.startsWith("rengainer_");
    }

    /** Vrai si cette animation est un mouvement de tous les jours (voir {@link #MOUVEMENTS}) ; « _gauche » et postures compris. */
    public static boolean mouvement(String nom) {
        if (nom == null) return true;
        String n = nom.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith("_gauche") && !n.equals("pas_gauche")) n = n.substring(0, n.length() - 7);
        // (1.26.0, Antoine : « quand je clique avec l'épée, je vois l'animation sur mon corps, mais pas en première personne »)
        // les coups du combo d'une arme ne sont plus des mouvements : on les voit à la première personne, arme comprise
        if (coupArme(n)) return false;
        if (MOUVEMENTS.contains(n) || n.startsWith("tenir_deux_mains") || rangerArme(n)) return true;
        // variante de posture ou d'arme : « marche_combat », « repos_blesse », « marche_lance_ecu », « mort_espadon »...
        return racine(n) != null;
    }

    /** Vrai si c'est un déplacement du corps entier (repos, marche...), variantes de posture et d'arme comprises. */
    static boolean deplacement(String nom) {
        String n = nom.toLowerCase(java.util.Locale.ROOT);
        if (DEPLACEMENTS.contains(n)) return true;
        String r = racine(n);
        return r != null && DEPLACEMENTS.contains(r);
    }

    /**
     * Vrai si le pantin du joueur {@code base} joue en ce moment autre chose que ses mouvements de tous les jours : une
     * compétence, un combo, une emote (ou un coup parti au clic, pour soi). C'est seulement alors que le joueur voit, à la
     * première personne, les bras de son corps animé à la place de la main du jeu.
     */
    public boolean geste(int base, long ns) {
        for (Instance i : instances.values()) {
            if (i.pantin == null || i.pantin.entiteBase() != base || i.veille) continue;
            boolean deplacement = false;
            for (Couche c : i.couches) {
                if (c.anim < 0 || Math.max(c.poids, c.poidsCible) < 0.05f) continue;
                Animation a = animations.get(c.anim);
                if (a == null) continue;
                if (!mouvement(a.nom())) return true;
                deplacement |= deplacement(a.nom());
            }
            // un pantin qui n'est pas permanent (sans repos ni marche dessous) n'est là que pour un geste : coup du jeu compris
            return !deplacement;
        }
        return false;
    }

    /** Coups prédits : {partis, confirmés par le serveur, abandonnés (le serveur n'a rien joué), corrigés (il a joué autre chose)}. */
    public int[] predictions() { return new int[]{predites, confirmees, abandonnees, corrigees}; }
    /** Avance (secondes) gagnée sur le serveur au dernier coup confirmé. */
    public double derniereAvance() { return derniereAvance; }
    /** Vrai si le serveur a annoncé un coup pour le prochain clic. */
    public boolean annonce() { return annonce != null; }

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
                i.morceaux.keySet().retainAll(gardees);
            }
            case Protocole.OBJET -> {
                Object[] o = Protocole.lireObjet(message);
                objets.put((Integer) o[0], (byte[]) o[1]);
            }
            case Protocole.PARTIES -> {
                Map.Entry<Integer, List<Protocole.Morceau>> e = Protocole.lireParties(message);
                Instance i = instances.get(e.getKey());
                if (i != null) for (Protocole.Morceau m : e.getValue()) i.morceaux.put(m.entite(), m);
            }
            case Protocole.PEAU -> {
                Map.Entry<Integer, Corps.Peau> e = Protocole.lirePeau(message);
                peaux.put(e.getKey(), e.getValue());
            }
            case Protocole.CORPS -> {
                int[] c = Protocole.lireCorps(message);
                Instance i = instances.get(c[0]);
                if (i != null) {
                    i.corps = true;
                    i.teinte = c[1];
                }
            }
            case Protocole.PLACE -> {
                double[] p = Protocole.lirePlace(message);
                Instance i = instances.get((int) p[0]);
                if (i != null) {
                    double[] nouvelle = {p[1], p[2], p[3]};
                    // le modèle glisse de sa place d'avant à la nouvelle, le temps qui sépare deux places (sauf grand saut)
                    double[] ici = i.place == null ? null : place(i, maintenantNs);
                    boolean saut = ici == null || Math.abs(ici[0] - p[1]) + Math.abs(ici[1] - p[2]) + Math.abs(ici[2] - p[3]) > 8;
                    i.placeAvant = saut ? nouvelle : ici;
                    i.placeDureeNs = Math.max(40_000_000L, Math.min(300_000_000L, maintenantNs - i.placeNs));
                    i.placeNs = maintenantNs;
                    i.place = nouvelle;
                }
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
            case Protocole.FIN -> {
                int id = Protocole.lireFin(message);
                instances.remove(id);
                if (prediction != null && prediction.instance == id) prediction = null;
                if (aConfirmer != null && aConfirmer.instance == id) aConfirmer = null;
            }
            case Protocole.VEILLE -> {
                int[] v = Protocole.lireVeille(message);
                Instance i = instances.get(v[0]);
                if (i != null) {
                    i.veille = true;
                    i.siege = Float.intBitsToFloat(v[1]);
                    i.couches = new ArrayList<>();
                    i.premiere = true;
                }
            }
            case Protocole.DEPART -> {
                int[] d = Protocole.lireDepart(message);
                Prediction p = prediction;
                if (aConfirmer != null && aConfirmer.instance == d[0]) {
                    // un nouveau départ avant l'image du coup d'avant : celui-là ne sera plus confirmé
                    aConfirmer = null;
                    cacheJusquA = maintenantNs + CACHE_APRES_NS;
                }
                if (p != null && p.instance == d[0]) {
                    if (p.anim == d[1]) p.suivie = true;
                    else {
                        // le serveur joue autre chose que le coup parti ici : on le suit
                        prediction = null;
                        corrigees++;
                        cacheJusquA = maintenantNs + CACHE_APRES_NS;
                    }
                }
            }
            case Protocole.PREVU -> {
                Protocole.Prevu p = Protocole.lirePrevu(message);
                // un coup parti ici attend encore la réponse du serveur : cette annonce a été écrite avant qu'il ne voie le
                // clic, elle est dépassée (la bonne suivra le départ du coup)
                if (prediction != null && !prediction.suivie) break;
                if (p.coups().isEmpty()) annonce = null;
                else {
                    Annonce a = new Annonce();
                    a.instance = p.instance();
                    a.drapeaux = p.drapeaux();
                    a.memoireNs = p.memoireMs() * 1_000_000L;
                    for (Protocole.Coup c : p.coups()) {
                        a.coups.add(new long[]{c.anim(), maintenantNs + c.debutMs() * 1_000_000L,
                            c.finMs() < 0 ? Long.MAX_VALUE : maintenantNs + c.finMs() * 1_000_000L});
                        a.sorts.add(c.sort());
                    }
                    annonce = a;
                }
            }
            case Protocole.SORT -> sorts.recevoir(Protocole.lireSort(message), maintenantNs, moi);
            case Protocole.SORT_FIN -> sorts.finir(Protocole.lireFinSort(message), maintenantNs);
            case Protocole.RUBAN -> rubans.recevoir(Protocole.lireRuban(message), maintenantNs);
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
        i.veille = false;
        // le serveur joue-t-il le coup parti ici au clic ? Alors son animation continue d'ici, avec son avance
        Prediction pr = aConfirmer != null && instances.get(aConfirmer.instance) == i ? aConfirmer
            : prediction != null && prediction.suivie && instances.get(prediction.instance) == i ? prediction : null;
        CoucheImage confirmee = null;
        if (pr != null) {
            for (CoucheImage c : im.couches()) if (c.anim() == pr.anim && !c.partielle()) { confirmee = c; break; }
        }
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
            if (c == confirmee) {
                double ici = Math.max(0, (ns - pr.departNs) / 1e9);
                n.anim = c.anim();
                n.partielle = false;
                n.avance = exact ? 0 : Math.max(0, Math.min(AVANCE_PREDITE, ici - c.temps()));
                n.temps = c.temps() + n.avance;
                n.poids = 1f;
                derniereAvance = n.avance;
            } else if (avant == null) {
                n.anim = c.anim();
                n.partielle = c.partielle();
                n.temps = c.temps();
                n.poids = c.poids();
            } else {
                double prevu = temps(i, n, ns);
                double ecart = c.temps() + n.avance - prevu;
                Animation a = animations.get(n.anim);
                // animation en boucle : le serveur a pu repartir au début pendant que le temps d'ici dépasse la fin (ou l'inverse)
                if (a != null && a.duree() > 0 && Math.abs(ecart) > a.duree() / 2) ecart -= Math.rint(ecart / a.duree()) * a.duree();
                n.temps = exact || Math.abs(ecart) > ECART_SAUT ? c.temps() + n.avance : prevu + ecart * 0.35;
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
        if (confirmee != null) {
            // les autres couches (fin du coup d'avant...) repartent de zéro : à l'écran il n'y avait que le coup prédit
            for (Couche c : nouvelles) if (c.anim != pr.anim || c.partielle) c.poids = 0f;
            if (pr == aConfirmer) aConfirmer = null;
            else prediction = null;
            confirmees++;
            cacheJusquA = Math.max(cacheJusquA, ns + CACHE_APRES_NS);
            if (reprise && !exact) {
                // sortie de veille : le corps était déjà tourné comme le regard, on ne saute que sur ce que la veille ignorait
                i.yaw = i.yawCible;
                i.ecartCorps = 0f;
                i.teteYaw = 0f;
                i.tetePitch = 0f;
                i.leve = 0f;
                i.inclinaison = 0f;
                reprise = false;
            }
        }
        if (reprise || exact) {
            i.yaw = i.yawCible;
            i.teteYaw = i.teteYawCible;
            i.tetePitch = i.tetePitchCible;
            i.leve = i.leveCible;
            i.inclinaison = i.inclinaisonCible;
            i.ecartCorps = i.ecartCorpsCible;
            for (Couche c : nouvelles) c.poids = c.poidsCible;
            i.finGelNs = Long.MIN_VALUE / 2;
        } else if (confirmee != null) i.finGelNs = Long.MIN_VALUE / 2;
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
        moi = monde.moi();
        sorts.avancer(maintenantNs, monde);
        float k = (float) (1 - Math.exp(-dt / DOUCEUR));
        Vector3f t = new Vector3f(), e = new Vector3f();
        Quaternionf g = new Quaternionf();
        int pilotees = 0;
        Prediction pr = prediction;
        if (pr != null && maintenantNs - pr.departNs > PREDICTION_NS) {
            // le serveur n'a pas joué ce coup (clic refusé, annonce dépassée) : le geste s'efface
            prediction = pr = null;
            abandonnees++;
            cacheJusquA = Long.MIN_VALUE / 2;
        }
        if (aConfirmer != null && maintenantNs - aConfirmer.departNs > PREDICTION_NS) {
            aConfirmer = null;
            abandonnees++;
        }
        // le coup dessiné d'ici : celui du dernier clic s'il est parti, sinon celui d'avant qui attend encore son image
        if (pr == null || maintenantNs < pr.departNs) pr = aConfirmer;
        Instance predite = pr == null ? null : instances.get(pr.instance);
        for (Iterator<Instance> it = instances.values().iterator(); it.hasNext(); ) {
            Instance i = it.next();
            ModeleBB m = i.pantin == null ? null : squelettes.get(i.pantin.modele());
            if (i == predite && m != null && animations.get(pr.anim) != null) {
                dessinerPrediction(i, m, pr, maintenantNs, monde, poseur, t, g, e);
                i.pilotee = true;
                pilotees++;
                continue;
            }
            if (m == null || i.veille || i.premiere || maintenantNs - i.derniereImageNs > PERIME_NS) {
                if (i.pilotee && i.veille && i.morceaux.isEmpty()) {
                    // elle n'est plus pilotée et le serveur la tient cachée : on la cache ici aussi (il ne renverra rien)
                    e.set(0f);
                    g.identity();
                    for (Liaison l : i.liaisons.values()) poseur.poser(l.entite(), t.set(0f), g, e, l.droite());
                }
                i.pilotee = false;
                continue;
            }
            i.pilotee = true;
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
                // (0.10.1, Antoine, 12 déc. : « il faudrait que la lame soit pas en train de partir en couille quand on passe
                // d'une animation à l'autre […] quand je saute ») : la première couche pleine est la base, toujours à son
                // poids entier. Quand un fondu en relançait un autre (repos → saut → chute), la couche qui devenait la base
                // gardait son poids adouci (0,6…) : elle se mélangeait avec la pose zéro du modèle, bras et poing tendus,
                // et l'arme tenue partait dans tous les sens pendant quelques images.
                float w = couches.isEmpty() && !c.partielle ? 1f : c.poids;
                couches.add(new Animateur.Couche(a, temps(i, c, maintenantNs), w, c.partielle));
            }
            if (!complet) continue;
            // pantin d'un joueur : son corps suit son regard tel qu'on le voit ici (sans attendre le serveur), avec l'écart
            // corps / regard que le serveur a décidé
            float yaw = i.yaw;
            float teteYaw = i.teteYaw, tetePitch = i.tetePitch;
            if (i.aRegard && i.pantin.entiteBase() >= 0) {
                float regard = monde.regard(i.pantin.entiteBase());
                if (!Float.isNaN(regard)) yaw = regard + i.ecartCorps;
                // (0.8.4) debout, sans geste : corps et tête exactement comme le jeu les calcule à cette image (le serveur les
                // envoie avec un ou deux tics de retard, adoucis séparément : la tête et le corps ne tournaient pas ensemble)
                boolean auJeu = true;
                for (Couche c : i.couches) {
                    if (c.anim < 0 || Math.max(c.poids, c.poidsCible) < 0.05f) continue;
                    Animation a = animations.get(c.anim);
                    if (a != null && !debout(a.nom())) { auJeu = false; break; }
                }
                float[] jeu = monde.corpsTete(i.pantin.entiteBase());
                if (jeu != null) i.jeu = jeu.clone();
                else jeu = i.jeu;
                i.local += ((auJeu && jeu != null ? 1f : 0f) - i.local) * k;
                if (i.local > 0.001f && jeu != null) {
                    float u = i.local;
                    float tj = Math.max(-75f, Math.min(75f, enDegres(jeu[1] - jeu[0])));
                    float pj = Math.max(-90f, Math.min(90f, jeu[2]));
                    yaw = yaw + enDegres(jeu[0] - yaw) * u;
                    teteYaw += (tj - teteYaw) * u;
                    tetePitch += (pj - tetePitch) * u;
                }
            }
            float taille = i.pantin.taille();
            Pose[] poses = Animateur.posesCompletes(m, couches, yaw, taille, teteYaw, tetePitch, i.leve);
            if (Math.abs(i.inclinaison) > 0.01f) poses = pencher(poses, i.inclinaison, yaw, taille);
            float siege = i.siege;
            if (siege != 0f && i.pantin.entiteBase() >= 0) {
                float h = monde.hauteur(i.pantin.entiteBase());
                if (!Float.isNaN(h)) siege = h;
            }
            for (Liaison l : i.liaisons.values()) {
                if (l.os() < 0 || l.os() >= poses.length || poses[l.os()] == null) continue;
                Protocole.poser(l, poses[l.os()], Protocole.avant(l.drapeaux(), siege, i.pantin.recul(), yaw), t, g, e);
                sortir(i, l, t, g, e, poseur);
            }
            if (i.corps) sortirCorps(i, poses, siege, yaw, poseur);
            pilotees++;
        }
        piloteesDerniereImage = pilotees;
    }

    /** Le coup parti au clic : son animation seule, le corps tourné comme le regard du joueur à l'instant même. */
    private void dessinerPrediction(Instance i, ModeleBB m, Prediction pr, long ns, Monde monde, Poseur poseur,
                                    Vector3f t, Quaternionf g, Vector3f e) {
        float yaw = i.yaw;
        int base = i.pantin.entiteBase();
        if (base >= 0) {
            float regard = monde.regard(base);
            if (!Float.isNaN(regard)) yaw = regard;
        }
        i.yaw = yaw;
        float taille = i.pantin.taille();
        List<Animateur.Couche> couches = List.of(new Animateur.Couche(animations.get(pr.anim), (ns - pr.departNs) / 1e9, 1f, false));
        Pose[] poses = Animateur.posesCompletes(m, couches, yaw, taille, 0f, 0f, 0f);
        float siege = i.siege;
        if (siege != 0f && base >= 0) {
            float h = monde.hauteur(base);
            if (!Float.isNaN(h)) siege = h;
        }
        for (Liaison l : i.liaisons.values()) {
            if (l.os() < 0 || l.os() >= poses.length || poses[l.os()] == null) continue;
            Protocole.poser(l, poses[l.os()], Protocole.avant(l.drapeaux(), siege, i.pantin.recul(), yaw), t, g, e);
            sortir(i, l, t, g, e, poseur);
        }
        if (i.corps) sortirCorps(i, poses, siege, yaw, poseur);
    }

    /** Place adoucie d'un modèle non porté à l'instant ns. */
    private static double[] place(Instance i, long ns) {
        if (i.placeAvant == null || i.placeDureeNs <= 0) return i.place;
        double f = Math.max(0, Math.min(1, (ns - i.placeNs) / (double) i.placeDureeNs));
        return new double[]{i.placeAvant[0] + (i.place[0] - i.placeAvant[0]) * f, i.placeAvant[1] + (i.place[1] - i.placeAvant[1]) * f,
            i.placeAvant[2] + (i.place[2] - i.placeAvant[2]) * f};
    }

    /** Donne au mod la pose du corps du joueur, qu'il dessine avec son vrai skin. */
    private void sortirCorps(Instance i, Pose[] poses, float siege, float yaw, Poseur poseur) {
        boolean porte = siege != 0f;
        if (!porte && i.place == null) return;
        Vector3f recul = Protocole.avant(Protocole.SOI, 0f, i.pantin.recul(), yaw);
        poseur.corps(instanceId(i), i.pantin.modele(), i.pantin.entiteBase(), poses, recul, porte ? null : place(i, dernierDessinNs), i.teinte);
    }

    private int instanceId(Instance i) {
        return i.pantin.instance();
    }

    /** Donne la transformation d'un morceau : à son entité d'affichage, ou au mod qui le dessine lui-même. */
    private void sortir(Instance i, Liaison l, Vector3f t, Quaternionf g, Vector3f e, Poseur poseur) {
        if (i.morceaux.isEmpty()) {
            poseur.poser(l.entite(), t, g, e, l.droite());
            return;
        }
        Protocole.Morceau m = i.morceaux.get(l.entite());
        if (m == null || m.objet() == 0 || (e.x == 0f && e.y == 0f && e.z == 0f)) return;   // rien à dessiner
        boolean porte = (l.drapeaux() & Protocole.PORTE) != 0;
        boolean suitBase = !porte && !i.pantin.joueur() && i.pantin.entiteBase() >= 0;
        if (!porte && i.place == null && !suitBase) return;
        double[] ou = porte || i.place == null ? null : place(i, dernierDessinNs);
        trace.porte = porte;
        trace.suitBase = suitBase;
        trace.entite = m.entite();
        trace.objet = m.objet();
        trace.contexte = m.contexte();
        trace.lumiere = m.lumiere();
        trace.drapeaux = l.drapeaux();
        trace.base = i.pantin.entiteBase();
        trace.x = ou == null ? Double.NaN : ou[0];
        trace.y = ou == null ? Double.NaN : ou[1];
        trace.z = ou == null ? Double.NaN : ou[2];
        poseur.dessiner(trace, t, g, e, l.droite());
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

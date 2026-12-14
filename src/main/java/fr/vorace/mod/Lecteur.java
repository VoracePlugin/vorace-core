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

        /** (0.11.0) Place de l'entité à cet instant de l'image {x, y, z}, ou null si le jeu ne la connaît pas. */
        default double[] position(int entite) {
            return null;
        }

        /**
         * (0.11.0) Dessus du sol (hauteur en blocs) sous le point x, z, cherché depuis y vers le bas sur {@code descente} blocs
         * (formes de collision des blocs, sans les liquides), ou NaN s'il n'y a rien.
         */
        default double sol(double x, double y, double z, double descente) {
            return Double.NaN;
        }

        /** (0.11.0) Une boule de ce rayon autour de ce point peut-elle se voir à l'écran (champ de la caméra) ? */
        default boolean visible(double x, double y, double z, double rayon) {
            return true;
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

        /**
         * (0.11.0) Lueur d'un œil de mob qui a une cible : au point x, y, z du monde, de cette couleur, grande de {@code taille}
         * blocs, de force 0 à 1 (elle pulse doucement).
         */
        default void lueur(double x, double y, double z, int couleur, float taille, float force) {}

        /** (0.11.0) Un morceau d'un mob mort s'effrite : {@code nombre} éclats de son objet partent du point x, y, z du monde. */
        default void eclats(Trace morceau, double x, double y, double z, int nombre) {}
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

    // ------------------------------------------------------------------ mobs (0.11.0)

    /** Détails des squelettes de mobs ({@link Details}), leurs sous-arbres d'os, leurs petits os. */
    private final Map<Integer, Details.Info> details = new HashMap<>();
    private final Map<Integer, int[][]> arbres = new HashMap<>();
    private final Map<Integer, boolean[]> petits = new HashMap<>();
    /** (0.11.2) Demi-largeur du corps de chaque squelette de mob (blocs, à la taille 1), et celle de chaque mob dessiné (par entité). */
    private final Map<Integer, Float> demiLargeurs = new HashMap<>();
    private final Map<Integer, Float> largeursMobs = new HashMap<>();
    /** Zones d'attaque annoncées au sol. */
    private final Signaux signaux = new Signaux();
    /** (1.30.0) Grands effets reçus depuis la dernière image (le mod les reprend et vide la liste). */
    private final List<Protocole.Effet> effets = new ArrayList<>();
    /** Mobs morts qui s'effondrent et s'effritent après leur fin. */
    private final List<Cadavre> cadavres = new ArrayList<>();
    /** Réglages du joueur (/voracemod) : pieds posés, yeux qui luisent, détails allégés au loin, éclats des morts. */
    public boolean ancrage = true, lueurs = true, allege = true, effrite = true;
    /** Au-delà de ces distances (blocs) : poses recalculées une image sur 2 (sur 3), petits os plus dessinés. */
    public static final double LOIN_2 = 24, LOIN_3 = 40, LOIN_PETITS = 40, LOIN_PIEDS = 32, LOIN_YEUX = 48;
    private int allegesDerniereImage, cachesDerniereImage;

    /** (1.30.0) Grands effets reçus depuis la dernière image : à prendre puis vider. */
    public List<Protocole.Effet> effets() {
        return effets;
    }

    public Signaux signaux() {
        return signaux;
    }

    /** {modèles calculés moins souvent, modèles hors de l'écran} à la dernière image. */
    public int[] allegement() {
        return new int[]{allegesDerniereImage, cachesDerniereImage};
    }

    public int cadavres() {
        return cadavres.size();
    }

    /** Un mob mort dont le mod garde la dernière pose : il tombe (sans animation « mort »), puis s'effrite. */
    private static final class Cadavre {
        final Instance i;
        final Pose[] poses;
        final double[] ou;
        final float yaw, siege, hauteur;
        final boolean animee;
        final long debutNs;
        final java.util.Set<Integer> eclates = new java.util.HashSet<>();
        /** Seuil d'effritement propre à chaque morceau (0 à 1), tiré une fois. */
        final Map<Integer, Float> seuils = new HashMap<>();

        Cadavre(Instance i, long ns) {
            this.i = i;
            this.poses = Details.copie(i.dernieres);
            this.ou = i.derniereOu.clone();
            this.yaw = i.dernierYaw;
            this.siege = i.dernierSiege;
            this.animee = i.mortAnimee;
            this.debutNs = ns;
            float h = 0.5f;
            for (Pose p : poses) if (p != null) h = Math.max(h, p.translation().y);
            this.hauteur = h;
        }

        /** Chute (sans animation « mort »), attente, puis effritement (secondes). */
        double chute() { return animee ? 0 : 0.45; }
        double debutEffrite() { return animee ? 0.12 : 0.75; }
        static final double EFFRITE = 1.1;
        double fin() { return debutEffrite() + EFFRITE + 0.2; }
    }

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
        /** (0.11.0) Drapeaux d'état ({@link Protocole#AGGRO}) ; lueur des yeux adoucie (0 à 1) ; mort annoncée. */
        int etat;
        float aggro;
        boolean mourant, mortAnimee;
        /** (0.11.0) Dernières poses dessinées (après les pieds posés), sa place, son lacet, son siège ; images comptées. */
        Pose[] dernieres;
        double[] derniereOu;
        float dernierYaw, dernierSiege;
        int images;
        /** (0.11.0) Décalage adouci de chaque jambe vers le sol (blocs). */
        float[] sols;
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
        details.clear();
        arbres.clear();
        petits.clear();
        demiLargeurs.clear();
        largeursMobs.clear();
        signaux.vider();
        effets.clear();
        cadavres.clear();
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
                demiLargeurs.remove(e.getKey());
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
                Instance fini = instances.remove(id);
                // (0.11.0) un mob mort : sa dernière pose reste, il tombe puis s'effrite
                if (fini != null && fini.mourant && effrite && fini.dernieres != null && fini.derniereOu != null && !fini.morceaux.isEmpty()) {
                    cadavres.add(new Cadavre(fini, maintenantNs));
                    if (cadavres.size() > 64) cadavres.remove(0);
                }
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
            case Protocole.DETAILS -> {
                Map.Entry<Integer, Details.Info> e = Protocole.lireDetails(message);
                details.put(e.getKey(), e.getValue());
                petits.remove(e.getKey());
                demiLargeurs.remove(e.getKey());
            }
            case Protocole.ETAT -> {
                int[] v = Protocole.lireEtat(message);
                Instance i = instances.get(v[0]);
                if (i != null) i.etat = v[1];
            }
            case Protocole.MORT -> {
                int[] v = Protocole.lireMort(message);
                Instance i = instances.get(v[0]);
                if (i != null) {
                    i.mourant = true;
                    i.mortAnimee = v[1] != 0;
                    i.etat = 0;
                }
            }
            case Protocole.EFFET -> {
                if (effets.size() < 64) effets.add(Protocole.lireEffet(message));
            }
            case Protocole.SIGNAL -> signaux.recevoir(Protocole.lireSignal(message), maintenantNs);
            case Protocole.SIGNAL_FIN -> {
                int[] v = Protocole.lireFinSignal(message);
                signaux.finir(v[0], v[1] != 0, maintenantNs);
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
        int pilotees = 0, alleges = 0, caches = 0;
        largeursMobs.clear();
        double[] oeil = monde.oeil();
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
            float siege = i.siege;
            if (siege != 0f && i.pantin.entiteBase() >= 0) {
                float h = monde.hauteur(i.pantin.entiteBase());
                if (!Float.isNaN(h)) siege = h;
            }
            // (0.11.0) un mob dessiné par le mod : sa place dans le monde et sa distance à l'œil du joueur
            boolean mob = !i.morceaux.isEmpty() && !i.pantin.joueur() && siege == 0f;
            double[] ou = mob ? placeMonde(i, monde) : null;
            if (mob && i.pantin.entiteBase() >= 0) largeursMobs.put(i.pantin.entiteBase(), demiLargeur(i.pantin.modele(), m) * taille);
            double distance = Double.MAX_VALUE;
            if (ou != null) {
                if (oeil != null) distance = Math.sqrt(carre(ou[0] - oeil[0]) + carre(ou[1] - oeil[1]) + carre(ou[2] - oeil[2]));
                // hors de l'écran : rien à calculer ni à dessiner (le jeu ne dessine pas non plus une entité qu'il ne voit pas)
                float r = Math.max(1.5f, taille * 2.5f);
                if (allege && !monde.visible(ou[0], ou[1] + r * 0.5, ou[2], r)) {
                    caches++;
                    pilotees++;
                    continue;
                }
            }
            Pose[] poses;
            if (ou != null && allege && i.dernieres != null && distance > LOIN_2 && (i.images++ % (distance > LOIN_3 ? 3 : 2)) != 0
                && Math.abs(enDegres(yaw - i.dernierYaw)) < 20f) {
                // de loin, la pose de l'image d'avant (l'œil ne voit pas la différence, le calcul est 2 ou 3 fois moins souvent)
                poses = i.dernieres;
                alleges++;
            } else {
                poses = Animateur.posesCompletes(m, couches, yaw, taille, teteYaw, tetePitch, i.leve);
                if (Math.abs(i.inclinaison) > 0.01f) poses = pencher(poses, i.inclinaison, yaw, taille);
                if (ou != null && ancrage && !i.mourant && distance < LOIN_PIEDS) ancrer(i, m, poses, ou, yaw, taille, monde, dt);
            }
            if (ou != null) {
                i.dernieres = poses;
                i.derniereOu = ou;
                i.dernierYaw = yaw;
                i.dernierSiege = siege;
            }
            boolean[] sansPetits = ou != null && allege && distance > LOIN_PETITS ? petits(i.pantin.modele(), m) : null;
            for (Liaison l : i.liaisons.values()) {
                if (l.os() < 0 || l.os() >= poses.length || poses[l.os()] == null) continue;
                if (sansPetits != null && l.os() < sansPetits.length && sansPetits[l.os()]) continue;
                Protocole.poser(l, poses[l.os()], Protocole.avant(l.drapeaux(), siege, i.pantin.recul(), yaw), t, g, e);
                sortir(i, l, t, g, e, poseur);
            }
            if (i.corps) sortirCorps(i, poses, siege, yaw, poseur);
            if (ou != null) yeux(i, m, poses, ou, distance, dt, maintenantNs, poseur);
            pilotees++;
        }
        piloteesDerniereImage = pilotees;
        allegesDerniereImage = alleges;
        cachesDerniereImage = caches;
        // (0.11.0) les mobs morts : chute, puis effritement
        for (Iterator<Cadavre> it = cadavres.iterator(); it.hasNext(); ) {
            Cadavre c = it.next();
            double age = (maintenantNs - c.debutNs) / 1e9;
            if (age > c.fin() || !effrite) {
                it.remove();
                continue;
            }
            dessinerCadavre(c, age, poseur, t, g, e);
        }
        signaux.avancer(maintenantNs);
    }

    private static double carre(double x) {
        return x * x;
    }

    /** Place d'un mob dans le monde : celle de son entité telle que le jeu la déplace, sinon la dernière place reçue. */
    private double[] placeMonde(Instance i, Monde monde) {
        double[] pl = i.place == null ? null : place(i, dernierDessinNs);
        double[] pe = i.pantin.entiteBase() >= 0 ? monde.position(i.pantin.entiteBase()) : null;
        if (pe != null && (pl == null || carre(pe[0] - pl[0]) + carre(pe[1] - pl[1]) + carre(pe[2] - pl[2]) < 4.0)) return pe;
        return pl;
    }

    /** Petits os d'un squelette (pas dessinés de loin), ou null s'il n'en a pas. */
    /**
     * (0.11.2) Demi-largeur du corps d'un mob dessiné par le mod (blocs), à cette image, ou 0. La boîte de coups du jeu est celle
     * de l'entité de base (étroite : un zombie agrandi) : le jeu la vise un peu plus large, comme le modèle qu'on voit.
     */
    public float demiLargeurMob(int entite) {
        Float l = largeursMobs.get(entite);
        return l == null ? 0f : l;
    }

    /** Demi-largeur d'un squelette au repos : la plus petite des deux largeurs (x, z) de ses cubes, pour ne pas compter une arme tendue. */
    private float demiLargeur(int cle, ModeleBB m) {
        Float l = demiLargeurs.get(cle);
        if (l != null) return l;
        double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
        for (ModeleBB.Partie p : m.parties()) {
            for (ModeleBB.Cube c : p.cubes()) {
                x0 = Math.min(x0, Math.min(c.de()[0], c.a()[0]));
                x1 = Math.max(x1, Math.max(c.de()[0], c.a()[0]));
                z0 = Math.min(z0, Math.min(c.de()[2], c.a()[2]));
                z1 = Math.max(z1, Math.max(c.de()[2], c.a()[2]));
            }
        }
        float v = x1 < x0 ? 0f : (float) (Math.min(x1 - x0, z1 - z0) / 32.0);
        demiLargeurs.put(cle, v);
        return v;
    }

    private boolean[] petits(int cle, ModeleBB m) {
        Details.Info d = details.get(cle);
        if (d == null || d.petits().length == 0) return null;
        return petits.computeIfAbsent(cle, k -> {
            boolean[] b = new boolean[m.parties().size()];
            for (int p : d.petits()) if (p >= 0 && p < b.length) b[p] = true;
            return b;
        });
    }

    /**
     * (0.11.0) Les pieds sur le sol : sous chaque pied, le dessus du bloc. Une marche plus basse sous un pied abaisse le corps
     * (l'autre jambe se plie), une marche plus haute plie la jambe qui y pose le pied. Un pied levé par l'animation (le pas,
     * le saut) compte de moins en moins ; un pied au-dessus du vide ne cherche pas le sol. Adouci dans le temps.
     */
    private void ancrer(Instance i, ModeleBB m, Pose[] poses, double[] ou, float yaw, float taille, Monde monde, double dt) {
        Details.Info d = details.get(i.pantin.modele());
        if (d == null || d.jambes().isEmpty()) return;
        int n = d.jambes().size();
        if (i.sols == null || i.sols.length != n) i.sols = new float[n];
        float k = (float) (1 - Math.exp(-dt / 0.07));
        float bas = 0f, ecart = 0f;
        for (int j = 0; j < n; j++) {
            Details.Jambe jb = d.jambes().get(j);
            if (jb.pied() >= poses.length || jb.cuisse() >= poses.length || jb.tibia() >= poses.length) return;
            Pose pied = poses[jb.pied()], cuisse = poses[jb.cuisse()], tibia = poses[jb.tibia()];
            if (pied == null || cuisse == null || tibia == null) return;
            float longueur = cuisse.translation().distance(tibia.translation()) + tibia.translation().distance(pied.translation());
            float plante = pied.translation().y - jb.semelle() / 16f * taille;
            double sol = monde.sol(ou[0] + pied.translation().x, ou[1] + 0.75, ou[2] + pied.translation().z, 1.75);
            // pas de sol à moins d'un bloc sous le pied (bord du vide, saut) : il ne le cherche pas
            float voulu = Double.isNaN(sol) ? 0f : (float) Math.max(-0.35 * longueur, Math.min(0.55, sol - ou[1]));
            float poids = Math.max(0f, Math.min(1f, 1f - (Math.max(0f, plante) - 0.12f) / 0.3f));
            voulu *= poids;
            i.sols[j] += (voulu - i.sols[j]) * k;
            bas = Math.min(bas, i.sols[j]);
            ecart = Math.max(ecart, Math.abs(i.sols[j]));
        }
        if (ecart < 0.01f) return;
        if (bas < 0f) Details.monter(poses, bas);
        int[][] ar = arbres.computeIfAbsent(i.pantin.modele(), c -> Details.sousArbres(m));
        double r = Math.toRadians(yaw);
        Vector3f devant = new Vector3f((float) -Math.sin(r), 0f, (float) Math.cos(r));
        for (int j = 0; j < n; j++) {
            float monte = i.sols[j] - bas;
            if (monte > 0.005f) Details.plier(poses, ar, d.jambes().get(j), monte, devant);
        }
    }

    /**
     * (0.11.0) Les yeux d'un mob qui a une cible luisent : une lueur qui monte en une demi-seconde, pulse (0.11.1 : un battement
     * toutes les 1,6 s, entre 30 et 100 % de sa force, plus visible) et s'éteint en une seconde quand il lâche sa cible.
     */
    private void yeux(Instance i, ModeleBB m, Pose[] poses, double[] ou, double distance, double dt, long ns, Poseur poseur) {
        float cible = lueurs && !i.mourant && (i.etat & Protocole.AGGRO) != 0 ? 1f : 0f;
        i.aggro += (cible - i.aggro) * (float) (1 - Math.exp(-dt / (cible > i.aggro ? 0.5 : 0.9)));
        if (i.aggro < 0.02f || distance > LOIN_YEUX) return;
        Details.Info d = details.get(i.pantin.modele());
        if (d == null || d.yeux().isEmpty()) return;
        float pulse = (float) (0.65 + 0.35 * Math.sin(ns / 1e9 * 2 * Math.PI / 1.6 + i.pantin.instance() * 0.7));
        float force = i.aggro * pulse;
        Vector3f v = new Vector3f();
        for (Details.Oeil o : d.yeux()) {
            if (o.os() >= poses.length || o.os() >= m.parties().size() || poses[o.os()] == null) continue;
            Details.point(poses[o.os()], m.parties().get(o.os()), o.x(), o.y(), o.z(), v);
            float taille = Math.max(0.05f, o.taille() / 16f * i.pantin.taille());
            poseur.lueur(ou[0] + v.x, ou[1] + v.y, ou[2] + v.z, o.couleur(), taille, force);
        }
    }

    /**
     * (0.11.0) Un mob mort : sans animation « mort », il tombe en arrière (sa dernière pose bascule autour de ses pieds, avec un
     * petit rebond) ; puis il s'effrite du haut vers le bas, chaque morceau rapetisse et part en éclats de sa propre texture.
     */
    private void dessinerCadavre(Cadavre c, double age, Poseur poseur, Vector3f t, Quaternionf g, Vector3f e) {
        Pose[] poses = c.poses;
        float taille = c.i.pantin.taille();
        if (c.chute() > 0) {
            double u = Math.min(1, age / c.chute());
            double angle = -88 * u * u;
            if (u >= 1) {
                double b = age - c.chute();
                angle += 5 * Math.exp(-b * 10) * Math.sin(b * 28);
            }
            poses = Details.copie(c.poses);
            double r = Math.toRadians(c.yaw);
            Vector3f devant = new Vector3f((float) -Math.sin(r), 0f, (float) Math.cos(r));
            Vector3f axe = new Vector3f(0f, 1f, 0f).cross(devant).normalize();
            Quaternionf q = new Quaternionf().rotateAxis((float) Math.toRadians(angle), axe);
            int[] tous = new int[poses.length];
            for (int k = 0; k < tous.length; k++) tous[k] = k;
            Details.tourner(poses, tous, new Vector3f(devant).mul(-0.1f * taille), q);
            Details.monter(poses, (float) (0.12 * taille * u * u));
        }
        float pe = (float) Math.max(0, Math.min(1, (age - c.debutEffrite()) / Cadavre.EFFRITE));
        for (Liaison l : c.i.liaisons.values()) {
            if (l.os() < 0 || l.os() >= poses.length || poses[l.os()] == null) continue;
            Protocole.Morceau mo = c.i.morceaux.get(l.entite());
            if (mo == null || mo.objet() == 0) continue;
            Protocole.poser(l, poses[l.os()], Protocole.avant(l.drapeaux(), c.siege, c.i.pantin.recul(), c.yaw), t, g, e);
            if (e.x == 0f && e.y == 0f && e.z == 0f) continue;
            final int os = l.os();
            float seuil = c.seuils.computeIfAbsent(l.entite(), x -> {
                // la tête part la première, les pieds en dernier, avec un peu de hasard d'un morceau à l'autre
                float hn = Math.max(0f, Math.min(1f, c.poses[os].translation().y / c.hauteur));
                float hasard = ((l.entite() * 0x9E3779B1) >>> 8 & 0xFFFF) / 65535f;
                return 0.12f + 0.78f * (1f - hn) + 0.1f * hasard;
            });
            float s = Math.max(0f, Math.min(1f, (seuil - pe) / 0.12f));
            trace.porte = false;
            trace.suitBase = false;
            trace.entite = mo.entite();
            trace.objet = mo.objet();
            trace.contexte = mo.contexte();
            trace.lumiere = mo.lumiere();
            trace.drapeaux = l.drapeaux();
            trace.base = -1;
            trace.x = c.ou[0];
            trace.y = c.ou[1];
            trace.z = c.ou[2];
            if (s <= 0f) {
                if (c.eclates.add(l.entite())) poseur.eclats(trace, c.ou[0] + t.x, c.ou[1] + t.y, c.ou[2] + t.z, 4);
                continue;
            }
            e.mul(s);
            poseur.dessiner(trace, t, g, e, l.droite());
        }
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

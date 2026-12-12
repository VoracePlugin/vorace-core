package fr.vorace.modeles;

import fr.vorace.Vorace;
import fr.vorace.modeles.Animateur.Pose;
import fr.vorace.modeles.ModeleBB.Animation;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Modèles animés (rôle de ModelEngine) : chaque os d'un .bbmodel est une entité d'affichage dont la transformation
 * suit l'animation. Les entités d'affichage n'existent que si un joueur est à portée (modeles.distance-affichage) ;
 * les animations se fondent entre elles, les dégâts et attaques se jouent par-dessus la marche, la tête suit le regard. Un modèle est soit posé (une entité Interaction sert de base et de hitbox, sauvegardée avec
 * le monde), soit porté par un mob (rendu invisible) qui joue tout seul « repos », « marche », « attaque »...
 */
public final class Modeles {

    /** Noms d'animations reconnus automatiquement (anglais de ModelEngine et français). */
    public static final Map<String, List<String>> AUTO = Map.ofEntries(
        Map.entry("repos", List.of("idle", "repos", "attente")),
        Map.entry("marche", List.of("walk", "marche", "walking")),
        Map.entry("course", List.of("run", "course", "running")),
        Map.entry("degat", List.of("hurt", "degat", "damage")),
        Map.entry("mort", List.of("death", "mort", "die")),
        Map.entry("attaque", List.of("attack", "attaque")),
        Map.entry("clic", List.of("interact", "clic", "interaction")),
        Map.entry("saisi", List.of("saisi", "grabbed", "grab")),
        Map.entry("plaque", List.of("plaque", "slam", "slammed")),
        Map.entry("souleve", List.of("souleve", "launched", "launch")),
        Map.entry("projete", List.of("projete", "thrown", "throw")),
        Map.entry("repousse", List.of("repousse", "knockback", "pushed")),
        Map.entry("etourdi", List.of("etourdi", "stunned", "stun")),
        Map.entry("resiste", List.of("resiste", "resist")));

    /** Réactions qu'une compétence peut demander à un modèle (VoraceAPI.reaction). */
    public static final List<String> REACTIONS = List.of("saisi", "plaque", "souleve", "projete", "repousse", "etourdi", "resiste");

    private final Vorace plugin;
    private final NamespacedKey clePose, cleMob, clePartie, cleTaille;
    /** Réglages (config.yml, section modeles). */
    private int intervalle = 2, distance = 48, fonduTics = 4;
    /**
     * (1.13.2) Fondu d'entrée d'un coup du pantin (animation demandée jouée une fois, courte) : 0 par défaut. Avec le fondu
     * normal (0,2 s), le coup partait de la pose d'avant et sa frappe, souvent dans les 0,15 premières secondes (Tank), était
     * mangée par le fondu : on voyait le geste arriver en retard sur le clic.
     */
    private int fonduCoupsTics = 0;
    /** Pantin d'un joueur : dernière pose gardée, puis retour à la pose du joueur du jeu avant l'échange (tics). */
    private int pauseFinTics = 2, sortieTics = 5;
    private boolean teinteDegats = true, suiviTete = true, effetsActifs = true;
    /** Touche : tics d'éclair blanc (shader du pack) et d'arrêt sur l'impact (modeles.eclair-tics, modeles.arret-tics). */
    private int eclairTics = 2, arretTics = 2;
    /** Pantin des joueurs : rotation (degrés) et décalage vertical (blocs) des têtes de joueur qui portent le skin. */
    private float peauRotationY = 0f, peauDecalageY = 0.25f;
    /** Pantin monté sur le joueur (passagers) : il suit le joueur sans aucun retard, même pour lui-même. */
    private boolean pantinMonte = true;
    /**
     * Tête du pantin pour le joueur lui-même. Le jeu dessine les têtes de joueur sans élaguer les faces : quand la tête
     * du pantin entoure sa caméra (première personne), il en verrait l'intérieur sur tout l'écran. Elle lui est donc
     * cachée tant qu'elle est autour de ses yeux, et remplacée par sa propre tête portée en casque sur son vrai corps
     * (invisible) : le jeu ne dessine jamais son casque à la première personne, mais bien en F5. Dès que la tête du
     * pantin s'éloigne des yeux (saut d'un ultime), elle redevient visible et le casque disparaît. Les autres joueurs
     * voient toujours la tête du pantin.
     */
    private boolean pantinCacherTete = false;
    /**
     * (1.14.0) Recul (pixels) de la copie que le joueur voit de lui-même, comme avant 1.10.0 (mod « First Person Model ») :
     * il voit ses bras et son arme partir devant lui sans avoir les épaules dans la caméra.
     */
    private float pantinRecul = 4f;
    /** Taille du pantin d'un joueur : le jeu dessine ses joueurs à 0,9375 (30 pixels de haut, 1,875 bloc), pas à 1 (2 blocs). */
    private float pantinTaille = 0.9375f;
    /** Part de l'écart au regard que le corps du pantin rattrape à chaque tic en marche (1 : toujours face au regard), et écart maximal tête-corps. */
    private float pantinCorpsSuit = 0.3f, pantinTeteMax = 50f;
    /** Pendant une compétence, la tête du pantin suit le regard (pantin.tete-vivante) et ses jambes marchent quand le joueur avance (pantin.jambes-vivantes). */
    private boolean pantinTeteVivante = true, pantinJambesVivantes = true;
    /** Mouvements réduits aux jambes et compétences qui déplacent tout le corps, calculés une fois par animation. */
    private final Map<String, Animation> jambesCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Boolean> corpsEntierCache = new java.util.concurrent.ConcurrentHashMap<>();
    /** Couches d'armure du pantin fondues dans ses morceaux de peau (voir fondre) ; faux : un affichage par couche. */
    private boolean armuresFondues = true;
    /** Images presque identiques non renvoyées (voir Animateur.memeImage). */
    private boolean economieImages = true;
    /** Pantin permanent : au-delà de ce nombre d'autres joueurs à moins de 32 blocs, ses images partent tous les 2 tics (0 : jamais). */
    private int pantinFoule = 8;
    /** En marche, le corps se tourne vers là où il va (comme le jeu) ; faux : vers là où il regarde. */
    private boolean pantinCorpsVersMouvement = true;
    /** Caméra de cinéma en montant le joueur sur un support (barre d'objets gardée, moins fluide) au lieu du mode spectateur. */
    private boolean cameraMonture;
    /** Caméra de cinéma pour les animations qui ont un os « camera » animé (ultimes). */
    private boolean cameraCinema = true;
    /** Préfixes de nom d'os des objets tenus par le pantin (« main:poing_droit ») dans la liste des couches d'armure. */
    public static final String MAIN = "main:", MAIN_G = "main_gauche:";
    /** Préfixe d'un objet porté sur la tête comme le jeu le fait (casque 3D d'objet, citrouille, tête) : « tete:peau_tete ». */
    public static final String TETE = "tete:";
    /**
     * Préfixe d'une cape portée dans le dos (« dos:peau_corps_haut ») : modèle posé sur le haut du tronc, dans le repère de
     * l'os (pivot en 8, 8, 8), accroché aux épaules en {@link #ACCROCHE_CAPE} ; elle se soulève vers l'arrière avec la vitesse.
     */
    public static final String DOS = "dos:";
    /**
     * (1.23.1, demande d'Antoine : « les armes à deux mains dans le dos, les armes à une main vers la hanche, comme si on
     * regardait nos sabres ; pas de fourreau ») Armes de la barre d'objets qui ne sont pas en main, rangées sur le corps :
     * une grande dans le dos (« range_dos:peau_corps_haut »), une ou deux petites aux hanches (« range_g: », « range_d: »
     * sur peau_corps_bas). Posées comme si un poing invisible les tenait, avec leur réglage « en main ».
     */
    public static final String RANGE_DOS = "range_dos:", RANGE_G = "range_g:", RANGE_D = "range_d:";
    /** (1.23.1, Antoine : « l'orbe, souvent elle flotte à côté de nous, elle tourne autour de nous ») Orbe qui tourne autour du torse. */
    public static final String ORBITE = "orbite:";
    /** Point d'accroche d'une cape dans son modèle (pixels, repère du modèle d'objet : pivot du haut du tronc en 8, 8, 8). */
    public static final float[] ACCROCHE_CAPE = {8f, 15.2f, 11.6f};
    /**
     * Échelle de la pièce dans son propre modèle (pièce d'armure 3D tirée d'un .bbmodel) : posée sur l'objet affiché par
     * Pantins, lue ici ; absente : 1 (couches d'ArmuresPantin, générées à l'échelle 1).
     */
    public static final NamespacedKey ECHELLE_PIECE = new NamespacedKey("vorace", "echelle_piece");

    /**
     * Orientation d'un objet tenu dans le repère de l'avant-bras du modèle (Blockbench : y en haut, droite en +x, avant
     * en -z) : celle du jeu (ItemInHandLayer : rotation X -90°, puis Y 180°, dans le repère des modèles d'entité, y en
     * bas et x inversé), suivie du passage de ce repère à celui de Blockbench (demi-tour autour de z).
     */
    static final Quaternionf TENUE;
    static {
        Quaternionf c = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf jeu = new Quaternionf().rotateX((float) (-Math.PI / 2)).rotateY((float) Math.PI);
        TENUE = new Quaternionf(c).mul(jeu);
    }

    /**
     * Écu dans le poing gauche. 1.28.4 (Antoine, 12 déc. : l'écu « est bien quand il est dans la main principale, mais dans
     * l'autre main […] il est un peu décalé comme avant ») : c'est le miroir exact de l'écu tenu en main droite, que le jeu
     * place lui-même (prise TENUE, 2 pixels devant le bout de l'avant-bras, puis le réglage « troisième personne, main
     * droite » du modèle : translation (12,5 ; 6 ; -4), rotation y 90°). Le modèle de l'écu est symétrique (x de -7,8 à 7,8) :
     * le miroir x → -x de cette chaîne est une vraie rotation, ECU_TENUE = W·TENUE·Ry(90°)·W (W : x → -x), et le point du
     * modèle v va en ECU_PRISE + ECU_TENUE·v (pixels, repère du poing, après le bout de l'avant-bras).
     */
    static final Quaternionf ECU_TENUE;
    static final Vector3f ECU_PRISE;
    static {
        Quaternionf q = new Quaternionf(TENUE).rotateY((float) (Math.PI / 2));
        Vector3f c = new Vector3f(0f, 0f, -2f).add(new Quaternionf(TENUE).transform(new Vector3f(12.5f, 6f, -4f)))
            .sub(new Quaternionf(q).transform(new Vector3f(8f, 8f, 8f)));
        ECU_TENUE = new Quaternionf(q.x, -q.y, -q.z, q.w);
        ECU_PRISE = new Vector3f(-c.x, c.y, c.z);
    }

    /** Mode de jeu du joueur avant une caméra de cinéma (remis à sa connexion si le serveur s'est arrêté pendant). */
    public static final String CLE_CAMERA = "camera_mode";
    private volatile Map<String, ModeleBB> modeles = Map.of();
    /** Ancien identifiant (chemin dans le dossier, « classes/mage/mage ») → identifiant (nom du fichier, « mage »). */
    private volatile Map<String, String> alias = Map.of();
    private final Map<UUID, Instance> instances = new LinkedHashMap<>();
    /**
     * (1.16.0) Pantins en veille : leurs entités d'affichage existent, cachées (échelle 0), entre deux animations du joueur.
     * Le coup suivant n'a plus à les créer ni à les monter (deux ou trois tics de moins), et le mod client peut faire partir
     * le geste dès le clic. Rangés à part : pour tout le reste du code, un joueur en veille n'a pas de pantin.
     */
    private final Map<UUID, Instance> veilles = new LinkedHashMap<>();
    private boolean pretPourTous;
    /** Ce que vise chaque joueur (point du monde, heure limite) : ses prochaines apparitions volent jusque-là. */
    private final Map<UUID, Object[]> visees = new HashMap<>();
    private BukkitTask tache;
    private long tic;
    /** Tic des modèles (pour le mod client : mesure de la vitesse des animations). */
    long ticCourant() { return tic; }
    /** Dernière erreur du calcul des animations (affichée par /vorace modele info). */
    private volatile String derniereErreur;
    private boolean erreurJournalisee;

    public Modeles(Vorace plugin) {
        this.plugin = plugin;
        clePose = new NamespacedKey(plugin, "modele");
        cleMob = new NamespacedKey(plugin, "modele_mob");
        clePartie = new NamespacedKey(plugin, "modele_partie");
        cleTaille = new NamespacedKey(plugin, "modele_taille");
    }

    public Path dossier() { return plugin.getDataFolder().toPath().resolve("modeles-animes"); }

    /** Nom d'un modèle d'après son seul nom de fichier (sans dossier ni extension). */
    private static String nomCourt(Path p) {
        String f = p.getFileName().toString();
        return f.substring(0, f.length() - ".bbmodel".length()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
    }
    public Collection<ModeleBB> tous() { return modeles.values(); }
    public ModeleBB modele(String id) {
        if (id == null) return null;
        String k = id.toLowerCase(Locale.ROOT);
        ModeleBB m = modeles.get(k);
        if (m != null) return m;
        String a = alias.get(k);
        return a == null ? null : modeles.get(a);
    }
    public Collection<Instance> instances() { return instances.values(); }
    public long tics() { return tic; }
    public boolean actif() { return tache != null && !tache.isCancelled(); }
    public String derniereErreur() { return derniereErreur; }

    // ------------------------------------------------------------------ chargement

    public void charger() {
        lireReglages();
        if (plugin.modClient() != null) {
            plugin.modClient().lireReglages();
            plugin.modClient().modelesRelus();
        }
        installerExemple();
        Map<String, ModeleBB> lus = new LinkedHashMap<>();
        List<String> problemes = new ArrayList<>();
        List<Path> fichiers;
        try (Stream<Path> f = Files.walk(dossier())) {
            fichiers = f.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel")).sorted().toList();
        } catch (IOException e) {
            fichiers = List.of();
        }
        // Les sous-dossiers servent à ranger : un modèle s'appelle par le nom de son fichier, quel que soit son dossier
        // (modeles-animes/classes/mage/mage.bbmodel s'appelle « mage »). Si deux fichiers portent le même nom, chacun garde son
        // chemin comme nom (« classes/mage/mage ») et la console le signale. L'ancien nom par chemin marche toujours.
        Map<String, Integer> parNom = new HashMap<>();
        for (Path p : fichiers) parNom.merge(nomCourt(p), 1, Integer::sum);
        Map<String, String> nouveauxAlias = new HashMap<>();
        Map<String, float[]> nouveauxRubans = new HashMap<>();
        for (Path p : fichiers) {
            String nom = dossier().relativize(p).toString().replace('\\', '/');
            String chemin = nom.substring(0, nom.length() - ".bbmodel".length()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
            String court = nomCourt(p);
            String id = parNom.getOrDefault(court, 0) == 1 ? court : chemin;
            if (!id.equals(court) && chemin.contains("/")) problemes.add(nom + " : un autre modèle s'appelle aussi « " + court + " », celui-ci s'appelle « " + chemin + " »");
            try {
                String json = Files.readString(p, StandardCharsets.UTF_8);
                ModeleBB m = LecteurBBModel.lire(id, json, problemes);
                lus.put(id, m);
                float[] r = json.contains("\"vorace_ruban\"") ? lireRuban(json) : null;
                if (r != null) nouveauxRubans.put(id, r);
                if (!id.equals(chemin)) nouveauxAlias.put(chemin, id);
            } catch (Exception e) {
                problemes.add(nom + " : fichier illisible (" + e.getMessage() + ")");
            }
        }
        alias = nouveauxAlias;
        rubans = nouveauxRubans;
        modeles = lus;
        problemes.forEach(m -> plugin.getLogger().warning("Modèles animés : " + m));
        plugin.getLogger().info(lus.size() + " modèle(s) animé(s) chargé(s)");
        if (Bukkit.isPrimaryThread()) {
            for (Instance i : new ArrayList<>(instances.values())) i.reconstruire();
            // les pantins en veille sont refaits au prochain besoin (leur modèle a pu changer)
            for (Instance i : new ArrayList<>(veilles.values())) {
                i.supprimerParties();
                i.finir();
            }
            veilles.clear();
        }
    }

    /**
     * (1.28.0) Traînées des coups : modèle → {durée du passage (s), vie de chaque morceau (s), couleur du cœur, couleur du bord
     * (bits de l'entier), puis pour chaque pas de la lame le point intérieur et le point extérieur (pixels du modèle)}. Lu dans
     * le champ « vorace_ruban » du .bbmodel (traînées de matsuri-classes) : le mod les dessine en lumière à la place du modèle.
     */
    private volatile Map<String, float[]> rubans = Map.of();

    static float[] lireRuban(String json) {
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            if (!o.has("vorace_ruban")) return null;
            com.google.gson.JsonObject r = o.getAsJsonObject("vorace_ruban");
            com.google.gson.JsonArray pas = r.getAsJsonArray("pas");
            if (pas == null || pas.size() < 2) return null;
            float[] v = new float[4 + pas.size() * 6];
            v[0] = r.get("duree").getAsFloat();
            v[1] = r.get("vie").getAsFloat();
            v[2] = Float.intBitsToFloat(r.has("coeur") ? r.get("coeur").getAsInt() : 0xFFFFFF);
            v[3] = Float.intBitsToFloat(r.has("bord") ? r.get("bord").getAsInt() : 0xFFFFFF);
            for (int k = 0; k < pas.size(); k++) {
                com.google.gson.JsonArray a = pas.get(k).getAsJsonArray();
                for (int j = 0; j < 6; j++) v[4 + k * 6 + j] = a.get(j).getAsFloat();
            }
            return v;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** La traînée de ce modèle (voir {@link #rubans}), ou null. */
    public float[] ruban(String id) {
        if (id == null) return null;
        String k = id.toLowerCase(Locale.ROOT);
        float[] r = rubans.get(k);
        if (r == null && alias.containsKey(k)) r = rubans.get(alias.get(k));
        return r;
    }

    /** Identifiants des objets d'apparence de toutes les parties visibles (pour le pack). */
    public List<String> idsParties() {
        List<String> ids = new ArrayList<>();
        for (ModeleBB m : modeles.values()) {
            for (int i = 0; i < m.parties().size(); i++) if (m.parties().get(i).visible()) ids.add(GenerateurModeles.idPartie(m.id(), i));
        }
        return ids;
    }

    /**
     * Bout de l'avant-bras (milieu du bas du cube de l'os parent) vu depuis le pivot de l'os k, en pixels du modèle. Pour un
     * poing au pivot classique (bout de l'avant-bras), zéro ; pour un poing au pivot sur la poignée de l'arme (pantins de
     * matsuri-classes depuis la 0.39.0), le chemin de la poignée au bout du bras.
     */
    static Vector3f bout(ModeleBB m, int k) {
        ModeleBB.Partie o = m.parties().get(k);
        if (o.parent() < 0 || o.parent() >= m.parties().size()) return new Vector3f();
        ModeleBB.Partie pa = m.parties().get(o.parent());
        if (pa.cubes().isEmpty() || o.pivot() == null) return new Vector3f();
        ModeleBB.Cube c = pa.cubes().get(0);
        double x = (c.de()[0] + c.a()[0]) / 2, y = Math.min(c.de()[1], c.a()[1]), z = (c.de()[2] + c.a()[2]) / 2;
        return new Vector3f((float) (x - o.pivot()[0]), (float) (y - o.pivot()[1]), (float) (z - o.pivot()[2]));
    }

    public Map<String, byte[]> fichiersPack() {
        Map<String, byte[]> f = new java.util.TreeMap<>();
        for (ModeleBB m : modeles.values()) f.putAll(GenerateurModeles.generer(m));
        f.putAll(ArmuresPantin.generer(modele(Pantins.SQUELETTE), armuresPantin()));
        f.putAll(PeauUV.generer(modele(Pantins.SQUELETTE), armuresPantin()));
        // objets du jeu tenus pendant une animation du pantin : rien en main, leur icône dans l'inventaire (ObjetsCaches)
        for (org.bukkit.Material t : org.bukkit.Material.values()) {
            if (ObjetsCaches.objetDuJeu(t)) {
                f.put("assets/" + fr.vorace.objets.GenerateurPack.NS + "/items/" + ObjetsCaches.CACHE_DU_JEU + t.getKey().getKey() + ".json",
                    ObjetsCaches.definitionCachee(t));
                // pantin permanent : rien dans la main de son corps invisible en F5, l'objet reste à la première personne
                f.put("assets/" + fr.vorace.objets.GenerateurPack.NS + "/items/" + ObjetsCaches.CACHE_TIERS_DU_JEU + t.getKey().getKey() + ".json",
                    ObjetsCaches.definitionCachee(t, true));
            }
        }
        // arc du jeu bandé, dans la main du pantin d'un joueur qui vise
        f.put("assets/" + fr.vorace.objets.GenerateurPack.NS + "/items/" + ObjetsCaches.ARC_TENDU + ".json",
            "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/bow_pulling_2\"}}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        // corps fantôme : shaders qui montrent le vrai joueur dans les menus seulement (Fantomes, MarqueArmures)
        if (plugin.getConfig().getBoolean("pantin.fantome.actif", true) && plugin.getConfig().getBoolean("pantin.fantome.shader", true)) {
            // shader des armures (effacées dans le monde) : seulement avec le pantin permanent, où chaque joueur a son pantin
            // qui porte la sienne ; sans lui, les joueurs dessinés par le jeu n'auraient plus d'armure
            boolean armures = plugin.pantins() != null && plugin.pantins().armuresVoulues();
            for (String n : MarqueArmures.SHADERS) {
                if (!armures && n.contains("armor")) continue;
                if (!armures && n.contains("vorace_armure")) continue;
                try (InputStream in = plugin.getResource("pack-fantome/" + n)) {
                    if (in == null) continue;
                    byte[] o = in.readAllBytes();
                    // armures du jeu (diamant...) : leurs dessins ne sont pas dans le pack, donc pas marqués ; on n'en dessine
                    // alors aucune dans le monde (le pantin porte la sienne, les autres joueurs n'envoient plus la leur)
                    if (n.endsWith("vorace_armure.fsh") && plugin.getConfig().getBoolean("pantin.fantome.cacher-toutes-armures", true)) {
                        o = new String(o, java.nio.charset.StandardCharsets.UTF_8).replace("#define VORACE_PARTOUT 0", "#define VORACE_PARTOUT 1")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    }
                    f.put(n, o);
                } catch (IOException e) {
                    plugin.getLogger().warning("Shader du corps fantôme illisible : " + n);
                }
            }
        }
        // case de la main gauche à côté de la barre d'objets : transparente (arme par paire montrée en F5 sans case)
        if (plugin.getConfig().getBoolean("pantin.cacher-case-main-gauche", true)) {
            for (String c : List.of("hotbar_offhand_left", "hotbar_offhand_right")) {
                f.put("assets/minecraft/textures/gui/sprites/hud/" + c + ".png", imageVide(29, 24));
            }
        }
        return f;
    }

    private static byte[] imageVide(int l, int h) {
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(l, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "png", o);
            return o.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Armures à manches courtes ({@code pantin.armures-manches-courtes}, en plus de celles du jeu) : le pantin ne leur met
     * pas de couche sur l'avant-bras (voir ArmuresPantin.manchesCourtes).
     */
    public java.util.Set<String> manchesCourtes() {
        java.util.Set<String> l = new java.util.HashSet<>(ArmuresPantin.VANILLE);
        for (String a : plugin.getConfig().getStringList("pantin.armures-manches-courtes")) {
            String n = a.toLowerCase(Locale.ROOT).trim();
            if (!n.isEmpty()) l.add(n.contains(":") ? n : "minecraft:" + n);
        }
        return l;
    }

    /** Modèles d'équipement trouvés dans les packs fusionnés (assets/<espace>/equipment/...), à la dernière construction. */
    private volatile java.util.Set<String> armuresDetectees = java.util.Set.of();

    /** Donné par la construction du pack : les modèles d'équipement de ses sources (pantin.armures-auto). */
    public void armuresDetectees(java.util.Set<String> assets) {
        armuresDetectees = assets == null ? java.util.Set.of() : java.util.Set.copyOf(assets);
    }

    /**
     * Armures que le pantin sait porter : celles du jeu, celles de pantin.armures-perso (« babel:mythril ») et, avec
     * pantin.armures-auto, tous les modèles d'équipement des packs fusionnés (vorace-item, packs du serveur).
     */
    public List<String> armuresPantin() {
        List<String> l = new ArrayList<>(ArmuresPantin.VANILLE);
        if (plugin.getConfig().getBoolean("pantin.armures-auto", true)) {
            for (String a : armuresDetectees) if (!l.contains(a)) l.add(a);
        }
        for (String a : plugin.getConfig().getStringList("pantin.armures-perso")) {
            String n = a.toLowerCase(Locale.ROOT).trim();
            if (n.isEmpty()) continue;
            if (!n.contains(":")) n = "minecraft:" + n;
            if (!l.contains(n)) l.add(n);
        }
        return l;
    }

    /** Objets d'armure du pantin à déclarer dans le pack (identifiant -> teint). */
    public Map<String, Boolean> idsArmuresPantin() {
        return ArmuresPantin.ids(modele(Pantins.SQUELETTE), armuresPantin());
    }

    public void demarrer() {
        lireReglages();
        tache = Bukkit.getScheduler().runTaskTimer(plugin, this::tic, 1L, 1L);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (World w : Bukkit.getWorlds()) charger(w.getEntities());
        });
    }

    public void arreter() {
        if (tache != null) tache.cancel();
        for (Instance i : new ArrayList<>(instances.values())) {
            i.supprimerParties();
            i.finir();
        }
        instances.clear();
        for (Instance i : new ArrayList<>(veilles.values())) {
            i.supprimerParties();
            i.finir();
        }
        veilles.clear();
    }

    /** Refait les entités de tous les pantins de joueurs (le réglage mod.dessin-pantins a changé). */
    public void refairePantins() {
        for (Instance i : new ArrayList<>(veilles.values())) {
            i.supprimerParties();
            i.finir();
        }
        veilles.clear();
        for (Instance i : new ArrayList<>(instances.values())) if (i.pantin && i.base instanceof Player) i.reconstruire();
    }

    /** Refait les entités de tous les modèles (le réglage mod.dessin-modeles a changé). */
    public void refaireModeles() {
        for (Instance i : new ArrayList<>(instances.values())) if (!(i.pantin && i.base instanceof Player)) i.reconstruire();
    }

    /** Retire le pantin en veille d'un joueur, s'il en a un. */
    void oublierVeille(UUID joueur) {
        Instance v = veilles.remove(joueur);
        if (v != null) {
            v.supprimerParties();
            v.finir();
        }
    }

    /** Le pantin en veille de ce joueur, ou null. */
    Instance veille(Player joueur) {
        return veilles.get(joueur.getUniqueId());
    }

    /**
     * Prépare le pantin d'un joueur sans rien jouer : ses entités d'affichage sont créées, cachées, pour que son prochain
     * geste parte sans délai (et que le mod client puisse le prédire). Rend le pantin prêt (en veille, ou déjà en train de
     * jouer sur ce modèle) ; null si un autre pantin du joueur est en cours, ou si le modèle n'existe pas.
     */
    Instance preparerJoueur(Player joueur, String id, Map<String, ItemStack> peaux, List<Map.Entry<String, ItemStack>> armure, Runnable fin) {
        ModeleBB m = modele(id);
        if (m == null) return null;
        Instance actif = instances.get(joueur.getUniqueId());
        // (1.22.0) le corps permanent aussi : le coup annoncé part sur lui
        if (actif != null) return actif.pantin && actif.modele == m ? actif : null;
        Instance v = veilles.get(joueur.getUniqueId());
        if (v != null && v.modele == m && v.base.equals(joueur) && v.base.isValid() && v.memeArmure(armure)) return v;
        if (v != null) oublierVeille(joueur.getUniqueId());
        Instance i = new Instance(m, joueur, true, joueur.getLocation().getYaw());
        i.pantin = true;
        i.taille = pantinTaille;
        i.proprietaire = joueur.getUniqueId();
        habiller(i, m, peaux, armure);
        i.veille = true;
        i.endormi = false;
        veilles.put(joueur.getUniqueId(), i);
        i.reconstruire();
        return i;
    }

    /**
     * Le pantin d'un joueur joue une animation de ce modèle (« joueur », ou un modèle qui a le même squelette).
     * Les os « peau_... » portent les têtes de {@code peaux} (nom sans « peau_ » : tete, corps_haut...) ; sans tête
     * prête, la partie garde le dessin du modèle. Le pantin disparaît à la fin de l'animation ; {@code fin} est appelé.
     *
     * @return faux si le modèle ou l'animation n'existe pas
     */
    public boolean animerJoueur(Player joueur, String id, String animation, Map<String, ItemStack> peaux, Runnable fin) {
        return animerJoueur(joueur, id, animation, false, peaux, fin);
    }

    /**
     * Comme {@link #arreterJoueur}, mais en douceur : le pantin revient d'abord à la pose du joueur du jeu (corps tourné
     * comme le sien, bras le long du corps ou objet tenu), puis l'échange se fait sans saut. Pas avant une téléportation :
     * le pantin reste encore quelques tics.
     */
    public void relacherJoueur(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin) return;
        if (!i.commencerRetour()) arreterJoueur(joueur);
    }

    // ------------------------------------------------------------------ pantin permanent

    /** Modèle des mouvements du pantin (repos, marche, course...), prêtés à tous les modèles au squelette du joueur. */
    public static final String MOUVEMENTS = "pantin_mouvements";
    private final Map<String, java.util.Optional<Animation>> empruntees = new java.util.concurrent.ConcurrentHashMap<>();
    private ModeleBB derniereBibliotheque;

    /**
     * Animation {@code nom} du modèle des mouvements, rattachée aux os de même nom du modèle {@code cible} : un modèle de
     * classe (« guerrier ») n'a pas besoin de contenir la marche ou la course, il les emprunte. Null si elle n'existe pas.
     */
    Animation emprunter(ModeleBB cible, String nom) {
        ModeleBB lib = modele(plugin.getConfig().getString("pantin.permanent.mouvements", MOUVEMENTS));
        if (lib == null || lib == cible || cible == null) return null;
        if (lib != derniereBibliotheque) {
            empruntees.clear();
            derniereBibliotheque = lib;
        }
        String cle = System.identityHashCode(cible) + "|" + nom;
        return empruntees.computeIfAbsent(cle, k -> java.util.Optional.ofNullable(rattacher(lib, cible, lib.animations().get(nom)))).orElse(null);
    }

    /** L'animation de {@code de}, ses pistes rattachées aux os de même nom de {@code vers} (null si aucun os commun). */
    static Animation rattacher(ModeleBB de, ModeleBB vers, Animation a) {
        if (a == null) return null;
        Map<String, String> nomDe = new HashMap<>();
        for (ModeleBB.Partie p : de.parties()) if (p.uuid() != null && p.nom() != null) nomDe.put(p.uuid(), p.nom().toLowerCase(Locale.ROOT));
        Map<String, String> uuidVers = new HashMap<>();
        for (ModeleBB.Partie p : vers.parties()) if (p.uuid() != null && p.nom() != null) uuidVers.putIfAbsent(p.nom().toLowerCase(Locale.ROOT), p.uuid());
        Map<String, ModeleBB.Canaux> os = new LinkedHashMap<>();
        for (Map.Entry<String, ModeleBB.Canaux> e : a.os().entrySet()) {
            String n = nomDe.get(e.getKey());
            String u = n == null ? null : uuidVers.get(n);
            if (u != null) os.put(u, e.getValue());
        }
        return os.isEmpty() ? null : new Animation(a.nom(), a.duree(), a.boucle(), os, a.evenements());
    }

    /**
     * Pantin permanent du joueur : il le remplace tout le temps et joue de lui-même le repos, la marche, la course, le saut,
     * l'accroupi... (animations du modèle, ou empruntées au modèle des mouvements). Les animations demandées ensuite
     * ({@link #animerJoueur}) se jouent dessus, puis il revient à ses mouvements au lieu de disparaître. Si le pantin
     * permanent existe déjà sur ce modèle, il change seulement de skin, d'armure ou d'objets tenus.
     */
    public Instance porterJoueur(Player joueur, String id, Map<String, ItemStack> peaux, List<Map.Entry<String, ItemStack>> armure) {
        ModeleBB m = modele(id);
        if (m == null) return null;
        oublierVeille(joueur.getUniqueId());
        Instance ancien = instances.get(joueur.getUniqueId());
        if (ancien != null && ancien.pantin && ancien.permanent && ancien.modele == m) {
            ancien.rhabiller(peaux, armure);
            return ancien;
        }
        Runnable apres = null;
        if (ancien != null) {
            // une animation en cours sur un autre modèle : elle s'arrête, le pantin permanent prend la place
            apres = ancien.apresAnimation;
            ancien.fin = null;
            ancien.supprimerParties();
            instances.remove(joueur.getUniqueId());
            ancien.finir();
        }
        Instance i = new Instance(m, joueur, true, joueur.getLocation().getYaw());
        i.pantin = true;
        i.taille = pantinTaille;
        i.permanent = true;
        i.proprietaire = joueur.getUniqueId();
        habiller(i, m, peaux, armure);
        instances.put(joueur.getUniqueId(), i);
        if (apres != null) apres.run();
        return i;
    }

    /** Le joueur a-t-il un pantin permanent ? */
    public boolean permanent(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        return i != null && i.pantin && i.permanent;
    }

    /** Pantin permanent : arrête l'animation demandée en cours, il revient à ses mouvements (il ne disparaît pas). */
    public void arreterAnimationJoueur(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i != null && i.pantin && i.permanent) i.finAnimationPermanente();
    }

    /**
     * Pantin permanent : geste par-dessus ses mouvements (bras qui frappe, mange, vise...), seulement s'il ne joue pas déjà
     * une animation demandée. Faux si le modèle (ou celui des mouvements) n'a pas ce geste.
     */
    public boolean gesteJoueur(Player joueur, String geste, boolean boucle) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin || !i.permanent || i.animationDemandee()) return false;
        Animation a = i.trouver(geste);
        if (a == null) return false;
        // geste « tenu » (hold : bander l'arc, charger l'arbalète) : joué une fois, il reste sur sa dernière pose
        boolean tenu = boucle && a.boucle().equals("hold");
        if (geste.equals(i.forcee) && i.forceePartielle && boucle) return true;
        // coup joué une fois, redemandé avant d'avoir porté (clics rapides ; en minant, le jeu relance le bras tous les 3 ou
        // 4 tics) : il va au bout. Sinon il repartait sans cesse de son élan et ne frappait jamais.
        if (!boucle && geste.equals(i.forcee) && i.forceePartielle && tic - i.debutForcee < Math.round(a.duree() * 20 * 0.6)) return true;
        return i.demarrer(geste, boucle && !tenu, true);
    }

    /**
     * Pantin permanent : geste de fond (la main qui tient un objet), en boucle sous les autres gestes : un coup de bras ou
     * un coup reçu se joue par-dessus et y revient, sans que le bras retombe entre les deux. Null : plus de geste de fond
     * (il sort en fondu). Faux si le modèle n'a pas ce geste.
     */
    public boolean gesteDeFond(Player joueur, String geste) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin || !i.permanent) return false;
        if (geste != null && i.trouver(geste) == null) geste = null;
        if (geste == null) {
            if (i.fond != null && i.finFond < 0) i.finFond = tic;
            return false;
        }
        if (!geste.equals(i.fond) || i.finFond >= 0) {
            // autre objet ou autre main : le nouveau geste entre en fondu ; l'ancien reste entier dessous pendant ce temps,
            // puis sort (le bras passe de l'un à l'autre au lieu de retomber)
            if (!geste.equals(i.fond)) {
                Animation av = i.fond == null || i.finFond >= 0 ? null : i.trouver(i.fond);
                if (av != null) {
                    i.fondSortant = av;
                    i.tempsFondSortant = i.tempsPiste(av, i.debutFond, true);
                    i.debutFondSortie = tic + fonduTics;
                }
                i.debutFond = tic;
            }
            i.fond = geste;
            i.finFond = -1;
        }
        return true;
    }

    /** Pantin permanent : une posture (« combat »...) remplace-t-elle ses mouvements ? Elle pose alors elle-même les bras. */
    public boolean aPosture(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        return i != null && i.posture != null;
    }

    /**
     * (1.24.0) Pantin permanent : se déplace-t-il (marche, course, recul, pas de côté, saut, chute) ? Ses coups prennent
     * alors leur variante « _haut » (le haut du corps seulement : les jambes continuent de marcher).
     */
    public boolean enMouvement(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin || i.auto == null) return false;
        String a = i.auto;
        return !(a.startsWith("repos") || a.equals("accroupi") || a.startsWith("accroupi_") && !a.startsWith("accroupi_marche"));
    }

    /** Pantin permanent : son modèle (ou celui des mouvements) a-t-il ce geste ? */
    public boolean aGeste(Player joueur, String geste) {
        Instance i = instances.get(joueur.getUniqueId());
        return i != null && i.pantin && i.trouver(geste) != null;
    }

    /**
     * Pantin permanent : tics avant que ce coup porte s'il est demandé maintenant. Déjà en cours et pas encore porté : ce
     * qu'il lui reste ; déjà porté mais trop tôt pour être relancé (gesteJoueur ne le relance qu'à 60 % de sa durée) : 0 ;
     * pendant une animation demandée (compétence), qui a son propre instant d'impact : 0.
     */
    public int ticsAvantImpact(Player joueur, String coup, int impact) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin || i.animationDemandee()) return 0;
        Animation a = i.trouver(coup);
        if (a == null) return 0;
        if (coup.equals(i.forcee) && i.forceePartielle) {
            long depuis = tic - i.debutForcee;
            if (depuis < impact) return (int) Math.max(1, impact - depuis);
            if (depuis < Math.round(a.duree() * 20 * 0.6)) return 0;
        }
        return impact;
    }

    /** (1.26.1) Durée (secondes) d'une animation du pantin permanent du joueur, ou 0. */
    public double dureeAnimation(Player joueur, String animation) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin) return 0;
        Animation a = i.trouver(animation);
        return a == null ? 0 : a.duree();
    }

    /**
     * (1.26.0) Instant (secondes) d'un événement « timeline » d'une animation du pantin permanent du joueur (les coups des
     * armes portent « impact » et « enchainer »), ou -1.
     */
    public double instantEvenement(Player joueur, String animation, String script) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin) return -1;
        Animation a = i.trouver(animation);
        if (a == null) return -1;
        for (ModeleBB.Evenement e : a.evenements()) {
            if ("timeline".equals(e.type()) && script.equalsIgnoreCase(e.valeur())) return e.temps();
        }
        return -1;
    }

    /** Pantin permanent : arrête le geste en cours (s'il en joue un). */
    public void finGesteJoueur(Player joueur, String geste) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i != null && i.pantin && i.permanent && i.forceePartielle && (geste == null || geste.equals(i.forcee))) i.arreterAnimation();
    }

    /**
     * Pantin permanent : posture qui change ses mouvements (« combat », « blesse »...). Pour chaque mouvement, la variante
     * « marche_combat » est prise si elle existe, sinon « marche ». Null : aucune.
     */
    public void postureJoueur(Player joueur, String posture) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i != null && i.pantin) i.posture = posture == null || posture.isBlank() ? null : posture.toLowerCase(Locale.ROOT);
    }

    /** (1.23.0) Pantin permanent : familles de l'arme tenue (voir Instance.prises) ; vide : mains vides ou objet sans famille. */
    public void priseJoueur(Player joueur, String... prises) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i != null && i.pantin) i.prises = prises == null ? new String[0] : prises;
    }

    /**
     * (1.23.0) Pantin permanent d'un joueur qui vient de mourir : au lieu de disparaître, son corps joue « mort » (la variante
     * de son arme) pendant {@code tics}, puis le pantin s'en va comme avant. Faux s'il n'a pas de pantin permanent.
     */
    public boolean mourirJoueur(Player joueur, int tics) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin || !i.permanent) return false;
        i.finMort = tic + tics;
        if (i.forcee != null) i.arreterAnimation();
        return true;
    }

    /** Arrête l'animation du pantin du joueur (animation en boucle : Reprise de souffle) ; il disparaît. */
    public void arreterJoueur(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        if (i == null || !i.pantin) return;
        i.supprimerParties();
        instances.remove(joueur.getUniqueId());
        i.finir();
    }

    /** @param boucle l'animation recommence jusqu'à {@link #arreterJoueur} */
    public boolean animerJoueur(Player joueur, String id, String animation, boolean boucle, Map<String, ItemStack> peaux, Runnable fin) {
        return animerJoueur(joueur, id, animation, boucle, peaux, List.of(), fin);
    }

    /**
     * @param armure couches d'armure : nom d'os (« peau_corps_haut ») et objet affiché (modèle de {@link ArmuresPantin}),
     *               posées par-dessus les morceaux du skin et animées avec eux
     */
    public boolean animerJoueur(Player joueur, String id, String animation, boolean boucle, Map<String, ItemStack> peaux,
                                List<Map.Entry<String, ItemStack>> armure, Runnable fin) {
        ModeleBB m = modele(id);
        if (m == null) return false;
        Instance ancien = instances.get(joueur.getUniqueId());
        Instance dort = veilles.remove(joueur.getUniqueId());
        if (dort != null) {
            if (ancien == null && dort.modele == m && dort.base.equals(joueur) && dort.base.isValid() && dort.trouver(animation) != null
                && dort.memeArmure(armure)) {
                // pantin en veille : il se réveille pour ce geste, sans rien recréer
                dort.sortirDeVeille(fin);
                instances.put(joueur.getUniqueId(), dort);
                ancien = dort;
            } else {
                dort.supprimerParties();
                dort.finir();
            }
        }
        if (ancien != null && ancien.pantin && ancien.permanent && ancien.modele == m && ancien.trouver(animation) != null) {
            // pantin permanent : il joue l'animation puis revient à ses mouvements ; fin est appelé à la fin de l'animation
            if (!ancien.memeArmure(armure)) ancien.rhabiller(peaux, armure);
            ancien.apresAnimation = fin;
            ancien.demarrer(animation, boucle, false);
            ancien.debutCinema(animation);
            return true;
        }
        if (ancien != null && ancien.pantin && ancien.permanent) {
            // autre modèle (classe) : le pantin permanent passe sur ce modèle, puis joue l'animation
            if (porterJoueur(joueur, id, peaux, armure) == null) return false;
            ancien = instances.get(joueur.getUniqueId());
            if (ancien.trouver(animation) == null) return false;
            ancien.apresAnimation = fin;
            ancien.demarrer(animation, boucle, false);
            ancien.debutCinema(animation);
            return true;
        }
        if (ancien != null && ancien.pantin && ancien.modele == m && ancien.trouver(animation) != null && ancien.memeArmure(armure)) {
            // coups enchaînés : le même pantin joue la suite, sans disparaître entre deux coups
            ancien.demarrer(animation, boucle, false);
            ancien.debutCinema(animation);
            return true;
        }
        if (ancien != null) {
            ancien.supprimerParties();
            instances.remove(joueur.getUniqueId());
            ancien.finir();
        }
        Instance i = new Instance(m, joueur, true, joueur.getLocation().getYaw());
        // pantin d'abord : il emprunte alors les gestes du modèle des mouvements (coups normaux : « coup_arme »...)
        i.pantin = true;
        if (i.trouver(animation) == null) return false;
        i.taille = pantinTaille;
        i.proprietaire = joueur.getUniqueId();
        i.fin = fin;
        habiller(i, m, peaux, armure);
        instances.put(joueur.getUniqueId(), i);
        i.demarrer(animation, boucle, false);
        i.debutCinema(animation);
        return true;
    }

    /**
     * Un mob prend l'apparence d'un joueur (son skin, son armure, ses objets en main) sur un modèle au squelette du pantin : un double
     * (Clone d'ombre). Le mob devient invisible ; le double reste immobile dans sa pose de repos, ou joue {@code animation}.
     */
    public Instance attacherDouble(LivingEntity mob, String id, Map<String, ItemStack> peaux, List<Map.Entry<String, ItemStack>> armure, String animation) {
        ModeleBB m = modele(id);
        if (m == null) return null;
        Instance ancien = instances.get(mob.getUniqueId());
        if (ancien != null) ancien.supprimerParties();
        mob.setInvisible(true);
        Instance i = new Instance(m, mob, true, mob.getLocation().getYaw());
        i.taille = pantinTaille;   // double d'un joueur : à sa taille
        habiller(i, m, peaux, armure);
        instances.put(mob.getUniqueId(), i);
        i.reconstruire();
        if (animation != null && i.trouver(animation) != null) i.jouer(animation, true);
        return i;
    }

    /** Pose les morceaux de skin (os « peau_… ») et les couches d'armure ou objets tenus d'un pantin. */
    private void habiller(Instance i, ModeleBB m, Map<String, ItemStack> peaux, List<Map.Entry<String, ItemStack>> armure) {
        for (int k = 0; k < m.parties().size(); k++) {
            String n = m.parties().get(k).nom() == null ? "" : m.parties().get(k).nom().toLowerCase(Locale.ROOT);
            if (n.startsWith("peau_") && peaux.get(n.substring(5)) != null) i.peaux.put(k, peaux.get(n.substring(5)));
        }
        // couches d'armure déjà fondues dans chaque morceau de peau : {nombre de pixels du morceau, couches fondues}
        Map<Integer, int[]> fondues = new HashMap<>();
        for (Map.Entry<String, ItemStack> c : armure) {
            String os = c.getKey();
            int main = os.startsWith(MAIN_G) ? 2 : os.startsWith(MAIN) ? 1 : os.startsWith(TETE) ? 3 : os.startsWith(DOS) ? 4
                : os.startsWith(RANGE_DOS) ? 5 : os.startsWith(RANGE_G) ? 6 : os.startsWith(RANGE_D) ? 7 : os.startsWith(ORBITE) ? 8 : 0;
            if (main >= 5) os = os.substring(os.indexOf(':') + 1);
            else if (main == 2) os = os.substring(MAIN_G.length());
            else if (main == 1) os = os.substring(MAIN.length());
            else if (main == 3) os = os.substring(TETE.length());
            else if (main == 4) os = os.substring(DOS.length());
            for (int k = 0; k < m.parties().size(); k++) {
                if (!os.equalsIgnoreCase(m.parties().get(k).nom())) continue;
                if (main == 0 && armuresFondues && fondre(i, k, c.getValue(), fondues)) break;
                i.armureOs.add(k);
                i.armureObjets.add(c.getValue());
                i.armureMain.add(main);
                i.armureBout.add(bout(m, k));
                Float e = c.getValue().hasItemMeta()
                    ? c.getValue().getItemMeta().getPersistentDataContainer().get(ECHELLE_PIECE, PersistentDataType.FLOAT) : null;
                i.armureEchelle.add(e == null ? 1f : e);
                break;
            }
        }
    }

    /**
     * Fond une couche d'armure dans le morceau de peau qui la porte : l'objet du morceau reçoit la clé de la couche (chaîne
     * de custom_model_data) et sa couleur ; sa définition dessine l'armure par-dessus la peau (PeauUV.generer). Un seul
     * affichage au lieu de deux : un pantin en armure complète passe de 26 morceaux à 11, donc de 26 paquets par image et
     * par spectateur à 11.
     *
     * @return faux si la couche doit garder son propre affichage : ce n'est pas une couche d'armure du pack, le morceau n'a
     *     pas de peau du pack, la pièce brille (enchantée : le reflet couvrirait aussi la peau), ou le morceau porte déjà
     *     deux couches
     */
    private boolean fondre(Instance i, int k, ItemStack couche, Map<Integer, int[]> fondues) {
        ItemStack peau = i.peaux.get(k);
        if (peau == null || couche == null || !peau.hasItemMeta() || !couche.hasItemMeta()) return false;
        org.bukkit.inventory.meta.ItemMeta mc = couche.getItemMeta(), mp = peau.getItemMeta();
        if (!mc.hasItemModel() || !mp.hasItemModel() || !mp.getItemModel().getKey().startsWith("pantin_peau/")) return false;
        String cle = ArmuresPantin.cleDepuisId(mc.getItemModel().getKey());
        if (cle == null || (mc.hasEnchantmentGlintOverride() && mc.getEnchantmentGlintOverride())) return false;
        org.bukkit.inventory.meta.components.CustomModelDataComponent cmd = mp.getCustomModelDataComponent();
        int[] etat = fondues.computeIfAbsent(k, x -> new int[]{cmd.getColors().size(), 0});
        if (etat[1] >= PeauUV.RANGS_ARMURE) return false;
        int rang = etat[1]++;
        List<String> chaines = new ArrayList<>(cmd.getStrings());
        while (chaines.size() <= rang) chaines.add("");
        chaines.set(rang, cle);
        cmd.setStrings(chaines);
        // deux teintes par couche après celles des pixels : la pièce (couleur du cuir, blanc sinon) et la surcouche du cuir
        List<org.bukkit.Color> couleurs = new ArrayList<>(cmd.getColors());
        org.bukkit.Color blanc = org.bukkit.Color.fromRGB(MarqueSoi.eviter(0xFFFFFF));
        while (couleurs.size() < etat[0] + 2 * PeauUV.RANGS_ARMURE) couleurs.add(blanc);
        if (mc instanceof org.bukkit.inventory.meta.LeatherArmorMeta cuir) {
            couleurs.set(etat[0] + 2 * rang, org.bukkit.Color.fromRGB(MarqueSoi.eviter(cuir.getColor().asRGB())));
        }
        cmd.setColors(couleurs);
        ItemStack fondu = peau.clone();
        mp.setCustomModelDataComponent(cmd);
        fondu.setItemMeta(mp);
        i.peaux.put(k, fondu);
        return true;
    }

    /**
     * Apparition : le modèle est posé le temps d'une seule animation, puis il disparaît (phénix, météorite ou titan
     * d'un ultime). Rien n'est gardé avec le monde. Depuis une animation, la clé de script (piste « Effets »,
     * timeline) {@code apparition <modèle> <animation> [taille]} le fait apparaître à l'endroit du modèle qui la joue,
     * tourné comme lui : on dessine donc l'apparition dans le même repère que l'animation qui l'appelle.
     *
     * @return null si le modèle ou l'animation n'existe pas
     */
    public Instance apparition(String id, Location ou, float yaw, String animation, float taille) {
        ModeleBB m = modele(id);
        if (m == null || ou == null || ou.getWorld() == null) return null;
        Location l = ou.clone();
        l.setYaw(yaw);
        l.setPitch(0);
        org.bukkit.entity.Marker base = l.getWorld().spawn(l, org.bukkit.entity.Marker.class, e -> e.setPersistent(false));
        Instance i = new Instance(m, base, false, yaw);
        if (i.trouver(animation) == null) { base.remove(); return null; }
        i.pantin = true;  // comme un pantin : il ne joue que cette animation et disparaît à la fin
        i.taille = Math.max(0.05f, Math.min(16f, taille));
        i.fin = base::remove;
        instances.put(base.getUniqueId(), i);
        i.demarrer(animation, false, false);
        return i;
    }

    /** Éclats d'impact livrés avec Vorace (exemples/modeles), voir modeles.eclat-impact. */
    public static final String ECLAT_TOUCHE = "vorace_impact", ECLAT_GARDE = "vorace_garde";

    /**
     * Éclat en 3D (traits blancs, petits carrés, éclair au centre) là où {@code source} touche {@code cible} : sur le bord
     * de la boîte de la cible tourné vers la source, à hauteur de ses yeux (bornée à la boîte), face à elle. {@code garde} :
     * l'éclat plus grand d'un coup paré, devant la cible. Rien si modeles.eclat-impact est coupé ou si le modèle manque.
     */
    public boolean eclat(org.bukkit.entity.Entity cible, org.bukkit.entity.Entity source, boolean garde) {
        if (cible == null || !plugin.getConfig().getBoolean("modeles.eclat-impact", true)) return false;
        org.bukkit.util.BoundingBox b = cible.getBoundingBox();
        org.bukkit.util.Vector centre = b.getCenter();
        org.bukkit.util.Vector vers;
        double hauteur = centre.getY();
        if (source != null && source.getWorld().equals(cible.getWorld())) {
            Location oeil = source instanceof org.bukkit.entity.LivingEntity v ? v.getEyeLocation() : source.getLocation();
            vers = oeil.toVector().subtract(centre).setY(0);
            hauteur = Math.max(b.getMinY() + 0.3, Math.min(b.getMaxY() - 0.2, oeil.getY() - 0.35));
        } else {
            vers = cible.getLocation().getDirection().setY(0);
        }
        if (vers.lengthSquared() < 1e-6) vers = new org.bukkit.util.Vector(0, 0, 1);
        vers.normalize();
        double demi = Math.max(0.2, Math.min(b.getWidthX(), b.getWidthZ()) / 2);
        Location ou = new Location(cible.getWorld(), centre.getX(), hauteur, centre.getZ()).add(vers.clone().multiply(garde ? demi + 0.45 : demi * 0.9));
        // l'avant du modèle (-z) regarde la source : lacet de la direction cible -> source
        float lacet = (float) Math.toDegrees(Math.atan2(-vers.getX(), vers.getZ()));
        return apparition(garde ? ECLAT_GARDE : ECLAT_TOUCHE, ou, lacet, garde ? "garde" : "touche", 1f) != null;
    }

    /**
     * Donne aux prochaines apparitions du pantin de ce joueur un point à atteindre (le torse de sa cible) : un sort dessiné
     * pour une cible à deux blocs vole alors jusqu'à ce point, à n'importe quelle distance et hauteur (voir {@link Visee}).
     * Vaut deux secondes ; {@code null} l'efface (une compétence sans cible, un ultime).
     */
    public void viser(Player joueur, Location cible) {
        if (joueur == null) return;
        if (cible == null || cible.getWorld() == null) visees.remove(joueur.getUniqueId());
        else visees.put(joueur.getUniqueId(), new Object[] {cible.clone(), System.currentTimeMillis() + 2000});
    }

    /** Joueur → heure (ms) jusqu'à laquelle les apparitions qui volent de son pantin sont retenues (1.13.1). */
    private final Map<UUID, Long> retenues = new HashMap<>();

    /**
     * Retient pendant {@code ms} les apparitions qui volent du pantin de ce joueur (les sorts lancés), pas celles posées sur
     * un os (« @os » : pentacle, lueur dans la main) : un plugin qui fait voler lui-même un vrai projectile (matsuri-coeur,
     * projectiles précis) évite ainsi d'en montrer deux. 0 l'annule.
     */
    public void retenirApparitions(Player joueur, long ms) {
        if (joueur == null) return;
        if (ms <= 0) retenues.remove(joueur.getUniqueId());
        else retenues.put(joueur.getUniqueId(), System.currentTimeMillis() + ms);
    }

    /** Le lanceur voit ses sorts dessinés par son mod (mod.dessin-sorts) : ses apparitions retenues le sont aussi sur ses os. */
    private boolean sortDuMod(UUID joueur) {
        if (joueur == null || plugin.modClient() == null) return false;
        Player j = Bukkit.getPlayer(joueur);
        return j != null && plugin.modClient().voitSorts(j);
    }

    private boolean retenue(UUID joueur) {
        Long t = joueur == null ? null : retenues.get(joueur);
        if (t == null) return false;
        if (t < System.currentTimeMillis()) { retenues.remove(joueur); return false; }
        return true;
    }

    /** Le point visé par ce joueur s'il est encore valable et dans ce monde, sinon null. */
    private Location visee(UUID joueur, org.bukkit.World monde) {
        Object[] v = joueur == null ? null : visees.get(joueur);
        if (v == null) return null;
        if ((Long) v[1] < System.currentTimeMillis()) {
            visees.remove(joueur);
            return null;
        }
        Location l = (Location) v[0];
        return l.getWorld() == monde ? l : null;
    }

    /** Le joueur a un pantin en train de jouer. */
    public boolean pantinActif(Player joueur) {
        Instance i = instances.get(joueur.getUniqueId());
        return i != null && i.pantin;
    }

    // ------------------------------------------------------------------ création

    /** Pose un modèle (sauvegardé avec le monde). */
    public Instance poser(String id, Location ou, float yaw, String animation) {
        ModeleBB m = modele(id);
        if (m == null) return null;
        Location l = ou.clone();
        l.setYaw(yaw);
        l.setPitch(0);
        float largeur = (float) Math.max(0.3, Math.min(8, m.largeur() / 16.0)), hauteur = (float) Math.max(0.3, Math.min(16, m.hauteur() / 16.0));
        Interaction base = l.getWorld().spawn(l, Interaction.class, e -> {
            e.setInteractionWidth(largeur);
            e.setInteractionHeight(hauteur);
            e.setResponsive(true);
            e.getPersistentDataContainer().set(clePose, PersistentDataType.STRING, m.id() + "|" + (animation == null ? "" : animation) + "|" + yaw);
        });
        Instance i = new Instance(m, base, false, yaw);
        instances.put(base.getUniqueId(), i);
        i.reconstruire();
        if (animation != null && !animation.isBlank()) i.jouer(animation, false);
        return i;
    }

    /** Un mob porte le modèle : il devient invisible et le modèle suit ses mouvements. */
    public Instance attacher(LivingEntity mob, String id) {
        ModeleBB m = modele(id);
        if (m == null) return null;
        Instance ancien = instances.get(mob.getUniqueId());
        if (ancien != null) ancien.supprimerParties();
        mob.getPersistentDataContainer().set(cleMob, PersistentDataType.STRING, m.id());
        mob.setInvisible(true);
        Instance i = new Instance(m, mob, true, mob.getLocation().getYaw());
        Float t = mob.getPersistentDataContainer().get(cleTaille, PersistentDataType.FLOAT);
        if (t != null) i.taille = Math.max(0.05f, Math.min(16f, t));
        instances.put(mob.getUniqueId(), i);
        i.reconstruire();
        return i;
    }

    public void retirer(Instance i) {
        i.supprimerParties();
        instances.remove(i.base.getUniqueId());
        if (i.mob) {
            i.base.getPersistentDataContainer().remove(cleMob);
            i.base.getPersistentDataContainer().remove(cleTaille);
            if (i.base instanceof LivingEntity le) le.setInvisible(false);
        } else {
            i.base.remove();
        }
    }

    public Instance instance(Entity base) {
        return base == null ? null : instances.get(base.getUniqueId());
    }

    /** Instance la plus proche d'un endroit, ou null. */
    public Instance plusProche(Location l, double rayon) {
        Instance meilleur = null;
        double d = rayon * rayon;
        for (Instance i : instances.values()) {
            if (!i.base.getWorld().equals(l.getWorld())) continue;
            double x = i.base.getLocation().distanceSquared(l);
            if (x <= d) { d = x; meilleur = i; }
        }
        return meilleur;
    }

    /** Recrée les modèles des entités chargées (démarrage, chargement d'un chunk). */
    public void charger(Collection<? extends Entity> entites) {
        for (Entity e : entites) {
            PersistentDataContainer pdc = e.getPersistentDataContainer();
            if (e instanceof Display && pdc.has(clePartie, PersistentDataType.BYTE)) { e.remove(); continue; } // reste d'un arrêt brutal
            if (instances.containsKey(e.getUniqueId())) continue;
            String pose = pdc.get(clePose, PersistentDataType.STRING);
            if (pose != null && e instanceof Interaction) {
                String[] p = pose.split("\\|", -1);
                ModeleBB m = modele(p[0]);
                if (m == null) continue;
                float yaw = 0;
                try { yaw = p.length > 2 ? Float.parseFloat(p[2]) : e.getLocation().getYaw(); } catch (NumberFormatException ignore) { }
                Instance i = new Instance(m, e, false, yaw);
                try { if (p.length > 3) i.taille = Math.max(0.05f, Math.min(16f, Float.parseFloat(p[3]))); } catch (NumberFormatException ignore) { }
                instances.put(e.getUniqueId(), i);
                i.reconstruire();
                if (p.length > 1 && !p[1].isBlank()) i.jouer(p[1], false);
                continue;
            }
            String mob = pdc.get(cleMob, PersistentDataType.STRING);
            if (mob != null && e instanceof LivingEntity le && !le.isDead()) {
                ModeleBB m = modele(mob);
                if (m == null) continue;
                Instance i = new Instance(m, e, true, e.getLocation().getYaw());
                Float t = pdc.get(cleTaille, PersistentDataType.FLOAT);
                if (t != null) i.taille = Math.max(0.05f, Math.min(16f, t));
                instances.put(e.getUniqueId(), i);
                i.reconstruire();
            }
        }
    }

    // ------------------------------------------------------------------ animation

    /** Relit les réglages de la section « modeles » de config.yml. */
    void lireReglages() {
        try {
            intervalle = Math.max(1, Math.min(5, plugin.getConfig().getInt("modeles.intervalle-tics", 2)));
            distance = Math.max(0, plugin.getConfig().getInt("modeles.distance-affichage", 48));
            fonduTics = (int) Math.round(Math.max(0, Math.min(2, plugin.getConfig().getDouble("modeles.fondu-secondes", 0.2))) * 20);
            fonduCoupsTics = (int) Math.round(Math.max(0, Math.min(2, plugin.getConfig().getDouble("modeles.fondu-coups-secondes", 0.0))) * 20);
            teinteDegats = plugin.getConfig().getBoolean("modeles.teinte-degats", true);
            eclairTics = Math.max(0, Math.min(10, plugin.getConfig().getInt("modeles.eclair-tics", 2)));
            arretTics = Math.max(0, Math.min(10, plugin.getConfig().getInt("modeles.arret-tics", 2)));
            suiviTete = plugin.getConfig().getBoolean("modeles.suivi-tete", true);
            effetsActifs = plugin.getConfig().getBoolean("modeles.effets", true);
            peauRotationY = (float) plugin.getConfig().getDouble("pantin.correction.rotation-y", 0);
            peauDecalageY = (float) plugin.getConfig().getDouble("pantin.correction.decalage-y", 0.25);
            pantinMonte = plugin.getConfig().getBoolean("pantin.monter-sur-le-joueur", true);
            pauseFinTics = (int) Math.round(Math.max(0, Math.min(1, plugin.getConfig().getDouble("pantin.pause-fin-secondes", 0.1))) * 20);
            sortieTics = (int) Math.round(Math.max(0, Math.min(1, plugin.getConfig().getDouble("pantin.retour-secondes", 0.25))) * 20);
            pantinCacherTete = plugin.getConfig().getBoolean("pantin.cacher-sa-tete", false);
            pantinRecul = (float) Math.max(0, Math.min(12, plugin.getConfig().getDouble("pantin.recul-pour-soi", 4)));
            pretPourTous = plugin.getConfig().getBoolean("pantin.pret-pour-tous", false);
            pantinCorpsVersMouvement = plugin.getConfig().getBoolean("pantin.corps-vers-le-mouvement", true);
            economieImages = plugin.getConfig().getBoolean("modeles.economie-images", true);
            armuresFondues = plugin.getConfig().getBoolean("pantin.armures-fondues", true);
            pantinFoule = Math.max(0, plugin.getConfig().getInt("pantin.permanent.foule", 8));
            pantinTaille = (float) Math.max(0.25, Math.min(4, plugin.getConfig().getDouble("pantin.taille", 0.9375)));
            pantinCorpsSuit = (float) Math.max(0.05, Math.min(1, plugin.getConfig().getDouble("pantin.corps-suit-regard", 0.3)));
            pantinTeteMax = (float) Math.max(0, Math.min(75, plugin.getConfig().getDouble("pantin.tete-max", 50)));
            pantinTeteVivante = plugin.getConfig().getBoolean("pantin.tete-vivante", true);
            pantinJambesVivantes = plugin.getConfig().getBoolean("pantin.jambes-vivantes", true);
            jambesCache.clear();
            corpsEntierCache.clear();
            cameraCinema = plugin.getConfig().getBoolean("pantin.camera-ultimes", true);
            cameraMonture = "monture".equalsIgnoreCase(plugin.getConfig().getString("pantin.camera-mode", "spectateur"));
        } catch (Throwable t) {
            intervalle = 2;
        }
    }

    private void tic() {
        tic++;
        boolean verifier = tic % 10 == 0;
        Map<World, List<Player>> joueurs = new HashMap<>();
        for (Instance i : new ArrayList<>(instances.values())) {
            try {
                if (verifier || i.distanceJoueur < 0) {
                    i.verifierDistance(joueurs);
                    if (i.permanent) i.distancesPantin(false);
                }
                if (i.endormi) {
                    // personne ne regarde : aucune entité d'affichage, aucun calcul ; seulement la fin du modèle
                    if (i.fixe != null || !i.base.isValid() || i.base.isDead() || (i.pantin && !i.permanent && i.forcee == null)) {
                        i.supprimerParties();
                        instances.remove(i.base.getUniqueId());
                        i.finir();
                    }
                    continue;
                }
                int iv = i.pantin && i.mob ? 1 : i.lointain ? Math.min(10, intervalle * 2) : intervalle;  // pantin d'un joueur : chaque tic
                if (!i.mettreAJour(iv)) {
                    i.supprimerParties();
                    instances.remove(i.base.getUniqueId());
                    i.finir();
                } else if (i.veille) {
                    // son animation est finie : il passe en veille (entités gardées, cachées)
                    instances.remove(i.base.getUniqueId());
                    veilles.put(i.base.getUniqueId(), i);
                }
            } catch (Throwable ex) {
                // une erreur (même de type Error) ne doit jamais figer tous les modèles : on la note une fois et on continue
                derniereErreur = i.modele.id() + " : " + ex;
                if (!erreurJournalisee) {
                    erreurJournalisee = true;
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Animation du modèle " + i.modele.id() + " impossible", ex);
                }
            }
        }
        for (Instance i : new ArrayList<>(veilles.values())) {
            try {
                if (!i.mettreAJour(1)) {
                    i.supprimerParties();
                    veilles.remove(i.base.getUniqueId());
                    i.finir();
                }
            } catch (Throwable ex) {
                veilles.remove(i.base.getUniqueId());
                try { i.supprimerParties(); } catch (Throwable ignore) { /* déjà parti */ }
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Pantin en veille de " + i.base.getName() + " retiré", ex);
            }
        }
        ModClient modc = plugin.modClient();
        if (modc != null) modc.finDeTic();
    }

    /** Gestes de visée du pantin : leurs bras suivent le regard vers le haut ou le bas (voir Animateur.posesCompletes). */
    /**
     * Poids du geste de fond (la main qui tient un objet) : le reste laisse passer un peu du mouvement du corps, le bras qui
     * porte l'épée balance légèrement avec la marche au lieu d'être figé.
     */
    static final float POIDS_FOND = 0.85f;

    static final java.util.Set<String> VISEES = java.util.Set.of("viser_arc", "viser_arc_tenu", "tir_arc", "viser_arbalete", "garde_bouclier",
        "longue_vue", "cor");

    /**
     * Mouvements du pantin des joueurs réglés sur leur vitesse : {nom, vitesse pour laquelle l'animation est écrite (blocs
     * par tic : marche du jeu 0,2158, sprint 0,2806, accroupi 0,0648, échelle 0,1176), cadence minimale}. L'ordre compte :
     * « accroupi_marche » avant « marche ».
     */
    private static final Object[][] RYTHMES = {
        {"accroupi_marche", 0.0648, 0.4}, {"marche", 0.2158, 0.45}, {"course", 0.2806, 0.6}, {"recul", 0.2158, 0.45},
        {"pas_droite", 0.2158, 0.45}, {"pas_gauche", 0.2158, 0.45}, {"echelle", 0.1176, 0.0}, {"ramper", 0.0648, 0.0},
    };

    /** Rôles automatiques joués par-dessus l'animation en cours (seuls les os qu'ils animent changent). */
    static final java.util.Set<String> PAR_DESSUS = java.util.Set.of("degat", "attaque", "clic");

    /** Un modèle en jeu. */
    public final class Instance {
        final ModeleBB modele;
        final Entity base;
        final boolean mob;
        float yaw;
        // ---- mod client (1.15.0, voir ModClient et fr.vorace.mod.Protocole) ----
        /** Identifiant de ce modèle affiché pour le mod ; versionMod change quand ses entités d'affichage sont refaites. */
        final int idMod = ModClient.prochainId();
        int versionMod, revisionMod;
        /** Place de chaque entité d'affichage par rapport à son os (par identifiant d'entité), et celles qui ont changé depuis la dernière image. */
        final Map<Integer, fr.vorace.mod.Protocole.Liaison> liaisonsMod = new HashMap<>();
        final List<fr.vorace.mod.Protocole.Liaison> liaisonsChangees = new ArrayList<>();
        /** Ce qui a servi à calculer la dernière image : le mod refait le même calcul à chaque image de l'écran. */
        List<Animateur.Couche> couchesMod;
        float teteYawMod, tetePitchMod, leveMod, inclinaisonMod, regardMod = Float.NaN, siegeMod;
        private boolean gelMod;
        /** (1.29.0) État donné au mod ({@link fr.vorace.mod.Protocole#AGGRO} : le mob a une cible, ses yeux luisent). */
        int etatMod;
        /** En veille (voir Modeles.veilles) ; veillePrete : ses entités sont cachées et leurs places connues du mod. */
        boolean veille;
        private boolean veillePrete;
        ItemDisplay[] parties = new ItemDisplay[0];
        private TextDisplay[] etiquettes = new TextDisplay[0];
        private ItemStack[] objets = new ItemStack[0], rouges;
        private final Transformation[] envoyees;
        private final boolean[] estEtiquette;
        private final boolean aEtiquettes;
        /** Animation demandée (commande, API, clic, dégâts) ; null = animation automatique. */
        private String forcee;
        private boolean forceeBoucle, forceePartielle;
        private long debutForcee;
        private String auto;
        private long debutAuto;
        /** Animation complète affichée, et la précédente pendant le fondu. */
        private String pleine, avant;
        private long debutPleine, debutAvant, debutFondu = Long.MIN_VALUE / 2;
        /** Durée (tics) du fondu d'entrée en cours, et vrai si l'animation demandée est un coup (voir fonduCoupsTics). */
        private int fonduEnCours = 4;
        private boolean entreeCoup;
        private boolean pleineBoucle, avantBoucle;
        /** Derniers temps vus pour les clés d'effet (animation complète, animation par-dessus). */
        private double tEffetPleine = -1e-9, tEffetDessus = -1e-9;
        private String effetDessusCle;
        private Location derniere;
        /** Mort : la base n'existe plus, le modèle reste ici le temps de l'animation. */
        private Location fixe;
        /** Joueurs qui voient le modèle ; null = tout le monde. */
        private java.util.Set<UUID> spectateurs;
        /** Joueurs à qui ce modèle est caché (1.8.6), même s'il est visible de tous les autres. */
        private final java.util.Set<UUID> caches = new java.util.HashSet<>();
        private float taille = 1f;
        /** Personne à portée : les entités d'affichage sont retirées. */
        boolean endormi = true;
        /** Joueur le plus proche au-delà de la moitié de la distance d'affichage : images deux fois moins souvent. */
        boolean lointain;
        double distanceJoueur = -1;
        private long finTeinte = -1;
        /** Fin de l'éclair blanc d'une touche (puis la teinte rouge) et de l'arrêt sur l'impact ; -1 : aucun. */
        private long finEclair = -1, finArret = -1;
        private ItemStack[] eclairs;
        private Pose[] dernieresPoses;
        /** Regard imposé par l'API (degrés, par rapport au corps) ; NaN = celui du mob. */
        private float regardYaw = Float.NaN, regardPitch = Float.NaN;
        /**
         * Pantin d'un joueur, après sa dernière animation : retour en fondu vers la pose que le jeu donne au vrai joueur
         * (tic de début ; -1 = aucun), depuis la pose où l'animation s'est arrêtée.
         */
        private long debutRetour = -1;
        private Animation retourAnim;
        private double retourTemps;
        /** Pantin permanent : il ne disparaît jamais de lui-même et joue ses mouvements entre deux animations demandées. */
        boolean permanent;
        /** Pantin permanent : appelé à la fin de l'animation demandée en cours. */
        Runnable apresAnimation;
        /** Pantin permanent : posture qui choisit les variantes des mouvements (« marche_combat »...). */
        String posture;
        /**
         * (1.23.0) Pantin permanent : familles de l'arme tenue, de la plus précise à la moins précise (« epee_ecu », « epee ») :
         * chaque mouvement prend sa variante « marche_epee_ecu », sinon « marche_epee », sinon « marche ».
         */
        String[] prises = new String[0];
        /** Le mouvement en cours est-il une variante d'arme (elle pose elle-même les bras : pas de geste de fond) ? */
        boolean autoPrise;
        /** (1.23.0) Joueur mort : son corps joue « mort » jusqu'à ce tic, puis le pantin est lâché. -1 : vivant. */
        long finMort = -1;
        /**
         * Pantin permanent : tics entre deux images de ses morceaux vus par les autres (1 : quelqu'un tout près ; plus loin,
         * moins souvent, le jeu adoucit entre deux images). Sa copie pour lui-même reste à chaque tic.
         */
        int ivAutres = 1;
        private boolean imageAutres = true;
        /** Pantin permanent : joueurs trop loin, qui voient le joueur du jeu à la place de ses morceaux. */
        private final java.util.Set<UUID> loinDe = new java.util.HashSet<>();

        private int ivAutres(int intervalle) {
            return permanent ? Math.max(intervalle, ivAutres) : intervalle;
        }

        /** Morceaux vus par les autres (pas la copie pour soi). */
        private List<Display> morceauxAutres() {
            List<Display> l = new ArrayList<>(parties.length + armures.length);
            for (ItemDisplay d : parties) if (d != null && d.isValid()) l.add(d);
            for (ItemDisplay d : armures) if (d != null && d.isValid()) l.add(d);
            return l;
        }

        /**
         * Pantin permanent, toutes les demi-secondes : au-delà de pantin.permanent.distance, un joueur ne reçoit plus les
         * morceaux du pantin et voit le joueur du jeu (son équipement et lui rendus chez ce seul joueur : Pantins.lointain) ;
         * le rythme des images suit la distance du plus proche des autres.
         */
        void distancesPantin(boolean refait) {
            if (!permanent || proprietaire == null || endormi) return;
            Player soi = Bukkit.getPlayer(proprietaire);
            if (soi == null) return;
            if (refait) loinDe.clear();   // morceaux refaits : visibles de tous par défaut
            Location l = position();
            double seuil = plugin.getConfig().getDouble("pantin.permanent.distance", 0);
            double plusPres = Double.MAX_VALUE;
            int autour = 0;
            List<Display> morceaux = null;
            Pantins pa = plugin.pantins();
            for (Player j : l.getWorld().getPlayers()) {
                if (j.getUniqueId().equals(proprietaire)) continue;
                double d = j.getLocation().distance(l);
                plusPres = Math.min(plusPres, d);
                if (d < 32) autour++;
                boolean loin = seuil > 0 && d > seuil + (loinDe.contains(j.getUniqueId()) ? -4 : 0);
                if (loin == loinDe.contains(j.getUniqueId())) continue;
                if (morceaux == null) morceaux = morceauxAutres();
                if (loin) {
                    loinDe.add(j.getUniqueId());
                    for (Display x : morceaux) j.hideEntity(plugin, x);
                } else {
                    loinDe.remove(j.getUniqueId());
                    for (Display x : morceaux) montrerA(j, x);
                }
                if (pa != null) pa.lointain(soi, j, loin);
            }
            ivAutres = plusPres < 16 ? 1 : plusPres < 32 ? 2 : plusPres < 64 ? 3 : 4;
            // dans une foule, chacun reçoit les images de tous les autres : une image tous les 2 tics (3 dans une très grosse
            // foule), le jeu adoucit entre deux. Le nombre de paquets croît comme le carré du nombre de joueurs réunis.
            if (pantinFoule > 0 && autour > pantinFoule) ivAutres = Math.max(ivAutres, autour > pantinFoule * 3 ? 3 : 2);
        }
        /** Pantin d'un joueur : disparaît à la fin de son animation, ses os « peau_ » portent des têtes de joueur. */
        boolean pantin;
        UUID proprietaire;
        /** Apparition visée : ses pièces volent jusqu'à une vraie cible (null : jouée telle qu'elle est dessinée). */
        Visee visee;
        Runnable fin;
        final Map<Integer, ItemStack> peaux = new HashMap<>();

        /** Appelé une fois quand le modèle disparaît (pantin : le joueur redevient visible). */
        void finir() {
            ModClient modc = plugin.modClient();
            if (modc != null) modc.fin(this);
            finCinema();
            Runnable r = fin;
            fin = null;
            if (r != null) {
                try { r.run(); } catch (Throwable t) { plugin.getLogger().warning("Fin du pantin : " + t); }
            }
        }

        Instance(ModeleBB modele, Entity base, boolean mob, float yaw) {
            this.modele = modele;
            this.base = base;
            this.mob = mob;
            this.yaw = yaw;
            int n = modele.parties().size();
            this.envoyees = new Transformation[n];
            this.estEtiquette = new boolean[n];
            boolean e = false;
            for (int k = 0; k < n; k++) { estEtiquette[k] = modele.parties().get(k).etiquette(); e |= estEtiquette[k]; }
            this.aEtiquettes = e;
        }

        public ModeleBB modele() { return modele; }
        public Entity base() { return base; }
        public boolean surMob() { return mob; }
        public String animation() { return forcee != null ? forcee : auto; }
        public float taille() { return taille; }
        /** Vrai si aucun joueur n'est à portée (le modèle n'a pas d'entité d'affichage en ce moment). */
        public boolean endormi() { return endormi; }

        /** Seuls ces joueurs voient le modèle (null ou vide : tout le monde). */
        public void visiblePour(Collection<? extends Player> joueurs) {
            spectateurs = joueurs == null || joueurs.isEmpty() ? null : new java.util.HashSet<>(joueurs.stream().map(Player::getUniqueId).toList());
            appliquerVisibilite();
            distanceJoueur = -1; // revérifie la portée avec les nouveaux spectateurs
        }

        public boolean prive() { return spectateurs != null; }

        public boolean voit(UUID joueur) { return !caches.contains(joueur) && (spectateurs == null || spectateurs.contains(joueur)); }

        /** Cache (ou remontre) le modèle à ce joueur seulement ; les autres continuent de le voir comme avant. */
        public void cachePour(Player joueur, boolean cache) {
            if (joueur == null) return;
            boolean change = cache ? caches.add(joueur.getUniqueId()) : caches.remove(joueur.getUniqueId());
            if (!change) return;
            if (cache) appliquerVisibilite();
            else for (Display d : affichages()) if (spectateurs == null || spectateurs.contains(joueur.getUniqueId())) montrerA(joueur, d);
            distanceJoueur = -1;
        }

        public boolean cache(UUID joueur) { return caches.contains(joueur); }

        private List<Display> affichages() {
            List<Display> l = new ArrayList<>(parties.length + etiquettes.length);
            for (ItemDisplay d : parties) if (d != null && d.isValid()) l.add(d);
            for (ItemDisplay d : armures) if (d != null && d.isValid()) l.add(d);
            for (ItemDisplay d : partiesSoi) if (d != null && d.isValid()) l.add(d);
            for (ItemDisplay d : armuresSoi) if (d != null && d.isValid()) l.add(d);
            for (TextDisplay d : etiquettes) if (d != null && d.isValid()) l.add(d);
            return l;
        }

        void appliquerVisibilite() {
            for (Display d : affichages()) cacher(d);
        }

        private void cacher(Display d) {
            d.setVisibleByDefault(spectateurs == null && !(dessinMod && d instanceof ItemDisplay));
            if (spectateurs != null) for (UUID u : spectateurs) {
                Player j = Bukkit.getPlayer(u);
                if (j != null && !caches.contains(u)) montrerA(j, d);
            }
            for (UUID u : caches) {
                Player j = Bukkit.getPlayer(u);
                if (j != null) j.hideEntity(plugin, d);
            }
        }

        public int partiesValides() {
            int n = 0;
            for (ItemDisplay d : parties) if (d != null && d.isValid()) n++;
            return n;
        }

        /** Résumé de l'état réel des entités d'affichage (pour /vorace modele info). */
        public String etat() {
            double somme = 0;
            int n = 0;
            for (ItemDisplay d : parties) {
                if (d == null || !d.isValid()) continue;
                Transformation tr = d.getTransformation();
                Vector3f v = tr.getTranslation();
                Quaternionf q = tr.getLeftRotation();
                somme += v.x * 1.3 + v.y * 1.7 + v.z * 1.9 + q.x * 2.3 + q.y * 2.9 + q.z * 3.1 + q.w * 3.7;
                n++;
                if (n == 1) {
                    somme += d.getInterpolationDuration() * 1000;
                }
            }
            long tAnim = forcee != null ? tic - debutForcee : tic - debutAuto;
            String vue = endormi ? "endormi (aucun joueur à " + distance + " blocs)" : lointain ? "lointain" : "proche";
            return "animation=" + animation() + (forcee != null ? " (demandée" + (forceeBoucle ? ", en boucle" : "") + (forceePartielle ? ", par-dessus" : "") + ")" : " (auto)")
                + " t=" + String.format(Locale.ROOT, "%.2f", tAnim / 20.0) + "s parties=" + n + "/" + modele.parties().stream().filter(ModeleBB.Partie::visible).count()
                + " taille=" + String.format(Locale.ROOT, "%.2f", taille) + " vue=" + vue
                + " empreinte=" + String.format(Locale.ROOT, "%.4f", somme);
        }

        // -------------------------------------------------------------- portée

        /** Joueur le plus proche (parmi ceux qui voient le modèle) : endort ou réveille le modèle. */
        void verifierDistance(Map<World, List<Player>> cache) {
            Location l = position();
            World w = l.getWorld();
            double meilleur = Double.MAX_VALUE;
            if (w != null) {
                for (Player j : cache.computeIfAbsent(w, World::getPlayers)) {
                    if (!voit(j.getUniqueId())) continue;
                    meilleur = Math.min(meilleur, j.getLocation().distanceSquared(l));
                }
            }
            distanceJoueur = meilleur == Double.MAX_VALUE ? Double.MAX_VALUE : Math.sqrt(meilleur);
            // caché à certains joueurs : on le leur recache (nouvelles parties, joueur reconnecté)
            if (!caches.isEmpty() && !endormi) appliquerVisibilite();
            if (distance <= 0) {
                lointain = false;
                if (endormi) reveiller();
                return;
            }
            // un peu de marge pour ne pas faire apparaître et disparaître le modèle à chaque pas à la limite
            double rayon = distance + modele.largeur() / 16.0 * taille;
            if (endormi ? distanceJoueur <= rayon : distanceJoueur <= rayon + 4) {
                lointain = distanceJoueur > rayon / 2;
                if (endormi) reveiller();
            } else if (!endormi) {
                supprimerParties();
                endormi = true;
            }
        }

        private void reveiller() {
            endormi = false;
            reconstruire();
        }

        private float porteeVue() {
            // view_range 1 = 64 blocs (réglage « distance des entités » du joueur à 100 %)
            // pantin permanent : vu aussi loin que le joueur lui-même (pas de trou dans la vue entre 56 blocs et la portée du jeu)
            if (permanent) return 2.5f;
            return distance <= 0 ? 2f : (float) Math.max(0.5, (distance + 8) / 64.0);
        }

        // -------------------------------------------------------------- entités

        void reconstruire() {
            supprimerParties();
            ModClient mcDessin = plugin.modClient();
            boolean pantinDeJoueur = pantin && mob && base instanceof Player;
            // (1.20.0) les autres modèles (mobs, effets, modèles posés) aussi, avec mod.dessin-modeles ; pas un modèle visé
            // (sort tendu vers sa cible : ses poses ne sont pas données au mod)
            dessinMod = mcDessin != null && (pantinDeJoueur ? mcDessin.dessinePantins() : mcDessin.dessineModeles() && visee == null);
            osPeauMod.clear();
            if (dessinMod && pantinDeJoueur && mcDessin.dessineCorps()) {
                for (fr.vorace.mod.Corps.Boite b : fr.vorace.mod.Corps.boites(modele, false)) osPeauMod.add(b.os());
            }
            corpsMod = !osPeauMod.isEmpty();
            teinteMod = 0;
            if (endormi) return;
            Location l = position();
            l.setYaw(0);
            l.setPitch(0);
            int n = modele.parties().size();
            parties = new ItemDisplay[n];
            etiquettes = new TextDisplay[aEtiquettes ? n : 0];
            objets = new ItemStack[n];
            rouges = null;
            eclairs = null;
            finTeinte = -1;
            java.util.Arrays.fill(envoyees, null);
            float vue = porteeVue();
            for (int k = 0; k < n; k++) {
                if (!modele.parties().get(k).visible()) continue;
                String id = GenerateurModeles.idPartie(modele.id(), k);
                ItemStack peau = peaux.get(k);
                ItemStack objet = peau != null ? peau : plugin.objets().objetVisuel(id);
                final int k2 = k;
                objets[k] = objet;
                parties[k] = l.getWorld().spawn(l, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setItemStack(objet);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.getPersistentDataContainer().set(clePartie, PersistentDataType.BYTE, (byte) 1);
                    d.setTeleportDuration(2);
                    d.setViewRange(vue);
                    // os « lum_... » : toujours éclairé à fond (feu, météorite, fissures qui brillent dans le noir)
                    String nomOs = modele.parties().get(k2).nom();
                    if (nomOs != null && nomOs.toLowerCase(Locale.ROOT).startsWith("lum_")) d.setBrightness(new Display.Brightness(15, 15));
                    if (spectateurs != null || dessinMod) d.setVisibleByDefault(false);
                });
            }
            armures = new ItemDisplay[armureObjets.size()];
            armuresEnvoyees = new Transformation[armures.length];
            for (int a = 0; a < armures.length; a++) {
                ItemStack objet = armureObjets.get(a);
                final ItemDisplay.ItemDisplayTransform reglage = tenue(a);
                armures[a] = l.getWorld().spawn(l, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setItemStack(objet);
                    // objet tenu : le réglage « en main » de son modèle (épée, arme de poing…), comme le jeu le tient
                    d.setItemDisplayTransform(reglage);
                    d.getPersistentDataContainer().set(clePartie, PersistentDataType.BYTE, (byte) 1);
                    d.setTeleportDuration(2);
                    d.setViewRange(vue);
                    if (spectateurs != null || dessinMod) d.setVisibleByDefault(false);
                });
            }
            Player proprio = proprietaire == null ? null : Bukkit.getPlayer(proprietaire);
            if (copieSoi() && proprio != null) {
                partiesSoi = new ItemDisplay[n];
                envoyeesSoi = new Transformation[n];
                for (int k = 0; k < n; k++) {
                    if (parties[k] == null) continue;
                    String nomOs = modele.parties().get(k).nom();
                    partiesSoi[k] = afficher(l, objetSoi(k), vue, nomOs != null && nomOs.toLowerCase(Locale.ROOT).startsWith("lum_"), proprio);
                    proprio.hideEntity(plugin, parties[k]);
                }
                armuresSoi = new ItemDisplay[armures.length];
                armuresEnvoyeesSoi = new Transformation[armures.length];
                for (int a = 0; a < armures.length; a++) {
                    armuresSoi[a] = afficher(l, armureSoi(a), vue, false, proprio);
                    if (main(a) != 0) armuresSoi[a].setItemDisplayTransform(tenue(a));
                    proprio.hideEntity(plugin, armures[a]);
                }
            }
            derniere = l;
            if (spectateurs != null || !caches.isEmpty()) appliquerVisibilite();
            Player soi = proprietaire == null ? null : Bukkit.getPlayer(proprietaire);
            if (soi != null && pantinCacherTete) {
                // cachée d'abord ; teteProprietaire la remontre si elle s'éloigne des yeux
                int kt = indexTete();
                if (kt >= 0 && kt < parties.length && parties[kt] != null) soi.hideEntity(plugin, parties[kt]);
                for (int a = 0; a < armures.length; a++) if (armures[a] != null && armureOs.get(a) == kt) soi.hideEntity(plugin, armures[a]);
                teteSoi = null;
            }
            // pantin monté : chaque morceau est passager du joueur ; son jeu le place lui-même à chaque image, sans retard
            if (monte()) monter();
            if (permanent) distancesPantin(true);
            mettreAJour(1);
        }

        /** Couches d'armure du pantin : os porteur et objet affiché ; leurs entités et dernières transformations. */
        final List<Integer> armureOs = new ArrayList<>();
        final List<ItemStack> armureObjets = new ArrayList<>();
        /** 0 : couche d'armure ; 1 : objet tenu en main droite ; 2 : en main gauche ; 3 : sur la tête ; 4 : cape dans le dos. */
        final List<Integer> armureMain = new ArrayList<>();
        /** Bout de l'avant-bras vu depuis le pivot de l'os qui tient l'objet (pixels, repère de repos ; voir Modeles.bout). */
        final List<Vector3f> armureBout = new ArrayList<>();
        /** Échelle de chaque couche dans son propre modèle (pièce d'armure 3D) ; 1 pour les couches d'ArmuresPantin. */
        final List<Float> armureEchelle = new ArrayList<>();

        private Vector3f bout(int a) {
            return a < armureBout.size() ? new Vector3f(armureBout.get(a)) : new Vector3f();
        }

        private int main(int a) {
            return a < armureMain.size() ? armureMain.get(a) : 0;
        }

        /**
         * Réglage « en main » d'un objet tenu. Le jeu dessine la main gauche avec le réglage gauche du modèle retourné
         * (translation x, rotations y et z de signe opposé) ; un affichage d'objet ne le retourne pas. Les modèles du
         * jeu (épée, outil, objet à plat) ont un réglage gauche déjà retourné dans leur fichier : leur réglage droit,
         * tel quel, est donc exactement ce que le jeu fait dans la main gauche. Une arme par paire de vorace-item a son
         * propre modèle de main gauche (réglage neutre) : réglage gauche. Le bouclier : réglage gauche, corrigé à part.
         */
        private ItemDisplay.ItemDisplayTransform tenue(int a) {
            int main = main(a);
            if (main == 1 || main >= 5) return ItemDisplay.ItemDisplayTransform.THIRDPERSON_RIGHTHAND;
            if (main == 0) return ItemDisplay.ItemDisplayTransform.NONE;
            if (main == 3) return ItemDisplay.ItemDisplayTransform.HEAD;
            if (main == 4) return ItemDisplay.ItemDisplayTransform.NONE;
            ItemStack o = armureObjets.get(a);
            boolean paire = o.hasItemMeta() && o.getItemMeta().getPersistentDataContainer().has(Pantins.PAIRE);
            if (o.getType() == org.bukkit.Material.SHIELD) return ItemDisplay.ItemDisplayTransform.NONE;   // placé à la main (ECU)
            return paire ? ItemDisplay.ItemDisplayTransform.THIRDPERSON_LEFTHAND : ItemDisplay.ItemDisplayTransform.THIRDPERSON_RIGHTHAND;
        }

        private boolean bouclierGauche(int a) {
            return main(a) == 2 && armureObjets.get(a).getType() == org.bukkit.Material.SHIELD;
        }
        private ItemDisplay[] armures = new ItemDisplay[0];
        private Transformation[] armuresEnvoyees = new Transformation[0];

        boolean memeArmure(List<Map.Entry<String, ItemStack>> autre) {
            if (autre.size() != armureObjets.size()) return false;
            for (int k = 0; k < autre.size(); k++) if (!autre.get(k).getValue().isSimilar(armureObjets.get(k))) return false;
            return true;
        }

        /**
         * Copie pour le joueur lui-même : morceaux, armure et objets tenus, et leurs dernières transformations. Toute la copie
         * est marquée (MarqueSoi) : le shader du pack l'efface à la première personne, où le joueur ne voit plus son pantin
         * (retour d'Antoine du 3 déc. : « des fois c'est un peu bizarre ») ; en F5, il le voit entier, à sa vraie place. Les
         * autres voient le pantin sans marque.
         */
        private ItemDisplay[] partiesSoi = new ItemDisplay[0], armuresSoi = new ItemDisplay[0];
        private Transformation[] envoyeesSoi = new Transformation[0], armuresEnvoyeesSoi = new Transformation[0];

        /** La main du jeu tient l'objet à la première personne (seule vue restante, voir Pantins.vueMainDuJeu). */
        private boolean mainDuJeu() {
            Pantins pa = plugin.pantins();
            return pa == null || pa.vueMainDuJeu();
        }

        /**
         * (1.14.0, retour d'Antoine du 4 déc. : « on voit les bras, on voit pas le corps ») : à la première personne, le
         * joueur revoit son pantin comme avant 1.10.0, mais seulement ses bras (et ce qu'ils tiennent). Le reste de sa copie
         * (tête, torse, jambes et leur armure) est marqué : le shader du pack l'efface tout près de la caméra. En F5, entier.
         */
        private ItemStack objetSoi(int k) {
            ItemStack o = objets[k];
            if (o == null) return null;
            return MarqueSoi.bras(modele, k) ? o : MarqueSoi.marquer(o);
        }

        private ItemStack armureSoi(int a) {
            ItemStack o = armureObjets.get(a);
            boolean bras = main(a) != 0 && main(a) != 3 && main(a) < 5 || a < armureOs.size() && MarqueSoi.bras(modele, armureOs.get(a));
            return bras ? o : MarqueSoi.marquer(o);
        }

        boolean copieSoi() {
            return pantin && mob && proprietaire != null && !pantinCacherTete;
        }

        // -------------------------------------------------------------- pantin dessiné par le mod client (1.18.0)

        /**
         * Pantin d'un joueur dessiné par le mod client (mod.dessin-pantins) : ses entités d'affichage existent toujours sur le
         * serveur (le reste du code ne change pas), mais aucun jeu ne les reçoit ; le mod reçoit l'objet de chaque morceau et
         * le dessine lui-même sur le joueur. Plus d'entités ni de paquets de pose chez les joueurs.
         */
        boolean dessinMod;
        /**
         * (1.19.0) Le mod dessine le corps du joueur avec son vrai skin (mod.dessin-pantins: corps) : les morceaux du skin ne
         * lui sont plus envoyés comme objets, et il cache lui-même le vrai joueur pendant que son corps animé est dessiné.
         */
        boolean corpsMod;
        final java.util.Set<Integer> osPeauMod = new java.util.HashSet<>();
        /** Teinte du corps pour le mod : 0 aucune, 1 éclair blanc d'un coup reçu, 2 rouge des dégâts. */
        int teinteMod;

        /** Le mod cache lui-même le vrai joueur de ce pantin (le serveur n'a pas à le rendre invisible). */
        boolean corpsParLeMod() {
            // (1.22.0) pantin permanent compris : le corps animé reste dessiné par le mod tout le temps
            return corpsMod;
        }

        private void teinterMod(int teinte) {
            if (!corpsMod || teinteMod == teinte) return;
            teinteMod = teinte;
            ModClient mc = plugin.modClient();
            if (mc != null) mc.corps(this);
        }

        /** Objet posé sur chaque entité d'affichage (par identifiant d'entité), pour le mod ; et ceux qui ont changé. */
        final Map<Integer, ItemStack> objetsMod = new HashMap<>();
        final List<Integer> objetsChangesMod = new ArrayList<>();
        int revisionObjetsMod;
        /** Dernière place donnée au mod (modèle non porté) : elle n'est renvoyée que si elle change. */
        double[] placeMod;

        /** Montre une entité à un joueur, sauf un morceau d'un pantin dessiné par le mod (personne ne le reçoit). */
        private void montrerA(Player j, org.bukkit.entity.Entity d) {
            if (dessinMod && d instanceof ItemDisplay) return;
            j.showEntity(plugin, d);
        }

        /** Change l'objet d'un morceau ; le mod l'apprend à la prochaine image. */
        private void poserObjet(ItemDisplay d, ItemStack o) {
            d.setItemStack(o);
            if (!dessinMod) return;
            objetsMod.put(d.getEntityId(), o);
            objetsChangesMod.add(d.getEntityId());
            revisionObjetsMod++;
        }

        /** Mod client : les morceaux du pantin (entité, objet, réglage d'affichage, toujours éclairé). */
        List<Object[]> morceauxMod(java.util.Collection<Integer> seulement) {
            List<Object[]> l = new ArrayList<>();
            for (ItemDisplay[] t : new ItemDisplay[][]{parties, armures, partiesSoi, armuresSoi}) {
                boolean morceauxDuSkin = t == parties || t == partiesSoi;
                for (int k = 0; k < t.length; k++) {
                    ItemDisplay d = t[k];
                    if (d == null || !d.isValid() || (seulement != null && !seulement.contains(d.getEntityId()))) continue;
                    if (morceauxDuSkin && osPeauMod.contains(k)) {
                        // corps dessiné par le mod avec le vrai skin : pas d'objet pour ce morceau
                        l.add(new Object[]{d.getEntityId(), null, 0, false});
                        continue;
                    }
                    ItemStack o = objetsMod.get(d.getEntityId());
                    if (o == null && !objetsMod.containsKey(d.getEntityId())) {
                        o = d.getItemStack();
                        objetsMod.put(d.getEntityId(), o);
                    }
                    l.add(new Object[]{d.getEntityId(), o, d.getItemDisplayTransform().ordinal(), d.getBrightness() != null});
                }
            }
            return l;
        }

        /** Ce joueur doit-il voir ce modèle (ni caché pour lui, ni trop loin pour le pantin permanent) ? */
        boolean serviMod(UUID joueur) {
            return voit(joueur) && !loinDe.contains(joueur);
        }

        /** Entité d'affichage d'un objet, montrée seulement au joueur {@code seul} s'il n'est pas null. */
        private ItemDisplay afficher(Location l, ItemStack objet, float vue, boolean lumiere, Player seul) {
            ItemDisplay d = l.getWorld().spawn(l, ItemDisplay.class, e -> {
                e.setPersistent(false);
                e.setItemStack(objet);
                e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                e.getPersistentDataContainer().set(clePartie, PersistentDataType.BYTE, (byte) 1);
                e.setTeleportDuration(2);
                e.setViewRange(vue);
                if (lumiere) e.setBrightness(new Display.Brightness(15, 15));
                if (seul != null || spectateurs != null || dessinMod) e.setVisibleByDefault(false);
            });
            if (seul != null) montrerA(seul, d);
            return d;
        }

        /** Image à ne pas renvoyer : la même, ou si proche de la dernière envoyée que l'écart ne se voit pas (Animateur.memeImage). */
        private boolean dejaEnvoyee(Transformation t, Transformation avant) {
            if (avant == null) return false;
            if (t.equals(avant)) return true;
            return economieImages && t.getScale().equals(avant.getScale()) && t.getRightRotation().equals(avant.getRightRotation())
                && Animateur.memeImage(t.getTranslation(), t.getLeftRotation(), avant.getTranslation(), avant.getLeftRotation());
        }

        private void envoyer(ItemDisplay d, Transformation t, Transformation[] cache, int i, int intervalle) {
            if (dessinMod || d == null || !d.isValid() || dejaEnvoyee(t, cache[i])) return;
            cache[i] = t;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(intervalle);
            d.setTransformation(t);
        }

        /** Tête du pantin montrée au joueur lui-même (null : pas encore décidé). */
        private Boolean teteSoi;

        /** Index de l'os « peau_tete » (-1 : aucun). */
        private int indexTete() {
            for (int k = 0; k < modele.parties().size(); k++) if ("peau_tete".equalsIgnoreCase(modele.parties().get(k).nom())) return k;
            return -1;
        }

        /**
         * Tête du pantin pour son propre joueur : cachée tant qu'elle entoure ses yeux (casque à la place, visible en F5),
         * montrée dès qu'elle s'en éloigne. Seuil avec un écart pour ne pas clignoter.
         */
        private void teteProprietaire(Pose[] poses) {
            if (!pantin || proprietaire == null || !pantinCacherTete) return;
            Player soi = Bukkit.getPlayer(proprietaire);
            int k = indexTete();
            if (soi == null || k < 0 || k >= parties.length || parties[k] == null || poses[k] == null) return;
            ModeleBB.Partie partie = modele.parties().get(k);
            if (partie.cubes().isEmpty()) return;
            ModeleBB.Cube c = partie.cubes().get(0);
            double[] piv = partie.pivot();
            Vector3f centre = new Vector3f((float) (((c.de()[0] + c.a()[0]) / 2 - piv[0]) / 16), (float) (((c.de()[1] + c.a()[1]) / 2 - piv[1]) / 16),
                (float) (((c.de()[2] + c.a()[2]) / 2 - piv[2]) / 16)).mul(taille).rotate(poses[k].rotation()).add(poses[k].translation());
            double d = Math.sqrt(centre.x * centre.x + Math.pow(centre.y - soi.getEyeHeight(), 2) + centre.z * centre.z);
            boolean montrer = Boolean.TRUE.equals(teteSoi) ? d > 0.45 : d > 0.55;
            if (teteSoi != null && teteSoi == montrer) return;
            teteSoi = montrer;
            for (int a = 0; a < armures.length; a++) {
                if (armures[a] == null || armureOs.get(a) != k) continue;
                if (montrer) montrerA(soi, armures[a]); else soi.hideEntity(plugin, armures[a]);
            }
            if (montrer) {
                montrerA(soi, parties[k]);
                soi.sendEquipmentChange(soi, org.bukkit.inventory.EquipmentSlot.HEAD, new ItemStack(org.bukkit.Material.AIR));
            } else {
                soi.hideEntity(plugin, parties[k]);
                ItemStack casque = peaux.get(k);
                soi.sendEquipmentChange(soi, org.bukkit.inventory.EquipmentSlot.HEAD, casque != null ? casque : new ItemStack(org.bukkit.Material.AIR));
            }
        }

        /** Pantin d'un joueur dont les morceaux sont ses passagers. */
        boolean monte() {
            return pantin && mob && pantinMonte && base instanceof Player && ancre == null;
        }

        private Montures montures() {
            Pantins p = plugin.pantins();
            return p == null ? null : p.montures();
        }

        /** Pantin monté par paquets : place de ses morceaux sur le serveur (ils ne suivent le joueur que de loin en loin). */
        private Location posMorceaux;

        /** Lacet du corps du pantin d'un joueur (voir corpsJoueur) ; NaN avant le premier tic. */
        private float corpsLisse = Float.NaN;

        /** Une animation demandée (compétence) ou un geste (coup de bras, visée, bouclier) est en cours. */
        private boolean animationOuGeste() {
            return forcee != null;
        }

        /** Mouvements où le corps entier est tourné par l'animation : il reste dans l'axe du regard. */
        private boolean corpsAligne() {
            // (le geste de fond, la main qui tient un objet, ne compte pas : il laisse la tête tourner seule)
            return animationOuGeste() || aPlat() || auto("dormir") || auto("echelle");
        }

        /** Le mouvement automatique en cours est-il celui-là (ou sa variante de posture : « nage_combat ») ? */
        private boolean auto(String nom) {
            return auto != null && (auto.equals(nom) || auto.startsWith(nom + "_"));
        }

        /** Mouvements à plat ventre : le corps entier se penche vers le regard, la tête ne se penche pas en plus. */
        private boolean aPlat() {
            return auto("nage") || auto("vol") || auto("vrille") || auto("ramper");
        }

        /**
         * Pantin permanent : geste tenu qu'on vient de quitter (remplacé ou arrêté), figé sur sa dernière pose. Il sort en
         * fondu au lieu de disparaître d'un coup : le bras ne retombe plus entre « bander l'arc » et « arc bandé », et la
         * main de corde part bien de la corde au lâcher de la flèche.
         */
        private Animation gesteSortant;
        private double tempsSortant;
        private long debutSortie;

        /**
         * Avant de changer de geste ou de l'arrêter. Seul un geste tenu (en boucle, ou « hold ») est gardé : un geste joué
         * une fois (coup de bras, coup reçu) sort déjà tout seul. Une animation demandée ({@code dessus} faux) prend tout le
         * corps : rien n'est gardé.
         */
        private void sortir(boolean dessus, String suivant) {
            if (!dessus) {
                gesteSortant = null;
                return;
            }
            if (!pantin || !permanent || forcee == null || !forceePartielle || forcee.equals(suivant)) return;
            Animation av = trouver(forcee);
            if (av == null || !(forceeBoucle || av.boucle().equals("loop") || av.boucle().equals("hold"))) return;
            gesteSortant = av;
            tempsSortant = forceeBoucle ? tempsPiste(av, debutForcee, true) : Math.min(av.duree(), (tic - debutForcee) / 20.0);
            debutSortie = tic;
        }

        /** Un geste tenu (manger, viser, garde...) est-il en cours par-dessus les mouvements ? */
        boolean gesteTenu() {
            if (forcee == null || !forceePartielle) return false;
            Animation a = trouver(forcee);
            return a != null && (forceeBoucle || a.boucle().equals("loop") || a.boucle().equals("hold"));
        }

        /** Pantin permanent : geste de fond (voir gesteDeFond), son début, et le tic où il a commencé à sortir (-1 : en place). */
        private String fond;
        private long debutFond, finFond = -1;
        /** Geste de fond qu'on vient de remplacer, figé sur sa pose, qui sort en fondu sous le nouveau. */
        private Animation fondSortant;
        private double tempsFondSortant;
        private long debutFondSortie;
        /** Part du geste de fond (0 à 1) : il s'efface à plat ventre, sur une échelle et au lit, où les bras ont leur mouvement. */
        private float partFond = 1f;

        /** Pantin d'un joueur : sa vitesse du dernier tic (blocs par tic), à plat et en hauteur. */
        private double vitesseAuto, monteeAuto;
        /** Cape : angle de soulèvement vers l'arrière (degrés, négatif = vers l'arrière), lissé d'une image à l'autre. */
        private float angleCape;
        /** Sens du dernier déplacement (vecteur unité) et nombre de tics de suite sans bouger. */
        private double sensX, sensZ;
        private int arrets;
        /** Tics de suite au sol (voir locomotion : un tic au sol entre deux bonds n'arrête pas le saut). */
        private int ticsAuSol;
        /** Avance (secondes d'animation) du mouvement réglé sur la vitesse, et de celui d'avant pendant le fondu. */
        private double phaseAuto, phaseAvant;
        private String phaseDe, phaseAvantDe;
        private long phaseTic = -1;

        /**
         * Mouvements dont la cadence suit la vitesse réelle du joueur, comme le jeu (qui avance les jambes de la distance
         * parcourue) : les pieds ne glissent pas sous une lenteur, une vitesse ou un sprint de classe, et un joueur arrêté sur
         * une échelle ne grimpe pas dans le vide. Renvoie {vitesse pour laquelle l'animation est écrite (blocs par tic),
         * cadence minimale}, ou null pour un mouvement joué à l'horloge.
         */
        private double[] rythme(String nom) {
            if (nom == null || !pantin || !(base instanceof Player)) return null;
            for (Object[] r : RYTHMES) if (nom.equals(r[0]) || nom.startsWith(r[0] + "_")) return new double[]{(double) r[1], (double) r[2]};
            return null;
        }

        /** Une fois par tic : fait avancer le mouvement réglé sur la vitesse. */
        private void avancerPhase() {
            if (phaseTic == tic) return;
            phaseTic = tic;
            if (!java.util.Objects.equals(auto, phaseDe)) {
                phaseAvant = phaseAuto;
                phaseAvantDe = phaseDe;
                // d'une allure à l'autre (marche → course), le même pied reste devant
                Animation avant = phaseDe == null ? null : trouver(phaseDe), apres = auto == null ? null : trouver(auto);
                phaseAuto = rythme(phaseDe) != null && rythme(auto) != null && avant != null && apres != null && avant.duree() > 0
                    ? phaseAuto % avant.duree() / avant.duree() * apres.duree() : 0;
                phaseDe = auto;
            }
            double[] r = rythme(auto);
            if (r == null) return;
            double v = auto("echelle") ? monteeAuto : vitesseAuto;
            // Plus vite que l'allure pour laquelle l'animation est écrite (potion de vitesse, élan d'une compétence, bonds) :
            // la cadence ne suit qu'à 40 % et plafonne à 1,3 fois (un coureur allonge sa foulée plus qu'il n'accélère ses
            // jambes). Avant, elle suivait jusqu'à 1,8 fois : les jambes moulinaient.
            double part = v / r[0];
            phaseAuto += Math.max(r[1], part <= 1 ? part : Math.min(1.3, 1 + (part - 1) * 0.4)) / 20.0;
        }

        /** Sens du pantin couché dans un lit : la tête vers la tête du lit (le pantin est couché sur le dos, tête derrière lui). */
        private float sensDuLit(Player p, float defaut) {
            try {
                if (p.getBedLocation().getBlock().getBlockData() instanceof org.bukkit.block.data.type.Bed lit) {
                    return switch (lit.getFacing()) {
                        case SOUTH -> 180f;
                        case WEST -> 270f;
                        case NORTH -> 0f;
                        case EAST -> 90f;
                        default -> defaut;
                    };
                }
            } catch (RuntimeException e) {
                // pas dans un lit (ou lit disparu) : il garde son sens
            }
            return defaut;
        }

        /** Corps penché vers le regard (nage, vol, vrille), en degrés ; lissé d'un tic à l'autre. */
        private float inclinaison;

        /**
         * Penche le corps entier autour de la place du joueur (sa tête, à plat ventre) : positif = vers le bas. Le jeu fait
         * pareil pour la nage et les élytres (rotation de -90° moins l'inclinaison du regard).
         */
        private Pose[] pencher(Pose[] poses, float degres) {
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

        /**
         * Lacet du corps du pantin d'un joueur, appelé une fois par tic. Comme dans le jeu : à l'arrêt, la tête tourne seule
         * et le corps ne bouge pas, jusqu'à pantin.tete-max degrés (50 dans le jeu) ; au-delà, la tête entraîne le corps. En
         * marche, le corps rejoint le regard (une part de l'écart par tic : pantin.corps-suit-regard). Pendant une compétence,
         * il est face au regard tout de suite (ses effets partent dans l'axe du pantin) ; pendant un geste (coup de bras,
         * visée : les bras visent où regarde le joueur, comme le jeu aligne le corps sur un coup) et dans les mouvements où
         * l'animation tourne le corps entier, il s'aligne en deux ou trois tics.
         */
        private float corpsJoueur(float regard, boolean marche, double dx, double dz) {
            if (Float.isNaN(corpsLisse) || pantinCorpsSuit >= 1f || animationDemandee()) return corpsLisse = enDegres(regard);
            float ecart = enDegres(regard - corpsLisse);
            if (corpsAligne()) {
                corpsLisse += ecart * Math.max(pantinCorpsSuit, 0.6f);
            } else if (marche) {
                // Comme le jeu (LivingEntity.tick) : le corps se tourne vers là où il VA, pas vers là où il regarde. En
                // avançant de biais sans tourner la tête, le corps part de biais et la tête continue de regarder devant.
                // À plus de 95° du regard, il marche à reculons : le corps tourne le dos au déplacement.
                float cible = regard;
                if (pantinCorpsVersMouvement && dx * dx + dz * dz > 0.03 * 0.03) {
                    cible = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
                    if (Math.abs(enDegres(regard - cible)) > 95f) cible -= 180f;
                }
                corpsLisse += enDegres(cible - corpsLisse) * pantinCorpsSuit;
            }
            ecart = enDegres(regard - corpsLisse);
            if (Math.abs(ecart) > pantinTeteMax) corpsLisse += ecart - Math.signum(ecart) * pantinTeteMax;
            if (corpsAligne() && Math.abs(enDegres(regard - corpsLisse)) < 0.05f) corpsLisse = regard;
            return corpsLisse = enDegres(corpsLisse);
        }

        /** Monte les morceaux sur le joueur : chez les clients seulement (Montures), à défaut pour de vrai. */
        private void monter() {
            posMorceaux = null;
            if (dessinMod) return;   // personne ne reçoit ces entités : le mod pose lui-même les morceaux sur le joueur
            Montures mo = montures();
            if (mo != null && mo.actif() && base instanceof Player pj) mo.monter(pj, affichages());
            else for (Display d : affichages()) base.addPassenger(d);
        }

        /** Ce morceau est-il porté par le joueur (vrai passager, ou monté chez les clients) ? */
        private boolean porte(Display d) {
            if (dessinMod) return monte();
            if (base.equals(d.getVehicle())) return true;
            Montures mo = montures();
            return mo != null && mo.monte(d);
        }

        void supprimerParties() {
            versionMod++;
            objetsMod.clear();
            objetsChangesMod.clear();
            liaisonsMod.clear();
            liaisonsChangees.clear();
            Montures mo = montures();
            if (mo != null) mo.oublier(affichages());
            for (Display d : affichages()) d.remove();
            parties = new ItemDisplay[0];
            armures = new ItemDisplay[0];
            partiesSoi = new ItemDisplay[0];
            armuresSoi = new ItemDisplay[0];
            etiquettes = new TextDisplay[0];
        }

        Location position() {
            return fixe != null ? fixe.clone() : ancre != null ? ancre.clone() : base.getLocation();
        }

        // -------------------------------------------------------------- caméra de cinéma (ultimes)

        /** Pendant une caméra de cinéma : le pantin reste là où le joueur était (le joueur, spectateur, suit la caméra). */
        private Location ancre;
        /** Monture de la caméra : support d'armure invisible (le client adoucit ses déplacements, contrairement à un affichage). */
        private org.bukkit.entity.Entity camera;
        private org.bukkit.GameMode modeAvant;
        /** Tics depuis le début de la caméra : le client ne connaît l'entité caméra qu'au tic suivant son apparition. */
        private int ticsCamera;

        private int indexOs(String nom) {
            for (int k = 0; k < modele.parties().size(); k++) if (nom.equalsIgnoreCase(modele.parties().get(k).nom())) return k;
            return -1;
        }

        /**
         * Animation dont l'os « camera » est animé (et « camera_cible », le point regardé) : le joueur la voit comme un
         * film, depuis cette caméra (mode spectateur rattaché à une entité d'affichage invisible, comme les plugins de
         * cinématiques). Le pantin reste sur place ; à la fin, le joueur retrouve son mode de jeu, sa place et son regard.
         */
        void debutCinema(String nomAnimation) {
            if (!pantin || proprietaire == null || !cameraCinema || camera != null) return;
            Animation a = trouver(nomAnimation);
            int kc = indexOs("camera");
            if (a == null || kc < 0 || a.os().get(modele.parties().get(kc).uuid()) == null) return;
            Player p = Bukkit.getPlayer(proprietaire);
            if (p == null) return;
            ancre = p.getLocation();
            modeAvant = p.getGameMode();
            base.eject();   // les morceaux descendent du joueur : le pantin reste à sa place
            Montures mo = montures();
            if (mo != null && mo.actif()) mo.descendre(p, affichages());
            derniere = null;
            // le joueur voit le vrai pantin (pas sa copie marquée, effacée près de la caméra)
            for (ItemDisplay d : parties) if (d != null) montrerA(p, d);
            for (ItemDisplay d : armures) if (d != null) montrerA(p, d);
            for (ItemDisplay d : partiesSoi) if (d != null) p.hideEntity(plugin, d);
            for (ItemDisplay d : armuresSoi) if (d != null) p.hideEntity(plugin, d);
            Location depart = p.getEyeLocation();
            p.getPersistentDataContainer().set(new NamespacedKey(plugin, CLE_CAMERA), PersistentDataType.STRING, modeAvant.name());
            ticsCamera = 0;
            cameraParPaquet = false;
            if (!cameraMonture) {
                // mode spectateur rattaché à un affichage invisible : mouvement fluide (interpolé par le client), sans
                // barre d'objets ni interface, comme une vraie cinématique
                camera = depart.getWorld().spawn(depart, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setTeleportDuration(2);
                    d.getPersistentDataContainer().set(clePartie, PersistentDataType.BYTE, (byte) 1);
                });
                p.setGameMode(org.bukkit.GameMode.SPECTATOR);
                p.setSpectatorTarget(camera);
                majCamera();
                return;
            }
            camera = depart.getWorld().spawn(depart, org.bukkit.entity.ArmorStand.class, d -> {
                d.setPersistent(false);
                d.setMarker(true);
                d.setInvisible(true);
                d.setGravity(false);
                d.setSilent(true);
                d.setInvulnerable(true);
                d.setBasePlate(false);
                d.getPersistentDataContainer().set(clePartie, PersistentDataType.BYTE, (byte) 1);
            });
            // le joueur (invisible) monte sur l'entité caméra : ses yeux suivent la caméra, il garde son mode de jeu, sa
            // barre d'objets et son interface (le jeu ne les dessine que si la caméra est le joueur lui-même) ; son
            // regard est tourné vers la cible à chaque tic. Si la monture est refusée : mode spectateur comme avant.
            camera.teleport(depart.clone().subtract(0, hauteurYeux, 0));
            cameraParPaquet = camera.addPassenger(p);
            if (cameraParPaquet) {
                figer(p, true);
            } else {
                p.setGameMode(org.bukkit.GameMode.SPECTATOR);
                p.setSpectatorTarget(camera);
            }
            majCamera();
        }

        /** Hauteur des yeux du joueur au-dessus de sa monture (mesurée pendant la caméra ; 1,02 pour un joueur debout). */
        private double hauteurYeux = 1.02;

        /** Tourne le regard du joueur (paquet ClientboundPlayerRotationPacket, sans bouger sa position). */
        private void regarder(Player p, float yaw, float pitch) {
            try {
                if (plugin.paquets() == null) throw new ClassNotFoundException("couche paquets");
                Class<?> c = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket");
                for (java.lang.reflect.Constructor<?> k : c.getDeclaredConstructors()) {
                    Class<?>[] t = k.getParameterTypes();
                    if (t.length == 2 && t[0] == float.class && t[1] == float.class) {
                        k.setAccessible(true);
                        plugin.paquets().envoyer(p, k.newInstance(yaw, pitch), false);
                        return;
                    }
                }
                p.setRotation(yaw, pitch);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                p.setRotation(yaw, pitch);
            }
        }

        /** Vrai : le joueur est monté sur la caméra (il reste dans son mode, immobile et intouchable). */
        private boolean cameraParPaquet;
        private boolean invulnerableAvant;
        private float vitesseVolAvant;

        /** Pendant la caméra : le joueur ne bouge plus et ne prend pas de coups ; rendu tel quel à la fin. */
        private void figer(Player p, boolean oui) {
            if (oui) {
                invulnerableAvant = p.isInvulnerable();
                vitesseVolAvant = p.getFlySpeed();
                p.setInvulnerable(true);
                p.setFlySpeed(0f);
                Pantins.figerMouvements(p, true);
            } else {
                p.setInvulnerable(invulnerableAvant);
                p.setFlySpeed(vitesseVolAvant <= 0 ? 0.1f : vitesseVolAvant);
                Pantins.figerMouvements(p, false);
            }
        }

        /** Place la caméra sur l'os « camera », tournée vers « camera_cible ». */
        private void majCamera() {
            if (camera == null || !camera.isValid()) return;
            Location c = positionOs("camera");
            if (c == null) return;
            Location v = positionOs("camera_cible");
            if (v != null && v.distanceSquared(c) > 1e-6) c.setDirection(v.toVector().subtract(c.toVector()));
            Player p = proprietaire == null ? null : Bukkit.getPlayer(proprietaire);
            if (cameraParPaquet && p != null) {
                ticsCamera++;
                if (camera.getPassengers().contains(p)) {
                    double h = p.getEyeLocation().getY() - camera.getLocation().getY();
                    if (h > 0.2 && h < 2.5) hauteurYeux = h;
                } else {
                    camera.addPassenger(p);   // remis en selle s'il est descendu
                }
                camera.teleport(c.clone().subtract(0, hauteurYeux, 0), io.papermc.paper.entity.TeleportFlag.EntityState.RETAIN_PASSENGERS);
                regarder(p, c.getYaw(), c.getPitch());
                return;
            }
            camera.teleport(c);
            if (p == null) return;
            if (p.getGameMode() != org.bukkit.GameMode.SPECTATOR) return;
            ticsCamera++;
            // Le paquet « caméra » envoyé le tic où l'entité apparaît arrive avant elle chez le client, qui l'ignore
            // (il reste dans les yeux du joueur). Le serveur, lui, croit la caméra posée et ne la renvoie pas :
            // on la redonne une fois l'entité connue du client (tics 3 et 8, au cas où le réseau traîne).
            if (ticsCamera == 3 || ticsCamera == 8) {
                p.setSpectatorTarget(null);
                p.setSpectatorTarget(camera);
            } else if (!camera.equals(p.getSpectatorTarget())) p.setSpectatorTarget(camera);
        }

        void finCinema() {
            if (camera == null) return;
            Player p = proprietaire == null ? null : Bukkit.getPlayer(proprietaire);
            if (p != null && cameraParPaquet) {
                p.getPersistentDataContainer().remove(new NamespacedKey(plugin, CLE_CAMERA));   // avant : la descente est permise
                camera.removePassenger(p);
                figer(p, false);
                if (ancre != null) p.teleport(ancre);
            } else if (p != null) {
                p.setSpectatorTarget(null);
                p.setGameMode(modeAvant == null ? org.bukkit.GameMode.SURVIVAL : modeAvant);
                p.setSneaking(false);
                if (ancre != null) p.teleport(ancre);
                p.getPersistentDataContainer().remove(new NamespacedKey(plugin, CLE_CAMERA));
            }
            camera.remove();
            camera = null;
            ancre = null;
            cameraParPaquet = false;
        }

        // -------------------------------------------------------------- taille, regard, repères

        /** Agrandit le modèle entier (1 = taille du .bbmodel). Gardé avec le monde. */
        public void taille(float t) {
            taille = Math.max(0.05f, Math.min(16f, t));
            if (base instanceof Interaction it) {
                it.setInteractionWidth((float) Math.max(0.3, Math.min(8, modele.largeur() / 16.0 * taille)));
                it.setInteractionHeight((float) Math.max(0.3, Math.min(16, modele.hauteur() / 16.0 * taille)));
            }
            if (mob) {
                if (Math.abs(taille - 1f) < 1e-4) base.getPersistentDataContainer().remove(cleTaille);
                else base.getPersistentDataContainer().set(cleTaille, PersistentDataType.FLOAT, taille);
            } else {
                memoriser();
            }
            java.util.Arrays.fill(envoyees, null);
            distanceJoueur = -1;
        }

        /**
         * Impose le regard des os de tête (degrés par rapport au corps, pitch positif = vers le bas).
         * NaN : la tête suit de nouveau le regard du mob (ou reste droite pour un modèle posé).
         */
        public void regard(float yawRelatif, float pitch) {
            regardYaw = yawRelatif;
            regardPitch = pitch;
        }

        /** Position actuelle d'un os (nom de Blockbench, sans tenir compte des majuscules), ou null s'il n'existe pas. */
        public Location positionOs(String nom) {
            int k = -1;
            for (int i = 0; i < modele.parties().size(); i++) if (modele.parties().get(i).nom().equalsIgnoreCase(nom)) { k = i; break; }
            if (k < 0) return null;
            Pose[] p = dernieresPoses;
            if (p == null || endormi) p = Animateur.posesCompletes(modele, List.of(), yaw, taille, 0f, 0f);
            if (p[k] == null) return null;
            Vector3f t = p[k].translation();
            return position().add(t.x, t.y, t.z);
        }

        // -------------------------------------------------------------- animations

        /** Joue une animation ; boucle = la répéter jusqu'à un autre ordre. Faux si elle n'existe pas. */
        public boolean jouer(String nom, boolean boucle) {
            return demarrer(nom, boucle, false);
        }

        /**
         * Joue une animation par-dessus l'animation en cours : seuls les os qu'elle anime changent (attaquer en marchant).
         * Faux si elle n'existe pas.
         */
        public boolean jouerParDessus(String nom, boolean boucle) {
            return demarrer(nom, boucle, true);
        }

        boolean demarrer(String nom, boolean boucle, boolean dessus) {
            Animation a = trouver(nom);
            if (a == null) return false;
            if (Bukkit.isPrimaryThread()) {
                fr.vorace.api.VoraceModeleAnimationEvent ev = new fr.vorace.api.VoraceModeleAnimationEvent(base, modele.id(), a.nom(), boucle);
                Bukkit.getPluginManager().callEvent(ev);
                if (ev.isCancelled()) return false;
                a = trouver(ev.getAnimation());
                if (a == null) return false;
                boucle = ev.isBoucle();
            }
            sortir(dessus, a.nom());
            // le geste quitté à l'instant reste entier sous le nouveau le temps que celui-ci entre, puis il sort
            if (dessus && gesteSortant != null && debutSortie == tic) {
                boolean uneFois = !boucle && !a.boucle().equals("loop") && !a.boucle().equals("hold");
                debutSortie = tic + (uneFois ? Math.min(fonduTics, 2) : fonduTics);
            }
            forcee = a.nom();
            forceeBoucle = boucle;
            forceePartielle = dessus;
            entreeCoup = pantin && !dessus && !boucle && !a.boucle().equals("loop") && !a.boucle().equals("hold") && a.duree() <= 1.5;
            debutForcee = tic;
            debutRetour = -1;  // coup suivant d'un combo pendant le retour : il reprend, en fondu
            if (pantin && !dessus && proprietaire != null) {
                // le mod du joueur apprend tout de suite quelle animation part (il a pu en prédire une au clic)
                ModClient modc = plugin.modClient();
                if (modc != null) modc.depart(this, a);
            }
            if (!mob) memoriser();
            return true;
        }

        /** Revient aux animations automatiques. */
        public void arreterAnimation() {
            sortir(true, null);
            forcee = null;
            forceePartielle = false;
            if (!mob) memoriser();
        }

        /**
         * Pantin d'un joueur : son animation s'arrête là où elle en est et le retour vers la pose du vrai joueur commence
         * (pas pendant une caméra de cinéma, qui rend déjà le joueur à sa place). Faux s'il n'y a pas de retour : le
         * pantin disparaîtra directement.
         */
        boolean commencerRetour() {
            if (debutRetour >= 0) return true;
            Animation a = forcee == null ? null : trouver(forcee);
            boolean possible = a != null && pantin && base instanceof Player && ancre == null && sortieTics > 0 && !forceePartielle;
            if (possible) {
                retourAnim = a;
                retourTemps = forceeBoucle ? tempsPiste(a, debutForcee, true) : Math.min(a.duree(), (tic - debutForcee) / 20.0);
                debutRetour = tic;
            }
            forcee = null;
            return possible;
        }

        /**
         * Pose que le jeu donne au vrai joueur debout, pour que l'échange pantin → joueur ne se voie pas : bras le long du
         * corps, et levé de 18° vers l'avant quand sa main tient un objet (comme le jeu ; main gauche des gauchers comprise).
         */
        private Animation poseDuJeu() {
            Map<String, ModeleBB.Canaux> os = new HashMap<>();
            if (base instanceof Player p) {
                boolean droitier = p.getMainHand() == org.bukkit.inventory.MainHand.RIGHT;
                ItemStack principale = p.getInventory().getItemInMainHand(), seconde = p.getInventory().getItemInOffHand();
                ItemStack droite = droitier ? principale : seconde, gauche = droitier ? seconde : principale;
                if (droite != null && !droite.getType().isAir()) leverBras(os, "peau_bras_droit_haut");
                if (gauche != null && !gauche.getType().isAir()) leverBras(os, "peau_bras_gauche_haut");
            }
            return new Animation("vorace:pose_du_jeu", 0, "once", os);
        }

        private void leverBras(Map<String, ModeleBB.Canaux> os, String nom) {
            for (ModeleBB.Partie pa : modele.parties()) {
                if (!nom.equals(pa.nom()) || pa.uuid() == null) continue;
                // conventions de Blockbench : x négatif lève le bras vers l'avant (le jeu : -π/10)
                os.put(pa.uuid(), new ModeleBB.Canaux(List.of(), List.of(new ModeleBB.Cle(0, -18, 0, 0, "linear")), List.of()));
            }
        }

        /** Joue une animation automatique (dégâts, attaque...) si le modèle l'a. */
        public boolean jouerAuto(String role) {
            // le pantin d'un joueur ne joue que l'animation demandée ; permanent, il réagit aux coups (geste par-dessus)
            if (pantin && !(permanent && "degat".equals(role) && !animationDemandee())) return false;
            if (pantin) {
                // pas pendant un geste tenu (arc bandé, bouclier levé, repas) : le sursaut redresserait le buste et les bras
                // quitteraient la corde ; le jeu non plus ne bouge pas le corps d'un joueur touché
                if (gesteTenu()) return false;
                Animation g = trouver("degat");
                return g != null && demarrer(g.nom(), false, true);
            }
            for (String n : AUTO.getOrDefault(role, List.of())) {
                if (modele.animations().containsKey(n)) {
                    if (Bukkit.isPrimaryThread()) {
                        fr.vorace.api.VoraceModeleAnimationEvent ev = new fr.vorace.api.VoraceModeleAnimationEvent(base, modele.id(), n, false);
                        Bukkit.getPluginManager().callEvent(ev);
                        if (ev.isCancelled()) return false;
                        Animation choisie = trouver(ev.getAnimation());
                        if (choisie == null) return false;
                        n = choisie.nom();
                    }
                    // une animation demandée en boucle (commande, API) n'est pas coupée par un coup reçu
                    if (PAR_DESSUS.contains(role) && forcee != null && !forceePartielle && forceeBoucle) return false;
                    forcee = n;
                    forceeBoucle = false;
                    forceePartielle = PAR_DESSUS.contains(role);
                    debutForcee = tic;
                    return true;
                }
            }
            return false;
        }

        /** Le mob est touché : animation « degat » par-dessus et teinte rouge un court instant. */
        public void blesser() {
            if (pantin) {
                // pantin permanent : un sursaut par-dessus ses mouvements ; pas de teinte rouge (elle effacerait les couleurs
                // du skin, portées par les mêmes données des morceaux)
                if (permanent) jouerAuto("degat");
                return;
            }
            jouerAuto("degat");
            // arrêt sur l'impact (comme INFERNO) : le modèle reste figé un instant sur la pose où il a été touché
            if (arretTics > 0 && !endormi) finArret = tic + arretTics;
            if (!teinteDegats || endormi) return;
            if (rouges == null) {
                rouges = new ItemStack[objets.length];
                for (int k = 0; k < objets.length; k++) if (objets[k] != null) rouges[k] = Teinte.teinter(objets[k], COULEUR_DEGATS);
            }
            ItemStack[] premiere = rouges;
            if (eclairTics > 0) {
                // éclair blanc d'abord (marque lue par le shader du pack), puis la teinte rouge
                if (eclairs == null) {
                    eclairs = new ItemStack[objets.length];
                    for (int k = 0; k < objets.length; k++) if (objets[k] != null) eclairs[k] = Teinte.teinter(objets[k], MarqueSoi.eclair());
                }
                premiere = eclairs;
            }
            boolean fait = false;
            for (int k = 0; k < parties.length && k < premiere.length; k++) {
                if (parties[k] != null && parties[k].isValid() && premiere[k] != null) { poserObjet(parties[k], premiere[k]); fait = true; }
            }
            if (!fait) return;
            finEclair = premiere == eclairs ? tic + eclairTics : -1;
            finTeinte = tic + (finEclair >= 0 ? eclairTics : 0) + 8;
            teinterMod(finEclair >= 0 ? 1 : 2);
        }

        /** Fin de l'éclair : le modèle passe au rouge des dégâts. */
        private void finirEclair() {
            finEclair = -1;
            teinterMod(2);
            if (rouges == null) return;
            for (int k = 0; k < parties.length && k < rouges.length; k++) {
                if (parties[k] != null && parties[k].isValid() && rouges[k] != null) poserObjet(parties[k], rouges[k]);
            }
        }

        private void finirTeinte() {
            finTeinte = -1;
            finEclair = -1;
            teinterMod(0);
            for (int k = 0; k < parties.length && k < objets.length; k++) {
                if (parties[k] != null && parties[k].isValid() && objets[k] != null) poserObjet(parties[k], objets[k]);
            }
        }

        /** Le mob est mort : le modèle joue « mort » sur place puis disparaît. */
        public void mourir() {
            if (pantin) { forcee = null; return; }
            fixe = base.getLocation();
            if (finTeinte >= 0) finirTeinte();
            boolean animee = jouerAuto("mort");
            if (!animee) fixe = null;
            // (1.29.0) le mod garde sa dernière pose à sa fin : il tombe (sans animation « mort ») puis s'effrite
            etatMod = 0;
            if (plugin.modClient() != null) plugin.modClient().mort(this, animee);
        }

        /** (1.29.0) Change l'état donné au mod (drapeaux de {@link fr.vorace.mod.Protocole}) ; ceux qui le voient l'apprennent. */
        public void etatMod(int drapeaux) {
            if (drapeaux == etatMod) return;
            etatMod = drapeaux;
            if (plugin.modClient() != null) plugin.modClient().etat(this);
        }

        private void memoriser() {
            base.getPersistentDataContainer().set(clePose, PersistentDataType.STRING,
                modele.id() + "|" + (forcee != null && forceeBoucle && !forceePartielle ? forcee : "") + "|" + yaw
                    + (Math.abs(taille - 1f) < 1e-4 ? "" : "|" + taille));
        }

        Animation trouver(String nom) {
            if (nom == null) return null;
            String n = nom.toLowerCase(Locale.ROOT);
            Animation a = modele.animations().get(n);
            if (a != null) return a;
            for (String alias : AUTO.getOrDefault(n, List.of())) if (modele.animations().containsKey(alias)) return modele.animations().get(alias);
            // pantin d'un joueur : les mouvements (marche, course, gestes...) viennent du modèle des mouvements
            return pantin ? emprunter(modele, n) : null;
        }

        /** Une animation demandée (compétence, emote) est en cours, pas un simple geste par-dessus les mouvements. */
        /** Mouvement réduit à ses jambes (os « jambe » et « pied ») : posé par-dessus une compétence quand le joueur marche. */
        private Animation jambesSeules(Animation a) {
            return jambesCache.computeIfAbsent(modele.id() + "|" + a.nom() + "|" + System.identityHashCode(a), k -> {
                Map<String, ModeleBB.Canaux> os = new java.util.HashMap<>();
                for (ModeleBB.Partie pt : modele.parties()) {
                    String n = pt.nom().toLowerCase(java.util.Locale.ROOT);
                    if (pt.uuid() == null || !(n.contains("jambe") || n.contains("pied") || n.contains("leg") || n.contains("foot"))) continue;
                    ModeleBB.Canaux c = a.os().get(pt.uuid());
                    if (c != null) os.put(pt.uuid(), c);
                }
                return os.isEmpty() ? null : new Animation(a.nom() + "#jambes", a.duree(), a.boucle(), os);
            });
        }

        /**
         * La compétence déplace-t-elle tout le corps (la racine tourne de plus de 25° ou glisse de plus de 3 pixels) ? Les jambes
         * restent alors celles de l'animation, même en marchant.
         */
        private boolean corpsEntierAnime(Animation a) {
            return corpsEntierCache.computeIfAbsent(modele.id() + "|" + a.nom() + "|" + System.identityHashCode(a), k -> {
                for (ModeleBB.Partie pt : modele.parties()) {
                    if (pt.parent() >= 0 || pt.uuid() == null) continue;
                    ModeleBB.Canaux c = a.os().get(pt.uuid());
                    if (c == null) continue;
                    if (c.rotation() != null) for (ModeleBB.Cle cl : c.rotation())
                        if (Math.abs(cl.x()) > 25 || Math.abs(cl.y()) > 25 || Math.abs(cl.z()) > 25 || cl.expressions() != null) return true;
                    if (c.position() != null) for (ModeleBB.Cle cl : c.position())
                        if (Math.abs(cl.x()) > 3 || Math.abs(cl.z()) > 3 || Math.abs(cl.y()) > 3 || cl.expressions() != null) return true;
                }
                return false;
            });
        }

        /** Le pantin a-t-il déjà été montré (première image visible envoyée) ? */
        private boolean visibleUneFois;
        private Runnable aLApparition;

        /** Le pantin est-il déjà visible chez les clients ? */
        public boolean visible() {
            return visibleUneFois;
        }

        /** À lancer au tic qui suit sa première image visible (tout de suite s'il est déjà visible). */
        public void quandVisible(Runnable r) {
            if (visibleUneFois) r.run();
            else aLApparition = r;
        }

        boolean animationDemandee() {
            return forcee != null && !forceePartielle;
        }

        /** Pantin permanent : l'animation demandée est finie, il revient à ses mouvements (en fondu). */
        void finAnimationPermanente() {
            boolean demandee = animationDemandee();
            boolean geste = forceePartielle;
            forcee = null;
            forceePartielle = false;
            // (7 déc.) la caméra d'un ultime se termine aussi ici : avec le corps permanent, le pantin ne disparaît plus à la
            // fin de l'animation (finir() n'est pas appelé), et le joueur restait en spectateur
            if (!geste) finCinema();
            Runnable r = demandee ? apresAnimation : null;
            if (demandee) apresAnimation = null;
            if (r != null) {
                try { r.run(); } catch (Throwable t) { plugin.getLogger().warning("Fin d'animation du pantin : " + t); }
            }
        }

        /** Pantin permanent : nouveau skin, armure ou objets tenus. Les objets changent sur place si les os sont les mêmes. */
        void rhabiller(Map<String, ItemStack> nouvellesPeaux, List<Map.Entry<String, ItemStack>> armure) {
            Map<Integer, ItemStack> avantPeaux = new HashMap<>(peaux);
            List<Integer> avantOs = new ArrayList<>(armureOs), avantMain = new ArrayList<>(armureMain);
            List<ItemStack> avantObjets = new ArrayList<>(armureObjets);
            peaux.clear();
            armureOs.clear();
            armureObjets.clear();
            armureMain.clear();
            armureBout.clear();
            armureEchelle.clear();
            habiller(this, modele, nouvellesPeaux, armure);
            boolean memesPeaux = avantPeaux.keySet().equals(peaux.keySet());
            if (endormi) return;
            if (memesPeaux && avantOs.equals(armureOs) && avantMain.equals(armureMain) && armures.length == armureObjets.size()
                    && objets.length == modele.parties().size()) {
                // mêmes os : seuls les objets changent (arme en main, pièce d'armure), sans refaire le pantin
                // (une armure fondue dans la peau change l'objet du morceau : lui aussi sur place)
                for (Map.Entry<Integer, ItemStack> e : peaux.entrySet()) {
                    int k = e.getKey();
                    if (e.getValue().isSimilar(avantPeaux.get(k)) || k >= parties.length || parties[k] == null) continue;
                    objets[k] = e.getValue();
                    rouges = null;
                    eclairs = null;
                    boolean rouge = finTeinte >= 0;
                    if (parties[k].isValid()) poserObjet(parties[k], rouge ? Teinte.teinter(objets[k], COULEUR_DEGATS) : objets[k]);
                    if (k < partiesSoi.length && partiesSoi[k] != null && partiesSoi[k].isValid()) poserObjet(partiesSoi[k], objetSoi(k));
                }
                for (int a = 0; a < armureObjets.size(); a++) {
                    if (armureObjets.get(a).isSimilar(avantObjets.get(a))) continue;
                    // (1.27.1, captures d'Antoine du 10 déc. : l'écu flotte à plus d'un bloc de la main) : le réglage « en main »
                    // dépend de l'objet (un écu se dessine sans réglage, NONE ; une arme avec celui de la main). Il n'était posé
                    // qu'à la création du pantin : un écu pris en main gauche (touche F) gardait le réglage de la main vide, et
                    // le jeu ajoutait le décalage de la main par-dessus la place calculée. Le mod l'apprend avec l'objet.
                    if (armures[a] != null && armures[a].isValid()) {
                        if (main(a) != 0) armures[a].setItemDisplayTransform(tenue(a));
                        poserObjet(armures[a], armureObjets.get(a));
                    }
                    if (a < armuresSoi.length && armuresSoi[a] != null && armuresSoi[a].isValid()) {
                        if (main(a) != 0) armuresSoi[a].setItemDisplayTransform(tenue(a));
                        poserObjet(armuresSoi[a], armureSoi(a));
                    }
                }
                return;
            }
            reconstruire();
        }

        /**
         * Mouvement du pantin d'un joueur d'après ce qu'il fait : couché, monté, en vol, nage, échelle, en l'air, accroupi,
         * recul, pas de côté, course, marche, repos. Pour chacun, la variante de la posture (« marche_combat ») d'abord ;
         * un mouvement absent laisse la place au suivant de la liste.
         */
        private Animation locomotion(Player p, Location l, double dx, double dy, double dz) {
            List<String> c = new ArrayList<>(6);
            // (1.23.0) mort : il s'effondre (variante de son arme), le reste ne compte plus
            if (p.isDead()) c.add("mort");
            double v = Math.sqrt(dx * dx + dz * dz);
            @SuppressWarnings("deprecation")
            boolean sol = p.isOnGround();
            // en courant par bonds, il ne touche le sol qu'un tic entre deux sauts : il reste en l'air (sinon la course
            // revenait un instant à chaque bond)
            ticsAuSol = sol ? ticsAuSol + 1 : 0;
            if (sol && ticsAuSol < 2 && v > 0.2 && (auto("saut") || auto("chute"))) sol = false;
            if (p.isSleeping()) c.add("dormir");
            else if (p.isInsideVehicle()) c.add("assis");
            else if (p.isRiptiding()) { c.add("vrille"); c.add("vol"); }
            else if (p.isGliding()) c.add("vol");
            else if (p.isSwimming() || (p.getPose() == org.bukkit.entity.Pose.SWIMMING && p.isInWater())) c.add("nage");
            else if (p.getPose() == org.bukkit.entity.Pose.SWIMMING) { c.add("ramper"); c.add("nage"); }   // sous un bloc, hors de l'eau
            else if (p.isClimbing() && !sol) c.add("echelle");
            else if (!sol && !p.isFlying()) c.add(dy < -0.25 ? "chute" : "saut");
            // Sens du déplacement par rapport au REGARD. Le corps se tourne vers là où il va (corpsJoueur) : quel que soit
            // le sens (tout droit, de biais, de côté), il joue la même marche, qui ne s'interrompt pas quand il change de
            // direction ; seule la marche à reculons est un autre mouvement, comme dans le jeu (au-delà de 95° du regard).
            // Avant, le sens était lu par rapport au corps en train de tourner : la marche, le pas de côté et le recul se
            // relayaient pendant un quart de seconde à chaque changement de direction, chacun repartant de zéro.
            double r = Math.toRadians(l.getYaw());
            double avant = -dx * Math.sin(r) + dz * Math.cos(r), cote = -dx * Math.cos(r) - dz * Math.sin(r);
            // vol en créatif : il plane (penché quand il avance) au lieu de courir dans le vide ; un modèle sans ces
            // mouvements garde ceux d'avant
            if (c.isEmpty() && p.isFlying() && !sol) {
                if (v > 0.08 && avant > 0.6 * v) c.add("planer_avance");
                c.add("planer");
            }
            if (p.isSneaking()) c.add(v > 0.01 ? "accroupi_marche" : "accroupi");
            if (v > 0.01) {
                if (pantinCorpsVersMouvement) {
                    // à reculons à partir de 100° du regard ; il le reste jusqu'à 85° (un écart, pour ne pas hésiter)
                    if (avant < (auto("recul") ? 0.09 : -0.17) * v) c.add("recul");
                } else if (avant < -0.5 * v) {
                    c.add("recul");
                } else if (Math.abs(cote) > 0.75 * v) {
                    c.add(cote > 0 ? "pas_droite" : "pas_gauche");
                }
                // de la marche à la course à 0,24 bloc par tic ; il reste en course jusqu'à 0,2 (même raison)
                if (p.isSprinting() || v > (auto("course") ? 0.2 : 0.24)) c.add("course");
                c.add("marche");
            }
            c.add("repos");
            autoPrise = false;
            for (String n : c) {
                Animation a = posture == null ? null : trouver(n + "_" + posture);
                // (1.23.0) variante de l'arme tenue : « marche_epee_ecu », puis « marche_epee »
                if (a == null) {
                    for (String pr : prises) {
                        a = trouver(n + "_" + pr);
                        if (a != null) { autoPrise = true; break; }
                    }
                }
                if (a == null) a = trouver(n);
                if (a != null) return a;
            }
            return null;
        }

        private double tempsPiste(Animation a, long debut, boolean boucle) {
            double t = (tic - debut) / 20.0;
            if (a != null && boucle && a.duree() > 0) t = t % a.duree();
            return t;
        }

        /** Faux quand le modèle doit disparaître. */
        boolean mettreAJour(int intervalle) {
            boolean mort = fixe != null;
            // (1.23.0) joueur mort au pantin permanent : il reste le temps de s'effondrer (mourirJoueur)
            boolean mourant = pantin && permanent && base instanceof Player pm && pm.isOnline() && pm.isDead() && finMort >= tic;
            if (!mort && !mourant && (!base.isValid() || base.isDead())) return false;
            Location l = position();

            float teteYaw = 0, tetePitch = 0;
            if (mob && !mort) {
                LivingEntity le = (LivingEntity) base;
                boolean memeMonde = derniere != null && derniere.getWorld().equals(l.getWorld());
                double dx = !memeMonde ? 0 : l.getX() - derniere.getX(), dz = !memeMonde ? 0 : l.getZ() - derniere.getZ();
                double dy = !memeMonde ? 0 : l.getY() - derniere.getY();
                double vitesse = Math.sqrt(dx * dx + dz * dz);
                // pantin d'un joueur : la tête regarde où il regarde ; le corps suit comme dans le jeu (corpsJoueur)
                yaw = ancre != null ? ancre.getYaw() : pantin && le instanceof Player ? corpsJoueur(l.getYaw(), vitesse > 0.01, dx, dz) : corps(le);
                if (pantin && le instanceof Player pj && ancre == null && pj.isSleeping()) yaw = corpsLisse = sensDuLit(pj, yaw);
                // Vitesse lissée : le serveur reçoit les déplacements du joueur par à-coups (aucun pendant un tic, deux au
                // suivant, surtout quand il va vite ou que sa connexion hésite). Lue telle quelle, la course sautait d'une
                // allure à l'autre et sa cadence tremblait. Deux tics sans bouger : il est vraiment arrêté.
                arrets = vitesse < 0.003 ? arrets + 1 : 0;
                vitesseAuto = arrets >= 2 || !(pantin && le instanceof Player) ? vitesse : vitesseAuto + (vitesse - vitesseAuto) * 0.35;
                if (vitesse > 0.003) { sensX = dx / vitesse; sensZ = dz / vitesse; }
                monteeAuto = Math.abs(dy);
                Animation a;
                if (pantin && le instanceof Player pj) {
                    a = locomotion(pj, l, sensX * vitesseAuto, dy, sensZ * vitesseAuto);
                } else {
                    String voulue = vitesse > 0.15 && trouver("course") != null ? "course" : vitesse > 0.01 ? "marche" : "repos";
                    a = trouver(voulue);
                }
                String nom = a == null ? null : a.nom();
                if (nom != null && !nom.equals(auto)) { auto = nom; debutAuto = tic; }
                if (nom == null) auto = null;
                if (pantin && le instanceof Player) avancerPhase();
                // pantin d'un joueur : la tête regarde où il regarde, compétences comprises (retour d'Antoine, 29 nov. : « il
                // regarde là où tu regardes, ton corps il est pas raide ») ; elle ne reste à l'animation que couché ou pendant
                // une caméra de cinéma
                boolean teteFigee = pantin && le instanceof Player && (ancre != null || auto("dormir")
                    || (animationDemandee() && !pantinTeteVivante));
                if (suiviTete && Float.isNaN(regardYaw) && !teteFigee) {
                    teteYaw = limiter(enDegres(tete(le) - yaw), 75);
                    // pantin d'un joueur debout : la tête se penche autant que dans le jeu (pas à la nage, en vol ou couché :
                    // le corps est déjà penché par l'animation)
                    boolean libre = pantin && le instanceof Player && !animationDemandee();
                    // à plat ventre (nage, vol, vrille, ramper), c'est le corps entier qui se penche vers le regard (pencher)
                    tetePitch = pantin && le instanceof Player && aPlat() ? 0f : limiter(l.getPitch(), libre ? 90 : 45);
                }
            } else if (auto == null && forcee == null) {
                Animation a = trouver("repos");
                if (a != null) { auto = a.nom(); debutAuto = tic; }
            }
            if (!Float.isNaN(regardYaw)) {
                teteYaw = limiter(regardYaw, 90);
                tetePitch = limiter(Float.isNaN(regardPitch) ? 0 : regardPitch, 60);
            }

            // déplacement des parties avec la base (pantin monté : elles sont passagères ; on remonte celles qui sont tombées)
            Montures mo = montures();
            if (dessinMod && monte()) {
                // dessiné par le mod : les entités ne servent qu'au serveur, on les garde seulement près du joueur
                if (posMorceaux == null || !posMorceaux.getWorld().equals(l.getWorld()) || posMorceaux.distanceSquared(l) > 64.0) {
                    Location c = l.clone();
                    c.setYaw(0);
                    c.setPitch(0);
                    for (Display d : affichages()) d.teleport(c);
                    posMorceaux = c;
                }
                derniere = l;
            } else if (monte() && mo != null && mo.actif()) {
                // montées chez les clients seulement : le serveur les garde près du joueur pour qu'elles restent suivies,
                // leurs déplacements ne sont pas envoyés (Montures)
                List<Display> aff = affichages();
                if (base instanceof Player pj && !aff.isEmpty() && !mo.enregistre(aff.get(0))) {
                    mo.monter(pj, aff);   // après une caméra
                    posMorceaux = null;
                }
                // seulement quand le joueur s'est éloigné de 2 blocs de leur place sur le serveur : leur position exacte ne
                // sert à rien (les clients les placent sur le joueur), et les déplacer toutes à chaque tic coûtait une
                // téléportation par morceau et par tic (des dizaines de milliers à 400 joueurs)
                if (posMorceaux == null || !posMorceaux.getWorld().equals(l.getWorld()) || posMorceaux.distanceSquared(l) > 4.0) {
                    Location c = l.clone();
                    c.setYaw(0);
                    c.setPitch(0);
                    for (Display d : aff) d.teleport(c);
                    posMorceaux = c;
                }
                derniere = l;
            } else if (monte()) {
                for (Display d : affichages()) {
                    if (d.getVehicle() != null) continue;
                    Location c = l.clone();
                    c.setYaw(0);
                    c.setPitch(0);
                    d.teleport(c);
                    base.addPassenger(d);
                }
                derniere = l;
            } else if (dessinMod) {
                // dessiné par le mod : personne ne reçoit ces entités, on les garde seulement près de leur base
                if (posMorceaux == null || !posMorceaux.getWorld().equals(l.getWorld()) || posMorceaux.distanceSquared(l) > 64.0) {
                    Location c = l.clone();
                    c.setYaw(0);
                    c.setPitch(0);
                    for (Display d : affichages()) d.teleport(c);
                    posMorceaux = c;
                }
                derniere = l;
            } else if (derniere == null || !derniere.getWorld().equals(l.getWorld()) || derniere.distanceSquared(l) > 1e-6) {
                Location c = l.clone();
                c.setYaw(0);
                c.setPitch(0);
                for (Display d : affichages()) d.teleport(c);
                derniere = l;
            }

            if (veille) return tenirVeille(l);
            if (finEclair >= 0 && tic >= finEclair) finirEclair();
            if (finTeinte >= 0 && tic >= finTeinte) finirTeinte();
            if (finArret >= 0) {
                if (tic < finArret) {
                    if (!gelMod) {
                        gelMod = true;
                        ModClient modc = plugin.modClient();
                        if (modc != null) modc.gel(this, (int) (finArret - tic));
                    }
                    // arrêt sur l'impact : toutes les pistes repartent un tic plus tard, aucune image n'est envoyée
                    debutForcee++; debutAuto++; debutPleine++; debutAvant++; debutFondu++; debutSortie++; debutFond++; debutFondSortie++;
                    if (finFond >= 0) finFond++;
                    return true;
                }
                finArret = -1;
                gelMod = false;
            }
            if (tic % intervalle != 0 && intervalle > 1) return true;

            // fin d'une animation demandée
            if (forcee != null) {
                Animation fa = trouver(forcee);
                double tf = (tic - debutForcee) / 20.0;
                if (fa == null) {
                    forcee = null;
                } else if (!forceeBoucle && !fa.boucle().equals("loop") && tf >= fa.duree()) {
                    if (mort) return false;
                    // geste tenu du pantin permanent (arc bandé) : il reste sur sa dernière pose tant qu'on ne l'arrête pas
                    if (pantin && permanent && forceePartielle && fa.boucle().equals("hold")) { /* tenu */ }
                    // pantin : garde un instant la dernière pose (le coup suivant d'un combo reprend le même pantin),
                    // puis revient à la pose du vrai joueur avant de disparaître
                    else if (pantin && !forceePartielle && tf < fa.duree() + pauseFinTics / 20.0) { /* attend */ }
                    else if (pantin && permanent) finAnimationPermanente();
                    else if (pantin) commencerRetour();
                    else if (!fa.boucle().equals("hold") || forceePartielle) forcee = null;
                }
            }
            boolean retour = pantin && !permanent && forcee == null && debutRetour >= 0;
            // fin de l'animation du joueur : le pantin disparaît (après le retour à la pose du jeu), sauf s'il est permanent
            if (pantin && !permanent && forcee == null && (!retour || tic - debutRetour >= sortieTics + intervalle)) {
                if (!veillePossible()) return false;
                entrerVeille(l);
                return true;
            }
            if (retour) {
                // le corps du pantin tourne vers celui du vrai joueur (le jeu le fait tourner en retard sur le regard),
                // la tête continue de regarder où regarde le joueur
                float w = lisse(Math.min(1f, (tic - debutRetour + 1) / (float) Math.max(1, sortieTics)));
                float regard = l.getYaw();
                yaw = regard + enDegres(corps((LivingEntity) base) - regard) * w;
                if (suiviTete && Float.isNaN(regardYaw)) teteYaw = limiter(enDegres(regard - yaw), 75);
                List<Animateur.Couche> couches = List.of(new Animateur.Couche(retourAnim, retourTemps, 1f, false),
                    new Animateur.Couche(poseDuJeu(), 0, w, false));
                Pose[] poses = Animateur.posesCompletes(modele, couches, yaw, taille, teteYaw, tetePitch);
                noterMod(couches, teteYaw, tetePitch, 0f, 0f, l);
                dessiner(poses, intervalle);
                return true;
            }

            // animation complète (demandée ou automatique), avec fondu depuis la précédente
            String pNom = forcee != null && !forceePartielle ? forcee : auto;
            long pDebut = forcee != null && !forceePartielle ? debutForcee : debutAuto;
            boolean pBoucle = forcee != null && !forceePartielle && forceeBoucle;
            if (!java.util.Objects.equals(pNom, pleine) || pDebut != debutPleine) {
                int fe = entreeCoup && pNom != null && pNom.equals(forcee) && !forceePartielle ? fonduCoupsTics : fonduTics;
                if (!java.util.Objects.equals(pNom, pleine) && fe > 0) {
                    fonduEnCours = fe;
                    avant = pleine;
                    debutAvant = debutPleine;
                    avantBoucle = pleineBoucle;
                    debutFondu = tic;
                } else if (!java.util.Objects.equals(pNom, pleine)) {
                    debutFondu = Long.MIN_VALUE / 2;   // coup sans fondu : le fondu d'avant (s'il courait encore) s'arrête
                }
                pleine = pNom;
                debutPleine = pDebut;
                pleineBoucle = pBoucle;
                tEffetPleine = -1e-9;
            }
            List<Animateur.Couche> couches = new ArrayList<>(3);
            Animateur.Couche coucheJambes = null;
            Animation pa = pleine == null ? null : trouver(pleine);
            // mouvement réglé sur la vitesse du joueur : son avance, pas l'horloge
            boolean rythmee = pa != null && pleine.equals(auto) && pleine.equals(phaseDe) && rythme(pleine) != null && pa.duree() > 0;
            double tp = rythmee ? phaseAuto % pa.duree() : tempsPiste(pa, debutPleine, pleineBoucle);
            float poids = 1f;
            if (tic - debutFondu < fonduEnCours) {
                // pantin d'un joueur qui apparaît : il part de la pose que le jeu donnait au vrai joueur
                Animation aa = avant == null ? (pantin && base instanceof Player ? poseDuJeu() : null) : trouver(avant);
                // un mouvement réglé sur la vitesse sort du fondu depuis la pose où il en était
                double ta = aa != null && avant != null && avant.equals(phaseAvantDe) && rythme(avant) != null
                    ? phaseAvant + (tic - debutFondu) / 20.0 : tempsPiste(aa, debutAvant, avantBoucle);
                couches.add(new Animateur.Couche(aa, ta, 1f, false));
                poids = (tic - debutFondu) / (float) fonduEnCours;
                if (avant == null && pantin && base instanceof Player && ancre == null) {
                    // le corps part de l'orientation du vrai joueur (en retard sur son regard) et tourne vers le regard
                    float regard = l.getYaw(), c = corps((LivingEntity) base);
                    yaw = c + enDegres(regard - c) * lisse(poids);
                    if (suiviTete && Float.isNaN(regardYaw)) teteYaw = limiter(enDegres(regard - yaw), 75);
                }
            }
            couches.add(new Animateur.Couche(pa, tp, poids, false));

            // compétence jouée en marchant : les jambes marchent sous la compétence (le haut du corps garde le coup), sauf
            // quand la compétence déplace tout le corps (roulade, bond, plongeon...) ; à l'arrêt, sa posture reste
            if (pantin && pantinJambesVivantes && base instanceof Player && animationDemandee() && ancre == null && pa != null
                && auto != null && !auto.equals("repos") && !corpsEntierAnime(pa)) {
                Animation la = trouver(auto);
                Animation jambes = la == null ? null : jambesSeules(la);
                if (jambes != null) {
                    double tl = auto.equals(phaseDe) && rythme(auto) != null && la.duree() > 0 ? phaseAuto % la.duree() : tempsPiste(la, debutAuto, true);
                    float wj = (float) Math.min(1.0, vitesseAuto / 0.08);
                    if (wj > 0.02f) couches.add(coucheJambes = new Animateur.Couche(jambes, tl, wj, true));
                }
            }

            // geste de fond du pantin permanent (la main qui tient un objet) : sous les autres gestes, pas pendant une
            // compétence (elle anime elle-même les bras)
            // À la nage, en rampant, en vol, sur une échelle ou au lit, les deux bras font le mouvement : le fond s'efface.
            boolean fondPermis = !animationDemandee() && posture == null && !aPlat() && !auto("echelle") && !auto("dormir") && !autoPrise;
            float pasFond = fonduTics > 0 ? Math.max(1, intervalle) / (float) fonduTics : 1f;
            partFond = fondPermis ? Math.min(1f, partFond + pasFond) : Math.max(0f, partFond - pasFond);
            if (animationDemandee() || posture != null) partFond = 0f;
            if (fondSortant != null) {
                float w = fonduTics > 0 ? Math.min(1f, 1f - (tic - debutFondSortie + 1) / (float) fonduTics) : 0f;
                if (w <= 0f || fond == null) fondSortant = null;
                else if (partFond > 0f) couches.add(new Animateur.Couche(fondSortant, tempsFondSortant, w * partFond * POIDS_FOND, true));
            }
            if (fond != null) {
                Animation fa = trouver(fond);
                float w = fonduTics > 0 ? Math.min(1f, (tic - debutFond + 1) / (float) fonduTics) : 1f;
                if (finFond >= 0) w *= fonduTics > 0 ? Math.max(0f, 1f - (tic - finFond + 1) / (float) fonduTics) : 0f;
                if (fa == null || w <= 0f) {
                    fond = null;
                    finFond = -1;
                } else if (partFond > 0f) {
                    // (1.22.5) arme tenue à deux mains : la prise entière (sans le balancement des bras de la marche, qui
                    // séparait les mains)
                    float poidsFond = fond.startsWith("tenir_deux_mains") ? 1f : POIDS_FOND;
                    couches.add(new Animateur.Couche(fa, tempsPiste(fa, debutFond, true), w * partFond * poidsFond, true));
                }
            }

            // geste qu'on vient de quitter : il sort en fondu sous le suivant
            if (gesteSortant != null) {
                float w = fonduTics > 0 ? Math.min(1f, 1f - (tic - debutSortie + 1) / (float) fonduTics) : 0f;
                if (w <= 0f || animationDemandee() || posture != null) gesteSortant = null;
                else couches.add(new Animateur.Couche(gesteSortant, tempsSortant, w, true));
            }

            // animation par-dessus (dégâts, attaque...) : entre et sort en fondu
            Animation da = null;
            double td = 0;
            if (forcee != null && forceePartielle) {
                da = trouver(forcee);
                td = tempsPiste(da, debutForcee, forceeBoucle);
                float w = 1f;
                if (fonduTics > 0 && da != null) {
                    boolean uneFois = !forceeBoucle && !da.boucle().equals("loop") && !da.boucle().equals("hold");
                    // un geste court joué une fois (coup de bras, 6 tics) entre et sort en 2 tics au plus : avec un fondu plus
                    // long il n'atteindrait jamais sa pleine amplitude
                    int f = uneFois ? Math.min(fonduTics, 2) : fonduTics;
                    // entrée en fondu sur le temps écoulé depuis le début, pas sur le temps dans la boucle : un geste en
                    // boucle (viser à l'arc, manger) retombait et remontait à chaque tour de son animation
                    w = Math.min(1f, (tic - debutForcee + 1) / (float) f);
                    if (uneFois) w = Math.min(w, (float) ((da.duree() - td) * 20 / f));
                }
                couches.add(new Animateur.Couche(da, td, Math.max(0f, w), true));
            }

            // clés d'effet (sons, particules, scripts)
            if (pa != null) tEffetPleine = effets(pa, tEffetPleine, (tic - debutPleine) / 20.0, pleineBoucle);
            String cleDessus = da == null ? null : da.nom() + "@" + debutForcee;
            if (!java.util.Objects.equals(cleDessus, effetDessusCle)) { effetDessusCle = cleDessus; tEffetDessus = -1e-9; }
            if (da != null) tEffetDessus = effets(da, tEffetDessus, (tic - debutForcee) / 20.0, forceeBoucle);

            // geste de visée (arc, arbalète, bouclier, longue-vue, cor) : les bras montent et descendent avec le regard
            float leve = 0f;
            if (pantin && permanent && forcee != null && forceePartielle && base instanceof Player) {
                String g = forcee.endsWith("_gauche") ? forcee.substring(0, forcee.length() - 7) : forcee;
                if (VISEES.contains(g)) leve = g.equals("garde_bouclier") ? Math.max(-80f, Math.min(25f, l.getPitch())) : limiter(l.getPitch(), 85);
            }
            Pose[] poses = Animateur.posesCompletes(modele, couches, yaw, taille, teteYaw, tetePitch, leve);
            if (pantin && base instanceof Player) {
                float cible = ancre == null && !animationDemandee() && (auto("nage") || auto("vol") || auto("vrille")) ? limiter(l.getPitch(), 90) : 0f;
                inclinaison += (cible - inclinaison) * 0.35f;
                if (cible == 0f && Math.abs(inclinaison) < 0.2f) inclinaison = 0f;
                if (inclinaison != 0f) poses = pencher(poses, inclinaison);
            }
            if (visee != null) poses = visee.appliquer(modele, poses);
            // un modèle visé (sort tendu vers sa cible) n'est pas piloté par le mod : ses poses sont déformées après coup
            if (visee == null) noterMod(couches, teteYaw, tetePitch, leve, pantin && base instanceof Player ? inclinaison : 0f, l);
            else couchesMod = null;
            dessiner(poses, intervalle);
            return true;
        }

        /** Ce pantin peut-il rester en veille à la fin de son animation ? (joueur qui a le mod, ou pantin.pret-pour-tous) */
        private boolean veillePossible() {
            if (!pantin || permanent || !mob || !(base instanceof Player pj) || !pj.isOnline() || pj.isDead() || ancre != null || fixe != null) return false;
            ModClient modc = plugin.modClient();
            return pretPourTous || (modc != null && modc.predit(pj));
        }

        /** Fin de l'animation : le vrai joueur revient, les entités du pantin restent, cachées. */
        private void entrerVeille(Location l) {
            finCinema();
            Runnable r = fin;
            fin = null;
            if (r != null) {
                try { r.run(); } catch (Throwable t) { plugin.getLogger().warning("Fin du pantin : " + t); }
            }
            veille = true;
            veillePrete = false;
            forcee = null;
            forceePartielle = false;
            debutRetour = -1;
            retourAnim = null;
            pleine = null;
            avant = null;
            auto = null;
            debutFondu = Long.MIN_VALUE / 2;
            gesteSortant = null;
            visibleUneFois = false;
            aLApparition = null;
            apresAnimation = null;
            tenirVeille(l);
        }

        /** Le pantin en veille reprend du service pour une animation. */
        void sortirDeVeille(Runnable fin) {
            veille = false;
            this.fin = fin;
            visibleUneFois = false;
        }

        /** Un tic de veille : faux quand le pantin en veille doit disparaître (joueur parti, mort, autre monde, plus de mod). */
        private boolean tenirVeille(Location l) {
            if (!veillePossible()) return false;
            List<Display> aff = affichages();
            if (!aff.isEmpty() && !aff.get(0).getWorld().equals(l.getWorld())) return false;
            if (!veillePrete) {
                // pose de repos, entités cachées : sert à donner au mod la place de chaque morceau par rapport à son os
                yaw = l.getYaw();
                Pose[] poses = Animateur.posesCompletes(modele, List.of(), yaw, taille, 0f, 0f);
                noterMod(List.of(), 0f, 0f, 0f, 0f, l);
                dessiner(poses, 1);
            }
            return true;
        }

        /** En veille, les entités sont posées à l'échelle 0 (invisibles) ; leur vraie place est notée pour le mod avant. */
        private Transformation cachee(Transformation t) {
            return veille ? new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(), t.getRightRotation()) : t;
        }

        /** Mod client : recul (blocs) de la copie que le joueur voit de lui-même ; 0 s'il n'en a pas. */
        float reculMod() {
            return partiesSoi.length == 0 || pantinRecul <= 0 ? 0f : pantinRecul / 16f * taille;
        }

        /** Mod client : identifiants des entités d'affichage du modèle (morceaux, armures, objets tenus, copies pour soi). */
        int[] entitesMod() {
            List<Integer> l = new ArrayList<>();
            for (ItemDisplay[] t : new ItemDisplay[][]{parties, armures, partiesSoi, armuresSoi}) {
                for (ItemDisplay d : t) if (d != null && d.isValid()) l.add(d.getEntityId());
            }
            int[] r = new int[l.size()];
            for (int k = 0; k < r.length; k++) r[k] = l.get(k);
            return r;
        }

        float tailleMod() { return taille; }

        /** Garde ce qui a servi à calculer cette image, pour le mod client (envoyé par ModClient à la fin de dessiner). */
        private void noterMod(List<Animateur.Couche> couches, float teteYaw, float tetePitch, float leve, float inclinaison, Location l) {
            couchesMod = couches;
            teteYawMod = teteYaw;
            tetePitchMod = tetePitch;
            leveMod = leve;
            inclinaisonMod = inclinaison;
            // pantin d'un joueur debout : le mod fait suivre le corps au regard qu'il voit lui-même, sans attendre le serveur
            regardMod = pantin && base instanceof Player pj && ancre == null && !pj.isSleeping() ? l.getYaw() : Float.NaN;
        }

        /** Mod client : note la place d'une entité d'affichage par rapport à son os, si elle a changé. */
        private void lierMod(Display d, int os, Pose p, Vector3f t, Quaternionf gauche, Vector3f echelle, Quaternionf droite, boolean porte,
                             boolean soi, float siege, Vector3f recul) {
            lierMod(d, os, p, t, gauche, echelle, droite, porte, soi, false, siege, recul);
        }

        /** @param premiere morceau de la copie pour soi qui se voit à la première personne (bras, objets tenus) */
        private void lierMod(Display d, int os, Pose p, Vector3f t, Quaternionf gauche, Vector3f echelle, Quaternionf droite, boolean porte,
                             boolean soi, boolean premiere, float siege, Vector3f recul) {
            int drapeaux = (soi ? fr.vorace.mod.Protocole.SOI : 0) | (porte ? fr.vorace.mod.Protocole.PORTE : 0)
                | (premiere ? fr.vorace.mod.Protocole.PREMIERE : 0);
            Vector3f avant = new Vector3f();
            if (porte) avant.y -= siege;
            if (soi) avant.add(recul);
            fr.vorace.mod.Protocole.Liaison li = fr.vorace.mod.Protocole.lier(d.getEntityId(), os, drapeaux, p, avant, t, gauche, echelle, droite);
            if (li == null || li.proche(liaisonsMod.get(li.entite()))) return;
            liaisonsMod.put(li.entite(), li);
            liaisonsChangees.add(li);
            revisionMod++;
        }

        /** Envoie une image du modèle : parties, couches d'armure et objets tenus, étiquettes. */
        private void dessiner(Pose[] poses, int intervalle) {
            // pantin permanent sans personne d'autre tout près : ses morceaux (pas la copie pour soi) moins souvent
            imageAutres = !permanent || ivAutres <= 1 || tic % ivAutres == 0;
            dernieresPoses = poses;
            if (!veille) {
                teteProprietaire(poses);
                majCamera();
            }
            Quaternionf droite = Animateur.demiTour();
            float siege = monte() ? (float) base.getHeight() : 0f;
            ModClient modc = plugin.modClient();
            boolean mod = modc != null && modc.ecoute() && couchesMod != null;
            siegeMod = siege;
            // morceaux tout juste refaits, pas encore montés chez les clients (Montures) : invisibles en attendant, au lieu
            // d'apparaître une fraction de seconde sous les pieds du joueur
            Montures moAtt = montures();
            List<Display> affAtt = moAtt == null || dessinMod ? List.of() : affichages();
            boolean attente = !dessinMod && monte() && moAtt != null && moAtt.actif() && !affAtt.isEmpty() && moAtt.enAttente(affAtt.get(0));
            // première image visible : posée d'un coup (sans glisser depuis l'échelle 0 des images d'attente), et le vrai joueur
            // ne disparaît qu'à ce moment-là (quandVisible) : avant, il disparaissait 2 ou 3 tics avant que son pantin se montre
            boolean premiere = !attente && !visibleUneFois && !veille;
            if (veille) veillePrete = !attente;
            // copie pour soi : reculée vers l'arrière du corps (l'avant du modèle regarde -z), comme avant 1.10.0
            Vector3f recul = partiesSoi.length == 0 || pantinRecul <= 0 ? new Vector3f()
                : new Quaternionf().rotateY((float) (Math.PI - Math.toRadians(yaw))).transform(new Vector3f(0, 0, pantinRecul / 16f * taille));
            for (int k = 0; k < parties.length; k++) {
                ItemDisplay d = parties[k];
                if (d == null || poses[k] == null || !d.isValid()) continue;
                Pose p = poses[k];
                // morceau du skin : modèle coloré pixel par pixel (PeauUV), à l'échelle 1 comme les couches d'armure
                Transformation tr = peaux.containsKey(k)
                    ? new Transformation(p.translation(), p.rotation(), new Vector3f(p.echelle()).div((float) Math.max(1e-6, modele.parties().get(k).echelle())), droite)
                    : new Transformation(p.translation(), p.rotation(), p.echelle(), droite);
                if (siege != 0f && porte(d)) {
                    // passager : le jeu le place au sommet de la boîte du joueur (1,8 debout, 1,5 accroupi) ; on redescend
                    tr = new Transformation(new Vector3f(tr.getTranslation()).sub(0, siege, 0), tr.getLeftRotation(), tr.getScale(), tr.getRightRotation());
                }
                if (attente) tr = new Transformation(tr.getTranslation(), tr.getLeftRotation(), new Vector3f(), tr.getRightRotation());
                boolean porteK = siege != 0f && porte(d);
                if (mod) lierMod(d, k, p, tr.getTranslation(), tr.getLeftRotation(), tr.getScale(), tr.getRightRotation(), porteK, false, siege, recul);
                if (k < partiesSoi.length && partiesSoi[k] != null) {
                    Transformation trSoi = new Transformation(new Vector3f(tr.getTranslation()).add(recul), tr.getLeftRotation(), tr.getScale(),
                        tr.getRightRotation());
                    if (mod) lierMod(partiesSoi[k], k, p, trSoi.getTranslation(), trSoi.getLeftRotation(), trSoi.getScale(), trSoi.getRightRotation(),
                        porteK, true, false, siege, recul);
                    envoyer(partiesSoi[k], cachee(trSoi), envoyeesSoi, k, premiere || veille ? 0 : intervalle);
                }
                tr = cachee(tr);
                if (dessinMod || !imageAutres || dejaEnvoyee(tr, envoyees[k])) continue;
                envoyees[k] = tr;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(premiere || veille ? 0 : ivAutres(intervalle));
                d.setTransformation(tr);
            }
            // couches d'armure : même pose que l'os qui les porte (modèle généré à l'échelle 1, pivot en 8, 8, 8)
            for (int a = 0; a < armures.length; a++) {
                ItemDisplay d = armures[a];
                int k = armureOs.get(a);
                if (d == null || !d.isValid() || k >= poses.length || poses[k] == null) continue;
                Pose p = poses[k];
                Vector3f ech = new Vector3f(p.echelle()).div((float) Math.max(1e-6, modele.parties().get(k).echelle()));
                if (a < armureEchelle.size()) ech.mul(armureEchelle.get(a));
                Vector3f tr = new Vector3f(p.translation());
                if (siege != 0f && porte(d)) tr.sub(0, siege, 0);
                Quaternionf rot = p.rotation();
                if (main(a) == 3) {
                    // objet porté sur la tête, comme la couche « tête » du jeu : 4 pixels au-dessus du cou, réduit à 0,625
                    // (dans le repère de Blockbench, le demi-tour et le retournement du jeu s'annulent : seule l'échelle reste)
                    tr.add(new Quaternionf(p.rotation()).transform(new Vector3f(0, 4f / 16f, 0).mul(ech)));
                    ech.mul(0.625f);
                }
                if (main(a) == 4) {
                    // cape : tournée autour de son accroche aux épaules (axe x de l'os du tronc). Elle se soulève vers l'arrière
                    // avec la vitesse (≈ 30° en marchant, 40° en courant), un peu plus en tombant, et ondule doucement à l'arrêt.
                    rot = capeTournee(p.rotation(), tr, ech);
                } else if (bouclierGauche(a)) {
                    // bouclier sanglé à l'avant-bras gauche (comme l'écu des animations, epee.py) : la plaque à l'extérieur du
                    // bras, son haut vers le coude, son centre 4,5 pixels à l'extérieur et 4 au-dessus du poing. Dessiné sans
                    // réglage « en main » (NONE) : le jeu pose le modèle spécial du bouclier en (-0,5, -0,5, -0,5), retourné en
                    // y et z ; la rotation Ry(-90°) amène sa face dehors (-x de l'os) et son haut vers le coude (+y).
                    // (Avant la 1.5.2, le réglage gauche du bouclier était pris égal au droit ; il vaut (10, 6, 12) et non
                    // (10, 6, -4) : la plaque flottait à 28 pixels du poing, près de 2 blocs.)
                    // 1.23.2 : l'affichage d'objet (et le mod) tourne encore l'objet d'un demi-tour en y avant de le dessiner :
                    // la rotation voulue au final est Ry(-90°), donc Ry(+90°) ici, et le (-0,5, -0,5, -0,5) du jeu se compense
                    // dans ce repère retourné. Avant, la compensation s'ajoutait au lieu de s'annuler : l'écu flottait à
                    // près d'un bloc et demi du bras (retour d'Antoine du 8 déc.).
                    // 1.26.1 (Antoine, captures du 8 déc. 15 h 31 : l'écu à un bloc du bras, couché au sol en bloquant) : la
                    // compensation de la 1.23.2 supposait un demi-tour de l'affichage qui n'existe pas dans ce repère (les objets
                    // tenus, posés par TENUE, le prouvent) : l'erreur valait 16 px dehors et 16 px le long du poing. L'écu est
                    // maintenant tenu exactement comme le bouclier du jeu dans la main gauche : prise du jeu (TENUE), puis le
                    // réglage « troisième personne, main gauche » du jeu, retourné comme le jeu le retourne pour la main
                    // gauche (rotation y -90°, translation (-10, 6, 12)) ; le décalage (-0,5) du jeu reste celui des objets tenus.
                    // 1.28.1 (Antoine, 10 déc. : « il y a mon bras dedans », « quand on part avec, il rentre dans la tête ») :
                    // tenu par sa poignée avec une rotation fixe dans le poing. 1.28.2 (12 déc. : « il est trop loin du bras »,
                    // « il bloque un peu sur le côté ») : la poignée au poing, la plaque collée à l'avant-bras (ECU_TENUE,
                    // ECU_PRISE) ; ce sont les poses qui le placent : avant-bras porté devant au repos (l'écu debout sur le
                    // côté, face dehors), dos de la main vers l'avant en garde (l'écu debout devant soi), garde pendant les
                    // coups. Mesuré sur toutes les animations à l'écu : aucun point de la plaque dans le bras, la tête, le corps
                    // ou les jambes. Le modèle est centré sur l'origine ; le jeu le dessine en NONE avec son décalage (-0,5,
                    // -0,5, -0,5), rendu ici par rot·(8, 8, 8).
                    // 1.28.4 (« dans l'autre main […] il est un peu décalé ») : ECU_TENUE et ECU_PRISE sont le miroir de l'écu
                    // tenu en main droite par le jeu (voir leur définition) ; le bras gauche prend la pose du bras droit.
                    float e = ech.x;
                    rot = new Quaternionf(p.rotation()).mul(ECU_TENUE);
                    tr.add(new Quaternionf(p.rotation()).transform(bout(a).add(ECU_PRISE).div(16f).mul(e)));
                    tr.add(new Quaternionf(rot).transform(new Vector3f(8f, 8f, 8f).div(16f).mul(e)));
                } else if (main(a) == 8) {
                    // orbe : tourne autour du haut du corps (un tour en 4 s), à hauteur d'épaule, en montant et descendant
                    // doucement ; elle tourne aussi sur elle-même
                    // 1.23.2 (Antoine, 8 déc. : « qu'elle flotte près de moi sans trop bouger ») : elle reste devant l'épaule
                    // droite, hors du corps et du bras, monte et descend d'un pixel et dérive à peine ; elle tourne sur elle-même
                    // (1.26.1, Antoine : « que quand elle tourne, ce soit un peu plus smooth […] et la faire un peu plus grande ») :
                    // un tour en 12 s (les pas d'une image à l'autre se voient deux fois moins), à peine de montée, 1,3 fois
                    // plus grande
                    // (1.26.2, Antoine : « faut pas qu'elle bouge en rond, faut qu'elle flotte vraiment autour de moi et
                    // qu'elle fasse des petits va-et-vient un peu partout », « des fois elle passe dans mon bras ») : une
                    // dérive lente faite de sinus de périodes sans multiple commun (elle ne refait jamais le même chemin), plus
                    // loin du bras droit (centre à 15 px, au plus 2 px vers lui)
                    long ms = System.currentTimeMillis();
                    double ang = (ms % 12000L) / 12000.0 * Math.PI * 2, s = (ms % 3_600_000L) / 1000.0;
                    float ox = 15f + (float) (1.5 * Math.sin(0.53 * s) + 0.5 * Math.sin(1.37 * s + 1));
                    float oy = 24.5f + (float) (1.2 * Math.sin(0.71 * s + 2) + 0.4 * Math.sin(1.9 * s));
                    float oz = -4f + (float) (2.0 * Math.sin(0.37 * s + 0.5) + 0.6 * Math.sin(1.13 * s + 3));
                    double[] pv = modele.parties().get(k).pivot();
                    Vector3f piv = pv == null ? new Vector3f() : new Vector3f((float) pv[0], (float) pv[1], (float) pv[2]);
                    tr.add(new Quaternionf(p.rotation()).transform(new Vector3f(ox, oy, oz).sub(piv).div(16f).mul(ech)));
                    ech = new Vector3f(ech).mul(1.3f);
                    rot = new Quaternionf(p.rotation()).rotateY((float) ang).mul(TENUE);
                } else if (main(a) >= 5) {
                    // arme rangée : un poing invisible la tient dans le dos ou à la hanche (Pantins.rangement)
                    float[] r = Pantins.rangement(main(a), armureObjets.get(a));
                    double[] pv = modele.parties().get(k).pivot();
                    Vector3f piv = pv == null ? new Vector3f() : new Vector3f((float) pv[0], (float) pv[1], (float) pv[2]);
                    tr.add(new Quaternionf(p.rotation()).transform(new Vector3f(r[0], r[1], r[2]).sub(piv).div(16f).mul(ech)));
                    rot = new Quaternionf(p.rotation()).mul(new Quaternionf(r[3], r[4], r[5], r[6])).mul(TENUE);
                } else if (main(a) == 1 || main(a) == 2) {
                    // objet tenu : au point de prise du jeu (2 pixels devant le bout de l'avant-bras), orienté comme en main. Le
                    // pivot du poing peut être ailleurs que le bout de l'avant-bras (sur la poignée : le poignet tourne alors autour
                    // de la poignée, qui reste dans le poing) : le décalage part du pivot (Modeles.bout).
                    tr.add(new Quaternionf(p.rotation()).transform(bout(a).add(0, 0, -2f).div(16f).mul(ech)));
                    rot = new Quaternionf(p.rotation()).mul(TENUE);
                }
                if (attente) ech = new Vector3f();
                Transformation t = new Transformation(tr, rot, ech, droite);
                boolean porteA = siege != 0f && porte(d);
                if (mod) lierMod(d, k, p, tr, rot, ech, droite, porteA, false, siege, recul);
                if (a < armuresSoi.length && armuresSoi[a] != null) {
                    // vue « main-du-jeu », hors animation demandée : l'arme de sa copie disparaît (il garde celle du jeu à la
                    // première personne). Vue « pantin » (défaut) : sa copie tient l'arme, la main du jeu est cachée.
                    // (1.26.0) un coup du combo se voit à la première personne avec son arme (Antoine : « je vois mon bras bouger,
                    // mais pas l'épée ») : seuls les mouvements de tous les jours (Lecteur.mouvement) gardent la main du jeu
                    boolean sansArme = (main(a) == 1 || main(a) == 2) && permanent && !animationDemandee() && mainDuJeu()
                        && (forcee == null || fr.vorace.mod.Lecteur.mouvement(forcee));
                    // toute sa copie est marquée : le shader du pack l'efface à la première personne, on la voit en F5
                    // (1.26.1, Antoine : « on voit 0 main, on voit juste l'arme qui se bouge ») : le mod ne dessine à la
                    // première personne que les objets tenus, ni les bras ni ce qu'ils portent
                    if (mod) lierMod(armuresSoi[a], k, p, new Vector3f(tr).add(recul), rot, sansArme ? new Vector3f() : ech, droite, porteA, true,
                        main(a) == 1 || main(a) == 2, siege, recul);
                    envoyer(armuresSoi[a], cachee(new Transformation(new Vector3f(tr).add(recul), rot, sansArme ? new Vector3f() : ech, droite)),
                        armuresEnvoyeesSoi, a, premiere || veille ? 0 : intervalle);
                }
                t = cachee(t);
                if (dessinMod || !imageAutres || dejaEnvoyee(t, armuresEnvoyees[a])) continue;
                armuresEnvoyees[a] = t;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(premiere || veille ? 0 : ivAutres(intervalle));
                d.setTransformation(t);
            }
            if (aEtiquettes) etiquettes(poses, position(), intervalle);
            if (mod && veille) modc.veille(this);
            else if (mod) modc.image(this);
            if (premiere) {
                visibleUneFois = true;
                Runnable r = aLApparition;
                aLApparition = null;
                // le tic suivant : les morceaux sont alors arrivés chez les clients (une image où l'on voit les deux plutôt
                // qu'une image où l'on ne voit personne)
                if (r != null) Bukkit.getScheduler().runTask(plugin, r);
            }
        }

        /**
         * Cape portée dans le dos : rotation de l'os du tronc suivie d'un soulèvement autour de l'accroche (axe x), et
         * décalage de la translation pour que l'accroche ne bouge pas. Le soulèvement suit la vitesse du joueur, lissé.
         */
        private Quaternionf capeTournee(Quaternionf os, Vector3f tr, Vector3f ech) {
            double v = Math.max(0, vitesseAuto);
            float cible = -(float) (4 + Math.min(36, v * 140));
            if (monteeAuto < -0.12) cible -= 14f;                                       // en chute, elle remonte
            cible += (float) (Math.sin(System.currentTimeMillis() / 600.0) * 1.5);       // ondulation lente
            angleCape += (cible - angleCape) * 0.25f;
            Quaternionf rx = new Quaternionf().rotateX((float) Math.toRadians(angleCape));
            Vector3f o = new Vector3f(ACCROCHE_CAPE[0] - 8f, ACCROCHE_CAPE[1] - 8f, ACCROCHE_CAPE[2] - 8f).div(16f).mul(ech);
            Vector3f d = new Vector3f(o).sub(new Quaternionf(rx).transform(new Vector3f(o)));
            tr.add(new Quaternionf(os).transform(d));
            return new Quaternionf(os).mul(rx);
        }

        /**
         * Os « peau_ » : une tête de joueur (cube de 8 pixels que le jeu dessine entre y = -0,5 et 0 autour de l'origine
         * de l'entité) étirée sur le cube de l'os. Le jeu tourne lui-même l'objet d'un demi-tour, ce qui met le visage
         * de la tête vers l'avant du modèle : pas de demi-tour à annuler ici. Réglages de secours :
         * pantin.correction.rotation-y et decalage-y.
         */
        private Transformation transformationPeau(int k, Pose p) {
            ModeleBB.Partie partie = modele.parties().get(k);
            ModeleBB.Cube c = partie.cubes().get(0);
            double[] piv = partie.pivot();
            float ech = (float) (1.0 / Math.max(1e-6, partie.echelle()));
            // T · R · S1 · translation(c) · S2 · translation(0, dy, 0) · Ry, sans cisaillement :
            // translation = T + R(S1 ∘ (c + S2 ∘ d)), rotation gauche R, échelle S1 ∘ S2, rotation droite Ry
            Vector3f s1 = new Vector3f(p.echelle()).mul(ech);
            Vector3f s2 = new Vector3f((float) ((c.a()[0] - c.de()[0]) / 8), (float) ((c.a()[1] - c.de()[1]) / 8), (float) ((c.a()[2] - c.de()[2]) / 8));
            Vector3f centre = new Vector3f((float) (((c.de()[0] + c.a()[0]) / 2 - piv[0]) / 16), (float) (((c.de()[1] + c.a()[1]) / 2 - piv[1]) / 16),
                (float) (((c.de()[2] + c.a()[2]) / 2 - piv[2]) / 16));
            Vector3f local = new Vector3f(0, peauDecalageY, 0).mul(s2).add(centre).mul(s1);
            Vector3f translation = new Vector3f(local).rotate(p.rotation()).add(p.translation());
            return new Transformation(translation, new Quaternionf(p.rotation()), new Vector3f(s1).mul(s2),
                new Quaternionf().rotateY((float) Math.toRadians(peauRotationY)));
        }

        /** Joue les clés d'effet atteintes depuis le dernier passage ; renvoie le nouveau temps vu. */
        private double effets(Animation a, double avant, double maintenant, boolean boucle) {
            if (!effetsActifs || a.evenements().isEmpty()) return maintenant;
            for (ModeleBB.Evenement e : Animateur.evenements(a, avant, maintenant, boucle)) effet(a, e);
            return maintenant;
        }

        /** Sons et particules joués depuis l'apparition (pour /vorace mob info). */
        private int sonsJoues, particulesJouees;
        public int sonsJoues() { return sonsJoues; }
        public int particulesJouees() { return particulesJouees; }

        private void effet(Animation a, ModeleBB.Evenement e) {
            fr.vorace.api.VoraceModeleEffetEvent ev = new fr.vorace.api.VoraceModeleEffetEvent(base, modele.id(), a.nom(), e.type(), e.valeur());
            Bukkit.getPluginManager().callEvent(ev);
            if (ev.isCancelled()) return;
            EffetSpec sp = EffetSpec.lire(e.valeur());
            Location l = sp.os() != null ? positionOs(sp.os()) : null;
            if (l == null) l = position().add(0, modele.hauteur() / 32.0 * taille, 0);
            World w = l.getWorld();
            if (w == null) return;
            switch (e.type()) {
                case "sound" -> {
                    sonsJoues++;
                    if (spectateurs == null) w.playSound(l, sp.nom(), org.bukkit.SoundCategory.PLAYERS, sp.volume(), sp.hauteur());
                    else for (UUID u : spectateurs) { Player j = Bukkit.getPlayer(u); if (j != null) j.playSound(l, sp.nom(), org.bukkit.SoundCategory.PLAYERS, sp.volume(), sp.hauteur()); }
                }
                case "particle" -> {
                    org.bukkit.Particle p = null;
                    try { p = org.bukkit.Registry.PARTICLE_TYPE.get(NamespacedKey.minecraft(sp.nom())); } catch (IllegalArgumentException ignore) { }
                    if (p == null) return;
                    Object donnees = null;
                    if (p.getDataType() == org.bukkit.Particle.DustOptions.class) {
                        donnees = new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(sp.couleur() < 0 ? 0xFFFFFF : sp.couleur()), sp.taille());
                    } else if (p.getDataType() == org.bukkit.Color.class) {
                        donnees = org.bukkit.Color.fromARGB(0xFF000000 | (sp.couleur() < 0 ? 0xFFFFFF : sp.couleur()));
                    } else if (p.getDataType() != Void.class) {
                        return;  // particule qui demande d'autres données (bloc, objet) : seul l'événement est envoyé
                    }
                    particulesJouees++;
                    double r = sp.ecart() * taille;
                    if (spectateurs == null) w.spawnParticle(p, l, sp.nombre(), r, r, r, sp.vitesse(), donnees, true);
                    else for (UUID u : spectateurs) { Player j = Bukkit.getPlayer(u); if (j != null) j.spawnParticle(p, l, sp.nombre(), r, r, r, sp.vitesse(), donnees, true); }
                }
                case "timeline" -> {
                    // « apparition <modèle> <animation> [taille] [posee[=centre]] [@os] » : un modèle éphémère au même endroit, tourné
                    // pareil ; « posee » : visé, il est déplacé d'un bloc sur la cible au lieu d'être étiré jusqu'à elle (Visee.posee)
                    String[] p = e.valeur().trim().split("\\s+");
                    if (p.length < 3 || !p[0].equalsIgnoreCase("apparition")) return;
                    float t = 1f;
                    Float centre = null;
                    String surOs = null;
                    for (int k = 3; k < p.length; k++) {
                        String x = p[k].toLowerCase(Locale.ROOT);
                        if (x.startsWith("@") && x.length() > 1) {
                            surOs = x.substring(1);
                        } else if (x.startsWith("posee")) {
                            centre = Visee.CIBLE;
                            try { if (x.contains("=")) centre = Float.parseFloat(x.substring(x.indexOf('=') + 1)); } catch (NumberFormatException ignore) { }
                        } else {
                            try { t = Float.parseFloat(x); } catch (NumberFormatException ignore) { }
                        }
                    }
                    // « @<os> » (1.13.0, effets 3D qui remplacent les particules) : l'effet naît là où est cet os à cet instant
                    // (« @milieu » : à mi-hauteur du modèle), tourné comme le modèle, sans viser ni voler
                    if (surOs != null) {
                        // (7 déc., retours d'Antoine) sort dessiné par le mod du lanceur : son cercle devant le torse remplace le
                        // pentacle devant la tête, et les petits effets aux mains (flammes, étincelles) n'apparaissent plus
                        if (retenue(proprietaire) && sortDuMod(proprietaire)) return;
                        Location lfx = surOs.equals("milieu") ? null : positionOs(surOs);
                        if (lfx == null) lfx = position().add(0, modele.hauteur() / 32.0 * taille, 0);
                        Instance fx = apparition(p[1], lfx, yaw, p[2], t * taille);
                        if (fx != null && spectateurs != null) {
                            List<Player> vus = new ArrayList<>();
                            for (UUID u : spectateurs) { Player j = Bukkit.getPlayer(u); if (j != null) vus.add(j); }
                            fx.visiblePour(vus);
                        }
                        return;
                    }
                    if (retenue(proprietaire)) return;   // un vrai projectile vole à sa place (retenirApparitions)
                    Location ici = position();
                    // (1.28.0) traînée d'un coup : posée où est le modèle qui frappe, jamais tendue vers la cible ; ceux qui ont
                    // le mod la voient dessinée en lumière par leur mod, les autres voient le modèle
                    float[] ruban = ruban(p[1]);
                    if (ruban != null) {
                        Instance tr = apparition(p[1], ici, yaw, p[2], t * taille);
                        if (tr == null) return;
                        if (spectateurs != null) {
                            List<Player> vus = new ArrayList<>();
                            for (UUID u : spectateurs) { Player j = Bukkit.getPlayer(u); if (j != null) vus.add(j); }
                            tr.visiblePour(vus);
                        }
                        if (plugin.modClient() != null) plugin.modClient().ruban(tr, ruban, ici, yaw, t * taille);
                        return;
                    }
                    // le joueur vise un point : l'apparition se tourne vers lui et vole jusqu'à lui
                    float lacet = yaw;
                    Visee vers = null;
                    Location cible = visee(proprietaire, ici.getWorld());
                    if (cible != null) {
                        double dx = cible.getX() - ici.getX(), dz = cible.getZ() - ici.getZ(), d = Math.hypot(dx, dz);
                        if (d >= 0.8) {
                            lacet = Visee.yawVers(dx, dz);
                            vers = new Visee(lacet, (float) d, (float) (cible.getY() - ici.getY()), t * taille);
                            if (centre != null) vers.posee(centre);
                        }
                    }
                    Instance inv = apparition(p[1], ici, lacet, p[2], t * taille);
                    if (inv != null) {
                        inv.visee = vers;
                        // un modèle visé n'est pas dessiné par le mod : ses entités redeviennent visibles
                        if (vers != null && inv.dessinMod) inv.reconstruire();
                    }
                    if (inv != null && spectateurs != null) {
                        List<Player> vus = new ArrayList<>();
                        for (UUID u : spectateurs) { Player j = Bukkit.getPlayer(u); if (j != null) vus.add(j); }
                        inv.visiblePour(vus);
                    }
                }
                default -> { }
            }
        }

        /** Nom du mob (ou de la base) affiché à l'os « tag_ ». */
        private void etiquettes(Pose[] poses, Location l, int intervalle) {
            net.kyori.adventure.text.Component nom = base.customName();
            for (int k = 0; k < etiquettes.length; k++) {
                if (!estEtiquette[k]) continue;
                TextDisplay t = etiquettes[k];
                if (nom == null || poses[k] == null) {
                    if (t != null && t.isValid()) t.remove();
                    etiquettes[k] = null;
                    continue;
                }
                if (t == null || !t.isValid()) {
                    Location c = l.clone();
                    c.setYaw(0);
                    c.setPitch(0);
                    float vue = porteeVue();
                    t = l.getWorld().spawn(c, TextDisplay.class, d -> {
                        d.setPersistent(false);
                        d.setBillboard(Display.Billboard.CENTER);
                        d.getPersistentDataContainer().set(clePartie, PersistentDataType.BYTE, (byte) 1);
                        d.setTeleportDuration(2);
                        d.setViewRange(vue);
                    });
                    cacher(t);
                    etiquettes[k] = t;
                }
                if (!nom.equals(t.text())) t.text(nom);
                Vector3f v = new Vector3f(poses[k].translation()).add(0, 0.2f, 0);
                Transformation tr = new Transformation(v, new Quaternionf(), new Vector3f(1, 1, 1), new Quaternionf());
                if (!tr.equals(t.getTransformation())) {
                    t.setInterpolationDelay(0);
                    t.setInterpolationDuration(intervalle);
                    t.setTransformation(tr);
                }
            }
        }
    }

    private static final int COULEUR_DEGATS = 0xFF6464;


    private static float limiter(float v, float max) {
        return Math.max(-max, Math.min(max, v));
    }

    /** Courbe douce de 0 à 1 (départ et arrivée sans à-coup). */
    static float lisse(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3 - 2 * x);
    }

    /** Angle ramené entre -180 et 180. */
    static float enDegres(float a) {
        float r = a % 360f;
        if (r >= 180f) r -= 360f;
        if (r < -180f) r += 360f;
        return r;
    }

    private static float corps(LivingEntity e) {
        try {
            return e.getBodyYaw();
        } catch (Throwable t) {
            return e.getLocation().getYaw();
        }
    }

    /** Méthodes du jeu pour l'orientation de la tête (Paper : noms de Mojang), par classe. */
    private static final Map<Class<?>, java.lang.reflect.Method> POIGNEES = new HashMap<>();
    private static java.lang.reflect.Method rotationTete;
    private static boolean teteIndisponible;

    /** Orientation de la tête d'un mob (où il regarde), ou celle de son entité si le serveur ne la donne pas. */
    private static float tete(LivingEntity e) {
        if (!teteIndisponible) {
            try {
                java.lang.reflect.Method g = POIGNEES.get(e.getClass());
                if (g == null) {
                    g = e.getClass().getMethod("getHandle");
                    POIGNEES.put(e.getClass(), g);
                }
                Object h = g.invoke(e);
                if (rotationTete == null || !rotationTete.getDeclaringClass().isInstance(h)) rotationTete = h.getClass().getMethod("getYHeadRot");
                return ((Number) rotationTete.invoke(h)).floatValue();
            } catch (Throwable t) {
                teteIndisponible = true;
            }
        }
        return e.getLocation().getYaw();
    }

    // ------------------------------------------------------------------ exemple

    /** Empreintes SHA-256 des joueur.bbmodel livrés avant le 19 nov. 2026 (bas du torse qui remontait de 2 pixels). */
    private static final java.util.Set<String> SQUELETTES_ANCIENS = java.util.Set.of(
        "53dc0e84042526bc011b2c5d7315b6e511fd3ef39ffd1159916d85d7d80f19eb",
        "d41ee45f17054bf74ac955343158f24f6223d6e79c2037b7ebcd036bec5590c8",
        // pantin_mouvements.bbmodel de la 1.6.0 (24 animations) : remplacé par celui de la 1.7.0 s'il n'a pas été retouché.
        // À chaque nouvelle version de ce fichier, ajouter ici l'empreinte SHA-256 de la précédente.
        "e942599e1e7f3ce3f132d71de326028660feeb941780f9acfcae77e08476ba2a",
        // ceux de la 1.7.0 (45 animations), de la 1.7.1 (47), de la 1.7.2 (49) et de la 1.7.3 (60)
        "f533ae674be361a0258e7d84e569b36f6110c4dcda6fe5d56bef5d4c0a37d22e",
        "7f8d0ce0fd4fa2bc4ee34bff4b22286529fe7ba610b8f4ab7c10881cba3dbf2d",
        "3f7bfc697804da0ee20676b502b437b4667572d0fb0c4008f345d6e29ccc09bc",
        "d00bf14f9069d615b22a4665c0184a596221c74a7819219a242ead8ca6be40cd",
        // ceux de la 1.7.4 et de la 1.7.5
        "2e189b666c60905ea4c0213bc320b5a3059eedb4fe7dc5b82b93b1c5c91769b1",
        "30515c1d3c6e400128ab773d3f4eda83affbc05a13aeaaa349121b26c065fa5f",
        // celui d'avant la 1.22.1 (repos, marche et course refaits « Minecraft de base, en plus vivant »)
        "51148cf8a8fcc36076aaee0262924aeeedf1595f54bbff24152de648b4a015ce",
        // celui de la 1.22.1 (tête qui sautait : rebond de la racine, coudes qui bougeaient à chaque pas)
        "266015c57ae02ee74709ecf0c8832dff606a4f4b5a7d980136cc5966ed25dbf3",
        // celui des 1.22.3 et 1.22.4 (sans les prises à deux mains)
        "1f1555eead7ab89ed3cb5c3dd13d728ee7456d2ff5a0517b70eb8073835b91dc",
        // celui des 1.22.5 à 1.22.7 (avant les mouvements par arme de la 1.23.0)
        "f14897f3bba3ed3d408d04d27b927277fd34487431a8b9ea17f8752400a58131",
        // celui de la 1.23.0 (premiers mouvements par arme)
        "856b3445b57dabe8085d301d511f31acbeaa4a63367580b749ca523385a026f8",
        // celui de la 1.23.1 (gardes en mode attaque, armes rangées)
        "3eb705fc36a4a10ba1a0bed6aaa93417a7c99b6a6bb46b1271589e4db1de935d",
        // 1.23.2 / 1.23.3
        "d87461a4b06d6e3edc789b388665ff1a2dc0f1c4e33bfb69b67ecf5072698ad4",
        // 1.24.0
        "aa85b8b63b8e877533469e6a3dd9881b1b8b5978a82d15cf25da42f8c2a96b69",
        // 1.25.0
        "eb1956c7c6477ce1b26ceb8c82a7e58dc2708db608ef0b7473098c781e665eeb",
        // 1.26.0
        "4c46ca4791f4ffafc1e2c61e7fd13bf257ad461619654bfa670ec5cc4208f6fc",
        // 1.26.1
        "3b1b8bbc04c17a77d97f03b229ea178a0b92e0e43d42bb4acf7476522bc24224",
        // 1.26.2
        "727a071f15ca93339c7a543447dd1a4713edc0165ae5625f70e6be53a898cfab",
        // 1.26.3
        "a7916c7d8d594897da4678888b2d8885c805b93a97e9e450116151bf43a641f0",
        // 1.27.0
        "7111ed50fd16260d61970c8028553470946cff100a54e4224942b247f73ceac4",
        // 1.27.1
        "c5d4c11c5b617ee4e206652634f83dbdcb0256981c9586bf05f2828c253e3d22",
        // 1.28.1
        "409c44c1879785d7cce17ae4b75eece1a43263fa1923ed71ffad7d46d6213b47",
        // 1.28.2
        "ff25d29d6ad76f84dd3baa3ce0fef5dddc69de6f8afd41290571aa2abde80e02",
        // 1.28.3
        "6884e69333b993710a3740c9aa1f8986813130d5d1547390f4c4e8ed6b0cf99b");

    static String empreinte(byte[] octets) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(octets));
        } catch (java.security.NoSuchAlgorithmException e) {
            return "";
        }
    }

    private void installerExemple() {
        try {
            Files.createDirectories(dossier());
            Path liste = plugin.getDataFolder().toPath().resolve("donnees").resolve("exemples.txt");
            List<String> faits = new ArrayList<>(Files.isRegularFile(liste) ? Files.readAllLines(liste) : List.of());
            // squelette du pantin des joueurs, mannequin des réactions et effets 3D de Vorace (éclats, signal, charge,
            // étourdi) : toujours remis s'ils manquent ; les effets (vorace_*) sont remis à chaque démarrage (ce sont ceux de Vorace,
            // refaits d'une version à l'autre : pour en changer un, le copier sous un autre nom)
            for (String f : List.of("joueur.bbmodel", "mannequin_reactions.bbmodel", MOUVEMENTS + ".bbmodel", ECLAT_TOUCHE + ".bbmodel", ECLAT_GARDE + ".bbmodel",
                    "vorace_signal.bbmodel", "vorace_charge.bbmodel", "vorace_etourdi.bbmodel")) {
                Path c = dossier().resolve(f);
                // squelette livré par une version précédente et pas retouché : remplacé par celui-ci
                if (Files.isRegularFile(c) && SQUELETTES_ANCIENS.contains(empreinte(Files.readAllBytes(c)))) Files.delete(c);
                if (f.startsWith("vorace_")) Files.deleteIfExists(c);
                if (Files.exists(c)) continue;
                try (InputStream in = plugin.getClass().getClassLoader().getResourceAsStream("exemples/modeles/" + f)) {
                    if (in != null) Files.copy(in, c);
                }
            }
            if (faits.contains("modeles")) return;
            Path cible = dossier().resolve("golem_rubis.bbmodel");
            if (!Files.exists(cible)) {
                try (InputStream in = plugin.getClass().getClassLoader().getResourceAsStream("exemples/modeles/golem_rubis.bbmodel")) {
                    if (in != null) Files.copy(in, cible);
                }
            }
            faits.add("modeles");
            Files.createDirectories(liste.getParent());
            Files.write(liste, faits);
        } catch (IOException e) {
            plugin.getLogger().warning("Impossible de créer l'exemple de modèle animé : " + e.getMessage());
        }
    }

}

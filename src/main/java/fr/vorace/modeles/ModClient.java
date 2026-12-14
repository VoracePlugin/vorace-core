package fr.vorace.modeles;

import fr.vorace.Vorace;
import fr.vorace.mod.Protocole;
import fr.vorace.modeles.ModeleBB.Animation;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Le côté serveur du mod client de Vorace (1.15.0) : les joueurs qui ont le mod reçoivent, en plus des entités d'affichage
 * que tout le monde reçoit, de quoi recalculer eux-mêmes les poses des modèles animés à chaque image de leur écran
 * (squelette, animations, couches en cours : voir {@link Protocole}). Pour les joueurs sans le mod, rien ne change.
 *
 * Un joueur a le mod quand son jeu a dit bonjour sur le canal « vorace:mod » avec la même version du protocole.
 */
public final class ModClient implements PluginMessageListener, Listener {

    private static final AtomicInteger IDS = new AtomicInteger(1);

    static int prochainId() { return IDS.getAndIncrement(); }

    private final Vorace plugin;
    private boolean actif = true, tous = true, prediction = true;
    private double portee2 = 96 * 96;

    /** Ce qu'un joueur qui a le mod a déjà reçu. */
    private static final class Etat {
        final Player joueur;
        final String version;
        final Set<Integer> squelettes = new HashSet<>(), animations = new HashSet<>();
        /** Par modèle affiché : {version de ses entités, révision de ses liaisons, révision de ses objets} déjà envoyées. */
        final Map<Integer, int[]> instances = new HashMap<>();
        /** Objets déjà envoyés (pantins dessinés par le mod), et modèles dont ce joueur reçoit les images en ce moment. */
        final Set<Integer> objets = new HashSet<>(), servis = new HashSet<>(), peaux = new HashSet<>(), details = new HashSet<>();
        final List<Protocole.Image> lot = new ArrayList<>();
        long messages, octets;
        /** Dernière annonce de coups envoyée (pour ne pas la répéter), et son heure. */
        String annonce = "";
        long annonceTic;

        Etat(Player joueur, String version) {
            this.joueur = joueur;
            this.version = version;
        }
    }

    private final Map<UUID, Etat> joueurs = new HashMap<>();
    private final IdentityHashMap<ModeleBB, Integer> clesModeles = new IdentityHashMap<>();
    private final IdentityHashMap<Animation, Integer> idsAnimations = new IdentityHashMap<>();
    /** Animations fabriquées à la volée (« vorace:pose_du_jeu ») : reconnues à leur contenu, pas à l'objet. */
    private final Map<String, Integer> idsContenu = new HashMap<>();
    private final Map<Integer, byte[]> animationsEcrites = new HashMap<>();
    private final Map<Integer, byte[]> squelettesEcrits = new HashMap<>();
    private final AtomicInteger suivant = new AtomicInteger(1);
    /** Par modèle affiché, pour chaque couche de sa dernière image : {temps, tic, vitesse} (pour mesurer la vitesse de l'animation). */
    private final Map<Integer, Map<Long, double[]>> tempsPrecedents = new HashMap<>();
    private long ticImages;

    public ModClient(Vorace plugin) {
        this.plugin = plugin;
        lireReglages();
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, Protocole.CANAL);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, Protocole.CANAL, this);
        // coups normaux de Vorace (pantin.coups-temporaires) : le prochain coup de chaque joueur qui a le mod est annoncé
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!ecoute() || plugin.pantins() == null) return;
            for (Etat e : new ArrayList<>(joueurs.values())) {
                try {
                    if (e.joueur.isOnline()) plugin.pantins().annoncerCoupTemporaire(e.joueur);
                } catch (Throwable t) {
                    if (!erreurAnnonce) plugin.getLogger().log(java.util.logging.Level.WARNING, "Annonce des coups au mod impossible", t);
                    erreurAnnonce = true;
                }
            }
        }, 20L, 5L);
    }

    private boolean erreurAnnonce;

    public void lireReglages() {
        actif = plugin.getConfig().getBoolean("mod.actif", true);
        tous = !"pantins".equalsIgnoreCase(plugin.getConfig().getString("mod.modeles", "tous"));
        double portee = Math.max(16, Math.min(256, plugin.getConfig().getDouble("mod.portee", 96)));
        portee2 = portee * portee;
        prediction = plugin.getConfig().getBoolean("mod.prediction", true);
        boolean avant = obligatoire;
        obligatoire = plugin.getConfig().getBoolean("mod.obligatoire", false);
        dessin = lireDessin(plugin.getConfig().getString("mod.dessin-pantins", "entites"));
        dessinModeles = plugin.getConfig().getBoolean("mod.dessin-modeles", false);
        dessinSorts = plugin.getConfig().getBoolean("mod.dessin-sorts", false);
        dessinTrainees = plugin.getConfig().getBoolean("mod.dessin-trainees", true);
        delaiRefus = Math.max(3, Math.min(60, plugin.getConfig().getInt("mod.delai-refus-secondes", 10))) * 20L;
        if (!actif) joueurs.clear();
        if (obligatoire && !actif) plugin.getLogger().warning("mod.obligatoire est sans effet : mod.actif est à false.");
        // il vient de devenir obligatoire : les joueurs déjà là sans le mod ont le même délai qu'à la connexion
        if (obligatoire && !avant && Bukkit.isPrimaryThread()) for (Player p : Bukkit.getOnlinePlayers()) surveiller(p);
    }

    // ------------------------------------------------------------------ mod obligatoire (1.17.0)

    // ------------------------------------------------------------------ pantins dessinés par le mod (1.18.0)

    /** 0 : entités d'affichage ; 1 : morceaux dessinés par le mod ; 2 : corps du joueur dessiné par le mod avec son vrai skin. */
    private int dessin;
    private final Map<Integer, byte[]> peauxEcrites = new HashMap<>();
    private boolean dessinModeles;

    // ------------------------------------------------------------------ sorts projetés dessinés par le mod (1.21.0)

    private boolean dessinSorts;
    /** Sorts en vol : qui les a reçus (pour leur dire où ils s'arrêtent), et à quel tic ils sont partis. */
    private final Map<Integer, Object[]> sortsEnVol = new HashMap<>();

    /** Les sorts projetés sont-ils dessinés par le mod (mod.dessin-sorts) ? */
    public boolean dessineSorts() {
        return actif && dessinSorts;
    }

    /** Règle mod.dessin-sorts et l'écrit dans config.yml. */
    public void dessineSorts(boolean oui) {
        plugin.getConfig().set("mod.dessin-sorts", oui);
        ecrireDansConfig("dessin-sorts", String.valueOf(oui));
        lireReglages();
    }

    /** Ce joueur voit-il les sorts dessinés par son mod (sinon : les modèles d'entités du plugin de combat) ? */
    public boolean voitSorts(Player p) {
        return dessineSorts() && p != null && joueurs.containsKey(p.getUniqueId());
    }

    /**
     * Un sort projeté part : les joueurs qui ont le mod et sont assez près le dessinent ({@link Protocole#SORT}).
     *
     * @return son numéro (pour {@link #finSort}), 0 si personne ne le dessine
     */
    public int lancerSort(Player lanceur, Protocole.Sort s, Location depart, org.bukkit.util.Vector dir) {
        if (!dessineSorts() || s == null || depart == null || depart.getWorld() == null || dir == null) return 0;
        int id = suivant.getAndIncrement();
        org.bukkit.util.Vector d = dir.clone().normalize();
        byte[] m = Protocole.sort(new Protocole.Vol(id, lanceur == null ? -1 : lanceur.getEntityId(), s, depart.getX(), depart.getY(), depart.getZ(),
            (float) d.getX(), (float) d.getY(), (float) d.getZ()));
        double loin = Math.max(96, s.portee() + 64);
        Set<UUID> recus = new HashSet<>();
        for (Etat e : joueurs.values()) {
            Player p = e.joueur;
            if (!p.isOnline() || !p.getWorld().equals(depart.getWorld()) || p.getLocation().distanceSquared(depart) > loin * loin) continue;
            envoyer(e, m);
            recus.add(p.getUniqueId());
        }
        if (recus.isEmpty()) return 0;
        sortsEnVol.put(id, new Object[]{recus, ticImages});
        return id;
    }

    // ------------------------------------------------------------------ traînées des coups dessinées par le mod (1.28.0)

    private boolean dessinTrainees = true;
    /** Version du mod qui sait dessiner les traînées ({@link Protocole#RUBAN}). */
    private static final int[] MOD_RUBANS = {0, 10, 0};

    /** Ce mod (texte de sa version, « 0.10.0 ») est-il au moins à cette version ? */
    static boolean auMoins(String version, int[] voulu) {
        if (version == null) return false;
        String[] p = version.trim().split("[^0-9]+");
        int k = 0;
        for (String x : p) {
            if (x.isEmpty()) continue;
            if (k >= voulu.length) return true;
            int v;
            try { v = Integer.parseInt(x); } catch (NumberFormatException e) { return false; }
            if (v != voulu[k]) return v > voulu[k];
            k++;
        }
        return k >= voulu.length;
    }

    /**
     * Traînée d'un coup ({@code ruban} : voir Modeles.ruban) posée en {@code ici}, tournée de {@code yaw}, à l'échelle
     * {@code taille} : les joueurs qui ont un mod assez récent et voient le modèle la reçoivent ({@link Protocole#RUBAN}) et
     * le modèle leur est caché (le mod la dessine en lumière à sa place). Rend le nombre de joueurs servis.
     */
    public int ruban(Modeles.Instance i, float[] ruban, Location ici, float yaw, float taille) {
        if (!actif || !dessinTrainees || i == null || ruban == null || ici == null || ici.getWorld() == null) return 0;
        int n = (ruban.length - 4) / 6;
        if (n < 2) return 0;
        org.joml.Quaternionf racine = new org.joml.Quaternionf().rotateY((float) (Math.PI - Math.toRadians(yaw)));
        float[] pts = new float[n * 6];
        org.joml.Vector3f v = new org.joml.Vector3f();
        for (int k = 0; k < n * 2; k++) {
            v.set(ruban[4 + k * 3], ruban[5 + k * 3], ruban[6 + k * 3]).mul(taille / 16f).rotate(racine);
            pts[k * 3] = v.x;
            pts[k * 3 + 1] = v.y;
            pts[k * 3 + 2] = v.z;
        }
        byte[] m = Protocole.ruban(new Protocole.Ruban(i.idMod, ruban[0], ruban[1], Float.floatToRawIntBits(ruban[2]),
            Float.floatToRawIntBits(ruban[3]), ici.getX(), ici.getY(), ici.getZ(), pts));
        int servis = 0;
        for (Etat e : joueurs.values()) {
            Player p = e.joueur;
            if (!p.isOnline() || !p.getWorld().equals(ici.getWorld()) || p.getLocation().distanceSquared(ici) > 64 * 64) continue;
            if (!i.voit(p.getUniqueId()) || !auMoins(e.version, MOD_RUBANS)) continue;
            envoyer(e, m);
            i.cachePour(p, true);
            servis++;
        }
        return servis;
    }

    /** Un sort projeté s'arrête (point exact) : ceux qui le dessinent l'apprennent. */
    public void finSort(int id, Location ou, int genre, org.bukkit.entity.Entity cible) {
        Object[] v = id == 0 ? null : sortsEnVol.remove(id);
        if (v == null || ou == null) return;
        byte[] m = Protocole.finSort(new Protocole.FinSort(id, genre, ou.getX(), ou.getY(), ou.getZ(), cible == null ? -1 : cible.getEntityId()));
        @SuppressWarnings("unchecked") Set<UUID> recus = (Set<UUID>) v[0];
        for (UUID u : recus) {
            Etat e = joueurs.get(u);
            if (e != null) envoyer(e, m);
        }
    }

    /**
     * Un sort décrit par une table (API des autres plugins) : style, couleur (0xRRGGBB ou « #RRGGBB »), taille, vitesse
     * (blocs par tic), portee, rayon, delai (ms), depart (blocs devant l'œil), traverse.
     */
    public static Protocole.Sort sortDepuis(Map<?, ?> m) {
        if (m == null) return null;
        Object c = m.get("couleur");
        int couleur = 0xFFFFFF;
        if (c instanceof Number n) couleur = n.intValue();
        else if (c != null) {
            try {
                couleur = Integer.parseInt(c.toString().replace("#", "").replace("0x", ""), 16);
            } catch (NumberFormatException ignore) { /* blanc */ }
        }
        return new Protocole.Sort(String.valueOf(m.get("style") == null ? "orbe" : m.get("style")), couleur & 0xFFFFFF, nombre(m, "taille", 0.5f),
            nombre(m, "vitesse", 1.4f), nombre(m, "portee", 24f), nombre(m, "rayon", 0.15f), (int) nombre(m, "delai", 100f), nombre(m, "depart", 0.6f),
            Boolean.TRUE.equals(m.get("traverse")) || "true".equals(String.valueOf(m.get("traverse"))));
    }

    private static float nombre(Map<?, ?> m, String cle, float defaut) {
        Object o = m.get(cle);
        if (o instanceof Number n) return n.floatValue();
        if (o == null) return defaut;
        try {
            return Float.parseFloat(o.toString());
        } catch (NumberFormatException e) {
            return defaut;
        }
    }

    /** Les styles que le mod sait dessiner, avec leurs réglages d'essai (/vorace mod sort). */
    public static final Map<String, Protocole.Sort> STYLES = new java.util.LinkedHashMap<>();
    static {
        STYLES.put("foudre", new Protocole.Sort("foudre", 0x8FB8FF, 0.55f, 2.2f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("faisceau", new Protocole.Sort("faisceau", 0xFFC84A, 0.5f, 2.4f, 24f, 0.12f, 100, 0.6f, false));
        // (7 déc.) les autres sorts du Mage et du Prêtre, en pixels
        STYLES.put("arc", new Protocole.Sort("arc", 0xFFE14A, 0.5f, 2.6f, 24f, 0.12f, 100, 0.6f, false));
        STYLES.put("arcane", new Protocole.Sort("arcane", 0xAC5CFF, 0.6f, 1.6f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("rune", new Protocole.Sort("rune", 0xFF8CC4, 0.6f, 1.5f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("esprit", new Protocole.Sort("esprit", 0x6EDEFF, 0.6f, 1.0f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("ombre", new Protocole.Sort("ombre", 0x7A3CC8, 0.7f, 1.2f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("eau", new Protocole.Sort("eau", 0x3C8CFF, 0.55f, 1.4f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("feu", new Protocole.Sort("feu", 0xFF8024, 0.7f, 1.0f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("glace", new Protocole.Sort("glace", 0x9EE6FF, 0.6f, 1.5f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("sacre", new Protocole.Sort("sacre", 0xFFCE5A, 0.6f, 1.5f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("sceau", new Protocole.Sort("sceau", 0x487AFF, 0.6f, 1.3f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("roche", new Protocole.Sort("roche", 0x8A8178, 0.7f, 1.3f, 24f, 0.15f, 100, 0.6f, false));
        STYLES.put("vent", new Protocole.Sort("vent", 0xD8F0E8, 0.8f, 1.1f, 18f, 0.3f, 100, 0.6f, false));
    }

    /**
     * (7 déc.) Essai des sorts posés : « meteore » (tombe du ciel sur le point visé), « nuage » (nuage d'orage posé au-dessus,
     * puis un éclair qui en tombe), « pic » (rocher qui sort de terre) ; cercle couché au sol (« +sol »).
     */
    private boolean essaiPose(Player p, String nom) {
        Location oeil = p.getEyeLocation();
        org.bukkit.util.Vector dir = oeil.getDirection().normalize();
        org.bukkit.util.RayTraceResult r = p.getWorld().rayTraceBlocks(oeil, dir, 14, org.bukkit.FluidCollisionMode.NEVER, true);
        Location sol = r != null ? r.getHitPosition().toLocation(p.getWorld())
            : p.getLocation().add(new org.bukkit.util.Vector(dir.getX(), 0, dir.getZ()).normalize().multiply(6));
        org.bukkit.util.Vector bas = new org.bukkit.util.Vector(0.3, -1, 0.2).normalize(), haut = new org.bukkit.util.Vector(0, 1, 0);
        switch (nom) {
            case "meteore" -> {
                Protocole.Sort s = new Protocole.Sort("meteore+sol", 0xFF7A1E, 0.9f, 0.8f, 12f, 0.3f, 0, 0f, true);
                int id = lancerSort(p, s, sol.clone().subtract(bas.clone().multiply(12)), bas);
                Bukkit.getScheduler().runTaskLater(plugin, () -> finSort(id, sol, Protocole.FIN_BLOC, null), 15L);
                return id != 0;
            }
            case "nuage" -> {
                Location ciel = sol.clone().add(0, 5, 0);
                int id = lancerSort(p, new Protocole.Sort("nuage+sans", 0x8FB8FF, 0.9f, 0f, 0f, 0.3f, 0, 0f, true), ciel, haut.clone().multiply(-1));
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    int f = lancerSort(p, new Protocole.Sort("foudre+sol", 0x8FB8FF, 0.8f, 2.5f, 5f, 0.2f, 0, 0f, true), ciel, haut.clone().multiply(-1));
                    Bukkit.getScheduler().runTaskLater(plugin, () -> finSort(f, sol, Protocole.FIN_BLOC, null), 2L);
                }, 12L);
                Bukkit.getScheduler().runTaskLater(plugin, () -> finSort(id, ciel, Protocole.FIN_PORTEE, null), 40L);
                return id != 0;
            }
            case "pic" -> {
                int id = lancerSort(p, new Protocole.Sort("roche+sol", 0x8A8178, 0.9f, 0.25f, 1.4f, 0.3f, 0, 0f, true), sol, haut);
                Bukkit.getScheduler().runTaskLater(plugin, () -> finSort(id, sol.clone().add(0, 1.4, 0), Protocole.FIN_PORTEE, null), 7L);
                return id != 0;
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Essai sans plugin de combat (/vorace mod sort) : un sort part du regard du joueur, avance comme ceux des combos (ligne
     * droite, vitesse fixe, lancer de rayon sur chaque tic) et s'arrête sur le premier bloc ou la première créature. Aucun dégât.
     */
    public boolean essaiSort(Player p, String style) {
        String nom = style == null ? "" : style.toLowerCase(java.util.Locale.ROOT);
        if (dessineSorts() && (nom.equals("meteore") || nom.equals("nuage") || nom.equals("pic"))) return essaiPose(p, nom);
        Protocole.Sort s = STYLES.get(style == null ? "" : style.toLowerCase(java.util.Locale.ROOT));
        if (s == null || !dessineSorts()) return false;
        Location oeil = p.getEyeLocation();
        org.bukkit.util.Vector dir = oeil.getDirection().normalize();
        Location depart = oeil.clone().add(dir.clone().multiply(s.depart()));
        int id = lancerSort(p, s, depart, dir);
        if (id == 0) return false;
        Location pos = depart.clone();
        double[] reste = {s.portee() - s.depart()};
        Bukkit.getScheduler().runTaskTimer(plugin, tache -> {
            double pas = Math.min(s.vitesse(), reste[0]);
            org.bukkit.World w = pos.getWorld();
            org.bukkit.util.RayTraceResult ent = w.rayTraceEntities(pos, dir, pas, s.rayon(),
                e -> e instanceof org.bukkit.entity.LivingEntity && !e.equals(p) && !(e instanceof org.bukkit.entity.ArmorStand));
            org.bukkit.util.RayTraceResult bloc = w.rayTraceBlocks(pos, dir, pas, org.bukkit.FluidCollisionMode.NEVER, true);
            double dEnt = ent == null ? Double.MAX_VALUE : ent.getHitPosition().distance(pos.toVector());
            double dBloc = bloc == null ? Double.MAX_VALUE : bloc.getHitPosition().distance(pos.toVector());
            if (ent != null && dEnt <= dBloc) {
                finSort(id, ent.getHitPosition().toLocation(w), Protocole.FIN_CIBLE, ent.getHitEntity());
                tache.cancel();
                return;
            }
            if (bloc != null) {
                finSort(id, bloc.getHitPosition().toLocation(w), Protocole.FIN_BLOC, null);
                tache.cancel();
                return;
            }
            pos.add(dir.clone().multiply(pas));
            reste[0] -= pas;
            if (reste[0] <= 1e-3 || !p.isOnline()) {
                finSort(id, pos, Protocole.FIN_PORTEE, null);
                tache.cancel();
            }
        }, 1L, 1L);
        return true;
    }

    /**
     * Les autres modèles (mobs, effets des coups, modèles posés) sont-ils dessinés par le mod (mod.dessin-modeles) ? Comme
     * pour les pantins, leurs morceaux ne sont alors envoyés à aucun jeu comme entités.
     */
    public boolean dessineModeles() {
        return actif && dessinModeles;
    }

    /** Règle mod.dessin-modeles, l'écrit dans config.yml et refait les modèles en place. */
    public void dessineModeles(boolean oui) {
        plugin.getConfig().set("mod.dessin-modeles", oui);
        ecrireDansConfig("dessin-modeles", String.valueOf(oui));
        lireReglages();
        if (plugin.modeles() != null) plugin.modeles().refaireModeles();
    }
    /** Objets des morceaux : leur numéro (par objet, puis par contenu : deux copies du même objet ont le même numéro). */
    private final IdentityHashMap<org.bukkit.inventory.ItemStack, Integer> idsObjets = new IdentityHashMap<>();
    private final Map<String, Integer> idsContenuObjets = new HashMap<>();
    private final Map<Integer, byte[]> objetsEcrits = new HashMap<>();

    /**
     * Les pantins des joueurs sont-ils dessinés par le mod (mod.dessin-pantins) ? Leurs morceaux ne sont alors envoyés à
     * aucun jeu comme entités : un joueur sans le mod ne voit plus les pantins (à réserver au mod obligatoire).
     */
    public boolean dessinePantins() {
        return actif && dessin >= 1;
    }

    /** Le corps des joueurs est-il dessiné par le mod avec leur vrai skin (mod.dessin-pantins: corps) ? */
    public boolean dessineCorps() {
        return actif && dessin == 2;
    }

    /** « corps », « morceaux » ou « entites ». */
    public String dessin() {
        return !actif || dessin == 0 ? "entites" : dessin == 1 ? "morceaux" : "corps";
    }

    private static int lireDessin(String v) {
        if (v == null) return 0;
        return switch (v.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "corps", "true", "mod", "oui" -> 2;
            case "morceaux" -> 1;
            default -> 0;
        };
    }

    /** Règle mod.dessin-pantins (corps, morceaux ou entites), l'écrit dans config.yml et refait les pantins en place. */
    public void dessin(String mode) {
        String v = lireDessin(mode) == 2 ? "corps" : lireDessin(mode) == 1 ? "morceaux" : "entites";
        plugin.getConfig().set("mod.dessin-pantins", v);
        ecrireDansConfig("dessin-pantins", v);
        lireReglages();
        if (plugin.modeles() != null) plugin.modeles().refairePantins();
    }

    /** Le corps d'un pantin change de teinte (coup reçu) : les joueurs qui le voient l'apprennent. */
    void corps(Modeles.Instance i) {
        if (!ecoute()) return;
        byte[] m = Protocole.corps(i.idMod, i.teinteMod);
        for (Etat e : joueurs.values()) if (e.instances.containsKey(i.idMod)) envoyer(e, m);
    }

    /** Numéro de cet objet pour le mod (0 : rien à dessiner). */
    private int idObjet(org.bukkit.inventory.ItemStack o) {
        if (o == null || o.getType().isAir()) return 0;
        Integer id = idsObjets.get(o);
        if (id != null) return id;
        if (idsObjets.size() > 4000) idsObjets.clear();   // les numéros restent : seul le raccourci par objet est vidé
        byte[] ecrit;
        try {
            ecrit = o.serializeAsBytes();
        } catch (RuntimeException e) {
            return 0;
        }
        String cle = ecrit.length + "|" + Arrays.hashCode(ecrit) + "|" + crc(ecrit);
        id = idsContenuObjets.get(cle);
        if (id == null) {
            id = suivant.getAndIncrement();
            idsContenuObjets.put(cle, id);
            objetsEcrits.put(id, Protocole.objet(id, ecrit));
        }
        idsObjets.put(o, id);
        return id;
    }

    private static long crc(byte[] b) {
        java.util.zip.CRC32C c = new java.util.zip.CRC32C();
        c.update(b, 0, b.length);
        return c.getValue();
    }

    /** Envoie à ce joueur les morceaux (tous, ou seulement ceux-là) d'un pantin dessiné par le mod, et les objets qu'il n'a pas. */
    private void envoyerParties(Etat e, Modeles.Instance i, java.util.Collection<Integer> seulement) {
        List<Protocole.Morceau> l = new ArrayList<>();
        for (Object[] m : i.morceauxMod(seulement)) {
            int id = idObjet((org.bukkit.inventory.ItemStack) m[1]);
            if (id != 0 && e.objets.add(id)) envoyer(e, objetsEcrits.get(id));
            l.add(new Protocole.Morceau((Integer) m[0], id, (Integer) m[2], (Boolean) m[3]));
        }
        if (!l.isEmpty()) envoyer(e, Protocole.parties(i.idMod, l));
    }

    private boolean obligatoire;
    private long delaiRefus = 200;
    /** Version du protocole dite par le jeu de chaque joueur dans son bonjour (pour dire « mets ton mod à jour »). */
    private final Map<UUID, Integer> versionsDites = new HashMap<>();
    /** Permission qui dispense un joueur du mod quand il est obligatoire (personne ne l'a par défaut). */
    public static final String DISPENSE = "vorace.mod.dispense";

    /** Le mod est-il obligatoire (mod.obligatoire, et mod.actif) ? */
    public boolean obligatoire() {
        return actif && obligatoire;
    }

    /**
     * Rend le mod obligatoire ou facultatif, et l'écrit dans config.yml : seule la ligne « obligatoire » de la section
     * « mod » est touchée (ajoutée si elle manque), le reste du fichier et ses commentaires restent tels quels.
     */
    public void obligatoire(boolean oui) {
        plugin.getConfig().set("mod.obligatoire", oui);
        ecrireDansConfig("obligatoire", String.valueOf(oui));
        lireReglages();
    }

    private void ecrireDansConfig(String cle, String oui) {
        java.io.File f = new java.io.File(plugin.getDataFolder(), "config.yml");
        try {
            String texte = f.isFile() ? java.nio.file.Files.readString(f.toPath(), java.nio.charset.StandardCharsets.UTF_8) : "";
            java.nio.file.Files.writeString(f.toPath(), ecrireReglage(texte, cle, oui), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("mod." + cle + " n'a pas pu être écrit dans config.yml (" + e + ") : il vaut jusqu'au prochain redémarrage.");
        }
    }

    /** Le texte de config.yml avec « mod.obligatoire » à cette valeur (sans serveur, pour les essais). */
    public static String ecrireObligatoire(String texte, boolean oui) {
        return ecrireReglage(texte, "obligatoire", String.valueOf(oui));
    }

    /** Le texte de config.yml avec « mod.<clé> » à cette valeur ; le reste du fichier ne change pas. */
    public static String ecrireReglage(String texte, String cle, String oui) {
        String fin = texte.contains("\r\n") ? "\r\n" : "\n";
        List<String> lignes = new ArrayList<>(Arrays.asList(texte.split("\\r?\\n", -1)));
        int section = -1;
        for (int k = 0; k < lignes.size(); k++) if (lignes.get(k).matches("mod:\\s*(#.*)?")) { section = k; break; }
        if (section < 0) {
            while (!lignes.isEmpty() && lignes.get(lignes.size() - 1).isBlank()) lignes.remove(lignes.size() - 1);
            if (!lignes.isEmpty()) lignes.add("");
            lignes.add("mod:");
            lignes.add("  " + cle + ": " + oui);
            lignes.add("");
            return String.join(fin, lignes);
        }
        int dernier = section;   // dernière ligne de la section (clé ou commentaire en retrait)
        for (int k = section + 1; k < lignes.size(); k++) {
            String l = lignes.get(k);
            if (!l.isBlank() && !l.startsWith(" ") && !l.startsWith("#")) break;   // section suivante
            if (l.startsWith("  " + cle + ":")) {
                lignes.set(k, "  " + cle + ": " + oui);
                return String.join(fin, lignes);
            }
            if (l.startsWith("  ")) dernier = k;
        }
        lignes.add(dernier + 1, "  " + cle + ": " + oui);
        return String.join(fin, lignes);
    }

    @EventHandler
    public void arrivee(org.bukkit.event.player.PlayerJoinEvent e) {
        versionsDites.remove(e.getPlayer().getUniqueId());
        surveiller(e.getPlayer());
    }

    /**
     * Mod obligatoire : le jeu du joueur a mod.delai-refus-secondes pour dire bonjour avec le bon protocole ; sinon il est
     * renvoyé avec un message qui dit quoi faire (installer le mod, ou le mettre à jour).
     */
    private void surveiller(Player joueur) {
        if (!obligatoire()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!obligatoire() || !joueur.isOnline() || joueurs.containsKey(joueur.getUniqueId()) || joueur.hasPermission(DISPENSE)) return;
            Integer dite = versionsDites.get(joueur.getUniqueId());
            boolean ancien = dite != null && dite != Protocole.VERSION;
            String message = ancien
                ? plugin.getConfig().getString("mod.message-ancien", "<red>Ton mod Vorace Client n'est pas à la bonne version pour ce serveur.</red><newline><gray>Relance l'installateur du serveur, puis reconnecte-toi.")
                : plugin.getConfig().getString("mod.message-sans", "<red>Ce serveur se joue avec le mod Vorace Client.</red><newline><gray>Installe-le avec l'installateur du serveur, puis reconnecte-toi avec le profil qu'il a créé.");
            plugin.getLogger().info("Mod client obligatoire : " + joueur.getName() + " renvoyé (" + (ancien ? "protocole " + dite + ", ici " + Protocole.VERSION : "pas de mod") + ").");
            joueur.kick(fr.vorace.Messages.mini(message));
        }, delaiRefus);
    }

    public void arreter() {
        Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, Protocole.CANAL);
        Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, Protocole.CANAL);
        joueurs.clear();
    }

    /** Vrai si au moins un joueur en ligne a le mod (sinon rien n'est calculé pour lui). */
    public boolean ecoute() {
        return actif && !joueurs.isEmpty();
    }

    /** Ce joueur a-t-il le mod (même version du protocole) ? */
    public boolean aLeMod(Player p) {
        return p != null && joueurs.containsKey(p.getUniqueId());
    }

    /** Ce joueur a le mod et la prédiction des coups est permise : son pantin reste prêt entre deux animations. */
    public boolean predit(Player p) {
        return actif && prediction && aLeMod(p);
    }

    /** Pour /vorace mod : « nom (version du mod, messages, octets) » de chaque joueur qui a le mod. */
    public List<String> resume() {
        List<String> l = new ArrayList<>();
        for (Etat e : joueurs.values()) {
            l.add(e.joueur.getName() + " (mod " + e.version + ", " + e.instances.size() + " modèle(s), " + e.animations.size() + " animation(s), "
                + e.messages + " message(s), " + e.octets / 1024 + " Ko)");
        }
        return l;
    }

    /** Les modèles ont été relus : tout est à renvoyer (les identifiants ne sont jamais réutilisés). */
    public void modelesRelus() {
        clesModeles.clear();
        idsAnimations.clear();
        idsContenu.clear();
        animationsEcrites.clear();
        squelettesEcrits.clear();
        peauxEcrites.clear();
        detailsEcrits.clear();
        tempsPrecedents.clear();
        for (Etat e : joueurs.values()) {
            e.details.clear();
            e.squelettes.clear();
            e.animations.clear();
            e.instances.clear();
        }
    }

    // ------------------------------------------------------------------ poignée de main

    @Override
    public void onPluginMessageReceived(String canal, Player joueur, byte[] message) {
        if (!actif || !Protocole.CANAL.equals(canal) || Protocole.type(message) != Protocole.BONJOUR) return;
        try {
            Object[] b = Protocole.lireBonjour(message);
            int version = (Integer) b[0];
            String mod = (String) b[1];
            if (mod.length() > 32) mod = mod.substring(0, 32);
            versionsDites.put(joueur.getUniqueId(), version);
            joueurs.remove(joueur.getUniqueId());
            saluer(joueur, version, mod, 40);
        } catch (Exception ex) {
            plugin.getLogger().warning("Mod client : bonjour illisible de " + joueur.getName() + " (" + ex + ")");
        }
    }

    /**
     * Répond au bonjour du mod et commence à le servir, dès que son jeu écoute le canal. Le bonjour peut arriver avant
     * l'inscription du jeu au canal : tout message envoyé avant elle serait perdu sans bruit (Bukkit ne l'envoie pas), et le
     * mod n'aurait jamais le squelette ou les animations des premiers modèles. On attend donc l'inscription (10 s au plus).
     */
    private void saluer(Player joueur, int version, String mod, int essais) {
        if (!actif || !joueur.isOnline()) return;
        if (!joueur.getListeningPluginChannels().contains(Protocole.CANAL)) {
            if (essais > 0) Bukkit.getScheduler().runTaskLater(plugin, () -> saluer(joueur, version, mod, essais - 1), 5L);
            else plugin.getLogger().info("Mod client de " + joueur.getName() + " : son jeu n'écoute pas le canal " + Protocole.CANAL + ", il jouera sans le mod.");
            return;
        }
        // on répond toujours : un mod d'une autre version sait ainsi pourquoi il n'est pas servi
        joueur.sendPluginMessage(plugin, Protocole.CANAL, Protocole.bonjour(plugin.getPluginMeta().getVersion()));
        if (version != Protocole.VERSION) {
            plugin.getLogger().info("Mod client de " + joueur.getName() + " : protocole " + version + " (ici " + Protocole.VERSION
                + "), il jouera sans le mod.");
            return;
        }
        joueurs.put(joueur.getUniqueId(), new Etat(joueur, mod));
        plugin.getLogger().info("Mod client : " + joueur.getName() + " (mod " + mod + ").");
    }

    @EventHandler
    public void depart(PlayerQuitEvent e) {
        versionsDites.remove(e.getPlayer().getUniqueId());
        joueurs.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ images

    /** Appelé par un modèle après chaque image : envoie son état aux joueurs qui ont le mod et qui le voient. */
    void image(Modeles.Instance i) {
        if (!ecoute() || i.couchesMod == null) return;
        if (!tous && !i.pantin) return;
        Location l = i.position();
        Protocole.Image image = null;
        List<Animation> anims = null;
        // pantin dessiné par le mod : au moins aussi loin que le jeu montre les joueurs (sinon on ne verrait plus personne)
        double loin2 = i.dessinMod && i.pantin ? Math.max(portee2, 128.0 * 128.0) : portee2;
        // modèle dessiné par le mod et non porté par un joueur : sa place, redonnée à tous quand elle change
        byte[] place = i.dessinMod && i.siegeMod == 0f ? Protocole.place(i.idMod, l.getX(), l.getY(), l.getZ()) : null;
        boolean bouge = place != null && (i.placeMod == null || i.placeMod[0] != l.getX() || i.placeMod[1] != l.getY() || i.placeMod[2] != l.getZ());
        if (place != null) i.placeMod = new double[]{l.getX(), l.getY(), l.getZ()};
        else i.placeMod = null;
        for (Etat e : joueurs.values()) {
            Player p = e.joueur;
            if (!p.isOnline() || !p.getWorld().equals(l.getWorld()) || p.getLocation().distanceSquared(l) > loin2 || !i.serviMod(p.getUniqueId())) {
                // il ne doit plus le voir (caché pour lui, trop loin) : son mod arrête de le dessiner tout de suite
                if (e.servis.remove(i.idMod) && p.isOnline()) envoyer(e, Protocole.veille(i.idMod, i.siegeMod));
                continue;
            }
            e.servis.add(i.idMod);
            if (image == null) {
                anims = new ArrayList<>(i.couchesMod.size());
                image = construire(i, anims);
            }
            int[] avant = e.instances.get(i.idMod);
            boolean decouvre = avant == null || avant[0] != i.versionMod;
            connaitre(e, i);
            if (place != null && (bouge || decouvre)) envoyer(e, place);
            for (Animation a : anims) {
                if (a == null) continue;
                int id = idAnimation(a);
                if (e.animations.add(id)) envoyer(e, animationsEcrites.computeIfAbsent(id, k -> Protocole.animation(id, a)));
            }
            e.lot.add(image);
        }
        i.liaisonsChangees.clear();
        i.objetsChangesMod.clear();
    }

    /** L'image d'un modèle : ses couches (avec la vitesse mesurée de chaque animation) et ses angles. */
    private Protocole.Image construire(Modeles.Instance i, List<Animation> anims) {
        Map<Long, double[]> avant = tempsPrecedents.computeIfAbsent(i.idMod, k -> new HashMap<>());
        Map<Long, double[]> maintenant = new HashMap<>();
        List<Protocole.CoucheImage> couches = new ArrayList<>(i.couchesMod.size());
        long tic = plugin.modeles().ticCourant();
        for (Animateur.Couche c : i.couchesMod) {
            Animation a = c.anim();
            anims.add(a);
            int id = idAnimation(a);
            long cle = ((long) id << 1) | (c.partielle() ? 1 : 0);
            // deux couches de la même animation et du même rôle dans une image (rare) : la seconde garde sa propre mesure
            while (maintenant.containsKey(cle)) cle += 1L << 40;
            double[] prec = avant.get(cle);
            float vitesse = 1f;
            if (prec != null && tic > prec[1]) {
                double v = (c.temps() - prec[0]) / ((tic - prec[1]) / 20.0);
                // une boucle qui repart au début donne un écart négatif : on garde la vitesse d'avant
                vitesse = v < -0.01 || v > 4 ? (float) prec[2] : (float) Math.max(0, v);
            }
            maintenant.put(cle, new double[]{c.temps(), tic, vitesse});
            couches.add(new Protocole.CoucheImage(id, (float) c.temps(), c.poids(), vitesse, c.partielle()));
        }
        tempsPrecedents.put(i.idMod, maintenant);
        return new Protocole.Image(i.idMod, i.yaw, i.teteYawMod, i.tetePitchMod, i.leveMod, i.inclinaisonMod, i.regardMod, i.siegeMod, couches);
    }

    /** Envoie au joueur ce qu'il ne sait pas encore du modèle : squelette, entités d'affichage, liaisons. */
    private void connaitre(Etat e, Modeles.Instance i) {
        int[] connu = e.instances.get(i.idMod);
        if (connu != null && connu[0] == i.versionMod && connu[1] == i.revisionMod && (!i.dessinMod || connu[2] == i.revisionObjetsMod)) return;
        boolean entier = connu == null || connu[0] != i.versionMod;
        if (entier) {
            Integer cle = clesModeles.get(i.modele);
            if (cle == null) clesModeles.put(i.modele, cle = suivant.getAndIncrement());
            final int c = cle;
            if (e.squelettes.add(c)) envoyer(e, squelettesEcrits.computeIfAbsent(c, k -> Protocole.squelette(c, i.modele)));
            // (1.29.0) un mob dessiné par le mod : ses yeux, ses jambes, ses petits os (une fois par squelette)
            boolean mobMod = i.dessinMod && !(i.pantin && i.base instanceof Player) && auMoins(e.version, MOD_MOBS);
            if (mobMod && !e.details.contains(c)) {
                byte[] d = detailsEcrits.computeIfAbsent(c, k -> {
                    fr.vorace.mod.Details.Info info = fr.vorace.mod.Details.calculer(i.modele, ModClient::teinte);
                    return info.vide() ? new byte[0] : Protocole.details(c, info);
                });
                e.details.add(c);
                if (d.length > 0) envoyer(e, d);
            }
            envoyer(e, Protocole.pantin(new Protocole.Pantin(i.idMod, c, i.base == null ? -1 : i.base.getEntityId(), i.tailleMod(), i.reculMod(),
                i.pantin && i.base instanceof Player, i.entitesMod())));
            if (i.corpsMod) {
                // le corps du joueur, dessiné par le mod avec son vrai skin : les boîtes de ce squelette (une fois), puis l'état
                if (e.peaux.add(c)) envoyer(e, peauxEcrites.computeIfAbsent(c, k -> Protocole.peau(c,
                    new fr.vorace.mod.Corps.Peau(fr.vorace.mod.Corps.boites(i.modele, false), fr.vorace.mod.Corps.boites(i.modele, true)))));
                envoyer(e, Protocole.corps(i.idMod, i.teinteMod));
            }
            if (i.etatMod != 0 && auMoins(e.version, MOD_MOBS)) envoyer(e, Protocole.etat(i.idMod, i.etatMod));
        }
        // toutes les liaisons si le joueur découvre ces entités ou s'il a manqué des changements ; sinon seulement les nouvelles
        boolean suivi = !entier && connu[1] + i.liaisonsChangees.size() == i.revisionMod;
        List<Protocole.Liaison> l = suivi ? i.liaisonsChangees : new ArrayList<>(i.liaisonsMod.values());
        if (!l.isEmpty()) envoyer(e, Protocole.liaisons(i.idMod, l));
        if (i.dessinMod) {
            // tous les morceaux si le joueur les découvre ou a manqué des changements ; sinon seulement ceux qui ont changé
            boolean suiviObjets = !entier && connu[2] + i.objetsChangesMod.size() == i.revisionObjetsMod;
            if (!suiviObjets) envoyerParties(e, i, null);
            else if (!i.objetsChangesMod.isEmpty()) envoyerParties(e, i, new HashSet<>(i.objetsChangesMod));
        }
        e.instances.put(i.idMod, new int[]{i.versionMod, i.revisionMod, i.revisionObjetsMod});
    }

    private int idAnimation(Animation a) {
        if (a == null) return -1;
        if (a.nom() != null && a.nom().startsWith("vorace:")) {
            byte[] ecrit = Protocole.animation(0, a);
            String cle = a.nom() + "|" + ecrit.length + "|" + Arrays.hashCode(ecrit);
            return idsContenu.computeIfAbsent(cle, k -> {
                int id = suivant.getAndIncrement();
                animationsEcrites.put(id, Protocole.animation(id, a));
                return id;
            });
        }
        Integer id = idsAnimations.get(a);
        if (id == null) idsAnimations.put(a, id = suivant.getAndIncrement());
        return id;
    }

    /** Pantin en veille : son joueur reçoit ses entités et leurs places (les autres ne le voient pas : il est caché). */
    void veille(Modeles.Instance i) {
        if (ecoute()) {
            // ceux qui le voyaient jouer arrêtent de le piloter tout de suite
            byte[] m = Protocole.veille(i.idMod, i.siegeMod);
            Etat sien = i.proprietaire == null ? null : joueurs.get(i.proprietaire);
            if (sien != null && sien.joueur.isOnline()) connaitre(sien, i);
            for (Etat e : joueurs.values()) {
                if (e.instances.containsKey(i.idMod)) envoyer(e, m);
                e.servis.remove(i.idMod);
            }
        }
        i.liaisonsChangees.clear();
        i.objetsChangesMod.clear();
    }

    /**
     * Annonce au mod du joueur les coups que son pantin jouera s'il clique ({@link Protocole#PREVU}) : le mod les fait partir
     * dès le clic. Le pantin doit être prêt (en veille ou en train de jouer).
     *
     * @param coups     {nom de l'animation, début en ms, fin en ms (négatif : sans limite)} ; vide : plus rien de prévu
     * @param repeter   faux : une annonce identique à la précédente n'est pas renvoyée (annonces sans horaire)
     * @return faux si le joueur n'a pas le mod ou si aucune animation n'est connue du pantin
     */
    boolean annoncer(Player p, Modeles.Instance i, List<Object[]> coups, int memoireMs, int drapeaux, boolean repeter) {
        Etat e = joueurs.get(p.getUniqueId());
        if (e == null || !predit(p)) return false;
        List<Protocole.Coup> l = new ArrayList<>();
        if (i != null) {
            for (Object[] c : coups) {
                Animation a = i.trouver((String) c[0]);
                if (a == null) continue;
                int id = idAnimation(a);
                if (e.animations.add(id)) envoyer(e, animationsEcrites.computeIfAbsent(id, k -> Protocole.animation(id, a)));
                // (1.21.0) le sort que lance ce coup, pour qu'il parte aussi au clic
                Protocole.Sort sort = c.length > 3 && c[3] instanceof Map<?, ?> m && dessineSorts() ? sortDepuis(m) : null;
                l.add(new Protocole.Coup(id, (Integer) c[1], (Integer) c[2], sort));
            }
        }
        String cle = (i == null ? 0 : i.idMod) + "|" + l + "|" + memoireMs + "|" + drapeaux;
        // la même annonce n'est renvoyée qu'après 2 s (le mod l'a peut-être consommée par un clic que le serveur n'a pas suivi)
        if (!repeter && cle.equals(e.annonce) && ticImages - e.annonceTic < 40) return !l.isEmpty();
        e.annonce = cle;
        e.annonceTic = ticImages;
        if (i != null && !i.liaisonsMod.isEmpty()) connaitre(e, i);
        envoyer(e, Protocole.prevu(new Protocole.Prevu(i == null ? 0 : i.idMod, l, Math.max(0, Math.min(60000, memoireMs)), drapeaux)));
        return !l.isEmpty();
    }

    /** Une animation part sur le pantin d'un joueur : son mod l'apprend tout de suite ({@link Protocole#DEPART}). */
    void depart(Modeles.Instance i, Animation a) {
        if (!ecoute() || !prediction || i.idMod == 0) return;
        Etat e = joueurs.get(i.proprietaire);
        if (e == null || !e.joueur.isOnline() || !e.instances.containsKey(i.idMod)) return;
        envoyer(e, Protocole.depart(i.idMod, idAnimation(a)));
    }

    /** Arrêt sur l'impact d'un modèle : ses animations se figent chez le mod aussi. */
    void gel(Modeles.Instance i, int tics) {
        if (!ecoute() || tics <= 0) return;
        byte[] m = Protocole.gel(i.idMod, tics);
        for (Etat e : joueurs.values()) if (e.instances.containsKey(i.idMod)) envoyer(e, m);
    }

    // ------------------------------------------------------------------ mobs dessinés par le mod (1.29.0 / mod 0.11.0)

    /** Version du mod qui sait les yeux, les jambes, la mort et les zones annoncées des mobs. */
    static final int[] MOD_MOBS = {0, 11, 0};
    /** (1.30.0) Mod qui dessine les grands effets maison (message EFFET). */
    static final int[] MOD_EFFETS = {0, 12, 0};
    private final Map<Integer, byte[]> detailsEcrits = new HashMap<>();
    /** Zones annoncées : qui les a reçues (pour leur dire la fin), et à quel tic. */
    private final Map<Integer, Object[]> signaux = new HashMap<>();

    /** L'état d'un modèle a changé (le mob prend ou lâche une cible) : ceux qui le voient l'apprennent. */
    void etat(Modeles.Instance i) {
        if (!ecoute()) return;
        byte[] m = Protocole.etat(i.idMod, i.etatMod);
        for (Etat e : joueurs.values()) if (e.instances.containsKey(i.idMod) && auMoins(e.version, MOD_MOBS)) envoyer(e, m);
    }

    /** Le mob d'un modèle meurt ({@code animee} : il joue « mort ») : à sa fin, le mod le fait tomber puis s'effriter. */
    void mort(Modeles.Instance i, boolean animee) {
        if (!ecoute() || !i.dessinMod) return;
        byte[] m = Protocole.mort(i.idMod, animee);
        for (Etat e : joueurs.values()) if (e.instances.containsKey(i.idMod) && auMoins(e.version, MOD_MOBS)) envoyer(e, m);
    }

    /**
     * Une zone d'attaque de mob annoncée au sol ({@link Protocole#SIGNAL}) : les joueurs proches qui ont un mod assez récent
     * la dessinent. {@code id} 0 : nouvelle zone ; sinon la même zone, mise à jour (un cône qui suit encore sa cible).
     *
     * @return son numéro, positif si tous les joueurs à moins de 48 blocs la dessinent (le plugin n'a plus besoin de ses
     *         particules), négatif si certains ne la voient pas ; 0 si personne ne la dessine
     */
    public int signal(int id, Location centre, int forme, org.bukkit.util.Vector dir, double rayon, double largeur, int couleur,
                      int dureeTics, int ecouleTics) {
        if (!actif || !dessinModeles || centre == null || centre.getWorld() == null) return 0;
        boolean nouveau = id == 0 || !signaux.containsKey(Math.abs(id));
        int n = nouveau ? suivant.getAndIncrement() : Math.abs(id);
        double dx = dir == null ? 0 : dir.getX(), dz = dir == null ? 1 : dir.getZ();
        byte[] m = Protocole.signal(new Protocole.Signal(n, forme, centre.getX(), centre.getY(), centre.getZ(), (float) dx, (float) dz,
            (float) rayon, (float) largeur, couleur & 0xFFFFFF, Math.max(1, dureeTics) * 50, Math.max(0, ecouleTics) * 50));
        @SuppressWarnings("unchecked") Set<UUID> recus = nouveau ? new HashSet<>() : (Set<UUID>) signaux.get(n)[0];
        boolean tous = true;
        double loin = Math.max(64, rayon + 48);
        for (Player p : centre.getWorld().getPlayers()) {
            double d2 = p.getLocation().distanceSquared(centre);
            if (d2 > loin * loin) continue;
            Etat e = joueurs.get(p.getUniqueId());
            if (e == null || !auMoins(e.version, MOD_MOBS)) {
                if (d2 < 48 * 48) tous = false;
                continue;
            }
            envoyer(e, m);
            recus.add(p.getUniqueId());
        }
        if (recus.isEmpty()) return 0;
        signaux.put(n, new Object[]{recus, ticImages});
        return tous ? n : -n;
    }

    /**
     * (1.30.0) Un grand effet maison (ultime) : envoyé aux joueurs à moins de 64 blocs (plus le rayon) dont le mod le dessine.
     *
     * @return vrai si tous les joueurs à moins de 48 blocs le voient dessiné (le plugin n'a plus besoin de ses particules)
     */
    public boolean effet(String nom, Location lieu, org.bukkit.util.Vector dir, double rayon, double duree, int couleur, org.bukkit.entity.Entity suivie) {
        if (!actif || nom == null || lieu == null || lieu.getWorld() == null) return false;
        double dx = dir == null ? 0 : dir.getX(), dz = dir == null ? 1 : dir.getZ();
        byte[] m = Protocole.effet(new Protocole.Effet(nom, suivie == null ? -1 : suivie.getEntityId(), lieu.getX(), lieu.getY(), lieu.getZ(),
            (float) dx, (float) dz, (float) rayon, (float) duree, couleur));
        boolean tous = true, un = false;
        double loin = Math.max(64, rayon + 48);
        for (Player p : lieu.getWorld().getPlayers()) {
            double d2 = p.getLocation().distanceSquared(lieu);
            if (d2 > loin * loin) continue;
            Etat e = joueurs.get(p.getUniqueId());
            if (e == null || !auMoins(e.version, MOD_EFFETS)) {
                if (d2 < 48 * 48) tous = false;
                continue;
            }
            envoyer(e, m);
            un = true;
        }
        return un && tous;
    }

    /** Fin d'une zone annoncée : le coup tombe ({@code frappe}), ou l'attaque est annulée. */
    public void finSignal(int id, boolean frappe) {
        Object[] v = id == 0 ? null : signaux.remove(Math.abs(id));
        if (v == null) return;
        byte[] m = Protocole.finSignal(Math.abs(id), frappe);
        @SuppressWarnings("unchecked") Set<UUID> recus = (Set<UUID>) v[0];
        for (UUID u : recus) {
            Etat e = joueurs.get(u);
            if (e != null) envoyer(e, m);
        }
    }

    /** Couleur d'un cube pour le mod (ses yeux) : la face la plus vive, moyenne de ses pixels opaques ; -1 si illisible. */
    static int teinte(ModeleBB m, ModeleBB.Cube c) {
        int meilleure = -1, clarte = -1;
        for (ModeleBB.Face f : c.faces().values()) {
            if (f.texture() < 0 || f.texture() >= m.textures().size()) continue;
            ModeleBB.Texture t = m.textures().get(f.texture());
            java.awt.image.BufferedImage im = image(t);
            if (im == null) continue;
            double kx = im.getWidth() / (double) Math.max(1, t.largeurUV()), ky = im.getHeight() / (double) Math.max(1, t.hauteurUV());
            int x0 = (int) Math.floor(Math.min(f.uv()[0], f.uv()[2]) * kx), x1 = (int) Math.ceil(Math.max(f.uv()[0], f.uv()[2]) * kx);
            int y0 = (int) Math.floor(Math.min(f.uv()[1], f.uv()[3]) * ky), y1 = (int) Math.ceil(Math.max(f.uv()[1], f.uv()[3]) * ky);
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = Math.max(0, y0); y < Math.max(y1, y0 + 1) && y < im.getHeight(); y++) {
                for (int x = Math.max(0, x0); x < Math.max(x1, x0 + 1) && x < im.getWidth(); x++) {
                    int p = im.getRGB(x, y);
                    if ((p >>> 24) < 128) continue;
                    r += p >> 16 & 255;
                    g += p >> 8 & 255;
                    b += p & 255;
                    n++;
                }
            }
            if (n == 0) continue;
            int coul = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            int cl = (int) (r / n) * 3 + (int) (g / n) * 6 + (int) (b / n);
            if (cl > clarte) { clarte = cl; meilleure = coul; }
        }
        return meilleure;
    }

    private static final Map<byte[], java.awt.image.BufferedImage> IMAGES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static java.awt.image.BufferedImage image(ModeleBB.Texture t) {
        if (t.png() == null || t.png().length == 0) return null;
        return IMAGES.computeIfAbsent(t.png(), k -> {
            try {
                return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(k));
            } catch (java.io.IOException | RuntimeException e) {
                return null;
            }
        });
    }

    /** Le modèle n'existe plus. */
    void fin(Modeles.Instance i) {
        tempsPrecedents.remove(i.idMod);
        if (joueurs.isEmpty()) return;
        byte[] m = Protocole.fin(i.idMod);
        for (Etat e : joueurs.values()) {
            if (e.instances.remove(i.idMod) != null) envoyer(e, m);
            e.servis.remove(i.idMod);
            e.lot.removeIf(im -> im.instance() == i.idMod);
        }
    }

    /** Fin du tic des modèles : les images de ce tic partent en un seul message par joueur. */
    void finDeTic() {
        ticImages++;
        // sorts dont le plugin de combat n'a jamais dit la fin (arrêté entre deux) : oubliés au bout de 20 s
        if (!sortsEnVol.isEmpty() && ticImages % 100 == 0) sortsEnVol.values().removeIf(v -> ticImages - (Long) v[1] > 400);
        if (!signaux.isEmpty() && ticImages % 100 == 0) signaux.values().removeIf(v -> ticImages - (Long) v[1] > 600);
        for (Etat e : joueurs.values()) {
            if (e.lot.isEmpty()) continue;
            // au plus 200 modèles par message (bien en dessous de la limite d'un message de plugin)
            for (int k = 0; k < e.lot.size(); k += 200) envoyer(e, Protocole.images(e.lot.subList(k, Math.min(e.lot.size(), k + 200))));
            e.lot.clear();
        }
        // modèles disparus sans passer par fin() : leurs mesures ne s'accumulent pas
        if (ticImages % 1200 == 0 && tempsPrecedents.size() > 4096) tempsPrecedents.clear();
    }

    private void envoyer(Etat e, byte[] message) {
        if (!e.joueur.isOnline()) return;
        e.joueur.sendPluginMessage(plugin, Protocole.CANAL, message);
        e.messages++;
        e.octets += message.length;
    }
}

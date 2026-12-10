package fr.vorace.modeles;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.vorace.Vorace;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pantin des joueurs : pendant une animation (compétence, emote), le joueur est caché et remplacé par un modèle animé
 * dont chaque morceau porte son vrai skin, sans mod.
 *
 * <p>Chaque morceau du pantin (tête, moitiés du tronc, des bras et des jambes) est un modèle du pack fait d'un carré
 * par pixel, coloré avec le skin du joueur par le composant custom_model_data ({@link PeauUV}, même technique que
 * BetterModel). Tant que ses morceaux ne sont pas prêts, le pantin garde le dessin du modèle « joueur ».
 */
public final class Pantins implements Listener {

    /** Modèle du squelette du joueur (plugins/Vorace/modeles-animes/joueur.bbmodel). */
    public static final String SQUELETTE = "joueur";

    private final Vorace plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL).build();
    /** Lecture des skins en arrière-plan, une à la fois. */
    private final ExecutorService file = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Vorace-Peaux");
        t.setDaemon(true);
        return t;
    });
    /** Têtes prêtes par joueur : nom du morceau -> tête de joueur qui porte ce morceau. */
    private final Map<UUID, Map<String, ItemStack>> peaux = new ConcurrentHashMap<>();
    /** État de la préparation par joueur (pour /vorace pantin etat). */
    private final Map<UUID, String> etats = new ConcurrentHashMap<>();

    public Pantins(Vorace plugin) {
        PRISE_PAR_ID = id -> {
            fr.vorace.objets.Objets o = plugin.objets();
            fr.vorace.objets.DefinitionObjet d = o == null ? null : o.definition(id);
            return d == null ? null : d.prise();
        };
        this.plugin = plugin;
    }

    public boolean actif() {
        return plugin.getConfig().getBoolean("pantin.actif", true);
    }

    public void charger() {
        // rien à charger : les skins lus sont gardés dans peaux/<empreinte>.png
    }

    public void arreter() {
        file.shutdownNow();
        if (tachePermanente != null) tachePermanente.cancel();
        for (Player p : Bukkit.getOnlinePlayers()) {
            permanents.remove(p.getUniqueId());
            montrerTout(p);
        }
        if (fantomes != null) fantomes.arreter();
    }

    // ------------------------------------------------------------------ préparation

    public String etat(Player p) {
        Map<String, ItemStack> m = peaux.get(p.getUniqueId());
        String e = etats.getOrDefault(p.getUniqueId(), "pas préparé");
        return e + " (" + (m == null ? 0 : m.size()) + "/" + (Peau.MORCEAUX.size() + 1) + " morceaux prêts)";
    }

    /**
     * Prépare les morceaux du skin du joueur (en arrière-plan) : le skin est lu sur les serveurs de Mojang (gardé ensuite
     * dans plugins/Vorace/peaux/ sous son empreinte, sans nouveau téléchargement), puis chaque morceau devient un objet
     * coloré pixel par pixel ({@link PeauUV}). Aucun service extérieur.
     */
    public void preparer(Player p) {
        UUID id = p.getUniqueId();
        Map<String, ItemStack> m = new ConcurrentHashMap<>();
        peaux.put(id, m);
        String[] texture = texture(p.getPlayerProfile());
        if (texture == null) {
            etats.put(id, "skin introuvable (joueur sans skin ou serveur hors ligne) : habits par défaut");
            return;
        }
        ModeleBB squelette = plugin.modeles() == null ? null : plugin.modeles().modele(SQUELETTE);
        if (squelette == null) {
            etats.put(id, "squelette « joueur » absent : habits par défaut");
            return;
        }
        etats.put(id, "en cours");
        file.submit(() -> {
            try {
                String nom = texture[0].substring(texture[0].lastIndexOf('/') + 1).replaceAll("[^0-9a-zA-Z]", "");
                File local = new File(new File(plugin.getDataFolder(), "peaux"), nom + ".png");
                byte[] octets;
                if (local.isFile()) {
                    octets = java.nio.file.Files.readAllBytes(local.toPath());
                } else {
                    HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(texture[0])).timeout(Duration.ofSeconds(20)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                    if (r.statusCode() != 200) throw new IllegalStateException("skin : HTTP " + r.statusCode());
                    octets = r.body();
                    if (octets.length > 256 * 1024) throw new IllegalStateException("skin trop lourd (" + octets.length + " octets)");
                    local.getParentFile().mkdirs();
                    java.nio.file.Files.write(local.toPath(), octets);
                }
                BufferedImage skin = ImageIO.read(new ByteArrayInputStream(octets));
                if (skin == null) throw new IllegalStateException("skin illisible");
                boolean fin = "slim".equals(texture[1]);
                Map<String, PeauUV.Donnees> donnees = PeauUV.donnees(squelette, skin, fin);
                int[] bras = PeauUV.couleursBrasTenu(skin, fin);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    for (Map.Entry<String, PeauUV.Donnees> e : donnees.entrySet()) m.put(e.getKey(), objetPeau(PeauUV.morceauObjet(e.getKey(), fin), e.getValue()));
                    etats.put(id, "prêt");
                    // pantin permanent déjà en place avec les habits par défaut : il prend le skin
                    if (p.isOnline() && permanent(p)) porter(p);
                    // bras du joueur à la première personne avec une arme de poing (vorace-item)
                    if (caches != null && p.isOnline()) caches.bras(p, bras, fin);
                });
            } catch (Exception ex) {
                etats.put(id, "erreur : " + ex.getMessage() + " (habits par défaut)");
                plugin.getLogger().warning("Pantins : skin de " + p.getName() + " : " + ex.getMessage());
            }
        });
    }

    /** Objet d'un morceau : modèle du pack (pantin_peau/...) et couleurs de ses pixels dans custom_model_data. */
    private static ItemStack objetPeau(String morceau, PeauUV.Donnees d) {
        ItemStack o = new ItemStack(Material.PAPER);
        org.bukkit.inventory.meta.ItemMeta meta = o.getItemMeta();
        meta.setItemModel(new org.bukkit.NamespacedKey(fr.vorace.objets.GenerateurPack.NS, PeauUV.id(morceau)));
        org.bukkit.inventory.meta.components.CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        java.util.List<org.bukkit.Color> couleurs = new java.util.ArrayList<>(d.couleurs().length);
        for (int c : d.couleurs()) couleurs.add(org.bukkit.Color.fromRGB(MarqueSoi.eviter(c)));   // jamais la marque des bras de sa copie
        java.util.List<Boolean> drapeaux = new java.util.ArrayList<>(d.drapeaux().length);
        for (boolean b : d.drapeaux()) drapeaux.add(b);
        cmd.setColors(couleurs);
        cmd.setFlags(drapeaux);
        meta.setCustomModelDataComponent(cmd);
        o.setItemMeta(meta);
        return o;
    }

    /** URL du skin et modèle (« slim » ou « classic ») depuis la propriété « textures » du profil, ou null. */
    static String[] texture(PlayerProfile profil) {
        for (ProfileProperty pp : profil.getProperties()) {
            if (!pp.getName().equals("textures")) continue;
            try {
                JsonObject j = JsonParser.parseString(new String(Base64.getDecoder().decode(pp.getValue()), StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject skin = j.getAsJsonObject("textures").getAsJsonObject("SKIN");
                String modele = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model")
                    ? skin.getAsJsonObject("metadata").get("model").getAsString() : "classic";
                String url = skin.get("url").getAsString();
                // seulement les serveurs de skins de Mojang : un profil trafiqué ne fait pas télécharger n'importe quoi
                // au serveur (adresse interne, gros fichier)
                java.net.URI u = java.net.URI.create(url);
                String hote = u.getHost() == null ? "" : u.getHost().toLowerCase(java.util.Locale.ROOT);
                if (!("http".equals(u.getScheme()) || "https".equals(u.getScheme())) || !(hote.equals("textures.minecraft.net")
                    || hote.endsWith(".minecraft.net") || hote.endsWith(".mojang.com"))) return null;
                return new String[]{url, modele};
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }


    private static ItemStack tete(PlayerProfile profil) {
        ItemStack t = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) t.getItemMeta();
        meta.setPlayerProfile(profil);
        t.setItemMeta(meta);
        return t;
    }


    // ------------------------------------------------------------------ animation

    /** Joue une animation du pantin du joueur (modèle « joueur » ou un modèle au même squelette). */
    public boolean jouer(Player p, String modele, String animation) {
        return jouer(p, modele, animation, false);
    }

    /**
     * Rend le joueur visible quoi qu'il arrive (pantin arrêté, invisibilité retirée, armure renvoyée) : secours si un
     * joueur est resté invisible.
     */
    public void rendreVisible(Player p) {
        // secours : le pantin permanent est coupé pour ce joueur jusqu'à sa reconnexion (ou autoriserPermanent)
        if (permanent(p)) autoriserPermanent(p, false);
        arreter(p);
        invisiblesAvant.remove(p.getUniqueId());
        p.setInvisible(false);
        if (fantomes != null) fantomes.montrer(p);
        // d'abord ne plus cacher le joueur dans les paquets, ensuite renvoyer son équipement (voir montrer)
        boolean etaitCache = caches != null && caches.cache(p);
        if (caches != null) caches.montrerAutres(p);
        if (etaitCache) caches.montrerSoi(p);
        renvoyerEquipement(p, false);
        if (!etaitCache) for (EquipmentSlot e : ARMURE_SOI) p.sendEquipmentChange(p, e, p.getEquipment().getItem(e));
        envoyerPaire(p);
    }

    // ------------------------------------------------------------------ armes par paire

    private final Map<UUID, ItemStack> dernieresPaires = new java.util.concurrent.ConcurrentHashMap<>();

    /** Joueurs à qui l'on montre une arme par paire dans la main gauche (copie, l'inventaire n'est pas touché). */
    private final java.util.Set<UUID> pairesMontrees = new java.util.HashSet<>();

    /**
     * L'arme par paire à montrer dans la main gauche de ce joueur (main gauche vide), ou null : une copie avec le
     * drapeau « paire » (vue à la troisième personne seulement : à la première personne, comme le jeu).
     */
    private ItemStack paire(Player p) {
        if (!plugin.getConfig().getBoolean("pantin.paires", true) || caches == null || invisiblesAvant.containsKey(p.getUniqueId())) return null;
        ItemStack d = p.getInventory().getItemInMainHand(), g = p.getInventory().getItemInOffHand();
        if (d == null || d.getType().isAir() || !d.hasItemMeta() || !d.getItemMeta().getPersistentDataContainer().has(PAIRE)) return null;
        return g == null || g.getType().isAir() ? ObjetsCaches.avecDrapeau(d, ObjetsCaches.PAIRE) : null;
    }

    /**
     * Arme portée par paire (armes de poing) sans rien dans l'autre main : le jeu la montre aussi dans la main gauche,
     * à tous et au joueur (une copie envoyée au client ; l'inventaire du serveur ne change pas).
     */
    public void envoyerPaire(Player p) {
        envoyerPaire(p, true);
    }

    /** @param toujours renvoyer même si rien n'a changé (sinon : seulement quand la copie montrée change) */
    private void envoyerPaire(Player p, boolean toujours) {
        if (!p.isOnline()) return;
        ItemStack copie = paire(p);
        ItemStack avant = dernieresPaires.get(p.getUniqueId());
        if (!toujours && (copie == null ? avant == null : copie.equals(avant))) return;
        if (copie == null) dernieresPaires.remove(p.getUniqueId());
        else dernieresPaires.put(p.getUniqueId(), copie);
        if (caches != null) caches.paire(p, copie);
        if (copie == null && !pairesMontrees.remove(p.getUniqueId())) return;
        if (copie != null) pairesMontrees.add(p.getUniqueId());
        ItemStack montre = copie != null ? copie : p.getInventory().getItemInOffHand();
        for (Player autre : p.getWorld().getPlayers()) {
            if (autre == p && !plugin.getConfig().getBoolean("pantin.paires-soi", true)) continue;
            if (autre != p && autre.getLocation().distanceSquared(p.getLocation()) > 128 * 128) continue;
            autre.sendEquipmentChange(p, EquipmentSlot.OFF_HAND, montre);
        }
    }

    private void plusTard(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> envoyerPaire(p), 1);
        rhabillerPlusTard(p);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireMain(org.bukkit.event.player.PlayerItemHeldEvent e) {
        plusTard(e.getPlayer());
        if (!e.isCancelled()) degainer(e.getPlayer(), e.getPreviousSlot(), e.getNewSlot());
    }

    /**
     * (1.24.0) Où l'arme de l'emplacement {@code k} de la barre est dessinée rangée quand le joueur tient l'emplacement
     * {@code tenu} : « dos », « g » (hanche gauche), « d » (hanche droite), ou null (pas dessinée). Même ordre que rangees().
     */
    private String lieuRangee(Player p, int tenu, int k) {
        boolean dos = false;
        int petites = 0;
        for (int j = 0; j < 9; j++) {
            if (j == tenu) continue;
            ItemStack o = p.getInventory().getItem(j);
            String f = prise(o);
            if (f == null || !LONGUEUR.containsKey(f)) continue;
            if (auDos(f, o)) {
                if (!dos) { dos = true; if (j == k) return "dos"; }
            } else {
                petites++;
                if (j == k) return petites == 1 ? "g" : petites == 2 ? "d" : null;
            }
        }
        return null;
    }

    /**
     * (1.24.0, Antoine, 8 déc. : « une vraie animation de dégainage, pas l'arme qui apparaît dans la main ») En changeant
     * d'objet : l'arme prise sort de là où elle était rangée (« degainer_epee », « degainer_epee_droite » depuis la hanche
     * droite, « degainer_hache » depuis le dos) ; l'arme lâchée pour une main vide ou un autre objet est rengainée (la main
     * va jusqu'à son fourreau : « rengainer_g », « rengainer_d », « rengainer_dos »).
     */
    private void degainer(Player p, int avant, int apres) {
        if (!plugin.getConfig().getBoolean("pantin.degainer", true) || !permanent(p)) return;
        ItemStack nouveau = p.getInventory().getItem(apres), ancien = p.getInventory().getItem(avant);
        String fn = prise(nouveau), fa = prise(ancien);
        String geste = null;
        if (fn != null && LONGUEUR.containsKey(fn)) {
            String lieu = lieuRangee(p, avant, apres);
            geste = "degainer_" + fn + ("d".equals(lieu) ? "_droite" : "");
        } else if (fa != null && LONGUEUR.containsKey(fa)) {
            String lieu = lieuRangee(p, apres, avant);
            // (1.26.1) l'arme elle-même retourne au fourreau (« rengainer_epee », le dégainer à l'envers) : elle reste dans la
            // main jusqu'à la fin du geste (Antoine : « l'animation qui rengaine, mais l'épée est déjà dans son fourreau »)
            if (lieu != null) geste = "rengainer_" + fa + ("d".equals(lieu) ? "_droite" : "") + "|rengainer_" + lieu;
        }
        if (geste == null) return;
        final String g = geste;
        final ItemStack rangee = ancien == null ? null : ancien.clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Modeles m = plugin.modeles();
            if (m == null || !p.isOnline() || gestes.containsKey(p.getUniqueId())) return;
            for (String nom : g.split("\\|")) {
                if (!m.aGeste(p, nom) && nom.endsWith("_droite")) nom = nom.substring(0, nom.length() - 7);
                if (!m.aGeste(p, nom)) continue;
                if (!m.gesteJoueur(p, nom, false)) return;
                if (nom.startsWith("degainer_")) {
                    // (1.26.2, Antoine : « faut gérer le truc » entre l'animation et l'arme) : l'arme reste rangée pendant que
                    // la main va la chercher ; elle passe dans la main à l'événement « prendre » du geste
                    double t = m.instantEvenement(p, nom, "prendre");
                    if (t > 0) {
                        long tics = Math.max(1, Math.round(t * 20));
                        degaines.put(p.getUniqueId(), new long[]{apres, System.currentTimeMillis() + tics * 50});
                        porter(p);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            long[] dg = degaines.get(p.getUniqueId());
                            if (dg != null && System.currentTimeMillis() >= dg[1] - 60) degaines.remove(p.getUniqueId());
                            if (permanent(p)) porter(p);
                        }, tics);
                    }
                    return;
                }
                if (nom.startsWith("rengainer_") && !nom.matches("rengainer_(g|d|dos)") && rangee != null) {
                    // l'arme reste dans la main jusqu'à l'événement « ranger » (la main au fourreau), puis la main revient vide
                    double d = m.instantEvenement(p, nom, "ranger");
                    if (d <= 0) d = m.dureeAnimation(p, nom);
                    long tics = Math.max(1, Math.round(d * 20));
                    rengaines.put(p.getUniqueId(), new Object[]{rangee, avant, System.currentTimeMillis() + tics * 50});
                    porter(p);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        Object[] r = rengaines.get(p.getUniqueId());
                        if (r != null && System.currentTimeMillis() >= (long) r[2] - 60) rengaines.remove(p.getUniqueId());
                        if (permanent(p)) porter(p);
                    }, tics);
                }
                return;
            }
        }, 1);
    }

    /** (1.26.1) Arme en train d'être rengainée : {objet, emplacement de la barre, fin (ms)}. Gardée en main jusqu'à la fin. */
    private final Map<UUID, Object[]> rengaines = new ConcurrentHashMap<>();

    /** (1.26.2) Arme qu'on dégaine et que la main n'a pas encore prise : {emplacement de la barre, fin (ms)}. */
    private final Map<UUID, long[]> degaines = new ConcurrentHashMap<>();

    /** Emplacement de l'arme encore rangée pendant le début du dégainer, ou -1. */
    private int degaine(Player p) {
        long[] d = degaines.get(p.getUniqueId());
        if (d == null) return -1;
        if (System.currentTimeMillis() > d[1] || p.getInventory().getHeldItemSlot() != (int) d[0]) {
            degaines.remove(p.getUniqueId());
            return -1;
        }
        return (int) d[0];
    }

    /** L'arme que le joueur rengaine en ce moment, ou null. */
    private Object[] rengaine(Player p) {
        Object[] r = rengaines.get(p.getUniqueId());
        if (r == null) return null;
        if (System.currentTimeMillis() > (long) r[2]) { rengaines.remove(p.getUniqueId()); return null; }
        return r;
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireEchange(org.bukkit.event.player.PlayerSwapHandItemsEvent e) { plusTard(e.getPlayer()); }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireInventaire(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) { plusTard(p); barrePlusTard(p); }
    }

    /**
     * Après un clic dans un inventaire (celui du mode créatif compris) : sa barre lui est renvoyée avec les copies « caché
     * en main ». Sans cela, une épée prise dans l'inventaire restait dessinée dans la main du jeu, à côté de celle du pantin.
     */
    private void barrePlusTard(Player p) {
        if (caches == null || !permanent(p)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (caches != null && p.isOnline()) caches.rafraichirBarre(p);
        }, 1);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void barreFermee(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p) barrePlusTard(p);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireGlisser(org.bukkit.event.inventory.InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p) { plusTard(p); barrePlusTard(p); }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireJete(org.bukkit.event.player.PlayerDropItemEvent e) { plusTard(e.getPlayer()); }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireRamassee(org.bukkit.event.entity.EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p) plusTard(p);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireRetour(org.bukkit.event.player.PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        pairesMontrees.remove(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> envoyerPaire(p), 5);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireMonde(org.bukkit.event.player.PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        pairesMontrees.remove(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> envoyerPaire(p), 5);
    }

    /** Un joueur en voit un autre arriver : le jeu lui envoie la main gauche vide, on lui renvoie la paire. */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void paireVue(io.papermc.paper.event.player.PlayerTrackEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !pairesMontrees.contains(p.getUniqueId())) return;
        Player vu = p, voit = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            ItemStack copie = paire(vu);
            if (copie != null && voit.isOnline()) voit.sendEquipmentChange(vu, EquipmentSlot.OFF_HAND, copie);
        }, 2);
    }

    /**
     * Un mob devient le double de ce joueur : son skin, son armure et ce qu'il tient, sur le modèle {@code modele} (squelette du
     * pantin ; null : celui de Vorace). Faux si le modèle manque.
     */
    public boolean double_(org.bukkit.entity.LivingEntity mob, Player p, String modele, String animation) {
        Modeles m = plugin.modeles();
        if (m == null || mob == null) return false;
        Map<String, ItemStack> pretes = peaux.get(p.getUniqueId());
        if (pretes == null) {
            preparer(p);
            pretes = peaux.getOrDefault(p.getUniqueId(), Map.of());
        }
        java.util.List<Map.Entry<String, ItemStack>> porte = armure(p);
        porte.addAll(mains(p));
        return m.attacherDouble(mob, modele == null || modele.isBlank() ? SQUELETTE : modele, new LinkedHashMap<>(pretes), porte, animation) != null;
    }

    /** Arrête le pantin du joueur (fin d'une animation en boucle). Pantin permanent : seule l'animation s'arrête. */
    public void arreter(Player p) {
        if (plugin.modeles() == null) return;
        if (permanent(p)) plugin.modeles().arreterAnimationJoueur(p);
        else plugin.modeles().arreterJoueur(p);
    }

    /** Arrête le pantin du joueur en douceur : retour à la pose du vrai joueur, puis échange sans saut. */
    public void relacher(Player p) {
        if (plugin.modeles() == null) return;
        if (permanent(p)) plugin.modeles().arreterAnimationJoueur(p);
        else plugin.modeles().relacherJoueur(p);
    }

    /** @param boucle animation répétée jusqu'à {@link #arreter(Player)} (Reprise de souffle) */
    public boolean jouer(Player p, String modele, String animation, boolean boucle) {
        // une compétence ou une emote : elle n'est plus un simple coup, le coup suivant ne la coupera pas
        coupsTemporaires.remove(p.getUniqueId());
        return animer(p, modele, animation, boucle);
    }

    private boolean animer(Player p, String modele, String animation, boolean boucle) {
        Modeles m = plugin.modeles();
        if (m == null || !actif()) return false;
        Map<String, ItemStack> pretes = peaux.get(p.getUniqueId());
        if (pretes == null) {
            preparer(p);
            pretes = peaux.getOrDefault(p.getUniqueId(), Map.of());
        }
        java.util.List<Map.Entry<String, ItemStack>> porte = tenue(p);
        // pantin permanent : il garde le modèle de la dernière compétence (sa classe), sans revenir au squelette entre deux
        if (permanent(p) && modele != null && !modele.isBlank()) modelesPermanents.put(p.getUniqueId(), modele);
        boolean ok = m.animerJoueur(p, modele == null || modele.isBlank() ? SQUELETTE : modele, animation, boucle, new LinkedHashMap<>(pretes),
            porte, () -> montrer(p));
        if (ok) {
            // le vrai joueur ne disparaît qu'une fois son pantin visible (sinon on ne voyait plus personne pendant 2 ou 3 tics) ;
            // au plus tard 6 tics après, au cas où personne ne recevrait le pantin
            Modeles.Instance i = m.instance(p);
            if (i == null || i.visible()) cacher(p);
            else {
                Runnable cacherSiToujours = () -> { if (p.isOnline() && m.instance(p) == i) cacher(p); };
                i.quandVisible(cacherSiToujours);
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!i.visible()) cacherSiToujours.run(); }, 6L);
            }
        }
        return ok;
    }

    /** Armure et objets tenus du joueur, tels que son pantin les porte. */
    java.util.List<Map.Entry<String, ItemStack>> tenue(Player p) {
        java.util.List<Map.Entry<String, ItemStack>> porte = armure(p);
        java.util.List<Map.Entry<String, ItemStack>> tenus = mains(p);
        // arme par paire (gantelets, bandes...) : elle couvre les avant-bras ; la manche d'armure dessous ressortirait
        // par endroits pendant les coups, on ne la pose pas
        boolean paire = false;
        for (Map.Entry<String, ItemStack> t : tenus) {
            ItemStack o = t.getValue();
            if (o.hasItemMeta() && o.getItemMeta().getPersistentDataContainer().has(PAIRE)) paire = true;
        }
        if (paire) porte.removeIf(c -> c.getKey().startsWith("peau_bras_") && c.getKey().endsWith("_bas"));
        porte.addAll(tenus);
        porte.addAll(rangees(p));
        return porte;
    }

    // ------------------------------------------------------------------ armes rangées (1.23.1)

    /** Inclinaison de l'arme dans le poing par famille (tenue2.py : « e ») : son axe y est (0, sin e, -cos e). */
    static final Map<String, Integer> INCLINAISON = Map.ofEntries(Map.entry("lance", 62), Map.entry("baton", 62),
        Map.entry("hache", 40), Map.entry("masse", 40), Map.entry("focus", 30), Map.entry("fronde", 25), Map.entry("arbalete", -90));
    /** Longueur de l'arme et ce qui dépasse derrière le poing (pixels, mesurés sur la forge v3f du 8 déc.). */
    static final Map<String, int[]> LONGUEUR = Map.ofEntries(Map.entry("epee", new int[]{26, 4}), Map.entry("rapiere", new int[]{29, 4}),
        Map.entry("espadon", new int[]{34, 8}), Map.entry("katana", new int[]{33, 6}), Map.entry("lance", new int[]{56, 9}),
        Map.entry("hast", new int[]{50, 19}), Map.entry("hache", new int[]{26, 5}), Map.entry("grandehache", new int[]{33, 14}),
        Map.entry("masse", new int[]{22, 5}), Map.entry("maillet", new int[]{28, 12}), Map.entry("fleau", new int[]{14, 3}),
        Map.entry("dague", new int[]{17, 3}), Map.entry("baton", new int[]{31, 11}), Map.entry("focus", new int[]{24, 5}),
        Map.entry("fronde", new int[]{25, 4}), Map.entry("arc", new int[]{32, 16}), Map.entry("arbalete", new int[]{18, 4}),
        Map.entry("livre", new int[]{10, 5}), Map.entry("katar", new int[]{16, 3}));
    /**
     * Rangées dans le dos, la tête (le fer, la pierre) en haut, rien ne touche le sol (Antoine, 8 déc. : « la hache, tout
     * le temps le dos », sceptres et bâtons aussi). Les autres familles de LONGUEUR vont à la hanche, sauf l'épée à deux
     * mains (poignée en haut), l'arc et l'arbalète (à plat sur le dos).
     */
    // (1.26.1, Antoine : « la hache, elle doit être dans le dos, je t'ai dit. Au milieu du dos ») : la hache barbue revient
    // dans le dos, au milieu, en travers comme l'arc (1.26.2 : le fer en bas)
    static final java.util.Set<String> TETE_EN_HAUT = java.util.Set.of("lance", "hast", "baton", "grandehache", "maillet", "focus");
    static final java.util.Set<String> DANS_LE_DOS = java.util.Set.of("espadon", "lance", "hast", "grandehache", "maillet", "baton",
        "focus", "arc", "arbalete", "hache");

    /** Baguette, éventail : à la ceinture, même si leur famille (focus) va dans le dos. */
    static boolean petitFocus(ItemStack o) {
        if (o == null || !o.hasItemMeta()) return false;
        String id = o.getItemMeta().getPersistentDataContainer().get(CLE_ID, org.bukkit.persistence.PersistentDataType.STRING);
        return id != null && (id.contains("baguette") || id.contains("eventail"));
    }

    static boolean auDos(String f, ItemStack o) {
        return DANS_LE_DOS.contains(f) && !("focus".equals(f) && petitFocus(o));
    }

    /**
     * Armes de la barre d'objets qui ne sont pas en main : la première grande dans le dos, les deux premières petites aux
     * hanches (gauche d'abord : on dégaine de la main droite). Toujours 3 entrées (de l'air sinon) pour un pantin
     * permanent : changer d'arme ne change que les objets affichés.
     */
    java.util.List<Map.Entry<String, ItemStack>> rangees(Player p) {
        java.util.List<Map.Entry<String, ItemStack>> l = new java.util.ArrayList<>();
        if (!permanent(p) || !plugin.getConfig().getBoolean("pantin.armes-rangees", true)) return l;
        ItemStack dos = null, g = null, d = null;
        int tenu = p.getInventory().getHeldItemSlot();
        Object[] rg = rengaine(p);
        for (int k = 0; k < 9; k++) {
            if ((k == tenu && degaine(p) != k) || (rg != null && k == (int) rg[1])) continue;
            ItemStack o = p.getInventory().getItem(k);
            String f = prise(o);
            if (f == null || !LONGUEUR.containsKey(f)) continue;
            if (auDos(f, o)) { if (dos == null) dos = o.clone(); }
            else if (g == null) g = o.clone();
            else if (d == null) d = o.clone();
        }
        l.add(Map.entry(Modeles.RANGE_DOS + "peau_corps_haut", dos == null ? new ItemStack(Material.AIR) : dos));
        l.add(Map.entry(Modeles.RANGE_G + "peau_corps_bas", g == null ? new ItemStack(Material.AIR) : g));
        l.add(Map.entry(Modeles.RANGE_D + "peau_corps_bas", d == null ? new ItemStack(Material.AIR) : d));
        return l;
    }

    private static org.joml.Vector3f v(double x, double y, double z) {
        return new org.joml.Vector3f((float) x, (float) y, (float) z);
    }

    /**
     * Où et comment poser une arme rangée (type 5 dos, 6 hanche gauche, 7 hanche droite) : point de prise du poing invisible
     * (pixels du modèle, repère de Blockbench : x à droite du personnage, y en haut, il regarde vers -z) et rotation de ce
     * poing par rapport à l'os {x, y, z, qx, qy, qz, qw}. L'arme suit l'axe (0, sin e, -cos e) du poing ; son plat (x du poing
     * pour une lame, une hache ; le dessus pour l'arbalète ; le plan de l'arc pour l'arc) est posé contre le dos ou la cuisse.
     */
    public static float[] rangement(int type, ItemStack o) {
        String f = prise(o);
        int e = f == null ? -5 : INCLINAISON.getOrDefault(f, -5);
        int[] lg = f == null ? new int[]{20, 3} : LONGUEUR.getOrDefault(f, new int[]{20, 3});
        org.joml.Vector3f axe = v(0, Math.sin(Math.toRadians(e)), -Math.cos(Math.toRadians(e)));
        // côté du poing qu'on pose contre le corps
        org.joml.Vector3f platPoing = "arbalete".equals(f) ? v(0, 0, -1)
            : "arc".equals(f) ? v(-0.816, -0.572, 0.05).normalize()
            // (1.27.1) bâton tourné d'un quart de tour autour du manche (modèles v3h) : la crosse et la pierre de face dans le dos
            : "baton".equals(f) ? v(0, Math.cos(Math.toRadians(e)), Math.sin(Math.toRadians(e))) : v(1, 0, 0);
        if (type != 5) {
            float c = type == 6 ? -1f : 1f;
            if ("livre".equals(f)) {
                // grimoire pendu à la ceinture, à plat contre la cuisse
                return poing(v(5.0 * c, 12.0, -0.5), axe, v(0.05 * c, -1, 0.2).normalize(), v(c, 0, 0), platPoing);
            }
            if ("katana".equals(f)) {
                // (1.26.0, Antoine : « faut le sortir comme si t'avais un katana ») : glissé dans la ceinture comme un sabre
                // japonais, presque à l'horizontale, la poignée devant le ventre, le tranchant vers le haut, la lame qui part
                // vers l'arrière le long de la hanche (la pointe du modèle se relève vers +y du poing : le dos de la lame)
                return poing(v(3.2 * c, 14.6, -4.2), axe, v(0.32 * c, 0.02, 0.95).normalize(), v(0, -1, 0), v(0, 1, 0));
            }
            // à la hanche, devant : la poignée haute, garde et pommeau qui dépassent au-dessus de la ceinture, la lame qui
            // descend en biais vers l'arrière le long de la cuisse (Antoine, 8 déc. : « remonte-la un peu »)
            return poing(v(4.6 * c, 13.6, -3.0), axe, v(0.1 * c, -0.66, 0.74).normalize(), v(c, 0, 0), platPoing);
        }
        // dans le dos, en biais ; la ligne passe à 6,5 px à droite du centre de la tête à hauteur des yeux (28) : la tête
        // tourne sans la toucher ; 4,3 px derrière le dos (les bras qui balancent passent devant)
        double z = 4.3;
        double lc;
        org.joml.Vector3f vers, prise;
        if ("arbalete".equals(f)) {
            // presque debout, les branches en travers des omoplates, la crosse vers le bas
            vers = v(0.18, 0.98, 0).normalize();
            org.joml.Vector3f branches = v(0, 22.5, z + 0.6);
            prise = new org.joml.Vector3f(branches).sub(new org.joml.Vector3f(vers).mul(lg[0] - lg[1] - 1));
            return poing(prise, axe, vers, v(0, 0, 1), platPoing);
        }
        if ("arc".equals(f)) {
            // (1.26.0, Antoine : « faut vraiment qu'il soit accroché au milieu du dos ») : comme les archers d'autrefois, l'arc
            // en travers du dos, la poignée au milieu entre les omoplates, le haut vers l'épaule droite
            // (1.26.2, Antoine : « faut juste qu'il flotte au niveau de derrière le dos […] là il tape le sol ») : plus haut (la
            // prise de l'arc n'est pas en son milieu), centré sur le dos, à 40°, un pixel plus loin du dos : rien sous y = 4
            org.joml.Vector3f diag = v(Math.sin(Math.toRadians(40)), Math.cos(Math.toRadians(40)), 0);
            return poing(v(-4, 26.5, z + 1), axe, diag, v(0, 0, 1), platPoing);
        }
        if ("hache".equals(f)) {
            // milieu de la hache au milieu du dos (y 16,5), en travers à 35° ; (1.26.2, Antoine : « mets la tête vers le bas
            // pour que ce soit plus logique ») le manche en haut vers l'épaule droite, le fer en bas à gauche
            org.joml.Vector3f diag = v(Math.sin(Math.toRadians(35)), Math.cos(Math.toRadians(35)), 0);
            prise = v(0, 16.5, z).add(new org.joml.Vector3f(diag).mul(lg[0] / 2f - lg[1]));
            return poing(prise, axe, new org.joml.Vector3f(diag).negate(), v(0, 0, 1), platPoing);
        }
        boolean teteEnHaut = f != null && TETE_EN_HAUT.contains(f);
        double a = Math.toRadians(lg[0] > 40 && !"lance".equals(f) && !"hast".equals(f) ? 28 : 38);
        // ligne : x = 6,5 + tan(a) (y - 28) ; vers le haut, elle part à droite
        org.joml.Vector3f haut = v(Math.sin(a), Math.cos(a), 0);
        lc = lg[0] * Math.cos(a);
        // bas de l'arme : au milieu du dos pour une petite, à 8 px du sol au plus bas pour une longue (jambes qui balancent)
        double yBas = lc <= 20 ? 17 - lc / 2 : Math.max(8, 17 - lc / 2);
        if ("espadon".equals(f)) yBas = Math.max(3, 30 - lc);
        // (1.26.0, Antoine : « la lance […] faut la baisser ») : lance et arme d'hast plus bas dans le dos
        if ("lance".equals(f) || "hast".equals(f)) yBas = 2;
        // (1.24.0) hache, sceptre (courts, tête en haut) : plus hauts dans le dos, la poignée à portée de la main droite qui
        // vient les dégainer par-dessus l'épaule
        boolean teteEnHaut0 = f != null && TETE_EN_HAUT.contains(f);
        if (teteEnHaut0 && lg[0] <= 30 && !"baton".equals(f)) yBas = 16;
        // (1.26.1, Antoine : « il faut le mettre un peu plus bas ») : le bâton de mage (30 px, des pieds à la tête) plus bas
        if ("baton".equals(f)) yBas = 5;
        double xBas = 6.5 + Math.tan(a) * (yBas - 28);
        org.joml.Vector3f bas = v(xBas, yBas, z);
        if (teteEnHaut) {
            // la poignée (le bout du manche) en bas : prise = bas + haut·(ce qui dépasse derrière le poing)
            vers = haut;
            prise = new org.joml.Vector3f(bas).add(new org.joml.Vector3f(haut).mul(lg[1]));
        } else {
            // poignée en haut, au-dessus de l'épaule droite ; la pointe en bas à gauche
            vers = new org.joml.Vector3f(haut).negate();
            prise = new org.joml.Vector3f(bas).add(new org.joml.Vector3f(haut).mul(lg[0] - lg[1]));
        }
        return poing(prise, axe, vers, v(0, 0, 1), platPoing);
    }

    /** Rotation qui amène l'axe de l'arme du poing sur {@code vers} et le x du poing sur {@code plat}. */
    private static float[] poing(org.joml.Vector3f prise, org.joml.Vector3f axe, org.joml.Vector3f vers, org.joml.Vector3f plat,
                                 org.joml.Vector3f platPoing) {
        org.joml.Vector3f a1 = new org.joml.Vector3f(axe).normalize(), b1 = new org.joml.Vector3f(platPoing);
        b1.sub(new org.joml.Vector3f(a1).mul(b1.dot(a1))).normalize();
        org.joml.Vector3f a3 = new org.joml.Vector3f(a1).cross(b1).normalize();
        b1 = new org.joml.Vector3f(a3).cross(a1).normalize();
        org.joml.Vector3f c1 = new org.joml.Vector3f(vers).normalize();
        org.joml.Vector3f c2 = new org.joml.Vector3f(plat).sub(new org.joml.Vector3f(c1).mul(plat.dot(c1))).normalize();
        org.joml.Vector3f c3 = new org.joml.Vector3f(c1).cross(c2).normalize();
        // source (a1, b1, a3) : x du poing = b1 ; cible (c1, c2, c3)
        org.joml.Matrix3f src = new org.joml.Matrix3f(a1, b1, a3), dst = new org.joml.Matrix3f(c1, c2, c3);
        org.joml.Matrix3f r = dst.mul(src.transpose(new org.joml.Matrix3f()));
        org.joml.Quaternionf q = new org.joml.Quaternionf().setFromNormalized(r);
        return new float[]{prise.x, prise.y, prise.z, q.x, q.y, q.z, q.w};
    }

    // ------------------------------------------------------------------ pantin permanent

    /** Joueurs qui ont leur pantin permanent. */
    private final java.util.Set<UUID> permanents = ConcurrentHashMap.newKeySet();
    /** Modèle du pantin permanent de chaque joueur (sa classe), choisi par l'API ; défaut : le squelette. */
    private final Map<UUID, String> modelesPermanents = new ConcurrentHashMap<>();
    /** Geste en boucle en cours (manger, viser à l'arc...) de chaque joueur. */
    private final Map<UUID, String> gestes = new ConcurrentHashMap<>();
    /** Joueurs qui ont coupé leur pantin permanent (commande, API). */
    private final java.util.Set<UUID> sansPermanent = ConcurrentHashMap.newKeySet();
    private org.bukkit.scheduler.BukkitTask tachePermanente;

    /** Choix de la commande (/vorace pantin permanent on|off) jusqu'au redémarrage ; null : config.yml. */
    private volatile Boolean permanentForce;

    public void forcerPermanent(Boolean oui) {
        permanentForce = oui;
    }

    /** Le pantin permanent est-il activé sur le serveur ? */
    public boolean permanentActif() {
        return actif() && (permanentForce != null ? permanentForce : plugin.getConfig().getBoolean("pantin.permanent.actif", false) || corpsPermanent());
    }

    /**
     * (1.22.0) Corps dessiné par le mod (mod.dessin-pantins: corps) et mod.corps-permanent : le corps animé reste en
     * permanence (repos, marche, course...) chez les joueurs qui ont le mod, au lieu de redevenir le joueur du jeu entre deux
     * compétences. Le serveur ne cache rien : c'est le mod qui ne dessine plus le joueur du jeu.
     */
    boolean corpsPermanent() {
        ModClient mc = plugin.modClient();
        return mc != null && mc.dessineCorps() && plugin.getConfig().getBoolean("mod.corps-permanent", true);
    }

    /** Le corps animé de ce joueur est dessiné par le mod : le serveur n'a ni à le rendre invisible ni à vider ses mains. */
    boolean corpsParLeMod(Player p) {
        ModClient mc = plugin.modClient();
        return mc != null && mc.dessineCorps() && mc.aLeMod(p);
    }

    /** Vues à la première personne d'un pantin permanent (pantin.permanent.premiere-personne). */
    public static final String VUE_PANTIN = "pantin", VUE_MAIN_DU_JEU = "main-du-jeu";

    /** Choix de la commande (/vorace pantin vue ...) jusqu'au redémarrage ; null : config.yml. */
    private volatile String vueForcee;
    /** Vue en vigueur (relue toutes les 2 tics) : vrai = la main du jeu tient l'objet à la première personne. */
    private volatile boolean vueMainDuJeu;
    /** Vue déjà appliquée à chaque joueur au pantin permanent (vrai = main du jeu). */
    private final Map<UUID, Boolean> vues = new ConcurrentHashMap<>();

    public void forcerVue(String vue) {
        vueForcee = vue == null || vue.isBlank() ? null : vue.toLowerCase(java.util.Locale.ROOT);
        vueMainDuJeu = lireVue();
    }

    /** Nom de la vue en vigueur (« pantin » ou « main-du-jeu »). */
    public String vue() {
        return lireVue() ? VUE_MAIN_DU_JEU : VUE_PANTIN;
    }

    /**
     * Vue à la première personne des pantins permanents : depuis le 3 déc., toujours « main-du-jeu ». Le joueur ne voit plus
     * son pantin à la première personne (sa copie est effacée en entier par le shader du pack) : la main du jeu tient l'objet.
     */
    private boolean lireVue() {
        return true;
    }

    /** La main du jeu tient-elle l'objet à la première personne (vue « main-du-jeu ») ? Lu par les pantins à chaque image. */
    public boolean vueMainDuJeu() {
        return vueMainDuJeu;
    }

    /** Ce que le joueur voit dans ses mains selon la vue : objets en main cachés (pantin), ou seulement en F5 (main du jeu). */
    private void appliquerVue(Player p, boolean mainDuJeu) {
        vues.put(p.getUniqueId(), mainDuJeu);
        if (caches == null || !caches.actif()) return;
        caches.cacherTiers(p, mainDuJeu);
        if (!mainDuJeu) {
            cacherSoi(p);
            return;
        }
        // une compétence en cours garde ses objets cachés jusqu'à sa fin
        Modeles.Instance i = plugin.modeles() == null ? null : plugin.modeles().instance(p);
        if (i == null || !i.animationDemandee()) montrerSoi(p);
    }

    /** Ce joueur a-t-il son pantin permanent ? */
    public boolean permanent(Player p) {
        return permanents.contains(p.getUniqueId());
    }

    /** Coupe ou remet le pantin permanent de ce joueur (essais, cinématiques d'un autre plugin). */
    public void autoriserPermanent(Player p, boolean oui) {
        if (oui) sansPermanent.remove(p.getUniqueId());
        else {
            sansPermanent.add(p.getUniqueId());
            lacher(p);
        }
    }

    /** Modèle du pantin permanent de ce joueur (sa classe : « guerrier »...) ; null : le squelette « joueur ». */
    public void modelePermanent(Player p, String modele) {
        if (modele == null || modele.isBlank()) modelesPermanents.remove(p.getUniqueId());
        else modelesPermanents.put(p.getUniqueId(), modele);
        if (permanent(p)) porter(p);
    }

    /** Le joueur peut-il avoir son pantin en ce moment (vivant, pas spectateur, pas sous une vraie potion d'invisibilité) ? */
    private boolean peutPorter(Player p) {
        if (!permanentActif() || sansPermanent.contains(p.getUniqueId()) || !p.isOnline()) return false;
        // (1.23.0) mort : son corps reste le temps de s'effondrer (voir mort())
        if (p.isDead()) return mourants.contains(p.getUniqueId());
        if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR) return false;
        // permanent seulement par le corps du mod : pas pour un joueur sans le mod (dispensé), qui reste le joueur du jeu
        if (permanentForce == null && !plugin.getConfig().getBoolean("pantin.permanent.actif", false) && !corpsParLeMod(p)) return false;
        if (p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY)) return false;
        // caméra de cinéma d'un ultime en cours : le pantin de l'ultime reste jusqu'à la fin
        return !p.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA));
    }

    /** Met (ou met à jour : skin, armure, objets tenus) le pantin permanent du joueur. Faux s'il ne peut pas en avoir. */
    public boolean porter(Player p) {
        Modeles m = plugin.modeles();
        if (m == null || !peutPorter(p)) return false;
        Map<String, ItemStack> pretes = peaux.get(p.getUniqueId());
        if (pretes == null) {
            preparer(p);
            pretes = peaux.getOrDefault(p.getUniqueId(), Map.of());
        }
        String modele = modelesPermanents.getOrDefault(p.getUniqueId(), SQUELETTE);
        boolean deja = m.permanent(p);
        if (m.porterJoueur(p, modele, new LinkedHashMap<>(pretes), tenue(p)) == null) return false;
        if (!deja && corpsParLeMod(p)) {
            // corps dessiné par le mod : il ne dessine plus le joueur du jeu ; ses mains et son équipement ne changent pas
            permanents.add(p.getUniqueId());
        } else if (!deja) {
            permanents.add(p.getUniqueId());
            cacherCorps(p);
            // ses mains selon la vue (une animation non permanente a pu être remplacée : ce qu'il voit sur lui revient)
            vueMainDuJeu = lireVue();
            appliquerVue(p, vueMainDuJeu);
        }
        return true;
    }

    /** Retire le pantin permanent du joueur : il redevient le joueur du jeu. */
    public void lacher(Player p) {
        if (!permanents.remove(p.getUniqueId())) return;
        lointains.remove(p.getEntityId());
        vues.remove(p.getUniqueId());
        if (caches != null) caches.cacherTiers(p, false);
        gestes.remove(p.getUniqueId());
        if (plugin.modeles() != null) plugin.modeles().arreterJoueur(p);
        montrerTout(p);
    }

    /** Toutes les 2 tics : pantin mis ou retiré selon l'état du joueur, gestes en boucle (manger, viser, bouclier). */
    public void demarrerPermanent() {
        if (tachePermanente != null) tachePermanente.cancel();
        tachePermanente = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Modeles m = plugin.modeles();
            if (m == null) return;
            boolean mainDuJeu = vueMainDuJeu = lireVue();
            for (Player p : Bukkit.getOnlinePlayers()) {
                // caméra de cinéma d'un ultime : on ne touche à rien jusqu'à la fin
                if (p.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA))) continue;
                boolean peut = peutPorter(p);
                if (peut && !m.permanent(p)) {
                    // une animation non permanente (pantin des compétences sans mode permanent) se finit d'abord
                    Modeles.Instance i = m.instance(p);
                    if (i == null) porter(p);
                } else if (!peut && permanents.contains(p.getUniqueId())) {
                    lacher(p);
                }
                if (peut && m.permanent(p)) {
                    // vue changée (commande, config.yml rechargé) : ses mains suivent
                    Boolean vue = vues.get(p.getUniqueId());
                    if (vue != null && vue != mainDuJeu) appliquerVue(p, mainDuJeu);
                    gesteEnBoucle(p, m);
                }
            }
        }, 20L, 2L);
    }

    /** Main levée (manger, boire, arc, arbalète, bouclier, trident) : le geste en boucle par-dessus les mouvements. */
    private void gesteEnBoucle(Player p, Modeles m) {
        String voulu = null;
        boolean gauche = false;
        ItemStack droite = p.getInventory().getItemInMainHand(), autre = p.getInventory().getItemInOffHand();
        // (1.23.0) mouvements selon l'arme tenue (repos_epee, marche_lance, course_espadon...)
        m.priseJoueur(p, prises(droite, autre));
        if (p.isDead()) return;
        if (p.isHandRaised()) {
            ItemStack o = p.getActiveItem();
            Material t = o == null ? Material.AIR : o.getType();
            gauche = p.getActiveItemHand() == EquipmentSlot.OFF_HAND;
            if (t == Material.POTION || t == Material.MILK_BUCKET || t == Material.HONEY_BOTTLE || t.name().equals("OMINOUS_BOTTLE")) voulu = "boire";
            else if (t.isEdible()) voulu = "manger";
            // l'arc se bande en 1 s (20 tics), puis reste bandé : la même pose, qui respire (si le modèle a ce geste)
            else if (t == Material.BOW) voulu = p.getActiveItemUsedTime() >= 20 && m.aGeste(p, "viser_arc_tenu") ? "viser_arc_tenu" : "viser_arc";
            else if (t == Material.CROSSBOW) voulu = "charger_arbalete";
            else if (t == Material.SHIELD) voulu = "garde_bouclier";
            else if (t == Material.TRIDENT) voulu = "viser_trident";
            else if (t == Material.SPYGLASS) voulu = "longue_vue";
            else if (t == Material.GOAT_HORN) voulu = "cor";
            else if (t == Material.BRUSH) voulu = "brosse";
        }
        if (voulu == null && (arbaleteChargee(droite) || arbaleteChargee(autre))) {
            // arbalète chargée en main : en joue
            voulu = "viser_arbalete";
            gauche = !arbaleteChargee(droite);
        }
        // geste de fond : la main qui tient un objet (la pose « objet en main » du jeu), sous les autres gestes ; une posture
        // de classe pose elle-même les bras
        m.gesteDeFond(p, m.aPosture(p) ? null : fond(p, m, droite, autre));
        if (voulu != null && gauche) voulu += "_gauche";
        String actuel = gestes.get(p.getUniqueId());
        if (java.util.Objects.equals(voulu, actuel)) {
            if (voulu != null) lancerGeste(p, m, voulu);   // repris s'il a été coupé (coup reçu, coup de bras...)
            return;
        }
        // (le tir à l'arc, joué au lâcher de la flèche, finit seul : on n'arrête que le geste qu'on avait lancé)
        if (actuel != null) m.finGesteJoueur(p, actuel);
        if (voulu != null && lancerGeste(p, m, voulu)) gestes.put(p.getUniqueId(), voulu);
        else gestes.remove(p.getUniqueId());
        // l'arc de son pantin se tend ou se détend (voir mains)
        if (commence(voulu, "viser_arc") || commence(actuel, "viser_arc")) porter(p);
    }

    /**
     * Geste de fond selon ce qu'il tient : une arme longue (épée, hache, outil, trident...) se porte sur le côté
     * (« tenir_arme »), le reste devant soi comme dans le jeu (« tenir »). Null : mains vides. Un modèle qui n'a pas les
     * gestes d'arme garde « tenir ».
     */
    private static String fond(Player p, Modeles m, ItemStack droite, ItemStack gauche) {
        boolean d = droite != null && !droite.getType().isAir(), g = gauche != null && !gauche.getType().isAir();
        // (1.26.1, Antoine : « l'écu a toujours le même problème ») : l'écu est posé par les mouvements de sa famille
        // (repos_epee_ecu, repos_ecu...) ; la pose « objet en main gauche » du jeu tournait l'avant-bras de 32° par-dessus et
        // la plaque partait loin du corps, la face vers l'arrière
        if (g && "ecu".equals(prise(gauche))) g = false;
        if (!d && !g) return null;
        // (1.22.5) arme à deux mains (clé vorace:deux_mains, pixels entre les poings) : les deux mains sur la poignée
        if (d && !g) {
            int ecart = deuxMains(droite);
            if (ecart > 0) {
                String dm = "tenir_deux_mains_" + Math.max(2, Math.min(4, ecart));
                if (m.aGeste(p, dm)) return dm;
            }
        }
        boolean ad = d && armeLongue(droite), ag = g && armeLongue(gauche);
        String simple = d && g ? "tenir_deux" : d ? "tenir" : "tenir_gauche";
        String voulu = d && g ? (ad && ag ? "tenir_armes" : ad ? "tenir_arme_deux" : ag ? "tenir_deux_arme" : simple)
            : d ? (ad ? "tenir_arme" : simple) : (ag ? "tenir_arme_gauche" : simple);
        return voulu.equals(simple) || m.aGeste(p, voulu) ? voulu : simple;
    }

    /** (1.23.0) Clé posée sur une arme : sa famille (« epee », « lance »...), qui choisit ses mouvements et ses coups. */
    public static final org.bukkit.NamespacedKey CLE_PRISE = new org.bukkit.NamespacedKey("vorace", "prise");
    /** Objets de VoraceItem portés par paire (gants, bandes de combat) : les poings. */
    static final org.bukkit.NamespacedKey CLE_PAIRE = new org.bukkit.NamespacedKey("voraceitem", "paire");
    /** Familles connues (celles de outils/mouvements_armes.py) : un nom inconnu dans un objet est ignoré. */
    static final java.util.Set<String> FAMILLES = java.util.Set.of("epee", "rapiere", "espadon", "katana", "lance", "hast", "hache",
        "grandehache", "masse", "maillet", "fleau", "dague", "katar", "poings", "baton", "focus", "orbe", "livre", "arc", "arbalete",
        "fronde", "ecu");
    /** Familles qui ont leurs mouvements avec un écu dans l'autre main (« marche_epee_ecu »). */
    static final java.util.Set<String> AVEC_ECU = java.util.Set.of("epee", "lance", "hache", "masse", "fleau", "dague");

    /**
     * (1.23.0) Famille d'un objet : la clé vorace:prise (objets Vorace : « prise: lance »), les objets portés par paire de
     * VoraceItem (poings), sinon d'après l'objet du jeu (épée, hache, trident, masse, arc, arbalète, bouclier). Null : aucune.
     */
    public static String prise(ItemStack o) {
        if (o == null || o.getType().isAir()) return null;
        if (o.hasItemMeta()) {
            org.bukkit.persistence.PersistentDataContainer pdc = o.getItemMeta().getPersistentDataContainer();
            String v = pdc.get(CLE_PRISE, org.bukkit.persistence.PersistentDataType.STRING);
            if (v != null && FAMILLES.contains(v)) return v;
            if (pdc.has(CLE_PAIRE)) return "poings";
            String id = pdc.get(CLE_ID, org.bukkit.persistence.PersistentDataType.STRING);
            if (id != null) {
                java.util.function.Function<String, String> r = PRISE_PAR_ID;
                String d = r == null ? null : r.apply(id);
                if (d == null) d = priseDuNom(id);
                if (d != null && FAMILLES.contains(d)) return d;
            }
        }
        String n = o.getType().name();
        if (n.endsWith("_SWORD")) return "epee";
        if (n.endsWith("_AXE") && !n.endsWith("_PICKAXE")) return "hache";
        if (n.equals("TRIDENT") || n.endsWith("_SPEAR")) return "lance";
        if (n.equals("MACE")) return "masse";
        if (n.equals("BOW")) return "arc";
        if (n.equals("CROSSBOW")) return "arbalete";
        if (n.equals("SHIELD")) return "ecu";
        return null;
    }

    /** Identifiant d'un objet Vorace (Objets.cleId). */
    static final org.bukkit.NamespacedKey CLE_ID = new org.bukkit.NamespacedKey("vorace", "id");
    /** Famille déclarée par la définition d'un objet Vorace (« prise: ») : sert aux objets donnés avant la clé vorace:prise. */
    static volatile java.util.function.Function<String, String> PRISE_PAR_ID;

    /** Famille devinée d'après l'identifiant d'un objet (« forge_hallebarde_acier » : hast). Null : rien de reconnu. */
    static String priseDuNom(String id) {
        String n = "_" + id.toLowerCase(java.util.Locale.ROOT) + "_";
        String[][] t = {
            {"ecu", "_ecu_", "_targe_", "_rondache_", "_pavois_", "_bouclier"},
            {"arbalete", "_arbalete"}, {"arc", "_arc_", "_arcs_"}, {"fronde", "_fronde_", "_lance_pierre"},
            {"fleau", "_fleau", "_dague_a_chaine", "_gourdin_a_chaine"},
            {"espadon", "_epee_a_deux_mains", "_flamberge", "_epee_de_bourreau", "_epee_longue", "_espadon", "_claymore"},
            {"rapiere", "_rapiere", "_fleuret", "_estoc", "_colichemarde"},
            {"katana", "_katana", "_tachi", "_odachi", "_bokken"},
            {"hast", "_lance_lourde", "_partisane", "_hallebarde", "_naginata", "_faux", "_bardiche", "_glaive_d_hast"},
            {"lance", "_lance", "_dory", "_trident", "_pique"},
            {"grandehache", "_grande_hache", "_hache_d_executeur", "_labrys"}, {"hache", "_hache"},
            {"maillet", "_maillet", "_marteau", "_morgenstern"}, {"masse", "_masse", "_gourdin", "_massue"},
            {"katar", "_katar"}, {"dague", "_dague", "_tanto", "_kriss", "_sai_", "_couteau"},
            {"baton", "_baton", "_caducee"}, {"focus", "_sceptre", "_baguette", "_eventail"}, {"orbe", "_orbe"},
            {"livre", "_grimoire", "_codex", "_necrocodex", "_livre"},
            {"poings", "_gant", "_poing", "_bandes"},
            {"epee", "_epee", "_sabre", "_fauchon", "_ninjato", "_glaive"},
        };
        for (String[] f : t) for (int i = 1; i < f.length; i++) if (n.contains(f[i])) return f[0];
        return null;
    }

    /** Familles à essayer pour ce que tient le joueur, de la plus précise à la moins précise (voir Modeles.priseJoueur). */
    static String[] prises(ItemStack droite, ItemStack gauche) {
        String d = prise(droite), g = prise(gauche);
        boolean ecu = "ecu".equals(g);
        // (1.23.2) l'écu dans la main droite seul : la main gauche vide reste détendue (« ecud »)
        if ("ecu".equals(d) && !ecu) return new String[]{"ecud", "ecu"};
        if (d == null || d.equals("ecu")) return ecu || "ecu".equals(d) ? new String[]{"ecu"} : new String[0];
        if (ecu && AVEC_ECU.contains(d)) return new String[]{d + "_ecu", d};
        return new String[]{d};
    }

    /**
     * (1.25.0) Temps de recharge d'un coup (secondes), par famille. Depuis 1.26.0, les coups (repris d'Epic Fight) disent
     * eux-mêmes quand ils portent et quand le suivant peut partir (événements « impact » et « enchainer ») : ces valeurs ne
     * servent plus qu'à un modèle qui ne les a pas.
     */
    static double recharge(String famille) {
        return switch (famille == null ? "" : famille.replace("_ecu", "")) {
            case "rapiere", "dague", "katar", "poings" -> 0.5;
            case "katana" -> 0.7;
            case "masse", "baton" -> 0.75;
            case "lance", "hache", "fleau" -> 0.8;
            case "espadon", "hast" -> 0.85;
            case "grandehache", "maillet" -> 1.0;
            default -> 0.625;
        };
    }

    /** Durée de la montée d'un coup jusqu'à l'impact (tics) : le quart de la recharge, comme Better Combat (1.25.0). */
    static int impactPrise(String famille) {
        return (int) Math.max(2, Math.round(recharge(famille) * 20 * 0.25));
    }

    /** (1.26.0) Tics jusqu'à l'impact de ce coup : son événement « impact », sinon le quart de la recharge de la famille. */
    private static int impactCoup(Player p, Modeles m, String coup, String famille) {
        double t = m.instantEvenement(p, coup, "impact");
        return t >= 0 ? (int) Math.max(1, Math.round(t * 20)) : impactPrise(famille);
    }

    /** (1.26.0) Millisecondes après le début du coup avant que le suivant puisse partir (événement « enchainer »). */
    private long enchainerMs(Player p, String famille, int k) {
        Modeles m = plugin.modeles();
        double t = m == null ? -1 : m.instantEvenement(p, "coup_" + famille + "_" + k, "enchainer");
        return t >= 0 ? Math.round(t * 1000) : Math.round(recharge(famille) * 750);
    }

    /** (1.26.0) Armes de magie : elles ne frappent pas au corps à corps (Antoine : « tout ce qui est de magie, faut pas que tu
     * puisses les taper au corps à corps avec ») ; leurs sorts viennent des classes. */
    static final java.util.Set<String> MAGIE = java.util.Set.of("baton", "focus", "orbe", "livre");

    /** (1.26.0) Vrai si l'objet est un outil du jeu (miner reste le geste du jeu) ; une arme frappe aussi vers un bloc. */
    static boolean outilDuJeu(ItemStack o) {
        if (o == null) return false;
        String n = o.getType().name();
        return n.endsWith("_PICKAXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE") || n.endsWith("_AXE");
    }

    /**
     * (1.25.0) Un nouveau clic ne relance pas le combo avant la fin de la reprise du coup précédent (son événement
     * « enchainer » en 1.26.0) : sinon cliquer vite enchaînait les coups 1, 2, 3 en coupant chacun avant qu'il ne porte.
     */
    private boolean comboTropTot(Player p) {
        String f = prise(p.getInventory().getItemInMainHand());
        Object[] c = combos.get(p.getUniqueId());
        if (f == null || c == null || !(f.equals(c[0]) || (f + "_ecu").equals(c[0]))) return false;
        return System.currentTimeMillis() - (long) c[2] < enchainerMs(p, (String) c[0], (int) c[1]);
    }

    /** Combo en cours par joueur : {famille, numéro du dernier coup, heure du dernier coup (ms)}. */
    private final Map<UUID, Object[]> combos = new ConcurrentHashMap<>();
    /** Au-delà de ce délai sans frapper, le combo repart du premier coup. */
    static final long COMBO_MS = 1200;

    /**
     * (1.23.0) Coup que donnera le prochain clic avec cette arme : « coup_epee_1 », « coup_epee_2 »... (le combo tourne, et
     * repart du début après COMBO_MS sans frapper). Null si sa famille n'a pas de coups dans le modèle.
     */
    private String prochainCoup(Player p, Modeles m, boolean avancer) {
        String f = prise(p.getInventory().getItemInMainHand());
        if (f == null || f.equals("ecu") || !m.aGeste(p, "coup_" + f + "_1")) return null;
        // (1.23.2) à une main derrière un écu, ses propres coups s'il en a (la lance : par-dessus l'épaule)
        if ("ecu".equals(prise(p.getInventory().getItemInOffHand())) && m.aGeste(p, "coup_" + f + "_ecu_1")) f = f + "_ecu";
        Object[] c = combos.get(p.getUniqueId());
        long maintenant = System.currentTimeMillis();
        int k = 1;
        if (c != null && f.equals(c[0]) && maintenant - (long) c[2] <= Math.max(COMBO_MS, enchainerMs(p, f, (int) c[1]) + 800)) {
            k = (int) c[1] + 1;
            if (!m.aGeste(p, "coup_" + f + "_" + k)) k = 1;
        }
        if (avancer) combos.put(p.getUniqueId(), new Object[]{f, k, maintenant});
        // (1.24.0) en marchant ou en courant : le haut du corps seulement (le coup entier fait un pas, les pieds plantés)
        String nom = "coup_" + f + "_" + k;
        if (m.enMouvement(p) && m.aGeste(p, nom + "_haut")) return nom + "_haut";
        return nom;
    }

    /** Clé posée sur une arme tenue à deux mains (objets Vorace : « deux-mains: <pixels> »). */
    public static final org.bukkit.NamespacedKey CLE_DEUX_MAINS = new org.bukkit.NamespacedKey("vorace", "deux_mains");

    /** Écart des poings sur la poignée d'une arme à deux mains (pixels), 0 si l'objet n'en est pas une. */
    static int deuxMains(ItemStack o) {
        if (o == null || !o.hasItemMeta()) return 0;
        Integer v = o.getItemMeta().getPersistentDataContainer().get(CLE_DEUX_MAINS, org.bukkit.persistence.PersistentDataType.INTEGER);
        return v == null ? 0 : Math.max(0, v);
    }

    /** Arme ou outil à long manche : épée, hache, pioche, pelle, houe, lance, trident, masse. */
    static boolean armeLongue(ItemStack o) {
        if (o == null) return false;
        String n = o.getType().name();
        return n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_PICKAXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE")
            || n.endsWith("_SPEAR") || n.equals("TRIDENT") || n.equals("MACE");
    }

    /**
     * Geste du coup selon ce que tient la main qui frappe : un direct à main nue (« coup_poing »), une taille de haut en
     * bas à l'épée (« coup_arme »), un coup lourd à la hache ou à la masse (« coup_hache ») ; le coup court pour le reste
     * (« geste_main » : pioche, pelle, bloc qu'on pose, objet qu'on utilise).
     */
    static String coup(ItemStack o) {
        if (o == null || o.getType().isAir()) return "coup_poing";
        String n = o.getType().name();
        if (n.endsWith("_SWORD") || n.equals("TRIDENT") || n.endsWith("_SPEAR")) return "coup_arme";
        if ((n.endsWith("_AXE") && !n.endsWith("_PICKAXE")) || n.equals("MACE")) return "coup_hache";
        return "geste_main";
    }

    private static boolean commence(String geste, String nom) {
        return geste != null && geste.startsWith(nom);
    }

    /** Lance un geste en boucle ; celui de la main gauche (« _gauche ») retombe sur celui de droite si le modèle ne l'a pas. */
    private static boolean lancerGeste(Player p, Modeles m, String geste) {
        return m.gesteJoueur(p, geste, true)
            || (geste.endsWith("_gauche") && m.gesteJoueur(p, geste.substring(0, geste.length() - 7), true));
    }

    private static boolean arbaleteChargee(ItemStack o) {
        return o != null && o.getType() == Material.CROSSBOW && o.getItemMeta() instanceof org.bukkit.inventory.meta.CrossbowMeta c
            && c.hasChargedProjectiles();
    }

    /** Flèche lâchée : la main de corde part en arrière, l'arc redescend (geste « tir_arc », joué une fois). */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void tir(org.bukkit.event.entity.EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !permanent(p) || plugin.modeles() == null) return;
        if (e.getBow() == null || e.getBow().getType() != Material.BOW) return;
        Modeles m = plugin.modeles();
        if (!(e.getHand() == EquipmentSlot.OFF_HAND && m.gesteJoueur(p, "tir_arc_gauche", false))) m.gesteJoueur(p, "tir_arc", false);
    }

    /** Pantin permanent : numéro d'entité du joueur → joueurs trop loin, qui voient le joueur du jeu (sans ses morceaux). */
    private final Map<Integer, java.util.Set<UUID>> lointains = new ConcurrentHashMap<>();

    /** Ce joueur ({@code voit}) voit-il le joueur du jeu à la place du pantin de l'entité {@code entite} ? (fil réseau) */
    public boolean lointain(int entite, Player voit) {
        java.util.Set<UUID> l = voit == null ? null : lointains.get(entite);
        return l != null && l.contains(voit.getUniqueId());
    }

    /** Appelé par le pantin quand {@code voit} passe au-delà (ou revient en deçà) de pantin.permanent.distance. */
    void lointain(Player p, Player voit, boolean loin) {
        java.util.Set<UUID> l = lointains.computeIfAbsent(p.getEntityId(), k -> ConcurrentHashMap.newKeySet());
        if (loin) l.add(voit.getUniqueId());
        else l.remove(voit.getUniqueId());
        // chez lui seulement : le joueur du jeu (visible, son équipement) ou rien (le pantin)
        if (fantomes != null && fantomes.actif()) fantomes.envoyerDrapeaux(p, voit);
        ItemStack vide = new ItemStack(Material.AIR);
        for (EquipmentSlot e : EMPLACEMENTS) voit.sendEquipmentChange(p, e, loin ? p.getEquipment().getItem(e) : vide);
    }

    /** Tics entre le début d'un coup et l'instant où il porte (la lame tombée, le poing tendu), par geste. */
    static final Map<String, Integer> IMPACTS = Map.of("coup_arme", 5, "coup_hache", 6, "coup_poing", 4, "geste_main", 5);

    /**
     * Tics à attendre, à partir de maintenant, avant que le coup de bras du pantin de ce joueur porte : l'instant où un
     * plugin de combat doit appliquer les dégâts pour qu'ils tombent avec la lame et non au clic, quand elle monte encore
     * (retour d'Antoine du 26 nov.). À appeler au moment du clic (l'événement de dégâts du jeu arrive juste avant celui du
     * bras levé). 0 : pas de pantin permanent, pas de coup à venir (geste d'utilisation ou animation en cours), ou le coup
     * en cours a déjà porté et ne sera pas relancé.
     */
    public int ticsAvantImpact(Player p) {
        Modeles m = plugin.modeles();
        if (p != null && m != null && !permanent(p)) {
            // coups temporaires : le pantin naît au coup de bras et la lame tombe au même instant que sur le pantin permanent
            if (!coupsTemporairesActifs() || p.isHandRaised()) return 0;
            Modeles.Instance i = m.instance(p);
            if (i != null && !coupsTemporaires.contains(p.getUniqueId())) return 0;   // compétence en cours
            String coup = coup(p.getInventory().getItemInMainHand());
            if (!aCoup(coup)) coup = "geste_main";
            return aCoup(coup) ? IMPACTS.getOrDefault(coup, 0) : 0;
        }
        if (p == null || m == null || !permanent(p) || gestes.containsKey(p.getUniqueId())) return 0;
        // (1.23.0) combo de l'arme tenue
        String combo = prochainCoup(p, m, false);
        if (combo != null) return m.ticsAvantImpact(p, combo, impactCoup(p, m, combo, prise(p.getInventory().getItemInMainHand())));
        String coup = coup(p.getInventory().getItemInMainHand());
        if (!m.aGeste(p, coup)) coup = "geste_main";
        if (!m.aGeste(p, coup)) return 0;
        return m.ticsAvantImpact(p, coup, IMPACTS.getOrDefault(coup, 0));
    }

    /** Coup de bras (frapper, poser, miner) : le geste par-dessus les mouvements. */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void brasLeve(org.bukkit.event.player.PlayerAnimationEvent e) {
        Player p = e.getPlayer();
        boolean gauche = e instanceof io.papermc.paper.event.player.PlayerArmSwingEvent s && s.getHand() == EquipmentSlot.OFF_HAND;
        if (!permanent(p)) {
            coupTemporaire(p, gauche);
            return;
        }
        // pas pendant un geste d'utilisation (manger, viser...)
        if (plugin.modeles() == null || gestes.containsKey(p.getUniqueId())) return;
        Modeles m = plugin.modeles();
        ItemStack tenu = p.getInventory().getItemInMainHand();
        String famille = prise(tenu);
        // (1.26.0) arme de magie : pas de coup de bras du tout (elle ne frappe pas au corps à corps)
        if (!gauche && famille != null && MAGIE.contains(famille) && plugin.getConfig().getBoolean("armes.magie-sans-corps-a-corps", true)) return;
        // (1.23.0) une arme qui a sa famille : son combo (coup 1, 2, 3, puis il reprend). (1.26.0) Aussi vers un bloc (Antoine :
        // « quand je tape sur le sol […] ça fait une animation à une main ») ; seuls les outils du jeu gardent leur geste pour miner
        boolean versBloc = p.getTargetBlockExact(5) != null && p.getTargetEntity(5) == null;
        if (!gauche && (!versBloc || (famille != null && !outilDuJeu(tenu)))) {
            if (comboTropTot(p) && m.aGeste(p, "coup_" + prise(p.getInventory().getItemInMainHand()) + "_1")) return;
            String combo = prochainCoup(p, m, true);
            if (combo != null && m.gesteJoueur(p, combo, false)) return;
        }
        // un coup par sorte d'objet (poing, épée, hache...) ; un modèle qui ne l'a pas garde le coup court
        String coup = coup(gauche ? p.getInventory().getItemInOffHand() : p.getInventory().getItemInMainHand());
        if (!coup.equals("geste_main") && m.gesteJoueur(p, gauche ? coup + "_gauche" : coup, false)) return;
        if (!(gauche && m.gesteJoueur(p, "geste_main_gauche", false))) m.gesteJoueur(p, "geste_main", false);
    }

    /** (1.26.0) Les armes de magie ne frappent pas au corps à corps (config armes.magie-sans-corps-a-corps, vrai par défaut). */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void coupDeMagie(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e) {
        if (!plugin.getConfig().getBoolean("armes.magie-sans-corps-a-corps", true)) return;
        String f = prise(e.getPlayer().getInventory().getItemInMainHand());
        if (f != null && MAGIE.contains(f)) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ coups temporaires (sans pantin permanent)

    /** Joueurs dont le pantin en cours ne joue qu'un coup normal (pas une compétence ni une emote). */
    private final java.util.Set<UUID> coupsTemporaires = ConcurrentHashMap.newKeySet();

    /**
     * Sans pantin permanent, le joueur est le joueur du jeu ; son pantin n'apparaît que quand il tape (pantin.coups-temporaires),
     * joue le coup (poing, épée, hache...), garde sa pose un instant pour enchaîner, puis revient en fondu à la pose du joueur du
     * jeu et disparaît (pantin.retour-secondes).
     */
    public boolean coupsTemporairesActifs() {
        return actif() && !permanentActif() && plugin.getConfig().getBoolean("pantin.coups-temporaires", false);
    }

    /** Le squelette du pantin a-t-il ce geste (le sien ou celui du modèle des mouvements) ? */
    private boolean aCoup(String nom) {
        Modeles m = plugin.modeles();
        ModeleBB s = m == null ? null : m.modele(SQUELETTE);
        return s != null && (s.animations().containsKey(nom) || m.emprunter(s, nom) != null);
    }

    /**
     * (1.16.0) Prépare le pantin du joueur sur ce modèle, en veille, pour que son prochain geste parte sans délai : rend le
     * pantin prêt (en veille ou déjà en train de jouer sur ce modèle), ou null (pantins coupés, autre pantin en cours).
     */
    Modeles.Instance pret(Player p, String modele) {
        Modeles m = plugin.modeles();
        if (m == null || !actif() || p.isDead() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) return null;
        if (permanent(p)) {
            // (1.22.0) corps permanent : ses coups partent aussi au clic. Il prend le modèle des coups annoncés (sa classe),
            // comme il le prend à la première compétence, puis c'est lui qui les joue.
            String voulu = modele == null || modele.isBlank() ? SQUELETTE : modele;
            if (!voulu.equals(modelesPermanents.getOrDefault(p.getUniqueId(), SQUELETTE))) {
                modelesPermanents.put(p.getUniqueId(), voulu);
                porter(p);
            }
            return m.instance(p);
        }
        Map<String, ItemStack> pretes = peaux.get(p.getUniqueId());
        if (pretes == null) {
            preparer(p);
            pretes = peaux.getOrDefault(p.getUniqueId(), Map.of());
        }
        return m.preparerJoueur(p, modele == null || modele.isBlank() ? SQUELETTE : modele, new LinkedHashMap<>(pretes), tenue(p), null);
    }

    /**
     * (1.16.0) Annonce au mod client du joueur les coups que son pantin jouera s'il clique : le mod les fait partir dès le
     * clic, sans attendre le serveur. Voir {@link fr.vorace.api.VoraceAPI#annoncerCoups}.
     */
    public boolean annoncerCoups(Player p, String modele, List<Object[]> coups, int memoireMs, boolean pasSurBloc, boolean repeter) {
        ModClient mc = plugin.modClient();
        if (mc == null || !mc.predit(p)) return false;
        Modeles.Instance i = coups.isEmpty() ? null : pret(p, modele);
        return mc.annoncer(p, i, i == null ? List.of() : coups, memoireMs, pasSurBloc ? fr.vorace.mod.Protocole.PAS_SUR_BLOC : 0, repeter);
    }

    /** Coups normaux (pantin.coups-temporaires) : annonce au mod le coup que donnera le prochain clic du joueur. */
    void annoncerCoupTemporaire(Player p) {
        annoncerCoupTemporaire(p, false);
    }

    private void annoncerCoupTemporaire(Player p, boolean repeter) {
        if (!coupsTemporairesActifs()) return;   // un autre plugin (combos) annonce lui-même ses coups
        Modeles m = plugin.modeles();
        boolean possible = m != null && !p.isHandRaised() && !p.isDead() && p.getGameMode() != org.bukkit.GameMode.SPECTATOR
            && !p.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA))
            && !p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY)
            && !(m.instance(p) != null && !coupsTemporaires.contains(p.getUniqueId()));
        String voulu = null;
        if (possible) {
            String coup = coup(p.getInventory().getItemInMainHand());
            for (String n : new String[]{coup, "geste_main"}) if (aCoup(n)) { voulu = n; break; }
        }
        List<Object[]> coups = new java.util.ArrayList<>();
        if (voulu != null) coups.add(new Object[]{voulu, 0, -1});
        annoncerCoups(p, SQUELETTE, coups, 0, !plugin.getConfig().getBoolean("pantin.coups-temporaires-blocs", false), repeter);
    }

    /** Coup de bras sans pantin permanent : le pantin apparaît le temps du coup (voir {@link #coupsTemporairesActifs()}). */
    private void coupTemporaire(Player p, boolean gauche) {
        Modeles m = plugin.modeles();
        if (m == null || !coupsTemporairesActifs() || p.isHandRaised() || p.isDead()) return;
        if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY)) return;
        if (p.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA))) return;
        // une compétence joue déjà sur son pantin : elle continue
        if (m.instance(p) != null && !coupsTemporaires.contains(p.getUniqueId())) return;
        // miner ou poser un bloc n'est pas un coup (le bras se lève en boucle quand on mine) : seulement dans le vide ou sur
        // une créature, sauf pantin.coups-temporaires-blocs
        if (!plugin.getConfig().getBoolean("pantin.coups-temporaires-blocs", false)
            && p.getTargetBlockExact(5) != null && p.getTargetEntity(5) == null) return;
        String coup = coup(gauche ? p.getInventory().getItemInOffHand() : p.getInventory().getItemInMainHand());
        String voulu = null;
        for (String n : gauche ? new String[]{coup + "_gauche", coup, "geste_main_gauche", "geste_main"} : new String[]{coup, "geste_main"}) {
            if (aCoup(n)) { voulu = n; break; }
        }
        if (voulu == null) return;
        if (animer(p, SQUELETTE, voulu, false)) {
            coupsTemporaires.add(p.getUniqueId());
            annoncerCoupTemporaire(p, true);   // le mod a consommé l'annonce d'avant : voici le coup suivant
        }
    }

    /** Armure ou objets tenus changés : le pantin permanent se rhabille au tic suivant. */
    private void rhabillerPlusTard(Player p) {
        if (!permanent(p)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (permanent(p)) porter(p);
        }, 1);
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void armureChangee(com.destroystokyo.paper.event.player.PlayerArmorChangeEvent e) {
        rhabillerPlusTard(e.getPlayer());
    }

    private final Map<UUID, Boolean> invisiblesAvant = new HashMap<>();

    private static final EquipmentSlot[] ARMURE = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /**
     * Armure portée par le joueur, à poser sur son pantin : pour chaque pièce, les couches de {@link ArmuresPantin}
     * (cuir teint de sa couleur, éclat si enchantée). Une pièce sans modèle d'équipement connu (citrouille, tête...) est
     * ignorée.
     */
    java.util.List<Map.Entry<String, ItemStack>> armure(Player p) {
        java.util.List<Map.Entry<String, ItemStack>> l = new java.util.ArrayList<>();
        if (!plugin.getConfig().getBoolean("pantin.armure", true) || plugin.objets() == null) return l;
        java.util.List<String> connus = plugin.modeles() == null ? ArmuresPantin.VANILLE : plugin.modeles().armuresPantin();
        org.bukkit.configuration.ConfigurationSection en3d = plugin.getConfig().getConfigurationSection("pantin.armures-3d");
        boolean garderPlat = plugin.getConfig().getBoolean("pantin.armures-3d-plat", true);
        java.util.Set<String> courtes = plugin.modeles() == null ? new java.util.HashSet<>(ArmuresPantin.VANILLE) : plugin.modeles().manchesCourtes();
        for (EquipmentSlot e : ARMURE) {
            ItemStack porte = p.getEquipment().getItem(e);
            if (porte == null || porte.getType().isAir()) continue;
            String asset = asset(porte);
            // pièce d'armure en volume : un .bbmodel au squelette du joueur (pantin.armures-3d)
            boolean volume = asset != null && en3d != null && en3d.isString(asset) && piecesEnVolume(l, en3d.getString(asset), e, porte);
            if (asset != null && connus.contains(asset) && (!volume || garderPlat)) {
                for (ArmuresPantin.Couche c : ArmuresPantin.couches(Map.of(e.name(), asset), courtes)) l.add(Map.entry(c.os(), objetArmure(c, porte)));
            } else if (e == EquipmentSlot.HEAD && asset == null) {
                // casque 3D d'objet (vorace-item), citrouille, tête : posé sur la tête du pantin comme le jeu le fait
                l.add(Map.entry(Modeles.TETE + "peau_tete", porte.clone()));
            }
        }
        // cape dans le dos (posée par un plugin d'objets, voir cape(Player, ItemStack)) : sur le haut du tronc
        ItemStack cape = cape(p);
        if (cape != null && plugin.getConfig().getBoolean("pantin.cape", true)) l.add(Map.entry(Modeles.DOS + "peau_corps_haut", cape));
        return l;
    }

    /** Objet affiché de la cape d'un joueur, gardé avec ses données (il la retrouve en se reconnectant). */
    public static final org.bukkit.NamespacedKey CAPE = new org.bukkit.NamespacedKey("vorace", "cape");

    /** La cape portée par le joueur (objet affiché, modèle dans le repère du haut du tronc), ou null. */
    public static ItemStack cape(Player p) {
        byte[] b = p.getPersistentDataContainer().get(CAPE, org.bukkit.persistence.PersistentDataType.BYTE_ARRAY);
        if (b == null || b.length == 0) return null;
        try {
            return ItemStack.deserializeBytes(b);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Pose ou retire (null, air) la cape du pantin d'un joueur. L'objet est seulement affiché : son modèle est dans le
     * repère du haut du tronc (pivot en 8, 8, 8 ; accroche aux épaules en Modeles.ACCROCHE_CAPE). Le pantin est rhabillé.
     */
    public void cape(Player p, ItemStack objet) {
        if (objet == null || objet.getType().isAir()) p.getPersistentDataContainer().remove(CAPE);
        else p.getPersistentDataContainer().set(CAPE, org.bukkit.persistence.PersistentDataType.BYTE_ARRAY, objet.clone().serializeAsBytes());
        rhabillerPlusTard(p);
    }

    /** Groupe du .bbmodel d'une armure en volume qui contient les os de chaque pièce. */
    private static String groupePiece(EquipmentSlot e) {
        return switch (e) {
            case HEAD -> "casque";
            case CHEST -> "plastron";
            case LEGS -> "jambieres";
            default -> "bottes";
        };
    }

    /**
     * Pièce d'armure en volume : le .bbmodel {@code modele} (copie du squelette du joueur, mêmes os et mêmes pivots) range
     * ses os par pièce dans des groupes « casque », « plastron », « jambieres », « bottes » ; chaque os qui a des cubes est
     * posé sur l'os du pantin de même nom (« peau_bras_droit_haut »...). Faux si le modèle ou le groupe manque.
     */
    private boolean piecesEnVolume(java.util.List<Map.Entry<String, ItemStack>> l, String modele, EquipmentSlot e, ItemStack porte) {
        ModeleBB m = plugin.modeles() == null ? null : plugin.modeles().modele(modele);
        if (m == null || plugin.objets() == null) return false;
        String groupe = groupePiece(e);
        boolean trouve = false;
        for (int k = 0; k < m.parties().size(); k++) {
            ModeleBB.Partie pa = m.parties().get(k);
            if (!pa.visible() || pa.nom() == null || !dansGroupe(m, k, groupe)) continue;
            ItemStack o = plugin.objets().objetVisuel(GenerateurModeles.idPartie(m.id(), k)).clone();
            org.bukkit.inventory.meta.ItemMeta meta = o.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(Modeles.ECHELLE_PIECE, org.bukkit.persistence.PersistentDataType.FLOAT, (float) pa.echelle());
                if (!porte.getEnchantments().isEmpty()) meta.setEnchantmentGlintOverride(true);
                o.setItemMeta(meta);
            }
            l.add(Map.entry(pa.nom(), o));
            trouve = true;
        }
        return trouve;
    }

    /** L'os k est-il rangé (à n'importe quelle profondeur) dans le groupe de ce nom ? */
    private static boolean dansGroupe(ModeleBB m, int k, String groupe) {
        for (int i = m.parties().get(k).parent(); i >= 0; i = m.parties().get(i).parent()) {
            if (groupe.equalsIgnoreCase(m.parties().get(i).nom())) return true;
        }
        return false;
    }

    /** Os où le pantin tient ses objets (squelette « joueur » : au bout des avant-bras). */
    public static final String MAIN_DROITE = Modeles.MAIN + "poing_droit", MAIN_GAUCHE = Modeles.MAIN_G + "poing_gauche";

    /** Clé posée par vorace-item sur une arme portée par paire (armes de poing) : montrée dans les deux mains. */
    public static final org.bukkit.NamespacedKey PAIRE = new org.bukkit.NamespacedKey("voraceitem", "paire");

    /**
     * Objets tenus, à mettre dans les mains du pantin comme le jeu les tient (même placement qu'à la troisième
     * personne) : main droite, main gauche ; une arme « par paire » sans rien dans l'autre main va dans les deux.
     */
    java.util.List<Map.Entry<String, ItemStack>> mains(Player p) {
        java.util.List<Map.Entry<String, ItemStack>> l = new java.util.ArrayList<>();
        if (!plugin.getConfig().getBoolean("pantin.objets-en-main", true)) return l;
        ItemStack droite = p.getInventory().getItemInMainHand(), gauche = p.getInventory().getItemInOffHand();
        boolean d = droite != null && !droite.getType().isAir(), g = gauche != null && !gauche.getType().isAir();
        // pantin permanent : les deux mains ont toujours leur objet (de l'air si elles sont vides), pour que changer d'objet
        // ne fasse que changer l'objet affiché, sans refaire tout le pantin (il disparaissait un instant)
        boolean toujours = permanent(p);
        // (1.26.1) arme qu'on rengaine : encore dans la main jusqu'à ce que le geste la pose au fourreau
        Object[] rg = toujours ? rengaine(p) : null;
        if (rg != null && prise(droite) == null) { droite = (ItemStack) rg[0]; d = true; }
        // (1.26.2) arme qu'on dégaine : encore rangée tant que la main ne l'a pas prise
        if (toujours && d && degaine(p) == p.getInventory().getHeldItemSlot()) { droite = new ItemStack(Material.AIR); d = false; }
        // arc que le joueur bande : dessiné tendu dans la main de son pantin (un affichage d'objet reste sinon au repos)
        if (p.isHandRaised() && p.getActiveItem().getType() == Material.BOW) {
            if (p.getActiveItemHand() == EquipmentSlot.OFF_HAND) { if (g) gauche = ObjetsCaches.tendu(gauche); }
            else if (d) droite = ObjetsCaches.tendu(droite);
        }
        // orbe : elle flotte à côté du joueur au lieu d'être dans sa main, et même quand elle est seulement dans la barre
        // d'objets (Antoine, 8 déc. : « elle flotte tout le temps »)
        ItemStack orbe = null;
        if (toujours && plugin.getConfig().getBoolean("pantin.orbe-flottante", true)) {
            if (d && "orbe".equals(prise(droite))) orbe = droite;
            else for (int k = 0; k < 9 && orbe == null; k++) {
                ItemStack o = p.getInventory().getItem(k);
                if ("orbe".equals(prise(o))) orbe = o;
            }
        }
        boolean orbite = orbe != null && orbe == droite;
        // gants : la main vide les garde (on ne retire pas ses gants en changeant d'objet), au repos
        if (toujours && !d) {
            for (int k = 0; k < 9; k++) {
                ItemStack o = p.getInventory().getItem(k);
                if ("poings".equals(prise(o)) && o.getAmount() > 0) { droite = o; d = true; break; }
            }
        }
        // livre : ouvert dès qu'il est en main
        if (d && "livre".equals(prise(droite))) droite = ObjetsCaches.avecDrapeau(droite, ObjetsCaches.OUVERT);
        if (d && !orbite) l.add(Map.entry(MAIN_DROITE, droite.clone()));
        else if (toujours) l.add(Map.entry(MAIN_DROITE, new ItemStack(Material.AIR)));
        if (toujours) l.add(Map.entry(Modeles.ORBITE + "peau_corps_bas", orbe != null ? orbe.clone() : new ItemStack(Material.AIR)));
        if (g) l.add(Map.entry(MAIN_GAUCHE, gauche.clone()));
        else if (d && droite.hasItemMeta() && droite.getItemMeta().getPersistentDataContainer().has(PAIRE)
            && plugin.getConfig().getBoolean("pantin.paires", true)) l.add(Map.entry(MAIN_GAUCHE, droite.clone()));
        else if (toujours) l.add(Map.entry(MAIN_GAUCHE, new ItemStack(Material.AIR)));
        return l;
    }

    /** Modèle d'équipement d'une pièce d'armure (« minecraft:iron »), ou null. */
    static String asset(ItemStack it) {
        if (it == null || it.getType().isAir()) return null;
        try {
            org.bukkit.inventory.meta.ItemMeta meta = it.getItemMeta();
            if (meta != null && meta.hasEquippable()) {
                // composant posé par un plugin : son modèle d'équipement ; sans modèle, l'objet se porte tel quel sur la tête
                // (casque 3D de vorace-item sur un iron_helmet) : pas de dessin d'armure
                if (meta.getEquippable().getModel() != null) return meta.getEquippable().getModel().toString();
                if (meta.hasItemModel()) return null;
            }
        } catch (Throwable ignore) {
            // API sans composant equippable : on se sert du nom de l'objet
        }
        String n = it.getType().name();
        if (n.equals("TURTLE_HELMET")) return "minecraft:turtle_scute";
        if (!(n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS"))) return null;
        String mat = n.substring(0, n.lastIndexOf('_'));
        return switch (mat) {
            case "LEATHER" -> "minecraft:leather";
            case "CHAINMAIL" -> "minecraft:chainmail";
            case "IRON" -> "minecraft:iron";
            case "GOLDEN" -> "minecraft:gold";
            case "DIAMOND" -> "minecraft:diamond";
            case "NETHERITE" -> "minecraft:netherite";
            default -> null;
        };
    }

    private ItemStack objetArmure(ArmuresPantin.Couche c, ItemStack porte) {
        ItemStack o = plugin.objets().objetVisuel(c.id());
        if (c.teinte()) {
            o = o.withType(Material.LEATHER_HORSE_ARMOR);
            if (o.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm) {
                org.bukkit.Color couleur = porte.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta pm ? pm.getColor()
                    : org.bukkit.Color.fromRGB(0xA06540);
                lm.setColor(org.bukkit.Color.fromRGB(MarqueSoi.eviter(couleur.asRGB())));
                o.setItemMeta(lm);
            }
        }
        if (!porte.getEnchantments().isEmpty()) {
            org.bukkit.inventory.meta.ItemMeta meta = o.getItemMeta();
            if (meta != null) {
                meta.setEnchantmentGlintOverride(true);
                o.setItemMeta(meta);
            }
        }
        return o;
    }

    private static final EquipmentSlot[] EMPLACEMENTS = {EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
        EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Armure que le joueur lui-même ne doit plus voir sur son vrai corps invisible (son pantin la porte). */
    private static final EquipmentSlot[] ARMURE_SOI = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /**
     * Le vrai joueur disparaît pour les autres (corps invisible, équipement vide envoyé à ceux qui le voient). Pour
     * lui-même, son armure de corps disparaît aussi (en F5 elle flotterait autour du pantin) ; ses mains ne changent pas.
     */
    private void cacher(Player p) {
        // (1.19.0) corps dessiné par le mod : c'est le mod qui cache le vrai joueur, à l'image près, tant qu'il dessine son
        // corps animé. Le serveur ne le rend plus invisible et ne vide plus son équipement chez les autres.
        Modeles mo = plugin.modeles();
        Modeles.Instance inst = mo == null ? null : mo.instance(p);
        if (inst != null && inst.corpsParLeMod()) return;
        cacherCorps(p);
        cacherSoi(p);
    }

    /** Ce que le joueur voit sur lui pendant une animation : ni armure (sauf corps fantôme) ni objets en main. */
    private void cacherSoi(Player p) {
        if (!plugin.getConfig().getBoolean("pantin.cacher-joueur", true)) return;
        ItemStack vide = new ItemStack(Material.AIR);
        if (caches != null && caches.actif() && plugin.getConfig().getBoolean("pantin.cacher-objets-soi", true)) caches.cacherSoi(p);
        else if (!armureInventaire()) for (EquipmentSlot e : ARMURE_SOI) p.sendEquipmentChange(p, e, vide);
    }

    /** Fin d'une animation d'un pantin permanent : il revoit ses objets en main ; son corps reste caché. */
    private void montrerSoi(Player p) {
        if (caches != null && caches.cache(p)) caches.montrerSoi(p);
        else if (!armureInventaire()) for (EquipmentSlot e : ARMURE_SOI) p.sendEquipmentChange(p, e, p.getEquipment().getItem(e));
        envoyerPaire(p);
    }

    /** Le vrai corps du joueur disparaît (pour les autres et, fantôme, pour lui) ; les autres ne voient plus son équipement. */
    private void cacherCorps(Player p) {
        if (!plugin.getConfig().getBoolean("pantin.cacher-joueur", true)) return;
        // pendant une caméra de cinéma le joueur est spectateur, donc invisible pour le jeu : ce n'est pas son état à lui
        boolean cinema = p.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA));
        invisiblesAvant.putIfAbsent(p.getUniqueId(), !cinema && p.getGameMode() != org.bukkit.GameMode.SPECTATOR && p.isInvisible());
        // invisible seulement dans les paquets (les monstres le voient toujours) ; à défaut, invisible pour le serveur
        if (fantomes != null && fantomes.actif()) fantomes.cacher(p);
        else p.setInvisible(true);
        ItemStack vide = new ItemStack(Material.AIR);
        for (Player autre : p.getWorld().getPlayers()) {
            if (autre == p || autre.getLocation().distanceSquared(p.getLocation()) > 128 * 128) continue;
            for (EquipmentSlot e : EMPLACEMENTS) autre.sendEquipmentChange(p, e, vide);
        }
        // les copies envoyées aux autres restent vides tant qu'il est caché (ObjetsCaches) ; chez lui, voir cacherSoi
        if (caches != null && caches.actif()) caches.cacherAutres(p);
    }

    private ObjetsCaches caches;
    private Fantomes fantomes;

    /**
     * Le corps fantôme est en place et le pack efface l'armure du vrai corps dans le monde : l'armure reste envoyée au joueur
     * (il la voit dans son inventaire). Sinon elle lui est envoyée sans modèle porté tant que son pantin le remplace.
     */
    boolean armureInventaire() {
        return fantomes != null && fantomes.actif() && armuresDansPack;
    }

    /** Le pack en service a été construit avec les armures portées effacées dans le monde (voir {@link #armuresVoulues()}). */
    private volatile boolean armuresDansPack;

    /**
     * Le pack doit-il effacer les armures portées dans le monde (shader des armures, dessins marqués) ? Seulement avec le
     * pantin permanent : chaque joueur a alors son pantin, qui porte la sienne. Sans lui, les joueurs sont dessinés par le
     * jeu presque tout le temps : les effacer leur retirerait leur armure à tous.
     */
    public boolean armuresVoulues() {
        return permanentActif() && plugin.getConfig().getBoolean("pantin.fantome.actif", true)
            && plugin.getConfig().getBoolean("pantin.fantome.shader", true)
            && plugin.getConfig().getBoolean("pantin.fantome.armure-inventaire", true);
    }

    /** Appelé à chaque construction du pack : ce pack efface (ou non) les armures portées dans le monde. */
    public void armuresDansPack(boolean oui) {
        armuresDansPack = oui;
        if (caches != null) caches.garderArmureSoi(armureInventaire());
    }

    /** Le pack en service correspond-il au réglage actuel (faux : à reconstruire, /vorace reload puis /vorace envoyer tous) ? */
    public boolean packAJour() {
        return armuresDansPack == armuresVoulues();
    }

    public Fantomes fantomes() {
        return fantomes;
    }

    private Montures montures;

    /** Morceaux montés sur le joueur chez les clients seulement (null : vrais passagers). */
    public Montures montures() {
        return montures;
    }

    /** Après la couche paquets de Vorace : ce que le joueur voit sur lui pendant une animation, armes par paire. */
    public void brancherObjetsCaches() {
        if (plugin.getConfig().getBoolean("pantin.fantome.actif", true)) {
            Fantomes f = new Fantomes(plugin);
            f.lointain(this::lointain);
            if (f.demarrer()) fantomes = f;
        }
        if (plugin.getConfig().getBoolean("pantin.monter-par-paquets", true)) {
            Montures m = new Montures(plugin);
            if (m.demarrer()) montures = m;
        }
        demarrerPermanent();
        ObjetsCaches c = new ObjetsCaches(plugin);
        if (!c.demarrer()) return;
        c.garderArmureSoi(armureInventaire());
        c.lointain(this::lointain);
        caches = c;
        // filet : un joueur qui n'est plus caché par son pantin revoit tout ce qu'il porte
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (caches.cache(p) && !invisiblesAvant.containsKey(p.getUniqueId())) {
                    caches.montrer(p);
                    renvoyerEquipement(p, true);
                }
                // l'inventaire change aussi sans événement (mode combat, plugins) : la paire suit
                envoyerPaire(p, false);
            }
        }, 20, 10);
        // réparation : objets abîmés par une copie revenue du client en mode créatif (versions 1.4.3 à 1.4.5)
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) reparer(p);
        }, 40, 40);
    }

    /** Remet d'aplomb les objets de l'inventaire d'un joueur marqués par Vorace (armure invisible, casque posé...). */
    public void reparer(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        boolean change = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack r = ObjetsCaches.reparer(inv.getItem(i));
            if (r != null) {
                inv.setItem(i, r);
                change = true;
            }
        }
        if (change) plugin.getLogger().info("Objets réparés chez " + p.getName() + " (copies de l'animation revenues en mode créatif)");
    }

    private void montrer(Player p) {
        coupsTemporaires.remove(p.getUniqueId());
        if (permanent(p) && p.isOnline()) {
            // vue « pantin » : ses objets restent dans les mains du pantin, la main du jeu reste cachée
            if (vueMainDuJeu) montrerSoi(p);
            else envoyerPaire(p);
            return;
        }
        montrerTout(p);
    }

    private void montrerTout(Player p) {
        Boolean avant = invisiblesAvant.remove(p.getUniqueId());
        if (avant == null || !p.isOnline()) return;
        if (fantomes != null && fantomes.cache(p)) fantomes.montrer(p);
        else p.setInvisible(avant);
        // D'abord retirer le joueur des entités cachées : les paquets d'équipement partent sur le fil réseau, où
        // l'écoute d'ObjetsCaches vide tout ce qui concerne une entité encore cachée. Renvoyés avant, le premier
        // (la main droite) arrivait souvent vide chez les autres et l'arme restait invisible jusqu'au changement suivant.
        boolean etaitCache = caches != null && caches.cache(p);
        if (caches != null) caches.montrerAutres(p);
        if (etaitCache) caches.montrerSoi(p);
        renvoyerEquipement(p, true);
        if (!etaitCache) for (EquipmentSlot e : ARMURE_SOI) p.sendEquipmentChange(p, e, p.getEquipment().getItem(e));
        envoyerPaire(p);
        // filet : les deux mains encore une fois au tick suivant, si aucune animation n'a repris entre-temps
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || invisiblesAvant.containsKey(p.getUniqueId())) return;
            for (Player autre : p.getWorld().getPlayers()) {
                if (autre == p || autre.getLocation().distanceSquared(p.getLocation()) > 128 * 128) continue;
                autre.sendEquipmentChange(p, EquipmentSlot.HAND, p.getEquipment().getItem(EquipmentSlot.HAND));
                autre.sendEquipmentChange(p, EquipmentSlot.OFF_HAND, p.getEquipment().getItem(EquipmentSlot.OFF_HAND));
            }
            envoyerPaire(p);
        }, 1L);
    }

    /** L'équipement réel du joueur, renvoyé aux autres joueurs (à 128 blocs si {@code proches}). */
    private void renvoyerEquipement(Player p, boolean proches) {
        for (Player autre : p.getWorld().getPlayers()) {
            if (autre == p || proches && autre.getLocation().distanceSquared(p.getLocation()) > 128 * 128) continue;
            for (EquipmentSlot e : EMPLACEMENTS) autre.sendEquipmentChange(p, e, p.getEquipment().getItem(e));
        }
    }

    // ------------------------------------------------------------------ événements

    /**
     * Pendant une caméra de cinéma, Maj ne détache pas le joueur de la caméra (le serveur la lui redonnait aussitôt, d'où
     * de petits à-coups).
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST, ignoreCancelled = true)
    public void maj(org.bukkit.event.player.PlayerToggleSneakEvent e) {
        if (e.isSneaking() && e.getPlayer().getGameMode() == org.bukkit.GameMode.SPECTATOR
            && e.getPlayer().getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA))) {
            e.setCancelled(true);
        }
    }

    private static final org.bukkit.NamespacedKey FIGE = new org.bukkit.NamespacedKey("vorace", "cinema_fige");

    /** Caméra de cinéma : le joueur reste monté sur la caméra (Maj ne le fait pas descendre). */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST)
    public void descenteCinema(org.bukkit.event.entity.EntityDismountEvent e) {
        if (e.getEntity() instanceof Player p && p.getPersistentDataContainer().has(new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA))
            && p.isOnline() && !p.isDead()) {
            e.setCancelled(true);
        }
    }

    /** Caméra de cinéma : vitesse de marche et saut à zéro (modificateurs d'attributs, retirés ensuite). */
    static void figerMouvements(Player p, boolean oui) {
        for (org.bukkit.attribute.Attribute a : new org.bukkit.attribute.Attribute[]{org.bukkit.attribute.Attribute.MOVEMENT_SPEED,
            org.bukkit.attribute.Attribute.JUMP_STRENGTH}) {
            org.bukkit.attribute.AttributeInstance i = p.getAttribute(a);
            if (i == null) continue;
            i.removeModifier(FIGE);
            if (oui) i.addModifier(new org.bukkit.attribute.AttributeModifier(FIGE, -1, org.bukkit.attribute.AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                org.bukkit.inventory.EquipmentSlotGroup.ANY));
        }
    }

    /** Arrêt du serveur pendant une caméra de cinéma : le joueur retrouve son mode de jeu à sa connexion. */
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
    public void retourCinema(PlayerJoinEvent e) {
        figerMouvements(e.getPlayer(), false);
        org.bukkit.NamespacedKey cle = new org.bukkit.NamespacedKey(plugin, Modeles.CLE_CAMERA);
        String mode = e.getPlayer().getPersistentDataContainer().get(cle, org.bukkit.persistence.PersistentDataType.STRING);
        if (mode == null) return;
        e.getPlayer().getPersistentDataContainer().remove(cle);
        // caméra par paquet interrompue : plus intouchable, vol rendu
        e.getPlayer().setInvulnerable(false);
        if (e.getPlayer().getFlySpeed() <= 0f) e.getPlayer().setFlySpeed(0.1f);
        try {
            e.getPlayer().setGameMode(org.bukkit.GameMode.valueOf(mode));
        } catch (IllegalArgumentException ignore) {
            e.getPlayer().setGameMode(org.bukkit.GameMode.SURVIVAL);
        }
    }

    @EventHandler
    public void arrivee(PlayerJoinEvent e) {
        if (!actif() || !plugin.getConfig().getBoolean("pantin.preparer-a-la-connexion", true)) return;
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) preparer(p); }, 40);
    }

    /** Joueurs morts dont le corps animé s'effondre encore (1.23.0). */
    private final java.util.Set<UUID> mourants = ConcurrentHashMap.newKeySet();
    /** Durée de la chute du corps à la mort (tics) : l'animation « mort » dure 1,4 s. */
    static final int TICS_MORT = 30;

    /**
     * Mort : le pantin s'arrête (ses morceaux sont des passagers du joueur). (1.23.0) Corps dessiné par le mod : il joue d'abord
     * sa mort (« mort », ou celle de son arme : il tombe en avant, en arrière, à genoux sur son arme), puis il s'en va.
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
    public void mort(org.bukkit.event.entity.PlayerDeathEvent e) {
        Player p = e.getEntity();
        Modeles m = plugin.modeles();
        if (permanent(p) && corpsParLeMod(p) && m != null && plugin.getConfig().getBoolean("pantin.permanent.mort-animee", true)
            && m.aGeste(p, "mort") && m.mourirJoueur(p, TICS_MORT)) {
            mourants.add(p.getUniqueId());
            gestes.remove(p.getUniqueId());
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                mourants.remove(p.getUniqueId());
                if (permanent(p) && (p.isDead() || !p.isOnline())) lacher(p);
            }, TICS_MORT + 1L);
            return;
        }
        if (permanent(p)) lacher(p);
        else if (m != null) m.arreterJoueur(p);
    }

    /** Changement de monde : le pantin permanent est refait dans le nouveau monde (la tâche le remet). */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void mondePermanent(org.bukkit.event.player.PlayerChangedWorldEvent e) {
        if (permanent(e.getPlayer())) lacher(e.getPlayer());
    }

    @EventHandler
    public void depart(PlayerQuitEvent e) {
        coupsTemporaires.remove(e.getPlayer().getUniqueId());
        pairesMontrees.remove(e.getPlayer().getUniqueId());
        dernieresPaires.remove(e.getPlayer().getUniqueId());
        if (caches != null) caches.oublier(e.getPlayer());
        permanents.remove(e.getPlayer().getUniqueId());
        vues.remove(e.getPlayer().getUniqueId());
        lointains.remove(e.getPlayer().getEntityId());
        gestes.remove(e.getPlayer().getUniqueId());
        combos.remove(e.getPlayer().getUniqueId());
        mourants.remove(e.getPlayer().getUniqueId());
        sansPermanent.remove(e.getPlayer().getUniqueId());
        modelesPermanents.remove(e.getPlayer().getUniqueId());
        if (plugin.modeles() != null) plugin.modeles().arreterJoueur(e.getPlayer());
        montrerTout(e.getPlayer());
        invisiblesAvant.remove(e.getPlayer().getUniqueId());
        peaux.remove(e.getPlayer().getUniqueId());
        etats.remove(e.getPlayer().getUniqueId());
    }
}

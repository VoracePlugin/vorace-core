package fr.vorace.api;

import fr.vorace.Vorace;
import fr.vorace.objets.DefinitionObjet;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Accès simple aux objets de Vorace depuis un autre plugin.
 * <pre>
 * ItemStack epee = VoraceAPI.objet("epee_rubis", 1);
 * String id = VoraceAPI.id(joueur.getInventory().getItemInMainHand());
 * ItemDisplay chaise = VoraceAPI.poserMeuble("chaise", bloc, 90f);
 * </pre>
 */
public final class VoraceAPI {

    private static Vorace plugin;

    private VoraceAPI() {}

    public static void initialiser(Vorace p) { plugin = p; }

    /** Fabrique un objet Vorace, ou null s'il n'existe pas. */
    public static ItemStack objet(String id, int quantite) {
        return plugin == null ? null : plugin.objets().fabriquer(id, quantite);
    }

    /** Identifiant Vorace de cet objet, ou null si ce n'est pas un objet Vorace. */
    public static String id(ItemStack objet) {
        return plugin == null ? null : plugin.objets().id(objet);
    }

    /** Tous les identifiants d'objets. */
    public static List<String> ids() {
        return plugin == null ? List.of() : plugin.objets().toutes().stream().map(d -> d.id()).toList();
    }

    /** Identifiant du meuble Vorace lié à cette entité (le meuble ou sa hitbox), ou null. */
    public static String meuble(Entity e) {
        if (plugin == null || plugin.meubles() == null) return null;
        ItemDisplay d = plugin.meubles().depuisEntite(e);
        return d == null ? null : plugin.meubles().id(d);
    }

    /** Pose un meuble sans vérification (place, protections). Renvoie son entité, ou null si ce n'est pas un meuble. */
    public static ItemDisplay poserMeuble(String id, Block origine, float yaw) {
        if (plugin == null || plugin.meubles() == null) return null;
        DefinitionObjet d = plugin.objets().definition(id);
        return d == null || d.meuble() == null ? null : plugin.meubles().creer(d, origine, yaw);
    }

    /** Casse un meuble (sans le rendre). */
    public static boolean retirerMeuble(Entity e) {
        if (plugin == null || plugin.meubles() == null) return false;
        ItemDisplay d = plugin.meubles().depuisEntite(e);
        return d != null && plugin.meubles().casser(null, d, false);
    }

    /** Identifiant du bloc Vorace à cet endroit, ou null. */
    public static String bloc(Block b) {
        return plugin == null || plugin.blocs() == null ? null : plugin.blocs().id(b);
    }

    /** Pose un bloc Vorace sans vérification. Faux si ce n'est pas un bloc. */
    public static boolean poserBloc(String id, Block b) {
        if (plugin == null || plugin.blocs() == null) return false;
        DefinitionObjet d = plugin.objets().definition(id);
        return d != null && d.bloc() != null && plugin.blocs().placer(b, id);
    }

    // ------------------------------------------------------------------ glyphes (0.5)

    /** Caractère d'un glyphe (à mettre dans n'importe quel texte), ou null. Pensez au blanc (§f) devant si le texte est coloré. */
    public static String glyphe(String id) {
        if (plugin == null || plugin.glyphes() == null) return null;
        fr.vorace.glyphes.Glyphes.Glyphe g = plugin.glyphes().glyphe(id);
        return g == null ? null : g.texte();
    }

    /** Glyphe en composant Adventure (déjà en blanc), ou null. */
    public static net.kyori.adventure.text.Component glypheComposant(String id) {
        return plugin == null || plugin.glyphes() == null ? null : plugin.glyphes().composant(id);
    }

    /** Texte qui décale la suite de n pixels (négatif = vers la gauche). */
    public static String decalage(int pixels) {
        return fr.vorace.glyphes.GenerateurGlyphes.decalage(pixels);
    }

    /** Titre de menu avec un fond personnalisé (glyphe « fond-menu: true »). */
    public static net.kyori.adventure.text.Component titreMenu(String fond, net.kyori.adventure.text.Component titre) {
        return plugin == null || plugin.glyphes() == null ? titre : plugin.glyphes().titreMenu(fond, titre);
    }

    /** Remplace les raccourcis d'emojis (« :coeur: ») que ce joueur a le droit d'utiliser. */
    public static net.kyori.adventure.text.Component emojis(Player joueur, net.kyori.adventure.text.Component texte) {
        return plugin == null || plugin.glyphes() == null ? texte : plugin.glyphes().remplacer(joueur, texte);
    }

    // ------------------------------------------------------------------ modèles animés (0.6)

    /**
     * Relit les modèles animés, objets et glyphes depuis le disque puis refait le pack : à appeler après avoir copié des
     * fichiers dans plugins/Vorace (un plugin qui pose ses modèles après le démarrage de Vorace).
     */
    public static void rechargerModeles() {
        if (plugin == null) return;
        plugin.rechargerSources();
        plugin.reconstruire(null);
    }

    /** Pose un modèle animé (fichier modeles-animes/<id>.bbmodel) ; renvoie son entité de base, ou null. */
    public static Entity poserModele(String id, org.bukkit.Location ou, float yaw, String animation) {
        if (plugin == null || plugin.modeles() == null) return null;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().poser(id, ou, yaw, animation);
        return i == null ? null : i.base();
    }

    /** Un mob porte le modèle (il devient invisible, « repos », « marche », « attaque », « degat », « mort » sont joués tout seuls). */
    public static boolean attacherModele(org.bukkit.entity.LivingEntity mob, String id) {
        return plugin != null && plugin.modeles() != null && plugin.modeles().attacher(mob, id) != null;
    }

    /**
     * Un mob devient le double d'un joueur (Clone d'ombre) : son skin, son armure et ce qu'il tient, sur le modèle {@code modele} au
     * squelette du pantin (null : celui de Vorace). Le mob devient invisible ; {@code animation} (ou null) est jouée en boucle.
     */
    public static boolean attacherDouble(org.bukkit.entity.LivingEntity mob, org.bukkit.entity.Player joueur, String modele, String animation) {
        return plugin != null && plugin.pantins() != null && plugin.pantins().double_(mob, joueur, modele, animation);
    }

    /** Joue une animation sur le modèle de cette entité (base posée ou mob). Faux si pas de modèle ou animation inconnue. */
    public static boolean jouerAnimation(Entity base, String animation, boolean boucle) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        return i != null && i.jouer(animation, boucle);
    }

    /**
     * Joue une animation par-dessus celle en cours : seuls les os qu'elle anime changent (attaquer en marchant).
     * Faux si pas de modèle ou animation inconnue.
     */
    public static boolean jouerAnimationParDessus(Entity base, String animation, boolean boucle) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        return i != null && i.jouerParDessus(animation, boucle);
    }

    /** Agrandit le modèle de cette entité (1 = taille du .bbmodel, gardée avec le monde). Faux si pas de modèle. */
    public static boolean tailleModele(Entity base, float taille) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        if (i == null) return false;
        i.taille(taille);
        return true;
    }

    /**
     * Position actuelle d'un os du modèle (nom de Blockbench : « main_droite », « tag_nom », « mount »...),
     * pour y accrocher un objet, un passager ou des particules. Null si pas de modèle ou os inconnu.
     */
    public static org.bukkit.Location positionOs(Entity base, String os) {
        if (plugin == null || plugin.modeles() == null) return null;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        return i == null ? null : i.positionOs(os);
    }

    /**
     * Oriente les os de tête (« h_... », « head », « tete ») : degrés par rapport au corps, pitch positif = vers le bas.
     * Float.NaN rend la tête au regard du mob. Faux si pas de modèle.
     */
    public static boolean regardModele(Entity base, float yawRelatif, float pitch) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        if (i == null) return false;
        i.regard(yawRelatif, pitch);
        return true;
    }

    /** Identifiant du modèle animé de cette entité, ou null. */
    public static String modeleAnime(Entity base) {
        if (plugin == null || plugin.modeles() == null) return null;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        return i == null ? null : i.modele().id();
    }

    /** Retire le modèle (une base posée disparaît, un mob redevient visible). */
    public static boolean retirerModele(Entity base) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        if (i == null) return false;
        plugin.modeles().retirer(i);
        return true;
    }

    /** Seuls ces joueurs voient le modèle de cette entité (aucun joueur : tout le monde le revoit). Faux si pas de modèle. */
    public static boolean modeleVisiblePour(Entity base, Player... joueurs) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        if (i == null) return false;
        i.visiblePour(java.util.List.of(joueurs));
        return true;
    }

    /**
     * Cache (cache = vrai) ou remontre le modèle de cette entité à un seul joueur, les autres le voyant toujours (1.8.6).
     * Faux si l'entité n'a pas de modèle. Pensez aussi à cacher l'entité elle-même (Player#hideEntity) si elle est cliquable.
     */
    public static boolean modeleCachePour(Entity base, Player joueur, boolean cache) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        if (i == null) return false;
        i.cachePour(joueur, cache);
        return true;
    }

    // ------------------------------------------------------------------ paquets (0.7)

    /**
     * Écoute des paquets du jeu (rôle de ProtocolLib). Les noms sont les noms courts des classes du jeu, voir
     * {@code /vorace paquets journal}. Sans nom : tous les paquets de ce sens. L'écoute s'arrête toute seule quand
     * votre plugin s'arrête.
     * <pre>
     * VoraceAPI.ecouterPaquets(this, Sens.SORTANT, p -&gt; p.ecrire("dayTime", 6000L), "ClientboundSetTimePacket");
     * </pre>
     * @return l'abonnement (pour l'arrêter avec annuler()), ou null si la couche paquets est désactivée
     */
    public static fr.vorace.paquets.Abonnement ecouterPaquets(org.bukkit.plugin.Plugin votrePlugin, fr.vorace.paquets.Sens sens,
                                                              fr.vorace.paquets.EcouteurPaquet ecouteur, String... paquets) {
        if (plugin == null || plugin.paquets() == null) return null;
        return plugin.paquets().ecouter(votrePlugin, sens, ecouteur, paquets);
    }

    /** Envoie un paquet du jeu (objet net.minecraft...) au joueur ; les écoutes le voient passer. */
    public static void envoyerPaquet(Player joueur, Object paquet) {
        envoyerPaquet(joueur, paquet, true);
    }

    /** Envoie un paquet du jeu au joueur ; avec ecouteurs = faux, les écoutes ne le voient pas. */
    public static void envoyerPaquet(Player joueur, Object paquet, boolean ecouteurs) {
        if (plugin == null || plugin.paquets() == null) throw new IllegalStateException("couche paquets désactivée");
        plugin.paquets().envoyer(joueur, paquet, ecouteurs);
    }

    /** Fait comme si le joueur avait envoyé ce paquet au serveur. */
    public static void recevoirPaquet(Player joueur, Object paquet) {
        if (plugin == null || plugin.paquets() == null) throw new IllegalStateException("couche paquets désactivée");
        plugin.paquets().recevoir(joueur, paquet, true);
    }

    /** Vrai si la couche paquets fonctionne (config « paquets.actif »). */
    public static boolean paquetsActifs() {
        return plugin != null && plugin.paquets() != null;
    }

    // ------------------------------------------------------------------ mod client (1.16.0)

    /** Le jeu de ce joueur a-t-il le mod client de Vorace, avec la prédiction des coups permise (mod.prediction) ? */
    public static boolean aLeMod(Player joueur) {
        return plugin != null && plugin.modClient() != null && plugin.modClient().predit(joueur);
    }

    /**
     * Annonce au mod client du joueur les animations que son pantin jouera s'il clique (attaque) : le mod fait alors partir
     * le geste chez le joueur dès le clic, sans attendre la réponse du serveur, puis se recale quand le serveur joue la même
     * animation ({@link #animerJoueur}). Si le serveur ne la joue pas, le geste prédit s'efface au bout de 0,7 s.
     * Le pantin du joueur est gardé prêt (en veille) sur ce modèle. À rappeler à chaque fois que la suite change (après
     * chaque coup, changement d'arme, de mode) ; une annonce sert pour un seul clic.
     *
     * @param coups     chaque coup : {nom de l'animation (String), début (Integer, ms à partir de maintenant), fin (Integer,
     *                  ms à partir de maintenant ; négatif : sans limite), et (1.21.0, facultatif) le sort qu'il lance (Map,
     *                  voir {@link #lancerSortMod})} ; le premier dont la fenêtre contient le clic part
     * @param memoireMs un clic donné jusqu'à tant de ms avant le début du premier coup est retenu : il part à son début
     * @param pasSurBloc vrai : un clic sur un bloc (miner) ne lance rien
     * @return faux si le joueur n'a pas le mod, ou si son pantin n'a aucune de ces animations
     */
    public static boolean annoncerCoups(Player joueur, String modele, java.util.List<Object[]> coups, int memoireMs, boolean pasSurBloc) {
        return plugin != null && plugin.pantins() != null && plugin.pantins().annoncerCoups(joueur, modele, coups, memoireMs, pasSurBloc, true);
    }

    /**
     * (1.21.0) Ce joueur voit-il les sorts projetés dessinés par son mod (mod.dessin-sorts) ? Si oui, le plugin de combat ne
     * doit pas lui montrer ses propres modèles de sort (ils seraient en double).
     */
    public static boolean sortsParLeMod(Player observateur) {
        return plugin != null && plugin.modClient() != null && plugin.modClient().voitSorts(observateur);
    }

    /**
     * (1.21.0) Un sort projeté part : les joueurs qui ont le mod le dessinent eux-mêmes, en vol droit à vitesse fixe depuis
     * {@code depart} le long de {@code dir} (comme le plugin de combat doit le faire avancer). Le lanceur qui l'a déjà fait
     * partir au clic (sort annoncé avec son coup, voir {@link #annoncerCoups}) le reconnaît.
     *
     * @param sort style (foudre, faisceau...), couleur (0xRRGGBB ou « #RRGGBB »), taille, vitesse (blocs par tic), portee,
     *             rayon, delai (ms entre le clic et le départ), depart (blocs devant l'œil), traverse
     * @return son numéro pour {@link #finSortMod}, 0 si personne ne le dessine
     */
    public static int lancerSortMod(Player lanceur, java.util.Map<String, Object> sort, org.bukkit.Location depart, org.bukkit.util.Vector dir) {
        if (plugin == null || plugin.modClient() == null) return 0;
        return plugin.modClient().lancerSort(lanceur, fr.vorace.modeles.ModClient.sortDepuis(sort), depart, dir);
    }

    /**
     * (1.21.0) Un sort projeté s'arrête au point exact {@code ou}.
     *
     * @param genre 0 : bout de sa portée, 1 : un bloc, 2 : une cible ({@code cible})
     */
    public static void finSortMod(int id, org.bukkit.Location ou, int genre, org.bukkit.entity.Entity cible) {
        if (plugin != null && plugin.modClient() != null) plugin.modClient().finSort(id, ou, genre, cible);
    }

    // ------------------------------------------------------------------ mobs dessinés par le mod (1.29.0)

    /**
     * (1.29.0) Le mob a-t-il une cible ? Chez les joueurs qui ont le mod (0.11.0 et plus), les yeux de son modèle (cubes
     * « oeil », « eye », « yeux »...) luisent doucement tant qu'il l'a. Sans effet sur un mob sans modèle animé.
     */
    public static boolean aggroModele(Entity base, boolean aggro) {
        if (plugin == null || plugin.modeles() == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(base);
        if (i == null) return false;
        i.etatMod(aggro ? fr.vorace.mod.Protocole.AGGRO : 0);
        return true;
    }

    /**
     * (1.29.0) Annonce au sol la zone d'une attaque de mob : les joueurs proches qui ont le mod la voient se remplir, nette,
     * en pixels, épousant les marches, jusqu'au coup.
     *
     * @param id        0 pour une nouvelle zone ; le numéro rendu pour la mettre à jour (un cône qui suit encore sa cible)
     * @param forme     « cercle » (centré sur {@code centre}), « cone » (part de {@code centre} vers {@code direction},
     *                  ouvert de {@code largeur} degrés), « ligne » (part de {@code centre}, large de {@code largeur} blocs)
     * @param rayon     rayon du cercle, longueur du cône ou de la ligne (blocs)
     * @param couleur   0xRRGGBB
     * @param dureeTics temps du signal (la zone est pleine quand le coup tombe) ; {@code ecouleTics} déjà écoulés
     * @return son numéro, positif si tous les joueurs proches la voient dessinée par leur mod (les particules du plugin ne
     *         servent plus), négatif si certains ne la voient pas (garder les particules) ; 0 si personne ne la voit
     */
    public static int signalMob(int id, org.bukkit.Location centre, String forme, org.bukkit.util.Vector direction, double rayon,
                                double largeur, int couleur, int dureeTics, int ecouleTics) {
        if (plugin == null || plugin.modClient() == null) return 0;
        int f = forme == null ? fr.vorace.mod.Protocole.CERCLE : switch (forme.toLowerCase(java.util.Locale.ROOT)) {
            case "cone", "cône" -> fr.vorace.mod.Protocole.CONE;
            case "ligne" -> fr.vorace.mod.Protocole.LIGNE;
            default -> fr.vorace.mod.Protocole.CERCLE;
        };
        return plugin.modClient().signal(id, centre, f, direction, rayon, largeur, couleur, dureeTics, ecouleTics);
    }

    /**
     * (1.30.0) Un grand effet maison dessiné par le mod des joueurs proches (ultimes : « aube », « colosse », « tempete »,
     * « avatar »), en pixels comme les sorts.
     *
     * @param nom     le nom de l'effet
     * @param lieu    le point au sol (centre de la zone) ; si {@code suivie} n'est pas nul, l'effet la suit
     * @param dir     direction au sol (peut être nulle)
     * @param rayon   rayon de la zone (blocs)
     * @param duree   durée (secondes) : incantation de l'Aube, tempête, aura de l'Avatar
     * @param couleur 0xRRGGBB, ou -1 pour la couleur de l'effet
     * @return vrai si tous les joueurs proches le voient dessiné (les particules du plugin ne servent plus)
     */
    public static boolean effetMod(String nom, org.bukkit.Location lieu, org.bukkit.util.Vector dir, double rayon, double duree, int couleur,
                                   org.bukkit.entity.Entity suivie) {
        return plugin != null && plugin.modClient() != null && plugin.modClient().effet(nom, lieu, dir, rayon, duree, couleur, suivie);
    }

    /** (1.29.0) Fin d'une zone annoncée par {@link #signalMob} : le coup tombe ({@code frappe}), ou l'attaque est annulée. */
    public static void finSignalMob(int id, boolean frappe) {
        if (plugin != null && plugin.modClient() != null) plugin.modClient().finSignal(id, frappe);
    }

    /** Plus aucun coup prévu pour ce joueur : son mod ne prédit plus rien jusqu'à la prochaine annonce. */
    public static void annulerCoups(Player joueur) {
        if (plugin != null && plugin.pantins() != null) plugin.pantins().annoncerCoups(joueur, null, java.util.List.of(), 0, false, false);
    }

    // ------------------------------------------------------------------ pantins et réactions (1.4.0)

    /**
     * Le joueur joue une animation avec tout son corps et son vrai skin (pantin : le joueur est caché pendant
     * l'animation). {@code modele} : « joueur » (squelette de base) ou un modèle .bbmodel au même squelette, par exemple
     * un fichier par classe. Faux si le modèle ou l'animation n'existe pas, ou si les pantins sont coupés.
     */
    public static boolean animerJoueur(Player joueur, String modele, String animation) {
        return plugin != null && plugin.pantins() != null && plugin.pantins().jouer(joueur, modele, animation);
    }

        /**
     * Cape dans le dos du pantin d'un joueur (vue des autres et en F5) : {@code objet} est l'objet affiché, dont le modèle est
     * dessiné dans le repère du haut du tronc (pivot de l'os en 8, 8, 8 du modèle ; accroche aux épaules en 8 ; 15,2 ; 11,6).
     * Elle se soulève vers l'arrière quand il marche ou court. {@code null} ou de l'air : retirée. Gardée avec les données
     * du joueur. Sans pantin (pantin.permanent éteint), rien ne se voit.
     */
    public static void capePantin(Player joueur, ItemStack objet) {
        if (plugin == null || plugin.pantins() == null || joueur == null) return;
        plugin.pantins().cape(joueur, objet);
    }

/**
     * Tics à attendre avant que le coup de bras du pantin permanent de ce joueur porte (la lame tombée, le poing tendu) :
     * un plugin de combat applique les dégâts d'un coup normal à cet instant plutôt qu'au clic, quand l'arme monte encore.
     * À appeler pendant l'événement de dégâts du clic. 0 : pas de pantin permanent ou pas de coup à venir, dégâts tout de
     * suite. Poing 4, épée 5, hache 6, autre objet 5.
     */
    public static int ticsAvantImpact(Player joueur) {
        return plugin == null || plugin.pantins() == null ? 0 : plugin.pantins().ticsAvantImpact(joueur);
    }

    /** Comme {@link #animerJoueur(Player, String, String)}, en boucle jusqu'à {@link #arreterJoueur(Player)}. */
    public static boolean animerJoueurEnBoucle(Player joueur, String modele, String animation) {
        return plugin != null && plugin.pantins() != null && plugin.pantins().jouer(joueur, modele, animation, true);
    }

    /**
     * Le point que vise ce joueur (le torse de sa cible) : les apparitions lancées par son pantin dans les deux secondes
     * volent jusque-là au lieu de s'arrêter à deux blocs devant lui, et les pièces nommées « ..._tendu » (éclair, rayon)
     * s'allongent d'autant. {@code null} l'efface. À appeler juste avant {@link #animerJoueur(Player, String, String)}.
     */
    public static void viser(Player joueur, org.bukkit.Location cible) {
        if (plugin != null && plugin.modeles() != null) plugin.modeles().viser(joueur, cible);
    }

    /**
     * (1.13.1) Retient pendant {@code ms} les apparitions qui volent du pantin de ce joueur (sorts lancés), pas celles posées
     * sur un os : pour un plugin qui fait voler lui-même un vrai projectile, à l'endroit exact visé. 0 l'annule.
     */
    public static void retenirApparitions(Player joueur, long ms) {
        if (plugin != null && plugin.modeles() != null) plugin.modeles().retenirApparitions(joueur, ms);
    }

    /** Arrête l'animation du pantin du joueur (il redevient visible). */
    public static void arreterJoueur(Player joueur) {
        if (plugin != null && plugin.pantins() != null) plugin.pantins().arreter(joueur);
    }

    /**
     * Comme {@link #arreterJoueur(Player)}, en douceur : le pantin revient d'abord à la pose du vrai joueur (corps tourné
     * comme le sien, bras comme le jeu les met), puis disparaît sans saut. Pour la fin d'une animation en boucle ; avant
     * une téléportation, utiliser {@link #arreterJoueur(Player)} (le pantin reste encore quelques tics).
     */
    public static void relacherJoueur(Player joueur) {
        if (plugin != null && plugin.pantins() != null) plugin.pantins().relacher(joueur);
    }

    // ------------------------------------------------------------------ pantin permanent (1.6.0)

    /** Le pantin permanent est-il activé sur le serveur (pantin.permanent.actif) ? */
    public static boolean pantinPermanentActif() {
        return plugin != null && plugin.pantins() != null && plugin.pantins().permanentActif();
    }

    /** Ce joueur est-il remplacé en ce moment par son pantin permanent ? */
    public static boolean pantinPermanent(Player joueur) {
        return plugin != null && plugin.pantins() != null && plugin.pantins().permanent(joueur);
    }

    /**
     * Modèle du pantin permanent de ce joueur (sa classe : « guerrier »...), au même squelette que « joueur ». Ses
     * mouvements (marche, course...) sont empruntés au modèle des mouvements s'il ne les a pas. {@code null} : « joueur ».
     */
    public static void modelePantin(Player joueur, String modele) {
        if (plugin != null && plugin.pantins() != null) plugin.pantins().modelePermanent(joueur, modele);
    }

    /**
     * Posture du pantin permanent (« combat », « blesse »...) : pour chaque mouvement, la variante « marche_combat » est
     * jouée si le modèle (ou celui des mouvements) l'a, sinon « marche ». {@code null} : aucune.
     */
    public static void posturePantin(Player joueur, String posture) {
        if (plugin != null && plugin.modeles() != null) plugin.modeles().postureJoueur(joueur, posture);
    }

    /** Coupe (false) ou rend (true) le pantin permanent à ce joueur, par exemple pendant une cinématique d'un autre plugin. */
    public static void autoriserPantin(Player joueur, boolean oui) {
        if (plugin != null && plugin.pantins() != null) plugin.pantins().autoriserPermanent(joueur, oui);
    }

    /**
     * Réaction d'un monstre à une compétence (« saisi », « plaque », « souleve », « projete », « repousse »,
     * « etourdi », « resiste ») : son modèle animé la joue s'il l'a. Faux si l'entité n'a pas de modèle ou pas cette
     * animation (le plugin appelant garde alors son effet générique).
     */
    public static boolean reaction(Entity cible, String reaction) {
        if (plugin == null || plugin.modeles() == null || cible == null || reaction == null) return false;
        fr.vorace.modeles.Modeles.Instance i = plugin.modeles().instance(cible);
        return i != null && i.jouerAuto(reaction.toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Fait apparaître un modèle animé le temps d'une animation, puis il disparaît (phénix, météorite, titan d'un
     * ultime). {@code yaw} : direction du modèle (celle du joueur pour qu'il soit devant lui). Faux si le modèle ou
     * l'animation n'existe pas.
     */
    public static boolean apparition(String modele, org.bukkit.Location ou, float yaw, String animation, float taille) {
        return plugin != null && plugin.modeles() != null && plugin.modeles().apparition(modele, ou, yaw, animation, taille) != null;
    }

    /**
     * Éclat d'impact en 3D (traits blancs, petits carrés, éclair) là où {@code source} touche {@code cible}, comme quand un
     * joueur frappe un mob (Vorace le fait déjà seul pour les dégâts dont l'auteur est un joueur). {@code garde} : l'éclat
     * plus grand d'un coup paré. Pour un plugin qui montre un coup sans dégâts du jeu. Faux si coupé (modeles.eclat-impact).
     */
    public static boolean eclat(Entity cible, Entity source, boolean garde) {
        return plugin != null && plugin.modeles() != null && plugin.modeles().eclat(cible, source, garde);
    }

    /**
     * Le modèle animé {@code modele} a-t-il l'animation {@code animation} ? Pour choisir une variante (« taille_une_main ») avant
     * de l'envoyer à {@link #animerJoueur(Player, String, String)} : une animation absente y arrêterait le pantin en cours.
     */
    public static boolean aAnimation(String modele, String animation) {
        if (plugin == null || plugin.modeles() == null || modele == null || animation == null) return false;
        fr.vorace.modeles.ModeleBB m = plugin.modeles().modele(modele);
        return m != null && m.animations().containsKey(animation.toLowerCase(java.util.Locale.ROOT));
    }
}

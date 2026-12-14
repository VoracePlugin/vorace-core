package fr.vorace.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.mojang.math.Transformation;
import fr.vorace.client.mixin.DisplayAccessor;
import fr.vorace.mod.Lecteur;
import fr.vorace.mod.Protocole;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Le mod client de Vorace. Il ne décide de rien : le serveur garde toute la logique des modèles animés. Il reçoit sur le
 * canal « vorace:mod » le squelette, les animations et l'état des couches de chaque modèle ({@link Protocole}), et le
 * {@link Lecteur} recalcule les poses à chaque image de l'écran. Ici : le branchement au jeu (réseau, rendu).
 *
 * Sur un serveur sans Vorace, ou avec une autre version du protocole, le mod ne reçoit rien et ne fait rien.
 */
public final class VoraceClient implements ClientModInitializer {

    private static final Logger JOURNAL = LoggerFactory.getLogger("Vorace Client");

    /** Un message du canal « vorace:mod », tel quel (son contenu est lu par {@link Protocole}). */
    public record Message(byte[] donnees) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Message> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("vorace", "mod"));
        public static final StreamCodec<FriendlyByteBuf, Message> CODEC = StreamCodec.of(
            (tampon, message) -> tampon.writeBytes(message.donnees()),
            tampon -> {
                byte[] donnees = new byte[tampon.readableBytes()];
                tampon.readBytes(donnees);
                return new Message(donnees);
            });

        @Override
        public CustomPacketPayload.Type<Message> type() {
            return TYPE;
        }
    }

    /** Le mod en marche (pour les mixins). */
    private static VoraceClient ici;

    private final Lecteur lecteur = new Lecteur();
    /** Coups partis au clic (voir {@link #brasLeve}) : permis par le joueur (/voracemod prediction). */
    private boolean prediction = true;
    private String version = "?";
    /** Version du plugin du serveur (null : il n'a pas répondu, ou ce n'est pas un serveur Vorace). */
    private String serveur;
    private boolean actif = true;
    private long erreurs;
    /** Entités d'affichage posées à la dernière image, et en tout depuis la connexion. */
    private int posees;
    private long poseesEnTout, images;

    /** Un morceau d'un pantin que le mod dessine lui-même à cette image (pas d'entité d'affichage dans le jeu). */
    private record Dessin(ItemStack objet, ItemDisplayContext contexte, Matrix4f matrice, double x, double y, double z, int lumiere, float rouge) {}

    private final java.util.List<Dessin> aDessiner = new java.util.ArrayList<>();

    /** Le corps d'un joueur que le mod dessine à cette image avec son vrai skin (voir {@link fr.vorace.mod.Corps}). */
    private record CorpsADessiner(int modele, int base, fr.vorace.modeles.Animateur.Pose[] poses, Vector3f recul, double[] place, int teinte) {}

    private final java.util.List<CorpsADessiner> corpsADessiner = new java.util.ArrayList<>();
    /** Les sorts projetés (0.6.0). */
    private final RenduSorts renduSorts = new RenduSorts();
    private final RenduRubans renduRubans = new RenduRubans();
    /** (0.11.0) Zones d'attaque des mobs au sol, lueur de leurs yeux. */
    private final RenduMobs renduMobs = new RenduMobs();
    /** (0.12.0) Nos effets maison, à la place des particules de Minecraft. */
    private final ParticulesBabel particules = new ParticulesBabel();
    private long eclatsEnTout;
    /** À cette image, à la première personne : les bras du corps animé remplacent la main du jeu (voir {@link #cacheMain}). */
    private boolean brasDuCorps;
    /** Joueurs dont le mod dessine le corps à cette image : le jeu ne dessine pas leur corps à lui (ni leur main). */
    private final java.util.Set<Integer> corpsDessines = new java.util.HashSet<>();
    private long corpsEnTout, quadsEnTout, capesEnTout;
    /** Objets des morceaux, lus une fois (par numéro d'objet du serveur). */
    private final java.util.Map<Integer, ItemStack> objetsLus = new java.util.HashMap<>();
    /** Morceaux dessinés par le mod à la dernière image, et en tout depuis la connexion. */
    private int dessines;
    private long dessinesEnTout;
    private static final ItemDisplayContext[] CONTEXTES = ItemDisplayContext.values();

    /** Une ligne sur ce que fait le mod (commande /voracemod, essais). */
    String etat() {
        return "serveur=" + (serveur == null ? "aucun" : serveur) + " modeles=" + lecteur.modeles() + " pilotes=" + lecteur.pilotes()
            + " animations=" + lecteur.animations() + " affichages=" + posees + " poses=" + poseesEnTout + " dessines=" + dessines
            + " morceaux=" + dessinesEnTout + " corps=" + corpsDessines.size() + " corpsEnTout=" + corpsEnTout + " capes=" + capesEnTout + " quads=" + quadsEnTout + " images=" + images
            + " bras=" + (brasDuCorps ? "corps" : "jeu") + " carte=" + (carteEnMain(Minecraft.getInstance().player) ? "oui" : "non")
            + " erreurs=" + erreurs + " pilotage=" + (actif ? "oui" : "non") + " " + predictions() + " " + sorts() + " " + mobs()
            + " ultimes=" + particules.ultimesEnTout + " effets=" + particules.vivants() + " remplacees=" + particules.remplacees + " grains=" + particules.grainsEnTout;
    }

    /** (0.11.0) Mobs : allégés, hors de l'écran, morts qui s'effritent, éclats, zones annoncées. */
    String mobs() {
        int[] a = lecteur.allegement();
        return "mobsAlleges=" + a[0] + " mobsCaches=" + a[1] + " cadavres=" + lecteur.cadavres() + " eclats=" + eclatsEnTout
            + " zones=" + lecteur.signaux().liste().size() + " zonesDessinees=" + renduMobs.zonesDessinees + " carreaux=" + renduMobs.carreaux;
    }

    /** Sorts projetés depuis la connexion. */
    String sorts() {
        int[] s = lecteur.sorts().compteurs();
        return "sortsRecus=" + s[0] + " sortsPredits=" + s[1] + " sortsReconnus=" + s[2] + " sortsEffaces=" + s[3] + " sortsEcarts=" + s[4]
            + " sortsEnVol=" + lecteur.sorts().vols().size() + " sortsDessines=" + renduSorts.dessinesEnTout + " sortsQuads=" + renduSorts.quads;
    }

    /** Coups partis au clic depuis la connexion. */
    String predictions() {
        int[] n = lecteur.predictions();
        return "predits=" + n[0] + " confirmes=" + n[1] + " abandonnes=" + n[2] + " corriges=" + n[3]
            + " avance=" + Math.round(lecteur.derniereAvance() * 1000) + "ms annonce=" + (lecteur.annonce() ? "oui" : "non");
    }

    /**
     * Le bras du joueur se lève (le jeu prévient le serveur au même instant). Si le serveur a annoncé le coup que ce clic
     * donnera, son animation part ici tout de suite.
     */
    /**
     * (0.11.2) Combien le jeu élargit la boîte qu'il vise pour cette entité (Entity.getPickRadius) : pour un mob dessiné par le
     * mod, de quoi atteindre la largeur de son corps (au plus 0,6 bloc de chaque côté). Le serveur accepte le coup (il ne
     * vérifie que la distance à la boîte, avec 3 blocs de marge).
     */
    public static float elargissement(Entity e) {
        VoraceClient m = ici;
        if (m == null || !m.actif || e == null) return 0f;
        float demi = m.lecteur.demiLargeurMob(e.getId());
        if (demi <= 0f) return 0f;
        return Math.max(0f, Math.min(0.6f, demi - e.getBbWidth() / 2f));
    }

    public static void brasLeve(InteractionHand main) {
        VoraceClient m = ici;
        if (m == null || !m.actif || !m.prediction || m.serveur == null || main != InteractionHand.MAIN_HAND) return;
        Minecraft jeu = Minecraft.getInstance();
        if (jeu.player == null) return;
        try {
            // comme le serveur : un bloc à moins de 5 blocs dans le viseur, sans créature devant, c'est miner ou poser
            boolean creature = jeu.hitResult != null && jeu.hitResult.getType() == HitResult.Type.ENTITY;
            boolean bloc = !creature && jeu.player.pick(5.0, 1f, false).getType() == HitResult.Type.BLOCK;
            m.lecteur.clic(System.nanoTime(), bloc);
        } catch (RuntimeException e) {
            if (m.erreurs++ < 5) JOURNAL.warn("Coup au clic impossible", e);
        }
    }

    /** Vrai tant que le corps du jeu doit rester caché chez le joueur, vu de dos (coup parti au clic, corps dessiné par le mod). */
    public static boolean cacheJoueur() {
        VoraceClient m = ici;
        if (m == null || !m.actif) return false;
        if (dansInventaire) return false;
        Minecraft jeu = Minecraft.getInstance();
        return m.lecteur.cacheJoueur(System.nanoTime()) || (jeu.player != null && m.corpsDessines.contains(jeu.player.getId()));
    }

    /**
     * À la première personne, vrai si la main du jeu est cachée et remplacée par les bras du corps animé : seulement pendant
     * une compétence, un combo ou un coup parti au clic. Pendant les mouvements de tous les jours (repos, marche, course...),
     * le joueur garde la main du jeu, comme d'habitude. Jamais avec une carte en main : la carte reste dessinée par le jeu.
     */
    public static boolean cacheMain() {
        VoraceClient m = ici;
        return m != null && m.actif && m.brasDuCorps;
    }

    /** Une carte (carte du jeu, ou un objet de carte d'un plugin, comme la Carte d'Orario) dans l'une des mains. */
    static boolean carteEnMain(Player joueur) {
        return joueur != null && (carte(joueur.getMainHandItem()) || carte(joueur.getOffhandItem()));
    }

    static boolean carte(ItemStack o) {
        if (o == null || o.isEmpty()) return false;
        if (o.has(net.minecraft.core.component.DataComponents.MAP_ID) || o.is(net.minecraft.world.item.Items.FILLED_MAP)
            || o.is(net.minecraft.world.item.Items.MAP)) return true;
        ResourceLocation modele = o.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
        return modele != null && (modele.getPath().contains("carte") || modele.getPath().contains("map"));
    }

    /** Vrai si le mod dessine lui-même le corps de cette entité (un joueur en pleine animation) : le jeu ne la dessine pas. */
    public static boolean corpsDessine(Entity entite) {
        VoraceClient m = ici;
        return m != null && m.actif && !dansInventaire && !m.corpsDessines.isEmpty() && m.corpsDessines.contains(entite.getId());
    }

    /**
     * (0.8.2) Vrai pendant que le jeu dessine le joueur dans une fenêtre (inventaire) : là, c'est toujours le jeu qui le
     * dessine. Avant, avec le corps animé en permanence, le joueur ne se voyait plus dans son inventaire.
     */
    public static volatile boolean dansInventaire;

    /**
     * (0.12.0) Une particule envoyée par le serveur : vrai si nos effets maison la remplacent (le jeu ne la dessine pas).
     * Seulement sur un serveur Vorace, et sur le fil du jeu (le paquet passe d'abord par le fil du réseau).
     */
    public static boolean particuleDuServeur(net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket p) {
        VoraceClient v = ici;
        Minecraft jeu = Minecraft.getInstance();
        if (v == null || v.serveur == null || !jeu.isSameThread()) return false;
        try {
            return v.particules.duServeur(jeu.level, p.getParticle(), p.getX(), p.getY(), p.getZ(), p.getXDist(), p.getYDist(), p.getZDist(),
                p.getMaxSpeed(), p.getCount());
        } catch (RuntimeException e) {
            if (v.erreurs++ < 5) JOURNAL.warn("Effet maison impossible", e);
            return false;
        }
    }

    /** (0.12.0) Un émetteur du jeu posé sur une entité (coup critique, totem) : vrai si nos effets le remplacent. */
    public static boolean particulesSurEntite(Entity e, net.minecraft.core.particles.ParticleOptions o) {
        VoraceClient v = ici;
        if (v == null || v.serveur == null) return false;
        try {
            return v.particules.surEntite(e, o);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** (0.12.0) La bouffée de fumée d'un mob qui meurt : vrai si nos effets la remplacent. */
    public static boolean poussiereDeMort(Entity e) {
        VoraceClient v = ici;
        if (v == null || v.serveur == null) return false;
        try {
            return v.particules.mort(e);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Override
    public void onInitializeClient() {
        version = FabricLoader.getInstance().getModContainer("vorace_client")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        ici = this;
        PayloadTypeRegistry.playS2C().register(Message.TYPE, Message.CODEC);
        PayloadTypeRegistry.playC2S().register(Message.TYPE, Message.CODEC);

        ClientPlayNetworking.registerGlobalReceiver(Message.TYPE, (message, contexte) -> {
            long ns = System.nanoTime();   // l'heure d'arrivée, avant d'attendre le fil du jeu
            contexte.client().execute(() -> recevoir(message.donnees(), ns));
        });
        ClientPlayConnectionEvents.JOIN.register((gestionnaire, envoi, client) -> {
            lecteur.vider();
            objetsLus.clear();
            aDessiner.clear();
            dessinesEnTout = 0;
            serveur = null;
            poseesEnTout = 0;
            images = 0;
            envoi.sendPacket(new Message(Protocole.bonjour(version)));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((gestionnaire, client) -> client.execute(() -> {
            lecteur.vider();
            objetsLus.clear();
            aDessiner.clear();
            particules.vider();
            serveur = null;
        }));
        WorldRenderEvents.START.register(this::dessiner);
        WorldRenderEvents.AFTER_ENTITIES.register(this::dessinerMorceaux);
        // (0.6.0) les sorts, en lumière ajoutée à l'image : avec les entités (le jeu les dessine dans le même lot, au bon
        // moment ; dessinés plus tard, après l'eau, ils l'étaient avec la mauvaise caméra)
        WorldRenderEvents.AFTER_ENTITIES.register(contexte -> {
            if (!actif) return;
            try {
                renduSorts.dessiner(contexte, lecteur.sorts(), System.nanoTime());
            } catch (RuntimeException e) {
                if (erreurs++ < 5) JOURNAL.warn("Dessin des sorts impossible", e);
            }
            try {
                renduRubans.dessiner(contexte, lecteur.rubans(), System.nanoTime());
            } catch (RuntimeException e) {
                if (erreurs++ < 5) JOURNAL.warn("Dessin des traînées impossible", e);
            }
            try {
                if (!lecteur.effets().isEmpty()) {
                    for (fr.vorace.mod.Protocole.Effet ef : lecteur.effets()) particules.recevoir(ef, Minecraft.getInstance().level);
                    lecteur.effets().clear();
                }
                particules.dessiner(contexte, Minecraft.getInstance().level, System.nanoTime());
            } catch (RuntimeException e) {
                particules.vider();
                if (erreurs++ < 5) JOURNAL.warn("Dessin des effets maison impossible", e);
            }
            try {
                renduMobs.dessiner(contexte, lecteur.signaux(), Minecraft.getInstance().level, System.nanoTime());
            } catch (RuntimeException e) {
                renduMobs.lueurs.clear();
                if (erreurs++ < 5) JOURNAL.warn("Dessin des zones et des yeux des mobs impossible", e);
            }
        });

        // /voracemod : état du mod ; /voracemod bascule : coupe ou remet le pilotage (pour comparer avec et sans)
        ClientCommandRegistrationCallback.EVENT.register((repartiteur, acces) -> repartiteur.register(
            ClientCommandManager.literal("voracemod")
                .executes(c -> {
                    c.getSource().sendFeedback(Component.literal("Vorace Client " + version + " : "
                        + (serveur == null ? "ce serveur n'a pas répondu (pas de Vorace, ou une autre version)." : "serveur Vorace " + serveur + ", ")
                        + (serveur == null ? "" : lecteur.modeles() + " modèle(s) connus, " + lecteur.pilotes() + " piloté(s) (" + posees
                        + " morceaux d'entités, " + dessines + " dessinés par le mod), " + lecteur.animations() + " animation(s) reçues, pilotage "
                        + (actif ? "en marche" : "coupé")
                        + ", coups au clic " + (prediction ? "en marche" : "coupés") + " (" + predictions() + ").")));
                    return 1;
                })
                .then(ClientCommandManager.literal("prediction").executes(c -> {
                    prediction = !prediction;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : coups au clic "
                        + (prediction ? "remis (le geste part dès le clic)" : "coupés (le geste part à la réponse du serveur)") + "."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("pieds").executes(c -> {
                    lecteur.ancrage = !lecteur.ancrage;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : pieds des mobs posés sur le sol " + (lecteur.ancrage ? "remis" : "coupés") + "."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("yeux").executes(c -> {
                    lecteur.lueurs = !lecteur.lueurs;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : yeux des mobs qui luisent en combat " + (lecteur.lueurs ? "remis" : "coupés") + "."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("loin").executes(c -> {
                    lecteur.allege = !lecteur.allege;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : mobs allégés au loin et hors de l'écran " + (lecteur.allege ? "remis" : "coupés")
                        + " (" + lecteur.allegement()[0] + " allégés, " + lecteur.allegement()[1] + " hors de l'écran à la dernière image)."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("effrite").executes(c -> {
                    lecteur.effrite = !lecteur.effrite;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : mobs morts qui tombent et s'effritent " + (lecteur.effrite ? "remis" : "coupés") + "."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("particules").executes(c -> {
                    particules.actif = !particules.actif;
                    if (!particules.actif) particules.vider();
                    c.getSource().sendFeedback(Component.literal("Vorace Client : effets maison à la place des particules de Minecraft "
                        + (particules.actif ? "remis" : "coupés (particules du jeu)") + " (" + particules.remplacees + " remplacées depuis la connexion)."));
                    return 1;
                }))
                .then(ClientCommandManager.literal("bascule").executes(c -> {
                    actif = !actif;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : pilotage " + (actif ? "remis" : "coupé (poses du serveur)") + "."));
                    return 1;
                }))));
        String essai = System.getProperty("vorace.client.essai");
        if (essai != null && !essai.isBlank()) {
            try {
                Essai.brancher(this, Integer.parseInt(essai.trim()));
            } catch (NumberFormatException e) {
                JOURNAL.warn("vorace.client.essai : nombre de secondes attendu");
            }
        }
        JOURNAL.info("Vorace Client {} prêt (protocole {}).", version, Protocole.VERSION);
    }

    private void recevoir(byte[] donnees, long ns) {
        try {
            if (Protocole.type(donnees) == Protocole.BONJOUR) {
                Object[] b = Protocole.lireBonjour(donnees);
                serveur = (String) b[1];
                if ((Integer) b[0] != Protocole.VERSION) {
                    JOURNAL.warn("Serveur Vorace {} : protocole {} (ici {}). Le mod reste au repos sur ce serveur.", serveur, b[0], Protocole.VERSION);
                } else {
                    JOURNAL.info("Serveur Vorace {} : les modèles animés sont pilotés par le mod.", serveur);
                }
                return;
            }
            lecteur.recevoir(donnees, ns);
        } catch (Exception e) {
            if (erreurs++ < 5) JOURNAL.warn("Message du serveur illisible", e);
        }
    }

    /** L'objet numéro {@code id} du serveur, lu une fois ; vide s'il n'est pas (encore) arrivé ou illisible. */
    private ItemStack objet(int id, ClientLevel monde) {
        ItemStack lu = objetsLus.get(id);
        if (lu != null) return lu;
        byte[] donnees = lecteur.objet(id);
        if (donnees == null) return ItemStack.EMPTY;   // pas encore reçu : on réessaiera
        try {
            CompoundTag t = NbtIo.readCompressed(new java.io.ByteArrayInputStream(donnees), NbtAccounter.unlimitedHeap());
            lu = ItemStack.parse(monde.registryAccess(), t).orElse(ItemStack.EMPTY);
        } catch (java.io.IOException | RuntimeException e) {
            if (erreurs++ < 5) JOURNAL.warn("Objet {} d'un pantin illisible", id, e);
            lu = ItemStack.EMPTY;
        }
        objetsLus.put(id, lu);
        return lu;
    }

    /**
     * Le corps des joueurs en pleine animation, dessiné avec leur vrai skin sur le squelette du pantin : une boîte par os,
     * les deux moitiés d'un membre soudées à la jointure ({@link fr.vorace.mod.Corps}). À la première personne, le joueur
     * ne voit de lui que ses bras, reculés comme sa copie d'avant.
     */
    private void dessinerCorps(WorldRenderContext contexte) {
        if (corpsADessiner.isEmpty()) return;
        Minecraft jeu = Minecraft.getInstance();
        ClientLevel monde = jeu.level;
        PoseStack pile = contexte.matrixStack();
        MultiBufferSource tampons = contexte.consumers();
        if (pile == null || tampons == null || monde == null) return;
        Vec3 camera = contexte.camera().getPosition();
        float partiel = contexte.tickCounter().getGameTimeDeltaPartialTick(false);
        boolean premierePersonne = jeu.options.getCameraType().isFirstPerson() && jeu.getCameraEntity() == jeu.player;
        int moi = jeu.player == null ? -1 : jeu.player.getId();
        try {
            for (CorpsADessiner c : corpsADessiner) {
                if (!(monde.getEntity(c.base()) instanceof AbstractClientPlayer joueur)) continue;
                fr.vorace.mod.Corps.Peau peau = lecteur.peau(c.modele());
                fr.vorace.modeles.ModeleBB squelette = lecteur.squelette(c.modele());
                if (peau == null || squelette == null) continue;
                PlayerSkin skin = joueur.getSkin();
                boolean soi = c.base() == moi && premierePersonne;
                // à la première personne : rien du corps animé (0.9.2, Antoine : « on voit 0 main, on voit juste l'arme qui se
                // bouge ») ; pendant un coup ou une compétence, seuls les objets tenus suivent les gestes (dessiner)
                if (soi) continue;
                Vec3 pieds = c.place() == null ? joueur.getPosition(partiel) : new Vec3(c.place()[0], c.place()[1], c.place()[2]);
                int lumiere = LevelRenderer.getLightColor(monde, BlockPos.containing(pieds.x, pieds.y + joueur.getEyeHeight(), pieds.z));
                int voile = c.teinte() == 2 ? OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(true))
                    : c.teinte() == 1 ? OverlayTexture.pack(OverlayTexture.u(1f), OverlayTexture.v(false)) : OverlayTexture.NO_OVERLAY;
                VertexConsumer sommets = tampons.getBuffer(RenderType.entityTranslucent(skin.texture()));
                pile.pushPose();
                pile.translate(pieds.x - camera.x, pieds.y - camera.y, pieds.z - camera.z);
                PoseStack.Pose repere = pile.last();
                quadsEnTout += fr.vorace.mod.Corps.maillage(skin.model() == PlayerSkin.Model.SLIM ? peau.fin() : peau.large(), squelette, c.poses(),
                    soi ? c.recul() : null, soi, true, (xyz, u0, v0, u1, v1, n, couche) -> {
                        for (int s = 0; s < 4; s++) {
                            sommets.addVertex(repere, xyz[s * 3], xyz[s * 3 + 1], xyz[s * 3 + 2]).setColor(-1)
                                .setUv(s == 0 || s == 3 ? u0 : u1, s < 2 ? v0 : v1).setOverlay(voile).setLight(lumiere).setNormal(repere, n.x, n.y, n.z);
                        }
                    });
                // (0.8.2) sa cape, sur le dos du corps animé (le jeu ne dessine plus le joueur, donc plus sa cape)
                // essai automatique : une cape de contrôle (dehors blanc, dedans rouge, tranches vertes) pour voir quelle face
                // est dessinée et avec quelle lumière (le joueur d'essai n'a pas de cape)
                net.minecraft.resources.ResourceLocation texCape = skin.capeTexture() != null ? skin.capeTexture()
                    : System.getProperty("vorace.client.essai") != null ? CAPE_ESSAI : null;
                if (!soi && texCape != null && joueur.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.CAPE)
                    && !joueur.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).has(net.minecraft.core.component.DataComponents.GLIDER)
                    && !joueur.isInvisible()) {
                    float[] angles = angleCape(joueur, partiel);
                    VertexConsumer cape = tampons.getBuffer(RenderType.entitySolid(texCape));
                    quadsEnTout += fr.vorace.mod.Corps.cape(squelette, c.poses(), angles[0], angles[1], (xyz, u0, v0, u1, v1, n, couche) -> {
                        for (int s = 0; s < 4; s++) {
                            cape.addVertex(repere, xyz[s * 3], xyz[s * 3 + 1], xyz[s * 3 + 2]).setColor(-1)
                                .setUv(s == 0 || s == 3 ? u0 : u1, s < 2 ? v0 : v1).setOverlay(voile).setLight(lumiere).setNormal(repere, n.x, n.y, n.z);
                        }
                    });
                    capesEnTout++;
                }
                pile.popPose();
                corpsEnTout++;
            }
        } catch (RuntimeException e) {
            if (erreurs++ < 5) JOURNAL.warn("Dessin du corps d'un joueur impossible", e);
        }
    }

    /**
     * Angles de la cape comme le jeu les calcule (PlayerRenderer) : elle se soulève vers l'arrière quand le joueur avance,
     * remonte quand il tombe, se balance avec le pas, et s'écarte quand il s'accroupit. {vers l'arrière, de côté} en degrés.
     */
    private static final net.minecraft.resources.ResourceLocation CAPE_ESSAI =
        net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("vorace_client", "textures/essai/cape.png");

    private static float[] angleCape(AbstractClientPlayer j, float partiel) {
        double dx = net.minecraft.util.Mth.lerp(partiel, j.xCloakO, j.xCloak) - net.minecraft.util.Mth.lerp(partiel, j.xo, j.getX());
        double dy = net.minecraft.util.Mth.lerp(partiel, j.yCloakO, j.yCloak) - net.minecraft.util.Mth.lerp(partiel, j.yo, j.getY());
        double dz = net.minecraft.util.Mth.lerp(partiel, j.zCloakO, j.zCloak) - net.minecraft.util.Mth.lerp(partiel, j.zo, j.getZ());
        float corps = net.minecraft.util.Mth.rotLerp(partiel, j.yBodyRotO, j.yBodyRot);
        double sin = net.minecraft.util.Mth.sin(corps * ((float) Math.PI / 180f)), cos = -net.minecraft.util.Mth.cos(corps * ((float) Math.PI / 180f));
        float chute = net.minecraft.util.Mth.clamp((float) dy * 10f, -6f, 32f);
        float avant = net.minecraft.util.Mth.clamp((float) (dx * sin + dz * cos) * 100f, 0f, 150f);
        float cote = net.minecraft.util.Mth.clamp((float) (dx * cos - dz * sin) * 100f, -20f, 20f);
        float pas = net.minecraft.util.Mth.lerp(partiel, j.oBob, j.bob);
        chute += net.minecraft.util.Mth.sin(net.minecraft.util.Mth.lerp(partiel, j.walkDistO, j.walkDist) * 6f) * 32f * pas;
        if (j.isCrouching()) chute += 25f;
        return new float[]{6f + avant / 2f + chute, cote / 2f};
    }

    /**
     * Après les entités : les morceaux des pantins que le mod dessine lui-même, comme le jeu dessine une entité d'affichage
     * d'objet (même transformation, même demi-tour, même réglage d'affichage), sans entité.
     */
    private void dessinerMorceaux(WorldRenderContext contexte) {
        dessinerCorps(contexte);
        if (aDessiner.isEmpty()) return;
        Minecraft jeu = Minecraft.getInstance();
        PoseStack pile = contexte.matrixStack();
        MultiBufferSource tampons = contexte.consumers();
        if (pile == null || tampons == null || jeu.level == null) return;
        Vec3 camera = contexte.camera().getPosition();
        try {
            for (Dessin d : aDessiner) {
                pile.pushPose();
                pile.translate(d.x() - camera.x, d.y() - camera.y, d.z() - camera.z);
                pile.mulPose(d.matrice());
                pile.mulPose(Axis.YP.rotation((float) Math.PI));
                // (0.11.2) un mob touché rougit comme une créature du jeu (le jeu ne teinte pas un objet dessiné)
                MultiBufferSource t = d.rouge() > 0f ? Teinte.rouge(tampons, d.rouge()) : tampons;
                jeu.getItemRenderer().renderStatic(d.objet(), d.contexte(), d.lumiere(), OverlayTexture.NO_OVERLAY, pile, t, jeu.level, 0);
                pile.popPose();
            }
        } catch (RuntimeException e) {
            if (erreurs++ < 5) JOURNAL.warn("Dessin des morceaux impossible", e);
        }
    }

    /** Avant chaque image du monde : la transformation de chaque entité d'affichage pilotée est recalculée et posée. */
    private void dessiner(WorldRenderContext contexte) {
        Minecraft jeu = Minecraft.getInstance();
        ClientLevel monde = jeu.level;
        aDessiner.clear();
        corpsADessiner.clear();
        corpsDessines.clear();
        dessines = 0;
        brasDuCorps = false;
        if (!actif || monde == null) return;
        float partiel = contexte.tickCounter().getGameTimeDeltaPartialTick(false);
        int[] n = {0};
        // à la première personne, le joueur ne voit de son pantin que les morceaux de sa copie faits pour ça (bras, objets
        // tenus, reculés) ; de dos, ou quand il suit une caméra, il le voit comme les autres
        boolean premierePersonne = jeu.options.getCameraType().isFirstPerson() && jeu.getCameraEntity() == jeu.player;
        int moi = jeu.player == null ? -1 : jeu.player.getId();
        // les bras du corps à la première personne : seulement pendant une compétence ou un coup parti au clic, jamais avec
        // une carte en main (le jeu la dessine, elle ne disparaît plus pendant l'animation)
        long maintenant = System.nanoTime();
        brasDuCorps = premierePersonne && moi >= 0 && !carteEnMain(jeu.player)
            && (lecteur.cacheJoueur(maintenant) || lecteur.geste(moi, maintenant));
        // (0.11.0) le champ de la caméra : {x, y, z, direction du regard, demi-angle de la diagonale de l'écran (+ marge)}
        Vec3 cam = contexte.camera().getPosition();
        Vector3f regard = new Vector3f(contexte.camera().getLookVector());
        double fov = Math.toRadians(Math.max(30, Math.min(130, jeu.options.fov().get() * 1.15)));
        double aspect = jeu.getWindow().getHeight() <= 0 ? 16.0 / 9 : (double) jeu.getWindow().getWidth() / jeu.getWindow().getHeight();
        final double[] vue = {cam.x, cam.y, cam.z, regard.x, regard.y, regard.z,
            Math.atan(Math.tan(fov / 2) * Math.sqrt(1 + aspect * aspect)) + 0.12};
        try {
            lecteur.dessiner(System.nanoTime(), new Lecteur.Monde() {
                @Override
                public float regard(int entite) {
                    Entity e = monde.getEntity(entite);
                    return e == null ? Float.NaN : e.getViewYRot(partiel);
                }

                @Override
                public float[] corpsTete(int entite) {
                    if (!(monde.getEntity(entite) instanceof net.minecraft.world.entity.LivingEntity v)) return null;
                    return new float[]{net.minecraft.util.Mth.rotLerp(partiel, v.yBodyRotO, v.yBodyRot),
                        net.minecraft.util.Mth.rotLerp(partiel, v.yHeadRotO, v.yHeadRot), v.getViewXRot(partiel)};
                }

                @Override
                public float hauteur(int entite) {
                    Entity e = monde.getEntity(entite);
                    return e == null ? Float.NaN : e.getBbHeight();
                }

                @Override
                public double[] oeil() {
                    if (jeu.player == null) return null;
                    Vec3 o = jeu.player.getEyePosition(partiel), r = jeu.player.getViewVector(partiel);
                    return new double[]{o.x, o.y, o.z, r.x, r.y, r.z};
                }

                @Override
                public int moi() {
                    return moi;
                }

                @Override
                public double[] obstacle(double x, double y, double z, double dx, double dy, double dz, double longueur, double rayon) {
                    // comme le serveur : les blocs (formes de collision, sans les liquides), puis les créatures (boîtes grossies du rayon)
                    Vec3 de = new Vec3(x, y, z), a = new Vec3(x + dx * longueur, y + dy * longueur, z + dz * longueur);
                    double meilleur = Double.MAX_VALUE;
                    int genre = -1;
                    BlockHitResult b = monde.clip(new ClipContext(de, a, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, jeu.player));
                    if (b.getType() != HitResult.Type.MISS) {
                        meilleur = b.getLocation().distanceTo(de);
                        genre = Protocole.FIN_BLOC;
                    }
                    for (Entity e : monde.getEntities(jeu.player, new AABB(de, a).inflate(rayon + 0.5),
                        e -> e instanceof LivingEntity l && l.isAlive() && !(e instanceof Player) && !(e instanceof ArmorStand))) {
                        AABB boite = e.getBoundingBox().inflate(rayon);
                        java.util.Optional<Vec3> h = boite.clip(de, a);
                        double dd = h.isPresent() ? h.get().distanceTo(de) : boite.contains(de) ? 0 : Double.MAX_VALUE;
                        if (dd < meilleur) {
                            meilleur = dd;
                            genre = Protocole.FIN_CIBLE;
                        }
                    }
                    return genre < 0 ? null : new double[]{meilleur, genre};
                }

                @Override
                public double[] position(int entite) {
                    Entity e = monde.getEntity(entite);
                    if (e == null) return null;
                    Vec3 p = e.getPosition(partiel);
                    return new double[]{p.x, p.y, p.z};
                }

                @Override
                public double sol(double x, double y, double z, double descente) {
                    BlockHitResult b = monde.clip(new ClipContext(new Vec3(x, y, z), new Vec3(x, y - descente, z), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, jeu.player));
                    return b.getType() == HitResult.Type.BLOCK && b.getDirection() == net.minecraft.core.Direction.UP ? b.getLocation().y : Double.NaN;
                }

                @Override
                public boolean visible(double x, double y, double z, double rayon) {
                    double dx = x - vue[0], dy = y - vue[1], dz = z - vue[2];
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d < rayon + 2) return true;
                    double cos = (dx * vue[3] + dy * vue[4] + dz * vue[5]) / d;
                    double angle = Math.acos(Math.max(-1, Math.min(1, cos)));
                    return angle < vue[6] + Math.asin(Math.min(1, rayon / d));
                }
            }, new Lecteur.Poseur() {
                @Override
                public void poser(int entite, Vector3f translation, Quaternionf gauche, Vector3f echelle, Quaternionf droite) {
                    if (!(monde.getEntity(entite) instanceof Display affichage)) return;
                    Display.RenderState etat = affichage.renderState();
                    if (etat == null) return;   // pas encore de données : le jeu ne la dessine pas
                    Transformation t = new Transformation(new Vector3f(translation), new Quaternionf(gauche), new Vector3f(echelle), new Quaternionf(droite));
                    ((DisplayAccessor) affichage).vorace$renderState(new Display.RenderState(Display.GenericInterpolator.constant(t),
                        etat.billboardConstraints(), etat.brightnessOverride(), etat.shadowRadius(), etat.shadowStrength(), etat.glowColorOverride()));
                    n[0]++;
                }

                @Override
                public void dessiner(Lecteur.Trace m, Vector3f translation, Quaternionf gauche, Vector3f echelle, Quaternionf droite) {
                    boolean soi = (m.drapeaux & Protocole.SOI) != 0;
                    if (m.base == moi && premierePersonne ? !(soi && (m.drapeaux & Protocole.PREMIERE) != 0 && brasDuCorps) : soi) return;
                    ItemStack objet = objet(m.objet, monde);
                    if (objet.isEmpty()) return;
                    double x = m.x, y = m.y, z = m.z;
                    int lumiere;
                    Entity porteur = m.porte || m.suitBase ? monde.getEntity(m.base) : null;
                    if (m.porte) {
                        // porté par le joueur : là où le jeu poserait un passager, au sommet de sa boîte
                        if (porteur == null) return;
                        Vec3 p = porteur.getPosition(partiel);
                        x = p.x;
                        y = p.y + porteur.getBbHeight();
                        z = p.z;
                        lumiere = LevelRenderer.getLightColor(monde, BlockPos.containing(porteur.getEyePosition(partiel)));
                    } else {
                        Vec3 p = porteur == null ? null : porteur.getPosition(partiel);
                        if (p != null && (Double.isNaN(x) || p.distanceToSqr(x, y, z) < 4.0)) {
                            // modèle d'un mob (sa place est celle du mob) : il suit le mob tel que le jeu le déplace, image par image
                            x = p.x;
                            y = p.y;
                            z = p.z;
                        } else if (Double.isNaN(x)) return;
                        lumiere = LevelRenderer.getLightColor(monde, BlockPos.containing(x, y + 1.0, z));
                    }
                    float rouge = 0f;
                    if (!m.porte && (porteur != null ? porteur : monde.getEntity(m.base)) instanceof LivingEntity vivant
                        && !(vivant instanceof Player) && vivant.hurtTime > 0) {
                        // (0.11.2) coup reçu : rouge franc qui s'efface pendant les 10 tics de l'animation de dégâts du jeu
                        rouge = Math.max(0f, Math.min(1f, (vivant.hurtTime - partiel) / Math.max(1f, vivant.hurtDuration)));
                    }
                    aDessiner.add(new Dessin(objet, CONTEXTES[m.contexte >= 0 && m.contexte < CONTEXTES.length ? m.contexte : 0],
                        new Matrix4f().translation(translation).rotate(gauche).scale(echelle).rotate(droite), x, y, z,
                        m.lumiere ? LightTexture.FULL_BRIGHT : lumiere, rouge));
                }

                @Override
                public void corps(int instance, int modele, int base, fr.vorace.modeles.Animateur.Pose[] poses, Vector3f recul, double[] place, int teinte) {
                    // seulement si tout est là pour le dessiner : sinon le jeu continue de dessiner le joueur lui-même
                    if (!(monde.getEntity(base) instanceof AbstractClientPlayer) || lecteur.peau(modele) == null || lecteur.squelette(modele) == null) return;
                    corpsADessiner.add(new CorpsADessiner(modele, base, poses, new Vector3f(recul), place, teinte));
                    corpsDessines.add(base);
                }

                @Override
                public void lueur(double x, double y, double z, int couleur, float taille, float force) {
                    if (renduMobs.lueurs.size() < 512) renduMobs.lueurs.add(new RenduMobs.Lueur(x, y, z, couleur, taille, force));
                }

                @Override
                public void eclats(Lecteur.Trace m, double x, double y, double z, int nombre) {
                    ItemStack objet = objet(m.objet, monde);
                    if (objet.isEmpty()) return;
                    net.minecraft.core.particles.ItemParticleOption eclat =
                        new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM, objet);
                    java.util.concurrent.ThreadLocalRandom h = java.util.concurrent.ThreadLocalRandom.current();
                    for (int k = 0; k < nombre; k++) {
                        monde.addParticle(eclat, x + h.nextGaussian() * 0.12, y + h.nextGaussian() * 0.12, z + h.nextGaussian() * 0.12,
                            h.nextGaussian() * 0.05, 0.04 + h.nextDouble() * 0.08, h.nextGaussian() * 0.05);
                    }
                    monde.addParticle(net.minecraft.core.particles.ParticleTypes.ASH, x, y, z, 0, 0.02, 0);
                    eclatsEnTout += nombre;
                }
            });
            posees = n[0];
            poseesEnTout += n[0];
            dessines = aDessiner.size();
            dessinesEnTout += dessines;
            images++;
        } catch (RuntimeException e) {
            if (erreurs++ < 5) JOURNAL.warn("Image des modèles impossible", e);
        }
    }
}

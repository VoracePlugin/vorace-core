package fr.vorace.client;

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
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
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

    /** Une ligne sur ce que fait le mod (commande /voracemod, essais). */
    String etat() {
        return "serveur=" + (serveur == null ? "aucun" : serveur) + " modeles=" + lecteur.modeles() + " pilotes=" + lecteur.pilotes()
            + " animations=" + lecteur.animations() + " affichages=" + posees + " poses=" + poseesEnTout + " images=" + images
            + " erreurs=" + erreurs + " pilotage=" + (actif ? "oui" : "non") + " " + predictions();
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

    /** Vrai tant que la main et le corps du jeu doivent rester cachés chez le joueur (coup parti au clic). */
    public static boolean cacheJoueur() {
        VoraceClient m = ici;
        return m != null && m.actif && m.lecteur.cacheJoueur(System.nanoTime());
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
            serveur = null;
            poseesEnTout = 0;
            images = 0;
            envoi.sendPacket(new Message(Protocole.bonjour(version)));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((gestionnaire, client) -> client.execute(() -> {
            lecteur.vider();
            serveur = null;
        }));
        WorldRenderEvents.START.register(this::dessiner);

        // /voracemod : état du mod ; /voracemod bascule : coupe ou remet le pilotage (pour comparer avec et sans)
        ClientCommandRegistrationCallback.EVENT.register((repartiteur, acces) -> repartiteur.register(
            ClientCommandManager.literal("voracemod")
                .executes(c -> {
                    c.getSource().sendFeedback(Component.literal("Vorace Client " + version + " : "
                        + (serveur == null ? "ce serveur n'a pas répondu (pas de Vorace, ou une autre version)." : "serveur Vorace " + serveur + ", ")
                        + (serveur == null ? "" : lecteur.modeles() + " modèle(s) connus, " + lecteur.pilotes() + " piloté(s) (" + posees
                        + " morceaux), " + lecteur.animations() + " animation(s) reçues, pilotage " + (actif ? "en marche" : "coupé")
                        + ", coups au clic " + (prediction ? "en marche" : "coupés") + " (" + predictions() + ").")));
                    return 1;
                })
                .then(ClientCommandManager.literal("prediction").executes(c -> {
                    prediction = !prediction;
                    c.getSource().sendFeedback(Component.literal("Vorace Client : coups au clic "
                        + (prediction ? "remis (le geste part dès le clic)" : "coupés (le geste part à la réponse du serveur)") + "."));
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

    /** Avant chaque image du monde : la transformation de chaque entité d'affichage pilotée est recalculée et posée. */
    private void dessiner(WorldRenderContext contexte) {
        Minecraft jeu = Minecraft.getInstance();
        ClientLevel monde = jeu.level;
        if (!actif || monde == null || lecteur.modeles() == 0) return;
        float partiel = contexte.tickCounter().getGameTimeDeltaPartialTick(false);
        int[] n = {0};
        try {
            lecteur.dessiner(System.nanoTime(), new Lecteur.Monde() {
                @Override
                public float regard(int entite) {
                    Entity e = monde.getEntity(entite);
                    return e == null ? Float.NaN : e.getViewYRot(partiel);
                }

                @Override
                public float hauteur(int entite) {
                    Entity e = monde.getEntity(entite);
                    return e == null ? Float.NaN : e.getBbHeight();
                }
            }, (entite, translation, gauche, echelle, droite) -> {
                if (!(monde.getEntity(entite) instanceof Display affichage)) return;
                Display.RenderState etat = affichage.renderState();
                if (etat == null) return;   // pas encore de données : le jeu ne la dessine pas
                Transformation t = new Transformation(new Vector3f(translation), new Quaternionf(gauche), new Vector3f(echelle), new Quaternionf(droite));
                ((DisplayAccessor) affichage).vorace$renderState(new Display.RenderState(Display.GenericInterpolator.constant(t),
                    etat.billboardConstraints(), etat.brightnessOverride(), etat.shadowRadius(), etat.shadowStrength(), etat.glowColorOverride()));
                n[0]++;
            });
            posees = n[0];
            poseesEnTout += n[0];
            images++;
        } catch (RuntimeException e) {
            if (erreurs++ < 5) JOURNAL.warn("Image des modèles impossible", e);
        }
    }
}

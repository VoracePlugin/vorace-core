package fr.vorace.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Essai automatique du mod (jamais actif chez un joueur : seulement avec -Dvorace.client.essai=&lt;secondes&gt;, lancé par
 * outils/essai-client.sh). Une fois le jeu connecté au serveur d'essai, il note chaque seconde ce que le mod pilote, prend
 * des captures d'écran à la troisième personne, puis ferme le jeu.
 */
final class Essai {

    private static final Logger JOURNAL = LoggerFactory.getLogger("Vorace Client (essai)");

    private Essai() {}

    /** Lacet du regard au premier tir (les tirs partent tous dans cette direction). */
    private static final float[] regardTir = {0f};

    static void brancher(VoraceClient mod, int secondes) {
        int[] tics = {0, 0};   // tics en jeu, captures prises
        long[] depart = {System.nanoTime()};
        ClientTickEvents.END_CLIENT_TICK.register(jeu -> {
            // jamais connecté (serveur absent, écran bloquant) : on ferme quand même, avec ce qu'on sait
            if (jeu.player == null || jeu.level == null) {
                if ((System.nanoTime() - depart[0]) / 1_000_000_000L > secondes + 240) {
                    JOURNAL.info("ESSAI ABANDON pas en jeu, ecran={}", jeu.screen == null ? "aucun" : jeu.screen.getClass().getSimpleName());
                    jeu.stop();
                }
                return;
            }
            int t = tics[0]++;
            if (t == 0) JOURNAL.info("ESSAI EN JEU");
            // (essai de l'écu) épée en main droite, bouclier du jeu puis écu de la forge en main gauche : de dos, de face,
            // au repos et en bloquant
            if (jeu.screen == null) {
                if (t == 200) {
                    jeu.player.connection.sendCommand("give Essai iron_sword");
                    jeu.player.connection.sendCommand("item replace entity Essai weapon.offhand with shield");
                }
                if (t == 380) jeu.player.connection.sendCommand("vorace give Essai ecu_essai");
                if (t == 390) jeu.player.connection.sendCommand("item replace entity Essai weapon.offhand from entity Essai container.1");
                int u = t < 380 ? t - 200 : t - 380;
                String quoi = t < 380 ? "vanille" : "forge";
                if (t >= 200 && t < 560) {
                    if (u == 10) { jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK); jeu.player.setXRot(10f); }
                    if (u == 70) jeu.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    if (u == 110) {
                        jeu.options.keyUse.setDown(true);
                        jeu.gameMode.useItem(jeu.player, net.minecraft.world.InteractionHand.OFF_HAND);
                    }
                    if (u == 145) jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    if (u == 175) jeu.options.keyUse.setDown(false);
                    String vue = u == 60 ? "dos" : u == 100 ? "face" : u == 140 ? "bloque_face" : u == 170 ? "bloque_dos" : null;
                    if (vue != null) {
                        String nom = "ecu_" + quoi + "_" + vue + ".png";
                        Screenshot.grab(jeu.gameDirectory, nom, jeu.getMainRenderTarget(), message -> JOURNAL.info("ESSAI CAPTURE {} bloque={} {}", nom,
                            jeu.player.isBlocking(), mod.etat()));
                    }
                }
                if (t == 580) jeu.stop();
                if (t >= 200) return;
            }
            // d'abord à la première personne (les bras de sa copie), puis de dos
            if (t == 420) jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            // de face un moment : le visage et le devant du skin
            if (t == 560) jeu.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            if (t == 700) jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            if (t % 20 == 0) {
                JOURNAL.info("ESSAI t={} ecran={} {}", t, jeu.screen == null ? "aucun" : jeu.screen.getClass().getSimpleName(), mod.etat());
            }
            // une capture toutes les 2,5 s à partir de la 8e seconde (le pack de ressources est alors chargé)
            if (t >= 160 && t < 760 && t % 50 == 10 && jeu.screen == null) {
                String nom = String.format("vorace_%02d.png", tics[1]++);
                Screenshot.grab(jeu.gameDirectory, nom, jeu.getMainRenderTarget(), message -> JOURNAL.info("ESSAI CAPTURE {}", nom));
            }
            // coups au clic : à partir de la 38e seconde (le serveur d'essai ne joue alors plus rien sur le pantin), le bras se
            // lève toutes les 1,5 s, comme un clic du joueur ; d'abord à la première personne, puis de dos
            if (t >= 760 && t < 1340 && jeu.screen == null) {
                // à la première personne, le regard un peu baissé : les bras du pantin sont alors dans l'image
                if (t == 760) {
                    jeu.options.setCameraType(CameraType.FIRST_PERSON);
                    jeu.player.setXRot(28f);
                }
                if (t == 1020) {
                    jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    jeu.player.setXRot(5f);
                }
                if (t % 30 == 0) {
                    String avant = mod.predictions();
                    jeu.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    JOURNAL.info("ESSAI CLIC t={} cache={} avant[{}] apres[{}]", t, VoraceClient.cacheJoueur(), avant, mod.predictions());
                }
                // deux captures par coup : 2 tics après le clic (le geste est déjà parti) et 6 tics après
                boolean capture = (t >= 780 && t < 880) || (t >= 960 && t < 1010) || (t >= 1050 && t < 1150);
                if (capture && (t % 30 == 1 || t % 30 == 4 || t % 30 == 7)) {
                    String nom = String.format("vorace_clic_%04d_%s.png", t, t % 30 == 1 ? "a" : t % 30 == 4 ? "b" : "c");
                    Screenshot.grab(jeu.gameDirectory, nom, jeu.getMainRenderTarget(), message -> JOURNAL.info("ESSAI CAPTURE {} cache={} {}", nom,
                        VoraceClient.cacheJoueur(), mod.etat()));
                }
            }
            // (0.6.0) sorts projetés : le joueur en lance par /vorace mod sort, regard un peu baissé (ils s'arrêtent sur le sol
            // à 7 ou 8 blocs) ; d'abord de dos, puis à la première personne ; trois ou quatre captures pendant chaque vol
            if (t >= 1340 && jeu.screen == null) {
                if (t == 1340) regardTir[0] = jeu.player.getYRot();
                if (t == 1340) {
                    jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    jeu.player.setXRot(12f);
                }
                if (t == 1440) {
                    jeu.options.setCameraType(CameraType.FIRST_PERSON);
                    jeu.player.setXRot(12f);
                }
                int[][] tirs = {{1360, 0}, {1400, 1}, {1450, 0}, {1490, 1}, {1530, 0}};
                for (int[] tir : tirs) {
                    if (t == tir[0] - 2) {
                        // regard de tir : toujours le même
                        jeu.player.setYRot(regardTir[0]);
                        jeu.player.setXRot(12f);
                    }
                    if (t == tir[0]) {
                        String style = tir[1] == 0 ? "foudre" : "faisceau";
                        jeu.player.connection.sendCommand("vorace mod sort " + style);
                        JOURNAL.info("ESSAI SORT t={} {} {}", t, style, mod.sorts());
                    }
                    if (t == tir[0] + 1) {
                        // le sort est parti dans l'axe de la caméra : le joueur se tourne pour le voir de côté
                        // de dos : bien de côté ; à la première personne : un peu seulement (le sort reste dans l'image)
                        boolean premiere = jeu.options.getCameraType().isFirstPerson();
                        jeu.player.setYRot(regardTir[0] + (premiere ? 24f : 62f));
                        jeu.player.setXRot(premiere ? 14f : 18f);
                    }
                    int apres = t - tir[0];
                    if (tir[0] < 1530 && (apres == 2 || apres == 4 || apres == 6 || apres == 8 || apres == 10 || apres == 13 || apres == 17)) {
                        String nom = String.format("vorace_sort_%04d_%s_%02d.png", tir[0], tir[1] == 0 ? "foudre" : "faisceau", apres);
                        Screenshot.grab(jeu.gameDirectory, nom, jeu.getMainRenderTarget(), message -> JOURNAL.info("ESSAI CAPTURE {} {}", nom, mod.sorts()));
                    }
                }
            }
            // (0.8.2) le joueur dans son inventaire : le jeu le dessine, même avec le corps animé en permanence
            if (t == 1190) jeu.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(jeu.player));
            if (t == 1196 && jeu.screen != null) {
                Screenshot.grab(jeu.gameDirectory, "vorace_inventaire.png", jeu.getMainRenderTarget(),
                    message -> JOURNAL.info("ESSAI CAPTURE vorace_inventaire.png {}", mod.etat()));
            }
            if (t == 1200) jeu.setScreen(null);
            // (7 déc.) les autres styles de sorts, de dos, un toutes les 36 tics, trois captures chacun
            String[] autres = {"arc", "arcane", "rune", "esprit", "ombre", "eau", "feu", "glace", "sacre", "sceau", "roche", "vent", "meteore", "nuage", "pic"};
            if (t == 1570 && jeu.screen == null) {
                jeu.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            for (int i = 0; i < autres.length; i++) {
                int t0 = 1580 + i * 36;
                if (t == t0 - 2) {
                    jeu.player.setYRot(regardTir[0]);
                    jeu.player.setXRot(12f);
                }
                if (t == t0) jeu.player.connection.sendCommand("vorace mod sort " + autres[i]);
                if (t == t0 + 1) {
                    jeu.player.setYRot(regardTir[0] + 62f);
                    jeu.player.setXRot(18f);
                }
                int apres = t - t0;
                if (apres == 3 || apres == 7 || apres == 12 || apres == 18) {
                    String nom = String.format("vorace_sort_%04d_%s_%02d.png", t0, autres[i], apres);
                    Screenshot.grab(jeu.gameDirectory, nom, jeu.getMainRenderTarget(), message -> JOURNAL.info("ESSAI CAPTURE {} {}", nom, mod.sorts()));
                }
            }
            if (t == secondes * 20) {
                JOURNAL.info("ESSAI FIN {}", mod.etat());
                jeu.stop();
            }
        });
    }
}

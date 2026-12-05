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
            if (t >= 760 && jeu.screen == null) {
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
            if (t == secondes * 20) {
                JOURNAL.info("ESSAI FIN {}", mod.etat());
                jeu.stop();
            }
        });
    }
}

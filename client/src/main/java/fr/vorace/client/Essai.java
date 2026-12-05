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
            if (t % 20 == 0) {
                JOURNAL.info("ESSAI t={} ecran={} {}", t, jeu.screen == null ? "aucun" : jeu.screen.getClass().getSimpleName(), mod.etat());
            }
            // une capture toutes les 2,5 s à partir de la 8e seconde (le pack de ressources est alors chargé)
            if (t >= 160 && t % 50 == 10 && jeu.screen == null) {
                String nom = String.format("vorace_%02d.png", tics[1]++);
                Screenshot.grab(jeu.gameDirectory, nom, jeu.getMainRenderTarget(), message -> JOURNAL.info("ESSAI CAPTURE {}", nom));
            }
            if (t == secondes * 20) {
                JOURNAL.info("ESSAI FIN {}", mod.etat());
                jeu.stop();
            }
        });
    }
}

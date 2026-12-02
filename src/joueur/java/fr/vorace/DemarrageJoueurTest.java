package fr.vorace;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.exception.UnimplementedOperationException;

/**
 * Couche 1 du testeur de Babel : ce que fait un joueur basique, plugin seul (sans les autres plugins de Babel).
 * Une limite de MockBukkit (« UnimplementedOperationException ») met le test de côté au lieu de l'échouer : ce n'est pas un
 * bug du plugin, c'est ce que le faux serveur ne sait pas faire ; la couche 2 (vrai serveur) le couvre.
 */
class DemarrageJoueurTest {
    private ServerMock serveur;

    @BeforeEach
    void avant() {
        Outils.liberer();
        serveur = MockBukkit.mock();
        serveur.addSimpleWorld("world");
    }

    @AfterEach
    void apres() {
        Outils.arreter(serveur);
    }

    private Plugin charger() {
        try {
            
            return MockBukkit.load(Vorace.class);
        } catch (UnimplementedOperationException e) {
            Assumptions.abort("MockBukkit ne sait pas faire : " + e.getMessage());
            return null;
        }
    }

    private void attendre(int ticks) {
        try {
            serveur.getScheduler().performTicks(ticks);
        } catch (UnimplementedOperationException e) {
            Assumptions.abort("MockBukkit ne sait pas faire : " + e.getMessage());
        }
    }

    @Test
    @DisplayName("le plugin démarre seul, sans erreur")
    void demarre() {
        Plugin p = charger();
        assertTrue(p.isEnabled(), "le plugin s'est désactivé au démarrage");
    }

    @Test
    @DisplayName("un joueur se connecte, reste 10 s, se déconnecte ; le plugin s'arrête proprement")
    void unJoueurPasse() {
        Plugin p = charger();
        PlayerMock j = serveur.addPlayer("Testeur");
        attendre(200);
        j.disconnect();
        attendre(40);
        assertDoesNotThrow(() -> serveur.getPluginManager().disablePlugin(p));
    }

    @Test
    @DisplayName("être connecté 10 s ne retire rien du sac")
    void sacIntact() {
        charger();
        PlayerMock j = serveur.addPlayer("Sac");
        attendre(20);
        j.getInventory().addItem(new ItemStack(Material.BREAD, 7), new ItemStack(Material.IRON_SWORD));
        attendre(200);
        assertTrue(j.getInventory().contains(Material.BREAD, 7), "du pain a disparu du sac");
        assertTrue(j.getInventory().contains(Material.IRON_SWORD), "l'épée a disparu du sac");
    }

    @Test
    @DisplayName("se reconnecter ne retire rien du sac")
    void reconnexion() {
        charger();
        PlayerMock j = serveur.addPlayer("Retour");
        attendre(20);
        j.getInventory().addItem(new ItemStack(Material.BREAD, 5));
        j.disconnect();
        attendre(20);
        j.reconnect();
        attendre(100);
        assertTrue(j.getInventory().contains(Material.BREAD, 5), "du pain a disparu après la reconnexion");
    }
}

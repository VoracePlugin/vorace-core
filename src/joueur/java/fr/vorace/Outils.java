package fr.vorace;

import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** Arrêt propre du faux serveur, même si le plugin plante en s'arrêtant (le test suivant repart de zéro). */
final class Outils {
    private Outils() {}

    static void arreter(ServerMock serveur) {
        try {
            for (PlayerMock j : serveur.getOnlinePlayers()) {
                try { j.closeInventory(); j.disconnect(); } catch (RuntimeException ignore) { }
            }
            MockBukkit.unmock();
        } catch (Throwable t) {
            System.out.println("ARRET : " + t);
            liberer();
        }
    }

    /** Si un arrêt a planté, MockBukkit croit encore « simuler » : on le libère. */
    static void liberer() {
        if (!MockBukkit.isMocked()) return;
        try { MockBukkit.unmock(); return; } catch (Throwable ignore) { }
        try {
            var f = MockBukkit.class.getDeclaredField("mock");
            f.setAccessible(true);
            f.set(null, null);
        } catch (ReflectiveOperationException ignore) { }
    }
}

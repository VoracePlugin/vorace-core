package fr.vorace.modeles;

import fr.vorace.Vorace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

/** Animations automatiques des modèles (dégâts, attaque, mort, clic) et rechargement avec les chunks. */
public final class EcouteurModeles implements Listener {

    private final Vorace plugin;

    public EcouteurModeles(Vorace plugin) {
        this.plugin = plugin;
    }

    private Modeles modeles() { return plugin.modeles(); }

    /** Un joueur qui revient revoit les modèles privés qui lui sont montrés. */
    @EventHandler
    public void arrivee(org.bukkit.event.player.PlayerJoinEvent e) {
        for (Modeles.Instance i : modeles().instances()) if (i.prive() && i.voit(e.getPlayer().getUniqueId())) i.appliquerVisibilite();
    }

    @EventHandler
    public void chargement(EntitiesLoadEvent e) {
        modeles().charger(e.getEntities());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void degats(EntityDamageEvent e) {
        Modeles.Instance i = modeles().instance(e.getEntity());
        Entity auteur = e.getDamageSource().getCausingEntity();
        if (i != null && i.surMob()) {
            // éclair blanc, arrêt sur l'impact, puis rouge (voir Instance.blesser) ; éclat en 3D si un joueur a frappé
            i.blesser();
            if (auteur instanceof Player && e.getFinalDamage() > 0) modeles().eclat(e.getEntity(), auteur, false);
        }
        // coup paré au bouclier : éclat plus grand devant celui qui pare
        if (e.getEntity() instanceof Player p && p.isBlocking() && auteur != null && auteur != p
                && (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK || e.getCause() == EntityDamageEvent.DamageCause.PROJECTILE)) {
            modeles().eclat(p, auteur, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void attaque(EntityDamageByEntityEvent e) {
        Entity source = e.getDamager();
        Modeles.Instance i = modeles().instance(source);
        if (i != null && i.surMob()) i.jouerAuto("attaque");
    }

    @EventHandler
    public void mort(EntityDeathEvent e) {
        Modeles.Instance i = modeles().instance(e.getEntity());
        if (i != null) i.mourir();
    }

    @EventHandler(ignoreCancelled = true)
    public void clic(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Interaction)) return;
        Modeles.Instance i = modeles().instance(e.getRightClicked());
        if (i != null) i.jouerAuto("clic");
    }
}

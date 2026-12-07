package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Le joueur dessiné dans une fenêtre (inventaire, et toute fenêtre qui passe par là) : c'est le jeu qui le dessine, même
 * quand le mod dessine son corps animé dans le monde. Sans cela, il ne se voyait plus dans son inventaire.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin {
    @Inject(method = "renderEntityInInventory", at = @At("HEAD"))
    private static void vorace$debut(CallbackInfo ci) {
        VoraceClient.dansInventaire = true;
    }

    @Inject(method = "renderEntityInInventory", at = @At("RETURN"))
    private static void vorace$fin(CallbackInfo ci) {
        VoraceClient.dansInventaire = false;
    }
}

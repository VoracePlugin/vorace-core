package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pendant un coup parti au clic, le corps du joueur n'est pas dessiné chez lui (vue de dos) : son pantin le remplace déjà,
 * le serveur ne le cachera qu'à sa réponse.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void vorace$cacherCorps(E entite, Frustum champ, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (entite == Minecraft.getInstance().player && VoraceClient.cacheJoueur()) cir.setReturnValue(false);
        // un joueur dont le mod dessine le corps animé avec son vrai skin : le jeu ne dessine pas le sien par-dessus
        else if (VoraceClient.corpsDessine(entite)) cir.setReturnValue(false);
    }
}

package fr.vorace.client.mixin;

import fr.vorace.client.EtatCache;
import fr.vorace.client.VoraceClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Le jeu prépare l'état de rendu de chaque entité à chaque image : on y note si le mod dessine lui-même son corps
 * (un joueur en pleine animation, ou soi-même pendant un coup parti au clic). L'entité reste « à dessiner » pour le jeu,
 * qui garde ainsi son ombre et le nom au-dessus de sa tête ; seul son corps est sauté (LivingEntityRendererMixin).
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V", at = @At("TAIL"))
    private void vorace$noterCorps(Entity entite, EntityRenderState etat, float partiel, CallbackInfo ci) {
        boolean cache = (entite == Minecraft.getInstance().player && VoraceClient.cacheJoueur()) || VoraceClient.corpsDessine(entite);
        ((EtatCache) etat).vorace$corpsCache(cache);
    }
}

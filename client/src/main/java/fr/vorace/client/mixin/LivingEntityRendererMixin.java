package fr.vorace.client.mixin;

import fr.vorace.client.EtatCache;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un joueur dont le mod dessine le corps animé : le jeu ne dessine ni son corps ni ses couches (armure, objets tenus),
 * mais garde son nom (ici) et son ombre (dessinée après, par le répartiteur des entités).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("HEAD"), cancellable = true)
    private void vorace$corpsParLeMod(LivingEntityRenderState etat, PoseStack pile, MultiBufferSource tampons, int lumiere, CallbackInfo ci) {
        if (!((EtatCache) etat).vorace$corpsCache()) return;
        if (etat.nameTag != null) ((EntityRendererInvoker) this).vorace$dessinerNom(etat, etat.nameTag, pile, tampons, lumiere);
        ci.cancel();
    }
}

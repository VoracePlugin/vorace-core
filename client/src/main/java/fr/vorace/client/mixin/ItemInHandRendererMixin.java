package fr.vorace.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import fr.vorace.client.VoraceClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pendant une compétence, un combo ou un coup parti au clic, la main et l'objet du jeu ne sont pas dessinés à la première
 * personne : on ne voit que les bras du corps animé. Le reste du temps (repos, marche, course du corps animé en permanence),
 * et toujours avec une carte en main, la main du jeu reste (voir VoraceClient.cacheMain).
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void vorace$cacherMain(float partiel, PoseStack pile, MultiBufferSource.BufferSource tampons, LocalPlayer joueur, int lumiere,
                                   CallbackInfo ci) {
        if (VoraceClient.cacheMain()) ci.cancel();
    }
}

package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Le bras du joueur se lève (clic d'attaque) : c'est l'instant où le jeu prévient le serveur. Si le serveur a annoncé le coup
 * que ce clic donnera, le mod fait partir son animation tout de suite, sans attendre la réponse.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;)V", at = @At("HEAD"))
    private void vorace$brasLeve(InteractionHand main, CallbackInfo ci) {
        VoraceClient.brasLeve(main);
    }
}

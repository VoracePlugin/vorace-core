package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.12.0) Les particules envoyées par le serveur passent d'abord par nos effets maison : s'ils en ont une à la place, le
 * jeu ne dessine pas la sienne. (Le paquet arrive deux fois ici : sur le fil du réseau, où l'on ne fait rien et où le jeu le
 * renvoie au fil du jeu, puis sur le fil du jeu.)
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleParticleEvent", at = @At("HEAD"), cancellable = true)
    private void vorace$effetsMaison(ClientboundLevelParticlesPacket paquet, CallbackInfo ci) {
        if (VoraceClient.particuleDuServeur(paquet)) ci.cancel();
    }
}

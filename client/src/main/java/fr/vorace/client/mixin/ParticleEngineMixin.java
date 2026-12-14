package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.12.0) Les émetteurs que le jeu pose sur une entité (étincelles d'un coup critique, totem) : remplacés par nos effets
 * maison.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {
    @Inject(method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V",
        at = @At("HEAD"), cancellable = true)
    private void vorace$emetteur(Entity entite, ParticleOptions particule, CallbackInfo ci) {
        if (VoraceClient.particulesSurEntite(entite, particule)) ci.cancel();
    }

    @Inject(method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V",
        at = @At("HEAD"), cancellable = true)
    private void vorace$emetteurDuree(Entity entite, ParticleOptions particule, int duree, CallbackInfo ci) {
        if (VoraceClient.particulesSurEntite(entite, particule)) ci.cancel();
    }
}

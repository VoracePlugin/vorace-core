package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** (0.12.0) La bouffée de fumée d'un mob qui meurt : notre poussière à la place. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "makePoofParticles", at = @At("HEAD"), cancellable = true)
    private void vorace$poussiere(CallbackInfo ci) {
        if (((LivingEntity) (Object) this).level().isClientSide() && VoraceClient.poussiereDeMort((LivingEntity) (Object) this)) ci.cancel();
    }
}

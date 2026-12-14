package fr.vorace.client.mixin;

import fr.vorace.client.VoraceClient;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.11.2) Le jeu vise les mobs dessinés par le mod sur la largeur de leur corps, pas seulement sur la boîte étroite de leur
 * entité de base : un coup qui touche le modèle qu'on voit touche le mob.
 */
@Mixin(Entity.class)
public abstract class EntityPickMixin {
    @Inject(method = "getPickRadius()F", at = @At("RETURN"), cancellable = true)
    private void vorace$visePlusLarge(CallbackInfoReturnable<Float> cir) {
        Entity e = (Entity) (Object) this;
        if (!e.level().isClientSide()) return;
        float plus = VoraceClient.elargissement(e);
        if (plus > 0f) cir.setReturnValue(cir.getReturnValue() + plus);
    }
}

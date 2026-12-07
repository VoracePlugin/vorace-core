package fr.vorace.client.mixin;

import fr.vorace.client.EtatCache;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
public abstract class EntityRenderStateMixin implements EtatCache {
    @Unique
    private boolean vorace$cache;

    @Override
    public boolean vorace$corpsCache() {
        return vorace$cache;
    }

    @Override
    public void vorace$corpsCache(boolean cache) {
        vorace$cache = cache;
    }
}

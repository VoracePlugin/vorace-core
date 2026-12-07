package fr.vorace.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Le nom au-dessus de la tête, tel que le jeu le dessine (avec le score sous le nom pour un joueur). */
@Mixin(EntityRenderer.class)
public interface EntityRendererInvoker {
    @Invoker("renderNameTag")
    void vorace$dessinerNom(EntityRenderState etat, Component nom, PoseStack pile, MultiBufferSource tampons, int lumiere);
}

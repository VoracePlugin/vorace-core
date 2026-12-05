package fr.vorace.client.mixin;

import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Ouvre l'état de rendu d'une entité d'affichage : le mod y pose, à chaque image de l'écran, la transformation qu'il a
 * calculée, à la place de celle que le jeu fait glisser entre deux poses du serveur.
 */
@Mixin(Display.class)
public interface DisplayAccessor {
    @Accessor("renderState")
    void vorace$renderState(Display.RenderState etat);
}

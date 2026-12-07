package fr.vorace.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/**
 * Les façons de dessiner du mod qui n'existent pas dans le jeu. Une sous-classe de {@link RenderType} pour atteindre ses
 * réglages (protégés) ; elle n'est jamais créée.
 */
public abstract class RenduVorace extends RenderType {

    private RenduVorace(String nom, VertexFormat format, VertexFormat.Mode mode, int taille, boolean a, boolean b, Runnable avant, Runnable apres) {
        super(nom, format, mode, taille, a, b, avant, apres);
    }

    /**
     * Lumière : couleurs ajoutées à l'image (comme l'éclair du jeu), sans texture, sans écrire la profondeur (les lueurs
     * se superposent sans se couper), visibles des deux côtés, cachées derrière les blocs.
     */
    public static final RenderType LUEUR = create("vorace_lueur", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1 << 16, false, true,
        RenderType.CompositeState.builder()
            .setShaderState(RENDERTYPE_LIGHTNING_SHADER)
            .setTransparencyState(LIGHTNING_TRANSPARENCY)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false));

    /**
     * Voile : couleurs posées par-dessus l'image (mélange ordinaire), sans texture, sans écrire la profondeur, visibles des
     * deux côtés, cachées derrière les blocs. Sous la lueur, il donne au sort sa couleur même sur un fond clair (ciel, neige).
     */
    public static final RenderType VOILE = create("vorace_voile", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1 << 16, false, true,
        RenderType.CompositeState.builder()
            .setShaderState(POSITION_COLOR_SHADER)
            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setWriteMaskState(COLOR_WRITE)
            .setCullState(NO_CULL)
            .createCompositeState(false));
}

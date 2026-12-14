package fr.vorace.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * (0.11.2) Teinte des sommets d'un dessin : les morceaux d'un mob touché sont dessinés comme des objets, que le jeu ne fait
 * pas rougir (le voile rouge des créatures ne passe que par la texture de leurs couleurs d'entité). On rougit donc nous-mêmes
 * la couleur de chaque sommet.
 */
final class Teinte {
    private Teinte() {}

    /** Les tampons du jeu, dont chaque sommet rougit de {@code force} (0 à 1). */
    static MultiBufferSource rouge(MultiBufferSource tampons, float force) {
        float k = Math.max(0f, Math.min(1f, force));
        return type -> new Rougi(tampons.getBuffer(type), k);
    }

    private record Rougi(VertexConsumer c, float k) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            c.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            // comme le voile des créatures touchées : le vert et le bleu baissent, le rouge monte un peu
            int rr = Math.min(255, Math.round(r + (255 - r) * 0.3f * k));
            int gg = Math.round(g * (1f - 0.62f * k));
            int bb = Math.round(b * (1f - 0.62f * k));
            c.setColor(rr, gg, bb, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            c.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            c.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            c.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            c.setNormal(x, y, z);
            return this;
        }
    }
}

package fr.vorace.client.mixin;

/** Marque posée sur l'état de rendu d'une entité : le mod dessine lui-même son corps à cette image. */
public interface EtatCache {
    boolean vorace$corpsCache();

    void vorace$corpsCache(boolean cache);
}

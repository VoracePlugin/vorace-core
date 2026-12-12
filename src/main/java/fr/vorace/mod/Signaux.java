package fr.vorace.mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * (1.29.0 / mod 0.11.0) Les zones d'attaque des mobs annoncées au sol ({@link Protocole#SIGNAL}), que le mod dessine
 * lui-même (sans Minecraft : le dessin est dans le mod). Chaque zone se remplit pendant son signal, éclate quand le coup
 * tombe, ou s'efface si l'attaque est annulée.
 */
public final class Signaux {

    /** Durée de l'éclat quand le coup tombe, et de l'effacement d'une attaque annulée (ns). */
    public static final long ECLAT_NS = 350_000_000L, EFFACE_NS = 200_000_000L;
    /** Une zone dont on n'a jamais reçu la fin disparaît au bout de son signal et de ce temps (ns). */
    static final long OUBLI_NS = 2_000_000_000L;

    public static final class Signal {
        public final int id;
        public int forme, couleur;
        public double x, y, z;
        public float dx, dz, rayon, largeur;
        public long debutNs, dureeNs;
        /** Fin reçue (ns), ou {@link Long#MIN_VALUE} ; le coup est tombé (sinon l'attaque est annulée). */
        public long finNs = Long.MIN_VALUE;
        public boolean frappe;

        Signal(int id) {
            this.id = id;
        }

        /** Part du signal écoulée (0 à 1). */
        public float progres(long ns) {
            if (finNs != Long.MIN_VALUE && frappe) return 1f;
            return dureeNs <= 0 ? 1f : (float) Math.max(0, Math.min(1, (double) (ns - debutNs) / dureeNs));
        }

        /** Temps écoulé depuis la fin (secondes), ou -1 si la zone n'est pas finie. */
        public double apresFin(long ns) {
            return finNs == Long.MIN_VALUE ? -1 : (ns - finNs) / 1e9;
        }
    }

    private final List<Signal> liste = new ArrayList<>();

    public List<Signal> liste() {
        return liste;
    }

    public void vider() {
        liste.clear();
    }

    void recevoir(Protocole.Signal s, long ns) {
        Signal z = trouver(s.id());
        boolean nouveau = z == null;
        if (nouveau) {
            z = new Signal(s.id());
            liste.add(z);
            if (liste.size() > 256) liste.remove(0);
            z.debutNs = ns - s.ecouleMs() * 1_000_000L;
        }
        z.forme = s.forme();
        z.x = s.x();
        z.y = s.y();
        z.z = s.z();
        float n = (float) Math.sqrt(s.dx() * s.dx() + s.dz() * s.dz());
        z.dx = n < 1e-4f ? 0f : s.dx() / n;
        z.dz = n < 1e-4f ? 1f : s.dz() / n;
        z.rayon = Math.max(0.2f, s.rayon());
        z.largeur = s.largeur();
        z.couleur = s.couleur() & 0xFFFFFF;
        z.dureeNs = Math.max(1, s.dureeMs()) * 1_000_000L;
    }

    void finir(int id, boolean frappe, long ns) {
        Signal z = trouver(id);
        if (z == null || z.finNs != Long.MIN_VALUE) return;
        z.finNs = ns;
        z.frappe = frappe;
    }

    /** Oublie les zones finies depuis assez longtemps. */
    public void avancer(long ns) {
        for (Iterator<Signal> it = liste.iterator(); it.hasNext(); ) {
            Signal z = it.next();
            double apres = z.apresFin(ns);
            if (apres >= 0 ? apres * 1e9 > (z.frappe ? ECLAT_NS : EFFACE_NS) : ns - z.debutNs > z.dureeNs + OUBLI_NS) it.remove();
        }
    }

    private Signal trouver(int id) {
        for (Signal z : liste) if (z.id == id) return z;
        return null;
    }
}

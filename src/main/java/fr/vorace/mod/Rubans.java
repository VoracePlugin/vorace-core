package fr.vorace.mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * (1.28.0) Les traînées des coups dessinées par le mod ({@link Protocole#RUBAN}), sans Minecraft : ce qui est à dessiner à
 * un instant donné. La lame passe du premier pas au dernier en {@link Protocole.Ruban#duree()} secondes ; chaque morceau
 * s'allume quand la lame y passe, puis s'efface en {@link Protocole.Ruban#vie()} secondes (le plus ancien d'abord).
 */
public final class Rubans {

    /** Une traînée reçue et l'instant (ns) où elle a commencé. */
    public record Trace(Protocole.Ruban ruban, long departNs) {
        /** Secondes depuis le début du passage de la lame. */
        public double age(long ns) {
            return (ns - departNs) / 1e9;
        }

        public boolean finie(long ns) {
            return age(ns) > ruban.duree() + ruban.vie() + 0.05;
        }

        /**
         * Éclat (0 à 1) du pas k à cet instant : 0 avant que la lame n'y passe, 1 juste après, puis il s'éteint doucement.
         */
        public double eclat(int k, long ns) {
            int n = ruban.pas();
            double passe = n <= 1 ? 0 : ruban.duree() * k / (n - 1.0);
            double t = age(ns) - passe;
            if (t < 0) return 0;
            double vie = Math.max(0.02, ruban.vie());
            if (t >= vie) return 0;
            double u = t / vie;
            return 1 - u * u * (3 - 2 * u);
        }
    }

    private final List<Trace> traces = new ArrayList<>();

    public void recevoir(Protocole.Ruban r, long ns) {
        if (r == null || r.pas() < 2) return;
        traces.add(new Trace(r, ns));
        if (traces.size() > 64) traces.remove(0);
    }

    /** Les traînées encore visibles (les finies sont oubliées). */
    public List<Trace> actives(long ns) {
        for (Iterator<Trace> it = traces.iterator(); it.hasNext(); ) if (it.next().finie(ns)) it.remove();
        return traces;
    }

    public void vider() {
        traces.clear();
    }
}

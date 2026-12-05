import fr.vorace.mod.Lecteur;
import fr.vorace.mod.Protocole;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;

/**
 * Rejoue ce qu'un faux joueur « mod » a reçu et ses clics dans le lecteur du mod : combien de coups partent au clic, combien
 * le serveur confirme (même animation), corrige (autre animation) ou ne joue pas ; et l'avance gagnée.
 */
public class Predit {
    public static void main(String[] a) throws Exception {
        String qui = a[1];
        Lecteur lecteur = new Lecteur();
        int[] moiId = {-1};
        double[][] oeilVu = {null};
        Lecteur.Monde monde = new Lecteur.Monde() {
            public float regard(int e) { return 0f; }
            public float hauteur(int e) { return 1.8f; }
            public int moi() { return moiId[0]; }
            public double[] oeil() { return oeilVu[0]; }
        };
        Map<Integer, Integer> types = new TreeMap<>();
        int clics = 0, partis = 0, clicsBloc = 0, partisBloc = 0, sansAnnonce = 0;
        List<Double> avances = new ArrayList<>(), retards = new ArrayList<>();
        long dernierClic = -1; boolean attendDepart = false; int departsSansClic = 0, veilles = 0;
        int[] avant = lecteur.predictions();
        long dessin = 0;
        Map<Integer, float[]> echelles = new HashMap<>();   // entité -> dernière échelle du serveur
        Set<Integer> entitesPantin = new HashSet<>();
        int cacheesEnVeille = -1; boolean enVeille = false;
        for (String ligne : Files.readAllLines(Path.of(a[0]))) {
            JsonObject o = JsonParser.parseString(ligne).getAsJsonObject();
            if (!o.has("qui") || !o.get("qui").getAsString().equals(qui)) continue;
            long ns = Long.parseLong(o.get("t").getAsString());
            // le lecteur dessine 60 fois par seconde entre deux événements
            while (dessin + 16_000_000L < ns) { dessin += 16_000_000L; lecteur.dessiner(dessin, monde, (e, t, g, s, d) -> { }); }
            if (o.has("note") && o.get("note").getAsString().equals("debut") && o.has("id")) moiId[0] = o.get("id").getAsInt();
            if (o.has("mod")) {
                byte[] m = Base64.getDecoder().decode(o.get("mod").getAsString());
                if (m[0] == Protocole.SORT) {
                    Protocole.Vol v = Protocole.lireSort(m);
                    // l'œil du bot : la ligne du premier sort qu'il a lancé (il ne bouge pas)
                    if (oeilVu[0] == null && v.lanceur() == moiId[0])
                        oeilVu[0] = new double[]{v.x() - v.dx() * v.sort().depart(), v.y() - v.dy() * v.sort().depart(), v.z() - v.dz() * v.sort().depart(), v.dx(), v.dy(), v.dz()};
                }
                types.merge((int) m[0], 1, Integer::sum);
                if (m[0] == Protocole.DEPART) {
                    if (attendDepart) { retards.add((ns - dernierClic) / 1e6); attendDepart = false; } else departsSansClic++;
                }
                if (m[0] == Protocole.VEILLE) { veilles++; enVeille = true; }
                if (m[0] == Protocole.IMAGES) enVeille = false;
                if (m[0] == Protocole.PANTIN) for (int e : Protocole.lirePantin(m).entites()) entitesPantin.add(e);
                int[] p0 = lecteur.predictions();
                lecteur.recevoir(m, ns);
                int[] p1 = lecteur.predictions();
                if (p1[1] > p0[1]) avances.add(lecteur.derniereAvance() * 1000);
            } else if (o.has("meta")) {
                JsonObject m = o.getAsJsonObject("meta");
                if (m.has("12")) { JsonObject x = m.getAsJsonObject("12"); echelles.put(o.get("entite").getAsInt(), new float[]{x.get("x").getAsFloat(), x.get("y").getAsFloat(), x.get("z").getAsFloat()}); }
            } else if (o.has("note") && o.get("note").getAsString().equals("clic")) {
                boolean bloc = o.has("bloc");
                // juste avant un clic en veille : toutes les entités du pantin sont-elles à l'échelle 0 côté serveur ?
                if (enVeille) {
                    int visibles = 0;
                    for (int e : entitesPantin) { float[] s = echelles.get(e); if (s != null && (s[0] != 0 || s[1] != 0 || s[2] != 0)) visibles++; }
                    cacheesEnVeille = java.lang.Math.max(cacheesEnVeille, visibles);
                }
                boolean annonce = lecteur.annonce();
                boolean parti = lecteur.clic(ns, bloc);
                if (bloc) { clicsBloc++; if (parti) partisBloc++; }
                else { clics++; if (parti) partis++; else if (!annonce) sansAnnonce++; }
                dernierClic = ns; attendDepart = true;
            }
        }
        for (int k = 0; k < 60; k++) { dessin += 16_000_000L; lecteur.dessiner(dessin, monde, (e, t, g, s, d) -> { }); }
        int[] p = lecteur.predictions();
        Collections.sort(avances); Collections.sort(retards);
        System.out.println(qui + " : messages " + types);
        System.out.println("  clics " + clics + " (hors bloc) : " + partis + " partis au clic, " + sansAnnonce + " sans annonce ; sur un bloc " + clicsBloc + " : " + partisBloc + " partis");
        System.out.println("  prédictions : " + p[0] + " parties, " + p[1] + " confirmées, " + p[2] + " abandonnées, " + p[3] + " corrigées");
        System.out.println("  avance gagnée (ms) : " + (avances.isEmpty() ? "-" : "min " + avances.get(0).intValue() + ", médiane " + avances.get(avances.size() / 2).intValue() + ", max " + avances.get(avances.size() - 1).intValue()));
        System.out.println("  réponse du serveur après le clic (ms) : " + (retards.isEmpty() ? "-" : "min " + retards.get(0).intValue() + ", médiane " + retards.get(retards.size() / 2).intValue() + ", max " + retards.get(retards.size() - 1).intValue()) + " ; départs sans clic " + departsSansClic);
        int[] so = lecteur.sorts().compteurs();
        System.out.println("  sorts : " + so[0] + " reçus du serveur, " + so[1] + " partis au clic, " + so[2] + " reconnus, " + so[3] + " effacés sans réponse, " + so[4] + " arrêts différents");
        System.out.println("  veilles " + veilles + " ; entités du pantin encore visibles côté serveur pendant une veille : " + cacheesEnVeille + " ; modèles " + lecteur.modeles());
    }
}

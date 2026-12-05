import fr.vorace.mod.Lecteur;
import fr.vorace.mod.Protocole;
import org.joml.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;

/** Rejoue ce qu'un faux joueur a reçu : les transformations calculées par le lecteur du mod contre celles du serveur. */
public class Rejeu {
    public static void main(String[] a) throws Exception {
        String qui = a[1];
        Lecteur lecteur = new Lecteur();
        lecteur.exact(true);
        Lecteur.Monde monde = new Lecteur.Monde() {
            public float regard(int e) { return Float.NaN; }
            public float hauteur(int e) { return Float.NaN; }
        };
        Map<Integer, float[]> srv = new HashMap<>();      // entité -> t(3) s(3) g(4) d(4), NaN si inconnu
        Map<Integer, float[]> mod = new HashMap<>();
        Map<Integer, Long> modNs = new HashMap<>();
        int compare = 0, mauvais = 0, sansMod = 0, images = 0; double pire = 0; List<Double> ecarts = new ArrayList<>();
        Map<Integer,Integer> types = new TreeMap<>();
        for (String ligne : Files.readAllLines(Path.of(a[0]))) {
            JsonObject o = JsonParser.parseString(ligne).getAsJsonObject();
            if (!o.has("qui") || !o.get("qui").getAsString().equals(qui)) continue;
            long ns = Long.parseLong(o.get("t").getAsString());
            if (o.has("mod")) {
                byte[] m = Base64.getDecoder().decode(o.get("mod").getAsString());
                types.merge((int) m[0], 1, Integer::sum);
                lecteur.recevoir(m, ns);
                if (m[0] == Protocole.IMAGES) {
                    images++;
                    final long n2 = ns;
                    lecteur.dessiner(ns, monde, (e, t, g, s, d) -> { mod.put(e, new float[]{t.x, t.y, t.z, s.x, s.y, s.z, g.x, g.y, g.z, g.w, d.x, d.y, d.z, d.w}); modNs.put(e, n2); });
                }
            } else if (o.has("meta")) {
                int e = o.get("entite").getAsInt();
                float[] v = srv.computeIfAbsent(e, k -> { float[] f = new float[14]; Arrays.fill(f, Float.NaN); return f; });
                JsonObject m = o.getAsJsonObject("meta");
                for (String k : m.keySet()) {
                    JsonObject x = m.getAsJsonObject(k);
                    int base = k.equals("11") ? 0 : k.equals("12") ? 3 : k.equals("13") ? 6 : 10;
                    v[base] = x.get("x").getAsFloat(); v[base + 1] = x.get("y").getAsFloat(); v[base + 2] = x.get("z").getAsFloat();
                    if (base >= 6) v[base + 3] = x.get("w").getAsFloat();
                }
                boolean complet = true;
                for (float f : v) complet &= !Float.isNaN(f);
                if (!complet) continue;
                float[] c = mod.get(e);
                if (c == null || ns - modNs.get(e) > 40_000_000L) { if (lecteur.connue(e)) sansMod++; continue; }
                Matrix4f ms = new Matrix4f().translate(v[0], v[1], v[2]).rotate(new Quaternionf(v[6], v[7], v[8], v[9])).scale(v[3], v[4], v[5]).rotate(new Quaternionf(v[10], v[11], v[12], v[13]));
                Matrix4f mm = new Matrix4f().translate(c[0], c[1], c[2]).rotate(new Quaternionf(c[6], c[7], c[8], c[9])).scale(c[3], c[4], c[5]).rotate(new Quaternionf(c[10], c[11], c[12], c[13]));
                float[] fa = ms.get(new float[16]), fb = mm.get(new float[16]);
                double ec = 0;
                for (int k = 0; k < 16; k++) ec = java.lang.Math.max(ec, java.lang.Math.abs(fa[k] - fb[k]));
                compare++; ecarts.add(ec);
                if (ec > 2e-3) { mauvais++; if (mauvais <= 6) System.out.println("  écart " + ec + " entité " + e + " srv=" + Arrays.toString(v) + " mod=" + Arrays.toString(c)); }
                pire = java.lang.Math.max(pire, ec);
            }
        }
        Collections.sort(ecarts);
        System.out.println(qui + " : messages " + types + ", " + images + " lots d'images, " + compare + " transformations comparées, " + mauvais + " au-delà de 0,002 (pire " + pire
            + ", médiane " + (ecarts.isEmpty() ? 0 : ecarts.get(ecarts.size() / 2)) + "), " + sansMod + " mises à jour d'entités connues sans image du mod au même tic ; modèles " + lecteur.modeles() + ", animations " + lecteur.animations());
    }
}

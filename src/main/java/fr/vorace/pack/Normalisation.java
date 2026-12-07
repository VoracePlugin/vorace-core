package fr.vorace.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Rend les chemins du pack acceptables par le jeu.
 * <p>
 * Minecraft n'accepte que [a-z0-9/._-] dans un chemin de ressource. Une seule majuscule dans un
 * fichier de police suffit pour qu'il rejette TOUTE la police (tous les glyphes de tous les plugins
 * deviennent des carrés blancs). On corrige donc avant de zipper :
 * <ol>
 *   <li>les fichiers sous assets/ dont le chemin a des majuscules sont renommés en minuscules,
 *       et les références exactes à ces fichiers dans les JSON sont réécrites ;</li>
 *   <li>dans les polices, un fournisseur dont le fichier reste invalide est retiré (avec une erreur
 *       au journal) au lieu de casser la police entière.</li>
 * </ol>
 */
final class Normalisation {

    private static final Pattern CHEMIN = Pattern.compile("[a-z0-9/._-]*");
    private static final Pattern ESPACE = Pattern.compile("[a-z0-9_.-]+");

    private Normalisation() {}

    static boolean cheminValide(String s) { return CHEMIN.matcher(s).matches(); }

    /** Une référence « ns:chemin » ou « chemin » est-elle acceptée par le jeu ? */
    static boolean referenceValide(String ref) {
        int i = ref.indexOf(':');
        if (i < 0) return cheminValide(ref);
        return ESPACE.matcher(ref.substring(0, i)).matches() && cheminValide(ref.substring(i + 1));
    }

    static void appliquer(Map<String, byte[]> fichiers, Journal journal) {
        // 1) renommer les fichiers fautifs, et retenir comment les JSON y font référence
        Map<String, String> references = new HashMap<>();
        List<String> fautifs = new ArrayList<>();
        for (String chemin : fichiers.keySet()) {
            if (chemin.startsWith("assets/") && !cheminValide(chemin.substring(7)) && cheminValide(chemin.substring(7).toLowerCase(Locale.ROOT))) {
                fautifs.add(chemin);
            }
        }
        int renommes = 0;
        for (String chemin : fautifs) {
            String bas = chemin.toLowerCase(Locale.ROOT);
            if (fichiers.containsKey(bas)) {
                journal.conflit(chemin + " : déjà présent en minuscules, version en majuscules ignorée");
                fichiers.remove(chemin);
                continue;
            }
            fichiers.put(bas, fichiers.remove(chemin));
            renommes++;
            // assets/<ns>/<type>/<reste>
            String[] p = chemin.split("/", 4);
            if (p.length < 4) continue;
            String ns = p[1], reste = p[3];
            String resteBas = reste.toLowerCase(Locale.ROOT);
            int point = reste.lastIndexOf('.');
            String sansExt = point > 0 && reste.indexOf('/', point) < 0 ? reste.substring(0, point) : reste;
            String sansExtBas = sansExt.toLowerCase(Locale.ROOT);
            references.put(ns + ":" + reste, ns + ":" + resteBas);
            references.put(ns + ":" + sansExt, ns + ":" + sansExtBas);
            if (ns.equals("minecraft")) {
                references.put(reste, resteBas);
                references.put(sansExt, sansExtBas);
            }
        }
        if (renommes > 0) journal.info(renommes + " fichier(s) renommé(s) en minuscules (le jeu refuse les majuscules)");

        // 2) réécrire les références et nettoyer les polices
        int jsonModifies = 0;
        for (Map.Entry<String, byte[]> e : fichiers.entrySet()) {
            String chemin = e.getKey();
            if (!chemin.startsWith("assets/") || !chemin.endsWith(".json")) continue;
            boolean police = chemin.split("/").length >= 4 && chemin.split("/")[2].equals("font");
            if (references.isEmpty() && !police) continue;
            JsonElement j = Fusion.lireJson(e.getValue());
            if (j == null) continue;
            boolean change = references.isEmpty() ? false : reecrire(j, references);
            if (police && j.isJsonObject()) change |= nettoyerPolice(chemin, j.getAsJsonObject(), journal);
            if (change) {
                e.setValue(j.toString().getBytes(StandardCharsets.UTF_8));
                jsonModifies++;
            }
        }
        if (jsonModifies > 0) journal.info(jsonModifies + " fichier(s) JSON corrigé(s) (chemins en minuscules)");
    }

    /** Remplace les chaînes égales à une référence renommée. Retourne vrai si quelque chose a changé. */
    private static boolean reecrire(JsonElement j, Map<String, String> refs) {
        boolean change = false;
        if (j.isJsonObject()) {
            JsonObject o = j.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                JsonElement v = e.getValue();
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String n = refs.get(v.getAsString());
                    if (n != null) { e.setValue(new JsonPrimitive(n)); change = true; }
                } else {
                    change |= reecrire(v, refs);
                }
            }
        } else if (j.isJsonArray()) {
            JsonArray a = j.getAsJsonArray();
            for (int i = 0; i < a.size(); i++) {
                JsonElement v = a.get(i);
                if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                    String n = refs.get(v.getAsString());
                    if (n != null) { a.set(i, new JsonPrimitive(n)); change = true; }
                } else {
                    change |= reecrire(v, refs);
                }
            }
        }
        return change;
    }

    /** Retire les fournisseurs dont le fichier ou l'identifiant est invalide, pour sauver le reste de la police. */
    private static boolean nettoyerPolice(String chemin, JsonObject police, Journal journal) {
        JsonElement pr = police.get("providers");
        if (pr == null || !pr.isJsonArray()) return false;
        boolean change = false;
        for (Iterator<JsonElement> it = pr.getAsJsonArray().iterator(); it.hasNext(); ) {
            JsonElement p = it.next();
            if (!p.isJsonObject()) continue;
            String mauvais = null;
            for (String cle : new String[]{"file", "id", "location"}) {
                JsonElement v = p.getAsJsonObject().get(cle);
                if (v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString() && !referenceValide(v.getAsString())) {
                    mauvais = v.getAsString();
                }
            }
            if (mauvais != null) {
                it.remove();
                change = true;
                journal.erreur(chemin + " : glyphe retiré, chemin refusé par le jeu « " + mauvais + " »");
            }
        }
        return change;
    }
}

package fr.vorace.objets;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.vorace.pack.FormatPack;
import fr.vorace.pack.Fusion;
import fr.vorace.pack.Journal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Écrit les fichiers du pack pour les objets de Vorace (espace de noms "vorace").
 * <ul>
 *   <li>1.21.4 et plus : assets/vorace/items/&lt;id&gt;.json + composant item_model "vorace:&lt;id&gt;" ;</li>
 *   <li>1.21.2 et 1.21.3 : composant item_model qui pointe directement vers assets/vorace/models/item/&lt;id&gt;.json ;</li>
 *   <li>1.21 et 1.21.1 : custom_model_data + "overrides" dans le modèle de l'objet de base.</li>
 * </ul>
 */
public final class GenerateurPack {

    public static final String NS = "vorace";

    /** Objets tenus en main comme un outil dans le jeu de base (pour 1.21 / 1.21.1). */
    private static final Set<String> OUTILS = Set.of("stick", "blaze_rod", "breeze_rod", "bone", "bamboo",
        "fishing_rod", "carrot_on_a_stick", "warped_fungus_on_a_stick", "mace", "trident", "debug_stick");

    private GenerateurPack() {}

    public static Map<String, byte[]> generer(List<Visuel> visuels, Path ressources, FormatPack format, Journal journal) {
        Map<String, byte[]> sortie = new TreeMap<>();
        Map<String, List<Visuel>> parMateriau = new TreeMap<>();
        Path textures = ressources.resolve("textures");
        Path modeles = ressources.resolve("modeles");

        for (Visuel v : visuels) {
            String chemin = "assets/" + NS + "/models/item/" + v.id() + ".json";
            JsonObject modele;
            if (v.modele() != null) {
                Path f = modeles.resolve(v.modele().endsWith(".json") ? v.modele() : v.modele() + ".json");
                JsonElement lu = lire(f);
                if (lu == null || !lu.isJsonObject()) {
                    journal.erreur("Objet " + v.id() + " : modèle introuvable ou illisible (" + relatif(ressources, f) + ")");
                    continue;
                }
                modele = lu.getAsJsonObject();
                remapperTextures(modele, textures, sortie, journal, v.id());
            } else if (v.texture() != null) {
                if (!copierTexture(v.texture(), textures, sortie)) {
                    journal.erreur("Objet " + v.id() + " : texture introuvable (ressources/textures/" + v.texture() + ".png)");
                    continue;
                }
                modele = new JsonObject();
                modele.addProperty("parent", v.enMain() ? "minecraft:item/handheld" : "minecraft:item/generated");
                JsonObject tex = new JsonObject();
                tex.addProperty("layer0", NS + ":item/" + v.texture());
                modele.add("textures", tex);
            } else if (v.parent() != null) {
                modele = new JsonObject();
                modele.addProperty("parent", v.parent());
            } else {
                continue; // objet sans apparence propre : il garde celle de son objet de base
            }
            sortie.put(chemin, modele.toString().getBytes(StandardCharsets.UTF_8));

            if (format.majeur() >= 46) {
                JsonObject m = new JsonObject();
                m.addProperty("type", "minecraft:model");
                m.addProperty("model", NS + ":item/" + v.id());
                if (v.id().startsWith("anime/")) {
                    // parties des modèles animés : teinte réglée par le serveur (rouge pendant les dégâts), blanche sinon
                    JsonArray tints = new JsonArray();
                    JsonObject t = new JsonObject();
                    t.addProperty("type", "minecraft:custom_model_data");
                    t.addProperty("index", 0);
                    t.addProperty("default", -1);
                    tints.add(t);
                    m.add("tints", tints);
                } else if (v.teinte() != null || v.id().startsWith("pantin_armure/")) {
                    JsonArray tints = new JsonArray();
                    if (v.teinte() != null) {
                        JsonObject t = new JsonObject();
                        t.addProperty("type", "minecraft:dye");
                        t.addProperty("default", v.teinte());
                        tints.add(t);
                    }
                    if (v.id().startsWith("pantin_armure/")) {
                        // armure du pantin : teinte blanche, sauf sur les bras de sa propre copie (marque, voir MarqueSoi)
                        JsonObject t = new JsonObject();
                        t.addProperty("type", "minecraft:custom_model_data");
                        t.addProperty("index", 0);
                        t.addProperty("default", -1);
                        tints.add(t);
                    }
                    m.add("tints", tints);
                }
                JsonObject def = new JsonObject();
                def.add("model", v.modele() != null ? etats(v, m, modeles, textures, sortie, journal) : m);
                sortie.put("assets/" + NS + "/items/" + v.id() + ".json", def.toString().getBytes(StandardCharsets.UTF_8));
            } else if (format.majeur() < 42) {
                parMateriau.computeIfAbsent(v.materiau(), k -> new ArrayList<>()).add(v);
            }
        }

        // 1.21 / 1.21.1 : un modèle de base par objet Minecraft utilisé, avec ses "overrides"
        for (Map.Entry<String, List<Visuel>> e : parMateriau.entrySet()) {
            String mat = e.getKey();
            JsonObject base = new JsonObject();
            base.addProperty("parent", OUTILS.contains(mat) || mat.endsWith("_sword") || mat.endsWith("_axe")
                || mat.endsWith("_pickaxe") || mat.endsWith("_shovel") || mat.endsWith("_hoe") ? "minecraft:item/handheld" : "minecraft:item/generated");
            JsonObject tex = new JsonObject();
            tex.addProperty("layer0", "minecraft:item/" + mat);
            base.add("textures", tex);
            JsonArray overrides = new JsonArray();
            e.getValue().stream().sorted((a, b) -> Integer.compare(a.cmd(), b.cmd())).forEach(v -> {
                JsonObject o = new JsonObject();
                JsonObject p = new JsonObject();
                p.addProperty("custom_model_data", v.cmd());
                o.add("predicate", p);
                o.addProperty("model", NS + ":item/" + v.id());
                overrides.add(o);
            });
            base.add("overrides", overrides);
            sortie.put("assets/minecraft/models/item/" + mat + ".json", base.toString().getBytes(StandardCharsets.UTF_8));
        }
        return sortie;
    }

    /** Drapeau 5 de custom_model_data, « tendu » : arc du pantin d'un joueur qui vise (voir ObjetsCaches.tendu). */
    private static final int TENDU = 5;

    /**
     * Modèles d'état à côté du modèle d'un objet (ressources/modeles/&lt;modele&gt;_tension_0, _1, _2 ; _charge) :
     * <ul>
     *   <li>arc : en main tirée, les trois tensions selon la durée du tir (comme l'arc du jeu) ; tendu sur le pantin ;</li>
     *   <li>arbalète : les trois tensions pendant le chargement (crossbow/pull), puis le modèle « _charge » une fois
     *   chargée (flèche ou fusée) ; au repos, le modèle de l'objet (sans carreau).</li>
     * </ul>
     * Sans ces fichiers : le modèle de l'objet seul.
     */
    static JsonObject etats(Visuel v, JsonObject repos, Path modeles, Path textures, Map<String, byte[]> sortie, Journal journal) {
        String base = v.modele().endsWith(".json") ? v.modele().substring(0, v.modele().length() - 5) : v.modele();
        String ouvert = cheminOuvert(base, modeles);
        if (ouvert != null) {
            // livre (grimoire, codex) : dessiné ouvert dans la main du pantin (drapeau 6, voir ObjetsCaches.OUVERT)
            JsonObject o = modeleEtat(v, ouvert, "", "_ouvert", modeles, textures, sortie, journal);
            if (o == null) return repos;
            JsonObject c = new JsonObject();
            c.addProperty("type", "minecraft:condition");
            c.addProperty("property", "minecraft:custom_model_data");
            c.addProperty("index", OUVERT);
            c.add("on_true", o);
            c.add("on_false", repos);
            // (1.26.0, Antoine : « il faudrait que je le voie en première personne ouvert aussi ») : la main du jeu, à la
            // première personne, le tient ouvert elle aussi
            JsonObject choix = new JsonObject();
            choix.addProperty("type", "minecraft:select");
            choix.addProperty("property", "minecraft:display_context");
            JsonArray cas = new JsonArray();
            JsonObject premiere = new JsonObject();
            JsonArray quand = new JsonArray();
            quand.add("firstperson_righthand");
            quand.add("firstperson_lefthand");
            premiere.add("when", quand);
            premiere.add("model", o.deepCopy());
            cas.add(premiere);
            choix.add("cases", cas);
            choix.add("fallback", c);
            return choix;
        }
        if (!Files.isRegularFile(modeles.resolve(base + "_tension_0.json"))) return repos;
        JsonObject[] t = new JsonObject[3];
        for (int i = 0; i < 3; i++) {
            t[i] = modeleEtat(v, base, "_tension_" + i, modeles, textures, sortie, journal);
            if (t[i] == null) return repos;
        }
        boolean arbalete = "crossbow".equalsIgnoreCase(v.materiau());
        JsonObject tir = new JsonObject();
        tir.addProperty("type", "minecraft:range_dispatch");
        JsonArray paliers = new JsonArray();
        double[] seuils = arbalete ? new double[]{0.58, 1.0} : new double[]{0.65, 0.9};
        for (int i = 0; i < 2; i++) {
            JsonObject e = new JsonObject();
            e.addProperty("threshold", seuils[i]);
            e.add("model", t[i + 1]);
            paliers.add(e);
        }
        if (arbalete) {
            tir.addProperty("property", "minecraft:crossbow/pull");
        } else {
            tir.addProperty("property", "minecraft:use_duration");
            tir.addProperty("scale", 0.05);
        }
        tir.add("entries", paliers);
        tir.add("fallback", t[0]);
        JsonObject auRepos = repos;
        if (arbalete) {
            JsonObject charge = Files.isRegularFile(modeles.resolve(base + "_charge.json"))
                ? modeleEtat(v, base, "_charge", modeles, textures, sortie, journal) : null;
            if (charge != null) {
                JsonObject sel = new JsonObject();
                sel.addProperty("type", "minecraft:select");
                sel.addProperty("property", "minecraft:charge_type");
                JsonArray cases = new JsonArray();
                for (String type : new String[]{"arrow", "rocket"}) {
                    JsonObject c = new JsonObject();
                    c.addProperty("when", type);
                    c.add("model", charge.deepCopy());
                    cases.add(c);
                }
                sel.add("cases", cases);
                sel.add("fallback", repos);
                auRepos = sel;
            }
        }
        JsonObject c = new JsonObject();
        c.addProperty("type", "minecraft:condition");
        c.addProperty("property", "minecraft:using_item");
        c.add("on_true", tir);
        c.add("on_false", auRepos);
        if (arbalete) return c;
        // l'arc que tient le pantin d'un joueur qui vise : un affichage d'objet n'a pas de porteur (« using_item » faux)
        JsonObject tendu = new JsonObject();
        tendu.addProperty("type", "minecraft:condition");
        tendu.addProperty("property", "minecraft:custom_model_data");
        tendu.addProperty("index", TENDU);
        tendu.add("on_true", t[2].deepCopy());
        tendu.add("on_false", c);
        return tendu;
    }

    /** Drapeau 6 de custom_model_data, « ouvert » : livre tenu par le pantin (ObjetsCaches.OUVERT). */
    private static final int OUVERT = 6;

    /**
     * Modèle « ouvert » d'un livre : &lt;modele&gt;_ouvert, ou le dossier voisin de la forge
     * (babel/forge/grimoire/grimoire_acier : babel/forge/grimoire_ouvert/grimoire_ouvert_acier). Null s'il n'y en a pas.
     */
    static String cheminOuvert(String base, Path modeles) {
        if (Files.isRegularFile(modeles.resolve(base + "_ouvert.json"))) return base + "_ouvert";
        int i = base.lastIndexOf('/');
        if (i <= 0) return null;
        String dossier = base.substring(0, i), nom = base.substring(i + 1);
        int j = dossier.lastIndexOf('/');
        String d = dossier.substring(j + 1);
        if (!nom.startsWith(d + "_") || d.endsWith("_ouvert")) return null;
        String autre = dossier + "_ouvert/" + d + "_ouvert" + nom.substring(d.length());
        return Files.isRegularFile(modeles.resolve(autre + ".json")) ? autre : null;
    }

    private static JsonObject modeleEtat(Visuel v, String base, String suffixe, Path modeles, Path textures, Map<String, byte[]> sortie, Journal journal) {
        return modeleEtat(v, base, suffixe, suffixe, modeles, textures, sortie, journal);
    }

    private static JsonObject modeleEtat(Visuel v, String base, String suffixe, String sortieSuffixe, Path modeles, Path textures,
                                         Map<String, byte[]> sortie, Journal journal) {
        JsonElement lu = lire(modeles.resolve(base + suffixe + ".json"));
        if (lu == null || !lu.isJsonObject()) {
            journal.erreur("Objet " + v.id() + " : modèle d'état illisible (ressources/modeles/" + base + suffixe + ".json)");
            return null;
        }
        JsonObject mod = lu.getAsJsonObject();
        remapperTextures(mod, textures, sortie, journal, v.id());
        sortie.put("assets/" + NS + "/models/item/" + v.id() + sortieSuffixe + ".json", mod.toString().getBytes(StandardCharsets.UTF_8));
        JsonObject r = new JsonObject();
        r.addProperty("type", "minecraft:model");
        r.addProperty("model", NS + ":item/" + v.id() + sortieSuffixe);
        return r;
    }

    /**
     * Les modèles exportés par Blockbench citent leurs textures de plusieurs façons ("epee", "item/epee",
     * "minecraft:item/epee"...). Si une texture du même nom existe dans ressources/textures, on la relie à
     * "vorace:item/..." et on la copie dans le pack. Les textures du jeu de base restent telles quelles.
     */
    public static void remapperTextures(JsonObject modele, Path textures, Map<String, byte[]> sortie, Journal journal, String id) {
        if (!modele.has("textures") || !modele.get("textures").isJsonObject()) return;
        JsonObject t = modele.getAsJsonObject("textures");
        for (Map.Entry<String, JsonElement> e : new LinkedHashMap<>(asMap(t)).entrySet()) {
            if (!e.getValue().isJsonPrimitive()) continue;
            String valeur = e.getValue().getAsString();
            if (valeur.startsWith("#")) continue;
            String ns = null;
            String chemin = valeur;
            int deuxPoints = valeur.indexOf(':');
            if (deuxPoints >= 0) {
                ns = valeur.substring(0, deuxPoints);
                chemin = valeur.substring(deuxPoints + 1);
            }
            if (ns != null && !ns.equals("minecraft") && !ns.equals(NS)) continue; // texture d'un autre pack
            String trouve = null;
            List<String> candidats = new ArrayList<>(List.of(chemin));
            for (String prefixe : List.of("item/", "items/", "block/", "blocks/", "textures/")) {
                if (chemin.startsWith(prefixe)) candidats.add(chemin.substring(prefixe.length()));
            }
            candidats.add(chemin.substring(chemin.lastIndexOf('/') + 1));
            for (String c : candidats) {
                if (Files.isRegularFile(textures.resolve(c + ".png"))) { trouve = c; break; }
            }
            if (trouve != null) {
                copierTexture(trouve, textures, sortie);
                t.addProperty(e.getKey(), NS + ":item/" + trouve);
            } else if (ns == null || ns.equals(NS)) {
                journal.conflit("Objet " + id + " : texture « " + valeur + " » absente de ressources/textures (gardée telle quelle)");
            }
        }
    }

    private static Map<String, JsonElement> asMap(JsonObject o) {
        Map<String, JsonElement> m = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) m.put(e.getKey(), e.getValue());
        return m;
    }

    public static boolean copierTexture(String chemin, Path textures, Map<String, byte[]> sortie) {
        Path png = textures.resolve(chemin + ".png");
        if (!Files.isRegularFile(png)) return false;
        try {
            sortie.put("assets/" + NS + "/textures/item/" + chemin + ".png", Files.readAllBytes(png));
            Path anim = textures.resolve(chemin + ".png.mcmeta");
            if (Files.isRegularFile(anim)) sortie.put("assets/" + NS + "/textures/item/" + chemin + ".png.mcmeta", Files.readAllBytes(anim));
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    public static JsonElement lire(Path f) {
        try {
            return Files.isRegularFile(f) ? Fusion.lireJson(Files.readAllBytes(f)) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String relatif(Path base, Path f) {
        try { return base.relativize(f).toString().replace('\\', '/'); } catch (Exception e) { return f.toString(); }
    }
}

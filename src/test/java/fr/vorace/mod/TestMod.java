package fr.vorace.mod;

import fr.vorace.modeles.Animateur;
import fr.vorace.modeles.Animateur.Pose;
import fr.vorace.modeles.LecteurBBModel;
import fr.vorace.modeles.ModeleBB;
import fr.vorace.modeles.ModeleBB.Animation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mod client : les messages se relisent tels qu'ils ont été écrits, et le lecteur du mod retrouve, à l'instant d'une image du
 * serveur, exactement les transformations que le serveur a données à ses entités d'affichage ; entre deux images, il suit la
 * courbe de l'animation (et non la corde entre deux poses).
 */
public final class TestMod {
    static int echecs = 0;
    static void verifier(boolean ok, String quoi) { System.out.println((ok ? "OK    " : "ECHEC ") + quoi); if (!ok) echecs++; }

    static ModeleBB lire(String nom) throws Exception {
        try (InputStream in = TestMod.class.getClassLoader().getResourceAsStream("exemples/modeles/" + nom + ".bbmodel")) {
            return LecteurBBModel.lire(nom, new String(in.readAllBytes(), StandardCharsets.UTF_8), new ArrayList<>());
        }
    }

    /** Ce que le serveur donnerait à une entité d'affichage : {translation, gauche, échelle, droite}. */
    record Transfo(Vector3f t, Quaternionf g, Vector3f e, Quaternionf d) {}

    static final float SIEGE = 1.8f, RECUL = 0.25f;
    static final Quaternionf TENUE = new Quaternionf().rotateX((float) Math.toRadians(-90)).rotateY((float) Math.toRadians(180));

    /** Comme Modeles.dessiner : un morceau par os (entité 1000 + k), sa copie pour soi (2000 + k), un objet tenu par os (3000 + k). */
    static Map<Integer, Transfo> serveur(ModeleBB m, Pose[] poses, float yaw) {
        Map<Integer, Transfo> r = new HashMap<>();
        Quaternionf droite = Animateur.demiTour();
        Vector3f recul = new Quaternionf().rotateY((float) (Math.PI - Math.toRadians(yaw))).transform(new Vector3f(0, 0, RECUL));
        for (int k = 0; k < poses.length; k++) {
            Pose p = poses[k];
            if (p == null) continue;
            Vector3f ech = new Vector3f(p.echelle()).div((float) m.parties().get(k).echelle());
            Vector3f t = new Vector3f(p.translation()).sub(0, SIEGE, 0);
            r.put(1000 + k, new Transfo(t, new Quaternionf(p.rotation()), ech, droite));
            r.put(2000 + k, new Transfo(new Vector3f(t).add(recul), new Quaternionf(p.rotation()), ech, droite));
            Vector3f to = new Vector3f(t).add(new Quaternionf(p.rotation()).transform(new Vector3f(1f, -3f, -2f).div(16f).mul(ech)));
            r.put(3000 + k, new Transfo(to, new Quaternionf(p.rotation()).mul(TENUE), new Vector3f(ech).mul(0.625f), droite));
        }
        return r;
    }

    static List<Protocole.Liaison> liaisons(Pose[] poses, Map<Integer, Transfo> tr, float yaw) {
        List<Protocole.Liaison> l = new ArrayList<>();
        Vector3f recul = new Quaternionf().rotateY((float) (Math.PI - Math.toRadians(yaw))).transform(new Vector3f(0, 0, RECUL));
        for (Map.Entry<Integer, Transfo> e : tr.entrySet()) {
            int k = e.getKey() % 1000;
            boolean soi = e.getKey() / 1000 == 2;
            Vector3f avant = new Vector3f(0, -SIEGE, 0);
            if (soi) avant.add(recul);
            Transfo t = e.getValue();
            Protocole.Liaison li = Protocole.lier(e.getKey(), k, Protocole.PORTE | (soi ? Protocole.SOI : 0), poses[k], avant, t.t(), t.g(), t.e(), t.d());
            if (li != null) l.add(li);
        }
        return l;
    }

    static double ecart(Transfo a, Vector3f t, Quaternionf g, Vector3f e, Quaternionf d) {
        // on compare les matrices : deux décompositions différentes peuvent donner la même image
        org.joml.Matrix4f ma = new org.joml.Matrix4f().translate(a.t()).rotate(a.g()).scale(a.e()).rotate(a.d());
        org.joml.Matrix4f mb = new org.joml.Matrix4f().translate(t).rotate(g).scale(e).rotate(d);
        float[] fa = ma.get(new float[16]), fb = mb.get(new float[16]);
        double max = 0;
        for (int k = 0; k < 16; k++) max = Math.max(max, Math.abs(fa[k] - fb[k]));
        return max;
    }

    /** Écart max entre ce que le lecteur pose à l'instant ns et les transformations attendues ; 99 s'il en manque. */
    static double ecartA(Lecteur l, long ns, Lecteur.Monde monde, Map<Integer, Transfo> attendu) {
        Map<Integer, Transfo> vu = new HashMap<>();
        l.dessiner(ns, monde, (e, tt, g, ee, d) -> vu.put(e, new Transfo(new Vector3f(tt), new Quaternionf(g), new Vector3f(ee), new Quaternionf(d))));
        double pire = 0;
        for (Map.Entry<Integer, Transfo> e : attendu.entrySet()) {
            Transfo v = vu.get(e.getKey());
            pire = Math.max(pire, v == null ? 99 : ecart(e.getValue(), v.t(), v.g(), v.e(), v.d()));
        }
        return pire;
    }

    /** Coups prédits : le geste part au clic, garde son avance quand le serveur confirme, s'efface ou se corrige sinon. */
    static void predictions(ModeleBB m, Animation essai, Animation salut) throws Exception {
        final long ms = 1_000_000L;
        float yaw = 40f;
        Lecteur.Monde monde = new Lecteur.Monde() {
            public float regard(int entite) { return 40f; }
            public float hauteur(int entite) { return SIEGE; }
        };
        java.util.function.BiFunction<Animation, Double, Map<Integer, Transfo>> pose = (a, t) ->
            serveur(m, Animateur.posesCompletes(m, List.of(new Animateur.Couche(a, t, 1f, false)), yaw, 1f, 0f, 0f, 0f), yaw);
        Lecteur l = new Lecteur();
        l.recevoir(Protocole.squelette(1, m), 0);
        l.recevoir(Protocole.animation(10, essai), 0);
        l.recevoir(Protocole.animation(11, salut), 0);
        Pose[] repos = Animateur.posesCompletes(m, List.of(), yaw, 1f, 0f, 0f, 0f);
        Map<Integer, Transfo> tr = serveur(m, repos, yaw);
        long t0 = 5_000 * ms;
        l.recevoir(Protocole.pantin(new Protocole.Pantin(7, 1, 99, 1f, RECUL, true, tr.keySet().stream().mapToInt(Integer::intValue).toArray())), t0);
        l.recevoir(Protocole.liaisons(7, liaisons(repos, tr, yaw)), t0);
        l.recevoir(Protocole.veille(7, SIEGE), t0);
        int[] poses = {0};
        l.dessiner(t0, monde, (e, tt, g, ee, d) -> poses[0]++);
        verifier(poses[0] == 0 && l.pilotes() == 0, "veille : le pantin en veille n'est pas piloté");

        // annonce, clic sur un bloc (rien), clic dans le vide (le geste part)
        Protocole.Prevu relu = Protocole.lirePrevu(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1), new Protocole.Coup(11, 30, 900)), 120, 1)));
        verifier(relu.instance() == 7 && relu.coups().size() == 2 && relu.coups().get(1).equals(new Protocole.Coup(11, 30, 900)) && relu.memoireMs() == 120
            && relu.drapeaux() == 1, "coups prévus : le message se relit");
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1)), 0, Protocole.PAS_SUR_BLOC)), t0);
        verifier(!l.clic(t0 + 100 * ms, true) && !l.cacheJoueur(t0 + 100 * ms), "coup prédit : un clic sur un bloc ne lance rien");
        verifier(l.clic(t0 + 100 * ms, false) && l.cacheJoueur(t0 + 100 * ms), "coup prédit : le clic lance le geste, la main du jeu est cachée");
        verifier(!l.clic(t0 + 110 * ms, false), "coup prédit : une annonce sert pour un seul clic");
        double e1 = ecartA(l, t0 + 130 * ms, monde, pose.apply(essai, 0.03));
        verifier(e1 < 2e-4 && l.pilotes() == 1, "coup prédit : 30 ms après le clic, le pantin (en veille pour le serveur) joue l'animation à 0,03 s (écart " + e1 + ")");

        // le serveur joue le coup 100 ms après le clic : le geste continue d'ici, sans retour en arrière
        long t1 = t0 + 200 * ms;
        l.recevoir(Protocole.depart(7, 10), t1);
        l.recevoir(Protocole.images(List.of(new Protocole.Image(7, yaw, 0f, 0f, 0f, 0f, 40f, SIEGE, List.of(new Protocole.CoucheImage(10, 0f, 1f, 1f, false))))), t1);
        double e2 = ecartA(l, t1 + 10 * ms, monde, pose.apply(essai, 0.11));
        int[] n = l.predictions();
        verifier(e2 < 2e-4 && n[0] == 1 && n[1] == 1 && Math.abs(l.derniereAvance() - 0.1) < 1e-6,
            "coup confirmé : le geste continue à 0,11 s (le serveur en est à 0,01 s), avance gardée " + l.derniereAvance() + " s (écart " + e2 + ")");
        l.recevoir(Protocole.images(List.of(new Protocole.Image(7, yaw, 0f, 0f, 0f, 0f, 40f, SIEGE, List.of(new Protocole.CoucheImage(10, 0.1f, 1f, 1f, false))))), t1 + 100 * ms);
        double e3 = ecartA(l, t1 + 100 * ms, monde, pose.apply(essai, 0.2));
        verifier(e3 < 2e-4, "coup confirmé : aux images suivantes l'avance reste (0,2 s ici pour 0,1 s au serveur, écart " + e3 + ")");
        verifier(l.cacheJoueur(t1 + 300 * ms) && !l.cacheJoueur(t1 + 700 * ms), "coup confirmé : la main du jeu reste cachée 0,4 s, le temps que le serveur la cache");

        // même animation encore en cours au clic suivant : seule l'image d'après le départ confirme
        long t2 = t1 + 400 * ms;
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1)), 0, 0)), t2);
        l.clic(t2, false);
        l.recevoir(Protocole.images(List.of(new Protocole.Image(7, yaw, 0f, 0f, 0f, 0f, 40f, SIEGE, List.of(new Protocole.CoucheImage(10, 0.4f, 1f, 1f, false))))), t2 + 20 * ms);
        double e4 = ecartA(l, t2 + 30 * ms, monde, pose.apply(essai, 0.03));
        verifier(e4 < 2e-4 && l.predictions()[1] == 1, "coup enchaîné : l'image du coup d'avant ne confirme pas le nouveau (geste à 0,03 s, écart " + e4 + ")");
        l.recevoir(Protocole.depart(7, 10), t2 + 80 * ms);
        l.recevoir(Protocole.images(List.of(new Protocole.Image(7, yaw, 0f, 0f, 0f, 0f, 40f, SIEGE, List.of(new Protocole.CoucheImage(10, 0f, 1f, 1f, false))))), t2 + 80 * ms);
        double e5 = ecartA(l, t2 + 90 * ms, monde, pose.apply(essai, 0.09));
        verifier(e5 < 2e-4 && l.predictions()[1] == 2, "coup enchaîné : confirmé au départ donné par le serveur (geste à 0,09 s, écart " + e5 + ")");

        // le serveur joue autre chose : on le suit
        long t3 = t2 + 1000 * ms;
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1)), 0, 0)), t3);
        l.clic(t3, false);
        l.recevoir(Protocole.depart(7, 11), t3 + 100 * ms);
        l.recevoir(Protocole.images(List.of(new Protocole.Image(7, yaw, 0f, 0f, 0f, 0f, 40f, SIEGE, List.of(new Protocole.CoucheImage(11, 0f, 1f, 1f, false))))), t3 + 100 * ms);
        l.exact(true);
        double e6 = ecartA(l, t3 + 100 * ms, monde, pose.apply(salut, 0.0));
        l.exact(false);
        verifier(e6 < 2e-4 && l.predictions()[3] == 1, "coup corrigé : le serveur joue une autre animation, le mod la suit (écart " + e6 + ")");

        // le serveur ne joue rien : le geste s'efface et les entités sont cachées
        long t4 = t3 + 2000 * ms;
        l.recevoir(Protocole.veille(7, SIEGE), t4);
        l.dessiner(t4, monde, (e, tt, g, ee, d) -> { });
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1)), 0, 0)), t4);
        l.clic(t4 + 10 * ms, false);
        l.dessiner(t4 + 300 * ms, monde, (e, tt, g, ee, d) -> { });
        boolean encore = l.pilotes() == 1 && l.cacheJoueur(t4 + 300 * ms);
        float[] echelle = {-1f};
        int[] posees = {0};
        l.dessiner(t4 + 800 * ms, monde, (e, tt, g, ee, d) -> { posees[0]++; echelle[0] = Math.max(echelle[0], ee.length()); });
        verifier(encore && l.pilotes() == 0 && posees[0] == tr.size() && echelle[0] == 0f && l.predictions()[2] == 1 && !l.cacheJoueur(t4 + 800 * ms),
            "coup abandonné : sans réponse du serveur en 0,7 s, le geste s'efface (" + posees[0] + " entités recachées, la main du jeu revient)");
        posees[0] = 0;
        l.dessiner(t4 + 820 * ms, monde, (e, tt, g, ee, d) -> posees[0]++);
        verifier(posees[0] == 0, "coup abandonné : ensuite le pantin en veille n'est plus touché");

        // fenêtres : trop tôt (rien), dans la mémoire (part au début de la fenêtre), puis coup suivant de la liste
        long t5 = t4 + 3000 * ms;
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 200, 500), new Protocole.Coup(11, 500, -1)), 100, 0)), t5);
        verifier(!l.clic(t5 + 50 * ms, false), "fenêtre : un clic trop tôt ne lance rien");
        verifier(l.clic(t5 + 150 * ms, false) && !l.cacheJoueur(t5 + 160 * ms), "fenêtre : un clic retenu (mémoire) ne montre rien avant le début du coup");
        l.dessiner(t5 + 180 * ms, monde, (e, tt, g, ee, d) -> { });
        boolean pasEncore = l.pilotes() == 0;
        double e7 = ecartA(l, t5 + 230 * ms, monde, pose.apply(essai, 0.03));
        verifier(pasEncore && e7 < 2e-4 && l.cacheJoueur(t5 + 230 * ms), "fenêtre : le coup retenu part au début de sa fenêtre (écart " + e7 + ")");
        l.recevoir(Protocole.fin(7), t5 + 300 * ms);
        l.recevoir(Protocole.pantin(new Protocole.Pantin(7, 1, 99, 1f, RECUL, true, tr.keySet().stream().mapToInt(Integer::intValue).toArray())), t5 + 300 * ms);
        l.recevoir(Protocole.liaisons(7, liaisons(repos, tr, yaw)), t5 + 300 * ms);
        l.recevoir(Protocole.veille(7, SIEGE), t5 + 300 * ms);
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 200, 500), new Protocole.Coup(11, 500, -1)), 100, 0)), t5 + 2000 * ms);
        l.clic(t5 + 2600 * ms, false);
        double e8 = ecartA(l, t5 + 2650 * ms, monde, pose.apply(salut, 0.05));
        verifier(e8 < 2e-4, "fenêtre : après la fin de la première, c'est le coup suivant de l'annonce qui part (écart " + e8 + ")");

        // une annonce écrite avant que le serveur ne voie le clic est dépassée : elle ne relance pas un coup (clics en rafale)
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1)), 0, 0)), t5 + 2700 * ms);
        verifier(!l.annonce() && !l.clic(t5 + 2710 * ms, false), "rafale : pendant un coup parti ici et pas encore joué par le serveur, une annonce est ignorée");
        l.recevoir(Protocole.depart(7, 11), t5 + 2750 * ms);
        l.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 300, 600), new Protocole.Coup(11, 601, -1)), 0, 0)), t5 + 2750 * ms);
        verifier(l.annonce() && !l.clic(t5 + 2760 * ms, false), "rafale : après le départ donné par le serveur, l'annonce suivante est prise ; un clic trop tôt ne lance rien");
        Lecteur l9 = new Lecteur();
        l9.recevoir(Protocole.squelette(1, m), 0);
        l9.recevoir(Protocole.animation(10, essai), 0);
        l9.recevoir(Protocole.animation(11, salut), 0);
        l9.recevoir(Protocole.pantin(new Protocole.Pantin(7, 1, 99, 1f, RECUL, true, tr.keySet().stream().mapToInt(Integer::intValue).toArray())), 0);
        l9.recevoir(Protocole.liaisons(7, liaisons(repos, tr, yaw)), 0);
        l9.recevoir(Protocole.veille(7, SIEGE), 0);
        l9.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 300, 600), new Protocole.Coup(11, 1000, -1)), 350, 0)), 0);
        verifier(!l9.clic(700 * ms, false), "mémoire : elle ne vaut que pour le premier coup de l'annonce (clic 0,3 s avant le second : rien)");

        // rafale : le clic suivant est retenu alors que l'image du coup en cours n'est pas encore arrivée ; ce coup garde son avance
        long t9 = 2000 * ms;
        l9.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1)), 0, 0)), t9);
        l9.clic(t9, false);
        l9.recevoir(Protocole.depart(7, 10), t9 + 100 * ms);
        l9.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(11, 300, 900)), 350, 0)), t9 + 100 * ms);
        boolean retenu = l9.clic(t9 + 110 * ms, false);
        double e9 = ecartA(l9, t9 + 120 * ms, monde, pose.apply(essai, 0.12));
        l9.recevoir(Protocole.images(List.of(new Protocole.Image(7, yaw, 0f, 0f, 0f, 0f, 40f, SIEGE, List.of(new Protocole.CoucheImage(10, 0f, 1f, 1f, false))))), t9 + 130 * ms);
        double e10 = ecartA(l9, t9 + 200 * ms, monde, pose.apply(essai, 0.2));
        verifier(retenu && e9 < 2e-4 && e10 < 2e-4 && l9.predictions()[1] == 1 && l9.cacheJoueur(t9 + 200 * ms),
            "rafale : clic retenu avant l'image du coup en cours, ce coup continue d'ici puis garde son avance (écarts " + e9 + ", " + e10 + ")");
        double e11 = ecartA(l9, t9 + 100 * ms + 300 * ms + 40 * ms, monde, pose.apply(salut, 0.04));
        verifier(e11 < 2e-4, "rafale : le coup retenu part ensuite au début de sa fenêtre (écart " + e11 + ")");
    }

    public static void main(String[] args) throws Exception {
        ModeleBB m = lire("joueur");
        Animation essai = m.animations().get("essai"), salut = m.animations().get("salut");
        verifier(essai != null && salut != null, "modèle joueur : animations essai et salut");

        // --- les messages se relisent
        Map.Entry<Integer, ModeleBB> sq = Protocole.lireSquelette(Protocole.squelette(7, m));
        boolean memesOs = sq.getKey() == 7 && sq.getValue().parties().size() == m.parties().size();
        for (int k = 0; memesOs && k < m.parties().size(); k++) {
            ModeleBB.Partie a = m.parties().get(k), b = sq.getValue().parties().get(k);
            memesOs = java.util.Objects.equals(a.nom(), b.nom()) && java.util.Objects.equals(a.uuid(), b.uuid()) && a.parent() == b.parent()
                && java.util.Arrays.equals(a.pivot(), b.pivot()) && java.util.Arrays.equals(a.rotation(), b.rotation()) && a.echelle() == b.echelle();
        }
        verifier(memesOs, "squelette : " + m.parties().size() + " os relus à l'identique (" + Protocole.squelette(7, m).length + " octets)");
        int total = 0, max = 0;
        boolean memesPoses = true;
        for (Animation a : m.animations().values()) {
            byte[] ecrit = Protocole.animation(3, a);
            total += ecrit.length;
            max = Math.max(max, ecrit.length);
            Animation b = Protocole.lireAnimation(ecrit).getValue();
            for (double t = 0; t <= a.duree() + 0.1; t += 0.037) {
                Pose[] pa = Animateur.poses(m, a, t, 30f, 1f), pb = Animateur.poses(sq.getValue(), b, t, 30f, 1f);
                // le squelette relu n'a pas de cubes : poses() ne rend rien, on compare les poses complètes
                pa = Animateur.posesCompletes(m, List.of(new Animateur.Couche(a, t, 1f, false)), 30f, 1f, 0, 0);
                pb = Animateur.posesCompletes(sq.getValue(), List.of(new Animateur.Couche(b, t, 1f, false)), 30f, 1f, 0, 0);
                for (int k = 0; k < pa.length; k++) {
                    memesPoses &= pa[k].translation().equals(pb[k].translation()) && pa[k].rotation().equals(pb[k].rotation()) && pa[k].echelle().equals(pb[k].echelle());
                }
            }
        }
        verifier(memesPoses, "animations : " + m.animations().size() + " relues, mêmes poses au bit près (" + total + " octets en tout, " + max + " au plus)");

        // --- le lecteur retrouve les transformations du serveur
        Lecteur lecteur = new Lecteur();
        float yaw = 40f;
        Lecteur.Monde monde = new Lecteur.Monde() {
            public float regard(int entite) { return Float.NaN; }
            public float hauteur(int entite) { return SIEGE; }
        };
        lecteur.recevoir(Protocole.squelette(1, m), 0);
        lecteur.recevoir(Protocole.animation(10, essai), 0);
        lecteur.recevoir(Protocole.animation(11, salut), 0);
        long tic = 50_000_000L;
        double pire = 0, pireEntre = 0, cordeMax = 0;
        boolean envoye = false;
        int compare = 0;
        Map<Integer, Transfo>[] recu = new Map[1];
        for (int n = 0; n < 60; n += 2) {   // une image tous les deux tics, comme le serveur
            double t = n / 20.0;
            List<Animateur.Couche> couches = List.of(new Animateur.Couche(essai, t, 1f, false), new Animateur.Couche(salut, t * 0.5, 0.6f, true));
            Pose[] poses = Animateur.posesCompletes(m, couches, yaw, 1f, 12f, -8f, 0f);
            Map<Integer, Transfo> tr = serveur(m, poses, yaw);
            long ns = 1_000_000_000L + n * tic;
            if (!envoye) {
                int[] entites = tr.keySet().stream().mapToInt(Integer::intValue).toArray();
                lecteur.recevoir(Protocole.pantin(new Protocole.Pantin(5, 1, 99, 1f, RECUL, false, entites)), ns);
                lecteur.recevoir(Protocole.liaisons(5, liaisons(poses, tr, yaw)), ns);
                envoye = true;
            }
            lecteur.recevoir(Protocole.images(List.of(new Protocole.Image(5, yaw, 12f, -8f, 0f, 0f, Float.NaN, SIEGE, List.of(
                new Protocole.CoucheImage(10, (float) t, 1f, 1f, false), new Protocole.CoucheImage(11, (float) (t * 0.5), 0.6f, 0.5f, true))))), ns);
            // à l'instant de l'image
            Map<Integer, Transfo> vu = new HashMap<>();
            lecteur.dessiner(ns, monde, (e, tt, g, ee, d) -> vu.put(e, new Transfo(new Vector3f(tt), new Quaternionf(g), new Vector3f(ee), new Quaternionf(d))));
            for (Map.Entry<Integer, Transfo> e : tr.entrySet()) {
                Transfo v = vu.get(e.getKey());
                if (v == null) { pire = 99; continue; }
                pire = Math.max(pire, ecart(e.getValue(), v.t(), v.g(), v.e(), v.d()));
                compare++;
            }
            // un tic plus tard, sans nouvelle image : le lecteur doit être sur la courbe de l'animation, pas sur la pose d'avant
            double t2 = t + 0.05;
            Pose[] poses2 = Animateur.posesCompletes(m, List.of(new Animateur.Couche(essai, t2, 1f, false), new Animateur.Couche(salut, t2 * 0.5, 0.6f, true)),
                yaw, 1f, 12f, -8f, 0f);
            Map<Integer, Transfo> tr2 = serveur(m, poses2, yaw);
            Map<Integer, Transfo> vu2 = new HashMap<>();
            lecteur.dessiner(ns + tic, monde, (e, tt, g, ee, d) -> vu2.put(e, new Transfo(new Vector3f(tt), new Quaternionf(g), new Vector3f(ee), new Quaternionf(d))));
            for (Map.Entry<Integer, Transfo> e : tr2.entrySet()) {
                Transfo v = vu2.get(e.getKey());
                if (v == null) { pireEntre = 99; continue; }
                pireEntre = Math.max(pireEntre, ecart(e.getValue(), v.t(), v.g(), v.e(), v.d()));
                cordeMax = Math.max(cordeMax, ecart(e.getValue(), tr.get(e.getKey()).t(), tr.get(e.getKey()).g(), tr.get(e.getKey()).e(), tr.get(e.getKey()).d()));
            }
        }
        verifier(compare > 500 && pire < 2e-4, "lecteur : à chaque image du serveur, les " + compare + " transformations sont celles du serveur (écart max " + pire + ")");
        verifier(pireEntre < 2e-3, "lecteur : un tic après une image, il est sur la courbe de l'animation (écart max " + pireEntre
            + " ; rester sur la pose d'avant donnerait jusqu'à " + cordeMax + ")");
        verifier(lecteur.pilotes() == 1 && lecteur.connue(1003) && !lecteur.connue(42), "lecteur : un modèle piloté, ses entités connues");

        // --- arrêt sur l'impact : le temps ne bouge plus, puis repart
        long base = 1_000_000_000L + 60 * tic + 2_000_000_000L;
        lecteur.recevoir(Protocole.images(List.of(new Protocole.Image(5, yaw, 0f, 0f, 0f, 0f, Float.NaN, SIEGE,
            List.of(new Protocole.CoucheImage(10, 0.1f, 1f, 1f, false))))), base);
        Map<Integer, Vector3f> a = new HashMap<>(), b = new HashMap<>(), c = new HashMap<>();
        lecteur.dessiner(base + tic, monde, (e, tt, g, ee, d) -> a.put(e, new Vector3f(tt)));
        lecteur.recevoir(Protocole.gel(5, 4), base + tic);
        lecteur.dessiner(base + 4 * tic, monde, (e, tt, g, ee, d) -> b.put(e, new Vector3f(tt)));
        lecteur.dessiner(base + 8 * tic, monde, (e, tt, g, ee, d) -> c.put(e, new Vector3f(tt)));
        double fige = 0, reparti = 0;
        for (Map.Entry<Integer, Vector3f> e : a.entrySet()) {
            fige = Math.max(fige, e.getValue().distance(b.get(e.getKey())));
            reparti = Math.max(reparti, e.getValue().distance(c.get(e.getKey())));
        }
        verifier(!a.isEmpty() && fige < 1e-5, "arrêt sur l'impact : le modèle reste figé pendant l'arrêt");
        verifier(reparti > 1e-3, "arrêt sur l'impact : l'animation repart après (" + reparti + ")");

        // --- fin du modèle
        lecteur.recevoir(Protocole.fin(5), base);
        verifier(lecteur.modeles() == 0, "fin : le modèle est oublié");

        // --- corps du pantin d'un joueur : il suit le regard vu ici, avec l'écart décidé par le serveur
        Lecteur l2 = new Lecteur();
        l2.recevoir(Protocole.squelette(1, m), 0);
        l2.recevoir(Protocole.pantin(new Protocole.Pantin(6, 1, 99, 1f, 0f, true, new int[]{1001})), 0);
        Pose[] p0 = Animateur.posesCompletes(m, List.of(), 0f, 1f, 0, 0, 0);
        int os = 1;
        while (p0[os] == null) os++;
        l2.recevoir(Protocole.liaisons(6, List.of(Protocole.lier(1001, os, 0, p0[os], null, p0[os].translation(), p0[os].rotation(), p0[os].echelle(),
            Animateur.demiTour()))), 0);
        l2.recevoir(Protocole.images(List.of(new Protocole.Image(6, 100f, 0, 0, 0, 0, 90f, 0f, List.of()))), 1000);
        Quaternionf[] q = new Quaternionf[1];
        l2.dessiner(1000, new Lecteur.Monde() {
            public float regard(int entite) { return 130f; }
            public float hauteur(int entite) { return Float.NaN; }
        }, (e, tt, g, ee, d) -> q[0] = new Quaternionf(g));
        Pose[] attendu = Animateur.posesCompletes(m, List.of(), 140f, 1f, 0, 0, 0);
        verifier(q[0] != null && Math.abs(q[0].dot(attendu[os].rotation())) > 0.99999f, "pantin d'un joueur : corps à 140° (regard vu ici 130° + écart du serveur 10°)");

        predictions(m, essai, salut);

        // --- pantin dessiné par le mod : mêmes transformations, données au mod au lieu des entités
        Lecteur ld = new Lecteur();
        ld.exact(true);
        Lecteur.Monde md = new Lecteur.Monde() {
            public float regard(int entite) { return Float.NaN; }
            public float hauteur(int entite) { return SIEGE; }
        };
        ld.recevoir(Protocole.squelette(1, m), 0);
        ld.recevoir(Protocole.animation(10, essai), 0);
        Pose[] pd = Animateur.posesCompletes(m, List.of(new Animateur.Couche(essai, 0.2, 1f, false)), 40f, 1f, 0f, 0f, 0f);
        Map<Integer, Transfo> trd = serveur(m, pd, 40f);
        ld.recevoir(Protocole.pantin(new Protocole.Pantin(8, 1, 99, 1f, RECUL, true, trd.keySet().stream().mapToInt(Integer::intValue).toArray())), 0);
        ld.recevoir(Protocole.liaisons(8, liaisons(pd, trd, 40f)), 0);
        byte[] donnees = {1, 2, 3, 4, 5};
        Object[] relu = Protocole.lireObjet(Protocole.objet(77, donnees));
        ld.recevoir(Protocole.objet(77, donnees), 0);
        List<Protocole.Morceau> morceaux = new ArrayList<>();
        for (int e : trd.keySet()) morceaux.add(new Protocole.Morceau(e, e == 1003 ? 0 : 77, e / 1000 == 3 ? 2 : 0, e == 1004));
        List<Protocole.Morceau> relus = Protocole.lireParties(Protocole.parties(8, morceaux)).getValue();
        ld.recevoir(Protocole.parties(8, morceaux), 0);
        ld.recevoir(Protocole.images(List.of(new Protocole.Image(8, 40f, 0f, 0f, 0f, 0f, Float.NaN, SIEGE, List.of(new Protocole.CoucheImage(10, 0.2f, 1f, 1f, false))))), 1000);
        Map<Integer, Transfo> vud = new HashMap<>();
        int[] compte = {0, 0, 0, 0};   // entités posées, morceaux dessinés, mauvais réglage, non portés
        ld.dessiner(1000, md, new Lecteur.Poseur() {
            public void poser(int e, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) { compte[0]++; }
            public void dessiner(Lecteur.Trace tr, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) {
                compte[1]++;
                vud.put(tr.entite, new Transfo(new Vector3f(tt), new Quaternionf(g), new Vector3f(ee), new Quaternionf(d)));
                if (tr.objet != 77 || tr.base != 99 || tr.contexte != (tr.entite / 1000 == 3 ? 2 : 0) || tr.lumiere != (tr.entite == 1004)
                    || ((tr.drapeaux & Protocole.SOI) != 0) != (tr.entite / 1000 == 2)) compte[2]++;
                if (!Double.isNaN(tr.x)) compte[3]++;
            }
        });
        double pired = 0;
        for (Map.Entry<Integer, Transfo> e : trd.entrySet()) {
            if (e.getKey() == 1003) continue;
            Transfo v = vud.get(e.getKey());
            pired = Math.max(pired, v == null ? 99 : ecart(e.getValue(), v.t(), v.g(), v.e(), v.d()));
        }
        verifier(relu[0].equals(77) && java.util.Arrays.equals((byte[]) relu[1], donnees) && relus.equals(morceaux) && java.util.Arrays.equals(ld.objet(77), donnees),
            "pantin dessiné par le mod : objets et morceaux relus tels qu'écrits");
        verifier(compte[0] == 0 && compte[1] == trd.size() - 1 && compte[2] == 0 && compte[3] == 0 && pired < 2e-4 && !vud.containsKey(1003),
            "pantin dessiné par le mod : " + compte[1] + " morceaux donnés au mod avec les transformations du serveur (écart " + pired
                + "), aucun à une entité ; le morceau sans objet n'est pas dessiné");
        ld.recevoir(Protocole.veille(8, SIEGE), 2000);
        int[] apres = {0};
        ld.dessiner(2000, md, new Lecteur.Poseur() {
            public void poser(int e, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) { apres[0]++; }
            public void dessiner(Lecteur.Trace tr, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) { apres[0]++; }
        });
        verifier(apres[0] == 0, "pantin dessiné par le mod : en veille (ou caché pour ce joueur), plus rien n'est dessiné");

        // --- sorts projetés dessinés par le mod (1.21.0)
        Protocole.Sort foudre = new Protocole.Sort("foudre", 0x8FB8FF, 0.55f, 2.2f, 24f, 0.15f, 100, 0.6f, false);
        Protocole.Prevu prs = Protocole.lirePrevu(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1, foudre), new Protocole.Coup(11, 5, 9)), 0, 0)));
        Protocole.Vol volRelu = Protocole.lireSort(Protocole.sort(new Protocole.Vol(42, 99, foudre, 1.5, 65.62, -3.25, 0.6f, 0f, 0.8f)));
        Protocole.FinSort finRelue = Protocole.lireFinSort(Protocole.finSort(new Protocole.FinSort(42, Protocole.FIN_CIBLE, 4.5, 65.62, 0.75, 1234)));
        verifier(prs.coups().get(0).sort().equals(foudre) && prs.coups().get(1).sort() == null && volRelu.equals(new Protocole.Vol(42, 99, foudre, 1.5, 65.62, -3.25, 0.6f, 0f, 0.8f))
            && finRelue.equals(new Protocole.FinSort(42, Protocole.FIN_CIBLE, 4.5, 65.62, 0.75, 1234)), "sorts : annonce, départ et fin relus tels qu'écrits");
        // vu par un autre joueur : il vole à la vitesse du serveur et s'arrête au point du serveur, quand il l'atteint
        Lecteur lo = new Lecteur();
        long s0 = 3_000_000_000L;
        lo.recevoir(Protocole.sort(new Protocole.Vol(42, 99, foudre, 0, 64, 0, 0f, 0f, 1f)), s0);
        Sorts.Vol vo = lo.sorts().vols().get(0);
        double d1 = vo.distance(s0 + 150_000_000L);
        boolean attendUnTic = vo.distance(s0 + 40_000_000L) == 0;
        lo.recevoir(Protocole.finSort(new Protocole.FinSort(42, Protocole.FIN_CIBLE, 0, 64, 6.0, 7)), s0 + 170_000_000L);
        boolean volePlusLoin = vo.distance(s0 + 180_000_000L) > 4.4 && vo.apresFin(s0 + 180_000_000L) < 0;
        double arret = vo.distance(s0 + 450_000_000L);
        lo.dessiner(s0 + 1_000_000_000L, md, (e, tt, g, ee, d) -> { });
        verifier(attendUnTic && Math.abs(d1 - 4.4) < 1e-5 && volePlusLoin && Math.abs(arret - 6.0) < 1e-6 && vo.genre == Protocole.FIN_CIBLE && lo.sorts().vols().isEmpty(),
            "sorts vus par un autre joueur : partis un tic après leur départ (le pas du serveur), 4,4 blocs en 0,1 s (2,2 par tic), il continue jusqu'au point du serveur (6 blocs), s'y arrête, puis s'en va");
        // lancé par le joueur de ce jeu : il part au clic, s'arrête sur l'obstacle vu ici, le serveur le reconnaît sans doublon
        double[] obstacleA = {3.0};
        Lecteur.Monde mm = new Lecteur.Monde() {
            public float regard(int entite) { return 0f; }
            public float hauteur(int entite) { return SIEGE; }
            public double[] oeil() { return new double[]{0, 65.62, 0, 0, 0, 1}; }
            public int moi() { return 99; }
            public double[] obstacle(double x, double y, double z, double dx, double dy, double dz, double longueur, double rayon) {
                double reste = obstacleA[0] - z;
                return reste >= 0 && reste <= longueur ? new double[]{reste, Protocole.FIN_CIBLE} : null;
            }
        };
        Lecteur lm = new Lecteur();
        lm.recevoir(Protocole.squelette(1, m), 0);
        lm.recevoir(Protocole.animation(10, essai), 0);
        lm.recevoir(Protocole.pantin(new Protocole.Pantin(7, 1, 99, 1f, RECUL, true, trd.keySet().stream().mapToInt(Integer::intValue).toArray())), 0);
        lm.recevoir(Protocole.liaisons(7, liaisons(pd, trd, 40f)), 0);
        lm.recevoir(Protocole.veille(7, SIEGE), 0);
        long c0 = 5_000_000_000L;
        lm.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1, foudre)), 0, 0)), c0);
        lm.dessiner(c0, mm, (e, tt, g, ee, d) -> { });
        boolean clique = lm.clic(c0 + 10_000_000L, false);
        lm.dessiner(c0 + 50_000_000L, mm, (e, tt, g, ee, d) -> { });
        boolean pasEncore = lm.sorts().vols().isEmpty();
        lm.dessiner(c0 + 120_000_000L, mm, (e, tt, g, ee, d) -> { });
        Sorts.Vol vm = lm.sorts().vols().isEmpty() ? null : lm.sorts().vols().get(0);
        boolean parti = vm != null && vm.predit && Math.abs(vm.z - 0.6) < 1e-6 && Math.abs(vm.y - 65.62) < 1e-9 && vm.departNs == c0 + 110_000_000L;
        lm.dessiner(c0 + 200_000_000L, mm, (e, tt, g, ee, d) -> { });
        boolean arrete = vm != null && Math.abs(vm.fin - 2.4) < 1e-6 && vm.genre == Protocole.FIN_CIBLE;
        lm.recevoir(Protocole.depart(7, 10), c0 + 160_000_000L);
        lm.recevoir(Protocole.sort(new Protocole.Vol(77, 99, foudre, 0.01, 65.62, 0.6, 0f, 0f, 1f)), c0 + 210_000_000L);
        boolean reconnu = lm.sorts().vols().size() == 1 && vm.id == 77 && vm.confirme;
        lm.recevoir(Protocole.finSort(new Protocole.FinSort(77, Protocole.FIN_CIBLE, 0.01, 65.62, 3.0, 5)), c0 + 260_000_000L);
        boolean memeFin = lm.sorts().vols().size() == 1 && lm.sorts().compteurs()[4] == 0;
        verifier(clique && pasEncore && parti && arrete && reconnu && memeFin,
            "sorts partis au clic : le sort part 0,1 s après le clic (le geste) sur la ligne du regard, s'arrête sur l'obstacle vu ici (2,4 blocs), "
                + "le serveur le reconnaît sans le dessiner deux fois, même point d'arrêt");
        // le serveur s'arrête ailleurs (cible qui a bougé) : un éclat est aussi dessiné à son point
        lm.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1, foudre)), 0, 0)), c0 + 900_000_000L);
        lm.clic(c0 + 900_000_000L, false);
        lm.dessiner(c0 + 1_100_000_000L, mm, (e, tt, g, ee, d) -> { });
        lm.recevoir(Protocole.depart(7, 10), c0 + 1_100_000_000L);
        lm.recevoir(Protocole.sort(new Protocole.Vol(78, 99, foudre, 0, 65.62, 0.6, 0f, 0f, 1f)), c0 + 1_150_000_000L);
        lm.recevoir(Protocole.finSort(new Protocole.FinSort(78, Protocole.FIN_BLOC, 0, 65.62, 9.0, -1)), c0 + 1_200_000_000L);
        boolean eclatEnPlus = lm.sorts().compteurs()[4] == 1 && lm.sorts().vols().stream().anyMatch(v -> v.eclatSeul && Math.abs(v.z - 9.0) < 1e-9);
        // le serveur ne lance rien : le sort parti ici s'efface
        obstacleA[0] = 99;
        lm.recevoir(Protocole.prevu(new Protocole.Prevu(7, List.of(new Protocole.Coup(10, 0, -1, foudre)), 0, 0)), c0 + 3_000_000_000L);
        lm.clic(c0 + 3_000_000_000L, false);
        lm.dessiner(c0 + 3_200_000_000L, mm, (e, tt, g, ee, d) -> { });
        int avantEfface = lm.sorts().vols().size();
        lm.dessiner(c0 + 3_900_000_000L, mm, (e, tt, g, ee, d) -> { });
        verifier(eclatEnPlus && avantEfface == 1 && lm.sorts().vols().isEmpty() && lm.sorts().compteurs()[3] == 1,
            "sorts partis au clic : arrêt du serveur à 6,6 blocs du nôtre, éclat aussi au point du serveur ; sans réponse du serveur en 0,7 s, le sort s'efface");
        // éclair : extrémités exactes, 2^n segments, écarts bornés
        double[][] ec = Sorts.eclair(12345L, new double[]{0, 0, 0}, new double[]{0, 0, 10}, 1.0, 4);
        double ecMax = 0;
        for (double[] qe : ec) ecMax = Math.max(ecMax, Math.hypot(qe[0], qe[1]));
        double[][] ec2 = Sorts.eclair(12345L, new double[]{0, 0, 0}, new double[]{0, 0, 10}, 1.0, 4);
        verifier(ec.length == 17 && ec[0][2] == 0 && ec[16][2] == 10 && ecMax > 0.05 && ecMax < 2.0 && java.util.Arrays.deepEquals(ec, ec2),
            "sorts : un éclair de 16 segments, extrémités exactes, écart au plus " + String.format("%.2f", ecMax) + " bloc, le même pour la même graine");

        // --- modèle non porté (effet, mob) dessiné par le mod : il suit sa base, ou glisse d'une place à la suivante
        Lecteur lp = new Lecteur();
        lp.exact(true);
        lp.recevoir(Protocole.squelette(1, m), 0);
        lp.recevoir(Protocole.animation(10, essai), 0);
        lp.recevoir(Protocole.pantin(new Protocole.Pantin(12, 1, 55, 1f, 0f, false, new int[]{1001})), 0);
        Pose[] pr0 = Animateur.posesCompletes(m, List.of(), 0f, 1f, 0, 0, 0);
        int osP = 1;
        while (pr0[osP] == null) osP++;
        lp.recevoir(Protocole.liaisons(12, List.of(Protocole.lier(1001, osP, 0, pr0[osP], null, pr0[osP].translation(), pr0[osP].rotation(), pr0[osP].echelle(),
            Animateur.demiTour()))), 0);
        lp.recevoir(Protocole.objet(5, new byte[]{9}), 0);
        lp.recevoir(Protocole.parties(12, List.of(new Protocole.Morceau(1001, 5, 0, false))), 0);
        long tp = 1_000_000_000L;
        lp.recevoir(Protocole.images(List.of(new Protocole.Image(12, 0f, 0, 0, 0, 0, Float.NaN, 0f, List.of()))), tp);
        double[] vus = new double[8];
        Lecteur.Poseur pp = new Lecteur.Poseur() {
            public void poser(int e, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) { vus[7]++; }
            public void dessiner(Lecteur.Trace tr, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) {
                vus[0] = tr.x; vus[1] = tr.y; vus[2] = tr.z; vus[3] = tr.suitBase ? 1 : 0; vus[4] = tr.porte ? 1 : 0; vus[5]++;
            }
        };
        lp.dessiner(tp, md, pp);
        boolean sansPlace = vus[5] == 1 && vus[3] == 1 && vus[4] == 0 && Double.isNaN(vus[0]);
        lp.recevoir(Protocole.place(12, 10, 64, 10), tp);
        lp.dessiner(tp, md, pp);
        boolean premierePlace = vus[0] == 10 && vus[1] == 64 && vus[2] == 10;
        lp.recevoir(Protocole.images(List.of(new Protocole.Image(12, 0f, 0, 0, 0, 0, Float.NaN, 0f, List.of()))), tp + 100_000_000L);
        lp.recevoir(Protocole.place(12, 12, 64, 10), tp + 100_000_000L);
        lp.dessiner(tp + 150_000_000L, md, pp);
        boolean milieu = Math.abs(vus[0] - 11) < 1e-6;
        lp.dessiner(tp + 250_000_000L, md, pp);
        verifier(sansPlace && premierePlace && milieu && vus[0] == 12 && vus[7] == 0,
            "modèle non porté dessiné par le mod : il suit sa base, prend sa place quand elle arrive, et glisse vers la suivante (à mi-chemin au milieu)");

        // --- corps du joueur dessiné avec son vrai skin : boîtes, zones du skin, jointures soudées
        List<Corps.Boite> large = Corps.boites(m, false), fins = Corps.boites(m, true);
        int paires = 0, bras = 0;
        for (Corps.Boite bo : large) { if (bo.partenaire() >= 0) paires++; if (bo.bras()) bras++; }
        Corps.Peau peauRelue = Protocole.lirePeau(Protocole.peau(1, new Corps.Peau(large, fins))).getValue();
        boolean memesBoites = peauRelue.large().size() == large.size() && peauRelue.fin().size() == fins.size();
        for (int k = 0; memesBoites && k < large.size(); k++) {
            Corps.Boite x = large.get(k), y = peauRelue.large().get(k);
            memesBoites = x.os() == y.os() && java.util.Arrays.equals(x.de(), y.de()) && java.util.Arrays.equals(x.a(), y.a()) && java.util.Arrays.equals(x.base(), y.base())
                && java.util.Arrays.equals(x.couche(), y.couche()) && x.r0() == y.r0() && x.rh() == y.rh() && x.dessus() == y.dessus() && x.dessous() == y.dessous()
                && x.gonfle() == y.gonfle() && x.partenaire() == y.partenaire() && x.jointEnHaut() == y.jointEnHaut() && x.bras() == y.bras();
        }
        verifier(large.size() == 11 && paires == 10 && bras == 4 && memesBoites,
            "corps : 11 boîtes (tête, torse en deux, bras et jambes en deux), 5 paires soudées, relues telles qu'écrites");
        // pose de repos sans rotation : chaque os à son pivot
        Pose[] droit = new Pose[m.parties().size()];
        for (int k = 0; k < droit.length; k++) {
            double[] pv = m.parties().get(k).pivot();
            droit[k] = new Pose(new Vector3f((float) pv[0], (float) pv[1], (float) pv[2]).div(16f), new Quaternionf(), new Vector3f((float) m.parties().get(k).echelle()));
        }
        java.util.Set<String> avant = new java.util.TreeSet<>(), dessusSkin = new java.util.TreeSet<>();
        float[] bornes = {9, -9, 9, -9, 9, -9};
        int[] nq = {0, 0};
        int totalQuads = Corps.maillage(large, m, droit, null, false, true, (xyz, u0, v0, u1, v1, nn, couche) -> {
            nq[couche ? 1 : 0]++;
            if (!couche) {
                for (int s2 = 0; s2 < 4; s2++) for (int ax = 0; ax < 3; ax++) {
                    bornes[ax * 2] = Math.min(bornes[ax * 2], xyz[s2 * 3 + ax]);
                    bornes[ax * 2 + 1] = Math.max(bornes[ax * 2 + 1], xyz[s2 * 3 + ax]);
                }
                String zone = Math.round(u0 * 64) + "," + Math.round(v0 * 64) + "-" + Math.round(u1 * 64) + "," + Math.round(v1 * 64);
                if (nn.z < -0.9f) avant.add(zone);
                if (nn.y > 0.9f) dessusSkin.add(zone);
            }
        });
        // faces avant attendues dans un skin de Minecraft : tête 8,8 ; torse 20,20 ; bras droit 44,20 ; bras gauche 36,52 ; jambe droite 4,20 ; jambe gauche 20,52
        java.util.Set<String> attendues = new java.util.TreeSet<>(List.of("8,8-16,16", "20,20-28,26", "20,26-28,32", "44,20-48,26", "44,26-48,32",
            "36,52-40,58", "36,58-40,64", "4,20-8,26", "4,26-8,32", "20,52-24,58", "20,58-24,64"));
        // (1.22.0) le dessus des cuisses, cousu au dessous du bassin, n'est plus dessiné : 54 faces par couche
        verifier(totalQuads == 108 && nq[0] == 54 && nq[1] == 54 && avant.equals(attendues) && dessusSkin.equals(new java.util.TreeSet<>(List.of("8,0-16,8", "20,16-28,20", "44,16-48,20", "36,48-40,52"))),
            "corps : 54 faces par couche (dessus des cuisses cousu au bassin) ; les faces avant et les dessus lisent les bonnes zones du skin " + (avant.equals(attendues) ? "" : avant));
        verifier(Math.abs(bornes[0] + 0.5f) < 1e-5 && Math.abs(bornes[1] - 0.5f) < 1e-5 && Math.abs(bornes[2]) < 1e-5 && Math.abs(bornes[3] - 2f) < 1e-5
            && Math.abs(bornes[4] + 0.25f) < 1e-5 && Math.abs(bornes[5] - 0.25f) < 1e-5,
            "corps : au repos, il tient dans la boîte du joueur (1 bloc de large bras compris, 2 de haut, 0,5 de profondeur)");
        int[] brasSeuls = {0};
        Corps.maillage(fins, m, droit, new Vector3f(0, 0, 0.25f), true, false, (xyz, u0, v0, u1, v1, nn, couche) -> brasSeuls[0]++);
        verifier(brasSeuls[0] == 20, "corps : à la première personne, seulement les bras (20 faces)");
        // coude plié de 90° : les deux moitiés du bras partagent leurs quatre coins de jointure, sur le plan qui coupe l'angle en deux
        Corps.Boite hautB = null, basB = null;
        for (Corps.Boite bo : large) {
            String nomOs = m.parties().get(bo.os()).nom();
            if (nomOs.equalsIgnoreCase("peau_bras_droit_haut")) hautB = bo;
            if (nomOs.equalsIgnoreCase("peau_bras_droit_bas")) basB = bo;
        }
        Pose pHaut = droit[hautB.os()];
        Quaternionf plie = new Quaternionf().rotateX((float) Math.toRadians(90));
        Pose pBas = new Pose(droit[basB.os()].translation(), plie, droit[basB.os()].echelle());
        Vector3f[] ch = Corps.coins(hautB, 0f, pHaut, (float) m.parties().get(hautB.os()).echelle(), new Vector3f());
        Vector3f[] cb = Corps.coins(basB, 0f, pBas, (float) m.parties().get(basB.os()).echelle(), new Vector3f());
        Corps.souder(ch, hautB.jointEnHaut(), cb, basB.jointEnHaut());
        double ecartRing = 0, horsPlan = 0, horsBas = 0;
        Vector3f coude = new Vector3f(droit[basB.os()].translation());
        Vector3f normale = new Vector3f(0, -1, 0).add(new Quaternionf(plie).transform(new Vector3f(0, -1, 0))).normalize();
        for (int k = 0; k < 4; k++) {
            int xz = (k & 1) | ((k & 2) << 1);
            Vector3f wh = ch[xz], wb = cb[xz | 2];   // dessous du haut, dessus du bas
            ecartRing = Math.max(ecartRing, wh.distance(wb));
            horsPlan = Math.max(horsPlan, Math.abs(new Vector3f(wh).sub(coude).dot(normale)));
            // le coin soudé est aussi sur l'arête de l'avant-bras : même x, et dans le repère plié, même (x, z) que son coin d'origine
            Vector3f local = new Quaternionf(plie).conjugate().transform(new Vector3f(wb).sub(coude));
            horsBas = Math.max(horsBas, Math.abs(local.x - ((k & 1) != 0 ? basB.a()[0] : basB.de()[0]) / 16f) + Math.abs(local.z - ((k & 2) != 0 ? basB.a()[2] : basB.de()[2]) / 16f));
        }
        verifier(ecartRing < 1e-6 && horsPlan < 1e-5 && horsBas < 1e-5,
            "corps : coude plié à 90°, les deux moitiés du bras partagent leurs coins, sur le plan bissecteur et sur les arêtes des deux moitiés (écarts "
                + ecartRing + ", " + horsPlan + ", " + horsBas + ")");
        // (1.22.0) coude replié presque à fond (170°) : plus de plan d'onglet, mais la jointure reste fermée (avant : un trou)
        Pose pReplie = new Pose(droit[basB.os()].translation(), new Quaternionf().rotateX((float) Math.toRadians(170)), droit[basB.os()].echelle());
        Vector3f[] ch2 = Corps.coins(hautB, 0f, pHaut, (float) m.parties().get(hautB.os()).echelle(), new Vector3f());
        Vector3f[] cb2 = Corps.coins(basB, 0f, pReplie, (float) m.parties().get(basB.os()).echelle(), new Vector3f());
        Corps.souder(ch2, hautB.jointEnHaut(), cb2, basB.jointEnHaut());
        double ouvert = 0;
        for (int k = 0; k < 4; k++) { int xz = (k & 1) | ((k & 2) << 1); ouvert = Math.max(ouvert, ch2[xz].distance(cb2[xz | 2])); }
        verifier(ouvert < 1e-6, "corps : coude replié à 170°, la jointure reste fermée (écart " + ouvert + ")");
        // (1.22.0) bassin tourné de 40° et penché de 20°, jambes droites : le haut des cuisses suit le dessous du bassin, sans écart
        int osBassin = -1;
        for (int k = 0; k < m.parties().size(); k++) if ("peau_corps_bas".equalsIgnoreCase(m.parties().get(k).nom())) osBassin = k;
        Pose[] tourne = droit.clone();
        tourne[osBassin] = new Pose(droit[osBassin].translation(), new Quaternionf().rotateY((float) Math.toRadians(40)).rotateX((float) Math.toRadians(20)), droit[osBassin].echelle());
        Vector3f[][] cc = new Vector3f[large.size()][];
        for (int k = 0; k < large.size(); k++) cc[k] = Corps.coins(large.get(k), 0f, tourne[large.get(k).os()], (float) m.parties().get(large.get(k).os()).echelle(), new Vector3f());
        boolean[] cousues = Corps.hanches(large, m, tourne, cc, false, new Vector3f());
        int nCousues = 0;
        double ecartHanche = 0;
        Corps.Boite bassinB = null;
        for (Corps.Boite bo : large) if (bo.os() == osBassin) bassinB = bo;
        for (int k = 0; k < large.size(); k++) {
            if (!cousues[k]) continue;
            nCousues++;
            Corps.Boite bo = large.get(k);
            double[] pv = m.parties().get(bo.os()).pivot(), pb = m.parties().get(osBassin).pivot();
            for (int coin = 0; coin < 8; coin++) {
                if ((coin & 2) == 0) continue;
                // le même coin, au repos, dans le repère du bassin tourné
                Vector3f v = new Vector3f((float) (((coin & 1) != 0 ? bo.a()[0] : bo.de()[0]) + pv[0] - pb[0]), (float) (bo.a()[1] + pv[1] - pb[1]),
                    (float) (((coin & 4) != 0 ? bo.a()[2] : bo.de()[2]) + pv[2] - pb[2])).div(16f);
                tourne[osBassin].rotation().transform(v).add(tourne[osBassin].translation());
                ecartHanche = Math.max(ecartHanche, v.distance(cc[k][coin]));
            }
        }
        verifier(nCousues == 2 && ecartHanche < 1e-5 && bassinB != null,
            "corps : bassin tourné de 40°, le haut des deux cuisses reste cousu sous le bassin (écart " + ecartHanche + ")");
        // (mod 0.8.2) la cape : 6 faces, accrochée en haut du dos, qui pend derrière le torse et s'en écarte quand elle se soulève
        float[] capeBornes = {9, -9, 9, -9};   // y min, y max, z min, z max (blocs)
        int faces = Corps.cape(m, droit, 6f, 0f, (xyz, u0, v0, u1, v1, nn, couche) -> {
            for (int s2 = 0; s2 < 4; s2++) {
                capeBornes[0] = Math.min(capeBornes[0], xyz[s2 * 3 + 1]); capeBornes[1] = Math.max(capeBornes[1], xyz[s2 * 3 + 1]);
                capeBornes[2] = Math.min(capeBornes[2], xyz[s2 * 3 + 2]); capeBornes[3] = Math.max(capeBornes[3], xyz[s2 * 3 + 2]);
            }
        });
        float[] leveeZ = {-9};
        Corps.cape(m, droit, 60f, 0f, (xyz, u0, v0, u1, v1, nn, couche) -> { for (int s2 = 0; s2 < 4; s2++) leveeZ[0] = Math.max(leveeZ[0], xyz[s2 * 3 + 2]); });
        verifier(faces == 6 && Math.abs(capeBornes[1] - 1.5f) < 0.02f && capeBornes[0] > 0.45f && capeBornes[0] < 0.55f && capeBornes[2] > 0.12f
                && capeBornes[3] < 0.32f && leveeZ[0] > 0.8f,
            "cape : 6 faces, accrochée en haut du dos (1,5 bloc), elle pend jusqu'aux genoux derrière le torse et se soulève vers l'arrière "
                + java.util.Arrays.toString(capeBornes) + " " + leveeZ[0]);
        // (1.22.0) à la première personne, les bras du corps seulement pendant une compétence : pas pendant les mouvements de tous les jours
        verifier(Lecteur.mouvement("repos") && Lecteur.mouvement("marche_combat") && Lecteur.mouvement("tenir_arme_gauche") && Lecteur.mouvement("manger_gauche")
                && Lecteur.mouvement("pas_gauche") && !Lecteur.mouvement("taille_horizontale") && !Lecteur.mouvement("essai") && !Lecteur.mouvement("salut"),
            "corps : les mouvements de tous les jours (repos, marche, objet tenu, manger...) sont reconnus ; les compétences non");
        // le lecteur donne la pose du corps au mod quand le serveur le demande
        Lecteur lc = new Lecteur();
        lc.exact(true);
        lc.recevoir(Protocole.squelette(1, m), 0);
        lc.recevoir(Protocole.animation(10, essai), 0);
        lc.recevoir(Protocole.peau(1, new Corps.Peau(large, fins)), 0);
        lc.recevoir(Protocole.pantin(new Protocole.Pantin(9, 1, 99, 1f, RECUL, true, new int[]{1001})), 0);
        lc.recevoir(Protocole.corps(9, 2), 0);
        lc.recevoir(Protocole.images(List.of(new Protocole.Image(9, 40f, 0f, 0f, 0f, 0f, Float.NaN, SIEGE, List.of(new Protocole.CoucheImage(10, 0.2f, 1f, 1f, false))))), 1000);
        Object[] recuC = new Object[4];
        lc.dessiner(1000, md, new Lecteur.Poseur() {
            public void poser(int e, Vector3f tt, Quaternionf g, Vector3f ee, Quaternionf d) { }
            public void corps(int instance, int modele, int base2, Pose[] poses2, Vector3f recul, double[] place, int teinte) {
                recuC[0] = poses2; recuC[1] = base2 + "|" + modele + "|" + teinte + "|" + (place == null); recuC[2] = recul;
            }
        });
        Pose[] attenduP = Animateur.posesCompletes(m, List.of(new Animateur.Couche(essai, 0.2, 1f, false)), 40f, 1f, 0f, 0f, 0f);
        boolean memesP = recuC[0] != null;
        for (int k = 0; memesP && k < attenduP.length; k++) {
            Pose x = attenduP[k], y = ((Pose[]) recuC[0])[k];
            memesP = x == null ? y == null : y != null && x.translation().distance(y.translation()) < 1e-5 && Math.abs(x.rotation().dot(y.rotation())) > 0.99999;
        }
        verifier(memesP && "99|1|2|true".equals(recuC[1]) && lc.peau(1) != null && Math.abs(((Vector3f) recuC[2]).length() - RECUL) < 1e-5,
            "corps : le lecteur donne au mod la pose de chaque os, le joueur, la teinte et le recul de la première personne");

        // --- mod obligatoire : seule la ligne « obligatoire » de la section « mod » de config.yml change
        String conf = "# réglages\npack:\n  actif: true\n\nmod:\n  # le mod\n  actif: true\n  portee: 96\n\nmodeles:\n  obligatoire: jamais\n";
        String c1 = fr.vorace.modeles.ModClient.ecrireObligatoire(conf, true);
        String c2 = fr.vorace.modeles.ModClient.ecrireObligatoire(c1, false);
        String c3 = fr.vorace.modeles.ModClient.ecrireObligatoire("pack:\n  actif: true\n", true);
        verifier(c1.equals(conf.replace("  portee: 96\n", "  portee: 96\n  obligatoire: true\n"))
            && c2.equals(conf.replace("  portee: 96\n", "  portee: 96\n  obligatoire: false\n"))
            && c3.equals("pack:\n  actif: true\n\nmod:\n  obligatoire: true\n")
            && fr.vorace.modeles.ModClient.ecrireObligatoire("a: 1\r\nmod:\r\n  obligatoire: false\r\n", true).equals("a: 1\r\nmod:\r\n  obligatoire: true\r\n"),
            "mod obligatoire : config.yml réécrit sur la seule ligne mod.obligatoire (ajoutée, changée, section créée, fins de ligne gardées)");

        System.exit(echecs == 0 ? 0 : 1);
    }
}

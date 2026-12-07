package fr.vorace.mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Les sorts projetés dessinés par le mod (1.21.0) : leur vol, sans Minecraft. Le serveur fait avancer un sort en ligne droite
 * à vitesse fixe et dit où il s'arrête ({@link Protocole#SORT}, {@link Protocole#SORT_FIN}) ; ici on le fait voler de la même
 * façon à chaque image de l'écran, donc ce qu'on voit suit exactement la ligne qui touche.
 *
 * <p>Chez le lanceur, un sort annoncé avec son coup ({@link Protocole.Coup#sort()}) part au clic, sur la ligne de son regard à
 * cet instant : il vole tout de suite et s'arrête sur ce qu'il rencontre dans le monde du jeu. Quand le serveur lance le
 * même sort, celui d'ici prend sa ligne et garde son avance ; si le serveur s'arrête ailleurs (cible qui a bougé), un éclat
 * est aussi dessiné à son point ; s'il ne lance rien, le sort d'ici s'efface.
 */
public final class Sorts {

    /** Sans réponse du serveur au bout de ce temps (ns), un sort parti au clic s'efface. */
    public static final long PREDIT_NS = 700_000_000L;
    /** Temps (ns) pendant lequel un sort reste dessiné après son arrêt (éclat, rayon qui s'éteint). */
    public static final long APRES_NS = 800_000_000L;
    /**
     * Un tic du serveur (ns). Le serveur n'examine le chemin d'un sort qu'une fois par tic, un pas entier à la fois : vu par
     * les autres joueurs, un sort part donc un tic après l'arrivée de son départ, pour ne jamais dépasser le point où le
     * serveur l'arrêtera avant que celui-ci ne le dise.
     */
    public static final long TIC_NS = 50_000_000L;
    /** Au-delà de cet écart (blocs) entre l'arrêt vu ici et celui du serveur, un éclat est aussi dessiné au point du serveur. */
    public static final double ECART_FIN = 0.75;

    /** Le cercle de départ d'un sort : tant de blocs plus loin que son départ sur sa ligne, et tant de blocs plus bas (le torse). */
    public static final double AVANCE = 0.6, BAISSE = 0.45;
    /** Distance (blocs) sur laquelle un sort parti du cercle rejoint sa vraie ligne. */
    public static final double REJOINT = 2.5;

    static double lisse(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** Un sort en vol (ou qui vient de s'arrêter). */
    public static final class Vol {
        /** Numéro du serveur (négatif : parti ici au clic, pas encore reconnu par le serveur). */
        public int id;
        public int lanceur;
        public Protocole.Sort sort;
        /** Point de départ et direction (unitaire). */
        public double x, y, z, dx, dy, dz;
        public long departNs;
        /** Distance (depuis le départ) où il s'arrête ; NaN tant qu'on ne le sait pas. */
        public double fin = Double.NaN;
        /** Instant où il s'arrête (Long.MAX_VALUE tant qu'il vole). */
        public long finNs = Long.MAX_VALUE;
        /** Comment il s'est arrêté : {@link Protocole#FIN_PORTEE}, {@link Protocole#FIN_BLOC}, {@link Protocole#FIN_CIBLE} (-1 : il vole). */
        public int genre = -1;
        /** Parti ici au clic ; reconnu ensuite par le serveur. */
        public boolean predit, confirme;
        /** Éclat seul (point d'arrêt du serveur différent de celui vu ici). */
        public boolean eclatSeul;
        /** Graine du dessin (éclairs), fixe pour un sort. */
        public long graine;
        /** Distance déjà examinée pour les obstacles (sorts partis ici). */
        double vu;

        /** Distance parcourue à l'instant ns (bornée par son arrêt et sa portée). */
        public double distance(long ns) {
            double d = Math.max(0, sort.vitesse() * 20.0 * (ns - departNs) / 1e9);
            if (!Double.isNaN(fin)) d = Math.min(d, fin);
            return Math.min(d, sort.portee());
        }

        /** Le point à cette distance du départ. */
        public double[] point(double d) {
            return new double[]{x + dx * d, y + dy * d, z + dz * d};
        }

        /**
         * (7 déc., retours d'Antoine) Décalage du départ visible : le sort naît au centre d'un cercle magique devant le torse
         * du lanceur (pas devant ses yeux, où il cachait la vue), puis rejoint sa vraie ligne sur les {@link #REJOINT}
         * premiers blocs. Nul pour un sort « +sol » ou immobile (« +sans » garde le décalage, sans dessiner de cercle : les
         * sorts d'une gerbe partent du même cercle).
         */
        public double ox, oy, oz;

        /** Le point dessiné à cette distance : la vraie ligne du sort, plus le décalage du cercle qui s'efface en route. */
        public double[] vue(double d) {
            double f = d >= REJOINT ? 0 : 1 - lisse(Math.max(0, d) / REJOINT);
            return new double[]{x + dx * d + ox * f, y + dy * d + oy * f, z + dz * d + oz * f};
        }

        /** Le style sans ses drapeaux (« roche+sol » donne « roche »). */
        public String style() {
            String s = sort.style();
            int i = s.indexOf('+');
            return i < 0 ? s : s.substring(0, i);
        }

        /**
         * Un drapeau du style : « sol » (cercle couché au sol, au bout de la portée : sorts qui tombent du ciel ou sortent de
         * terre, sorts posés), « sans » (aucun cercle : rebond, éclat d'un sort déjà lancé).
         */
        public boolean drapeau(String nom) {
            String s = sort.style();
            int i = s.indexOf('+' + nom);
            return i >= 0 && (i + nom.length() + 1 == s.length() || s.charAt(i + nom.length() + 1) == '+');
        }

        /** Place le cercle de départ devant le torse (voir {@link #ox}). */
        void cercleAuTorse() {
            if (drapeau("sol") || sort.vitesse() <= 0) {
                ox = oy = oz = 0;
                return;
            }
            ox = dx * AVANCE;
            oy = dy * AVANCE - BAISSE;
            oz = dz * AVANCE;
        }

        /** Secondes depuis son arrêt (négatif : il vole encore). */
        public double apresFin(long ns) {
            return finNs == Long.MAX_VALUE ? -1 : (ns - finNs) / 1e9;
        }

        /** Instant où il atteint cette distance. */
        long atteint(double d) {
            return departNs + (long) (d / Math.max(1e-6, sort.vitesse() * 20.0) * 1e9);
        }
    }

    private final List<Vol> vols = new ArrayList<>();
    /** Sorts annoncés au clic, à faire partir à l'instant donné : {instant (Long), sort}. */
    private final List<Object[]> attente = new ArrayList<>();
    private int prochainIci = -1;
    private long graines = 0x5DEECE66DL;
    private int recus, predits, confirmes, abandonnes, ecarts;

    /** Les sorts à dessiner. */
    public List<Vol> vols() {
        return vols;
    }

    /** {reçus du serveur, partis au clic, reconnus par le serveur, effacés sans réponse, arrêts différents du serveur}. */
    public int[] compteurs() {
        return new int[]{recus, predits, confirmes, abandonnes, ecarts};
    }

    public void vider() {
        vols.clear();
        attente.clear();
    }

    /** Un coup parti au clic lance ce sort : il partira à {@code ns} + son délai, sur la ligne du regard à cet instant. */
    public void predire(long ns, Protocole.Sort s) {
        if (s == null) return;
        attente.add(new Object[]{ns + s.delaiMs() * 1_000_000L, s});
    }

    /** Le serveur lance un sort ; {@code moi} : l'entité du joueur de ce jeu. */
    public void recevoir(Protocole.Vol v, long ns, int moi) {
        recus++;
        if (v.lanceur() == moi && moi >= 0) {
            // le sort que le joueur a fait partir au clic : il prend la ligne du serveur et garde son avance
            Vol ici = null;
            for (Vol w : vols) {
                if (w.predit && !w.confirme && w.sort.style().equals(v.sort().style()) && ns - w.departNs <= PREDIT_NS
                    && (ici == null || w.departNs < ici.departNs)) ici = w;
            }
            if (ici != null) {
                ici.id = v.id();
                ici.confirme = true;
                ici.sort = v.sort();
                if (Double.isNaN(ici.fin)) ligne(ici, v);
                confirmes++;
                return;
            }
        }
        Vol w = new Vol();
        w.id = v.id();
        w.lanceur = v.lanceur();
        w.sort = v.sort();
        ligne(w, v);
        w.cercleAuTorse();
        w.departNs = ns + TIC_NS;
        w.graine = graines++ * 0x9E3779B97F4A7C15L;
        vols.add(w);
    }

    private static void ligne(Vol w, Protocole.Vol v) {
        w.x = v.x();
        w.y = v.y();
        w.z = v.z();
        double n = Math.sqrt((double) v.dx() * v.dx() + (double) v.dy() * v.dy() + (double) v.dz() * v.dz());
        if (n < 1e-9) n = 1;
        w.dx = v.dx() / n;
        w.dy = v.dy() / n;
        w.dz = v.dz() / n;
    }

    /** Le serveur dit où un sort s'arrête. */
    public void finir(Protocole.FinSort f, long ns) {
        Vol w = null;
        for (Vol v : vols) if (v.id == f.id() && !v.eclatSeul) { w = v; break; }
        if (w == null) {
            // sort inconnu ici (arrivé avant d'être vu, ou parti hors de vue) : son éclat seul
            vols.add(eclat(f, ns, null));
            return;
        }
        double ds = Math.max(0, (f.x() - w.x) * w.dx + (f.y() - w.y) * w.dy + (f.z() - w.z) * w.dz);
        if (Double.isNaN(w.fin)) {
            // il vole encore ici : il s'arrête au point du serveur, quand il l'atteint (tout de suite s'il l'a dépassé)
            w.fin = Math.min(ds, w.sort.portee());
            w.genre = f.genre();
            w.finNs = Math.max(ns, w.atteint(w.fin));
            if (w.distance(ns) >= w.fin) w.finNs = Math.min(w.finNs, ns);
            return;
        }
        // déjà arrêté ici (sort parti au clic) : si le serveur s'arrête ailleurs, son éclat là-bas aussi
        double[] ici = w.point(w.fin);
        double e = Math.sqrt(sq(ici[0] - f.x()) + sq(ici[1] - f.y()) + sq(ici[2] - f.z()));
        if (e > ECART_FIN) {
            ecarts++;
            vols.add(eclat(f, ns, w));
        } else if (f.genre() == Protocole.FIN_CIBLE) {
            w.genre = Protocole.FIN_CIBLE;
        }
    }

    private Vol eclat(Protocole.FinSort f, long ns, Vol modele) {
        Vol e = new Vol();
        e.id = f.id();
        e.eclatSeul = true;
        e.sort = modele != null ? modele.sort : new Protocole.Sort("", 0xFFFFFF, 0.5f, 1f, 0f, 0.15f, 0, 0f, false);
        e.x = f.x();
        e.y = f.y();
        e.z = f.z();
        e.dx = modele != null ? modele.dx : 0;
        e.dy = modele != null ? modele.dy : 0;
        e.dz = modele != null ? modele.dz : 1;
        e.departNs = ns;
        e.fin = 0;
        e.finNs = ns;
        e.genre = f.genre();
        e.graine = graines++ * 0x9E3779B97F4A7C15L;
        e.confirme = true;
        return e;
    }

    /** À chaque image : les sorts annoncés partent, ceux partis ici s'arrêtent sur ce qu'ils rencontrent, les finis s'en vont. */
    public void avancer(long ns, Lecteur.Monde monde) {
        for (Iterator<Object[]> it = attente.iterator(); it.hasNext(); ) {
            Object[] a = it.next();
            long quand = (Long) a[0];
            if (ns < quand) continue;
            it.remove();
            if (ns - quand > PREDIT_NS) continue;
            double[] oeil = monde.oeil();
            if (oeil == null) continue;
            Protocole.Sort s = (Protocole.Sort) a[1];
            Vol w = new Vol();
            w.id = prochainIci--;
            w.lanceur = monde.moi();
            w.sort = s;
            double n = Math.sqrt(sq(oeil[3]) + sq(oeil[4]) + sq(oeil[5]));
            if (n < 1e-9) continue;
            w.dx = oeil[3] / n;
            w.dy = oeil[4] / n;
            w.dz = oeil[5] / n;
            w.x = oeil[0] + w.dx * s.depart();
            w.y = oeil[1] + w.dy * s.depart();
            w.z = oeil[2] + w.dz * s.depart();
            w.departNs = quand;
            w.cercleAuTorse();
            w.predit = true;
            w.graine = graines++ * 0x9E3779B97F4A7C15L;
            vols.add(w);
            predits++;
        }
        for (Iterator<Vol> it = vols.iterator(); it.hasNext(); ) {
            Vol w = it.next();
            if (w.eclatSeul) {
                if (ns - w.finNs > APRES_NS) it.remove();
                continue;
            }
            if (w.predit && !w.confirme && ns - w.departNs > PREDIT_NS) {
                // le serveur n'a pas lancé ce sort (clic refusé, plus de mana) : il s'efface
                it.remove();
                abandonnes++;
                continue;
            }
            if (Double.isNaN(w.fin)) {
                double libre = Math.max(0, w.sort.vitesse() * 20.0 * (ns - w.departNs) / 1e9);
                double d = Math.min(libre, w.sort.portee());
                if (w.predit && d > w.vu) {
                    // parti ici : il s'arrête sur le premier bloc ou la première créature du monde du jeu
                    double[] p = w.point(w.vu);
                    double[] o = monde.obstacle(p[0], p[1], p[2], w.dx, w.dy, w.dz, d - w.vu, w.sort.rayon());
                    if (o != null && !(w.sort.traverse() && o[1] == Protocole.FIN_CIBLE)) {
                        w.fin = w.vu + Math.max(0, o[0]);
                        w.genre = (int) o[1];
                        w.finNs = Math.min(ns, w.atteint(w.fin));
                    }
                    w.vu = d;
                }
                if (Double.isNaN(w.fin) && libre >= w.sort.portee()) {
                    w.fin = w.sort.portee();
                    w.genre = Protocole.FIN_PORTEE;
                    w.finNs = w.atteint(w.fin);
                }
            }
            // un sort parti ici reste (invisible une fois éteint) jusqu'à ce que le serveur le reconnaisse : sinon il serait
            // dessiné une deuxième fois à l'arrivée du serveur
            boolean attendu = w.predit && !w.confirme;
            if ((ns - w.finNs > APRES_NS && !attendu) || ns - w.departNs > 20_000_000_000L) it.remove();
        }
    }

    private static double sq(double v) {
        return v * v;
    }

    // ------------------------------------------------------------------ dessin d'un éclair (sans Minecraft)

    /**
     * Les points d'un éclair de {@code a} à {@code b} : la ligne est coupée en deux, son milieu écarté au hasard sur le côté,
     * et ainsi de suite {@code niveaux} fois (2^niveaux segments). L'écart diminue de moitié à chaque niveau.
     *
     * @param ecart écart du premier milieu (blocs)
     */
    public static double[][] eclair(long graine, double[] a, double[] b, double ecart, int niveaux) {
        int n = 1 << niveaux;
        double[][] p = new double[n + 1][];
        p[0] = a.clone();
        p[n] = b.clone();
        double[] dir = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        double l = Math.sqrt(sq(dir[0]) + sq(dir[1]) + sq(dir[2]));
        if (l < 1e-9) {
            for (int k = 1; k < n; k++) p[k] = a.clone();
            return p;
        }
        // deux directions perpendiculaires à la ligne
        double[] u = Math.abs(dir[1] / l) < 0.9 ? cross(dir, new double[]{0, 1, 0}) : cross(dir, new double[]{1, 0, 0});
        normer(u);
        double[] v = cross(dir, u);
        normer(v);
        long s = graine;
        double e = Math.min(ecart, l * 0.35);
        for (int pas = n; pas > 1; pas /= 2, e *= 0.5) {
            for (int i = 0; i + pas <= n; i += pas) {
                int m = i + pas / 2;
                s = s * 6364136223846793005L + 1442695040888963407L;
                double ru = ((s >>> 11) * 0x1.0p-53) * 2 - 1;
                s = s * 6364136223846793005L + 1442695040888963407L;
                double rv = ((s >>> 11) * 0x1.0p-53) * 2 - 1;
                double[] q = new double[3];
                for (int c = 0; c < 3; c++) q[c] = (p[i][c] + p[i + pas][c]) / 2 + (u[c] * ru + v[c] * rv) * e;
                p[m] = q;
            }
        }
        return p;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static void normer(double[] v) {
        double n = Math.sqrt(sq(v[0]) + sq(v[1]) + sq(v[2]));
        if (n < 1e-12) return;
        for (int c = 0; c < 3; c++) v[c] /= n;
    }
}

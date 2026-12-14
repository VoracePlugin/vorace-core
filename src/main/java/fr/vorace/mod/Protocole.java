package fr.vorace.mod;

import fr.vorace.modeles.Animateur.Pose;
import fr.vorace.modeles.ModeleBB;
import fr.vorace.modeles.ModeleBB.Animation;
import fr.vorace.modeles.ModeleBB.Canaux;
import fr.vorace.modeles.ModeleBB.Cle;
import fr.vorace.modeles.Molang;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Messages échangés entre Vorace et son mod client (canal « vorace:mod »), sans Bukkit ni Minecraft : ce fichier est
 * compilé tel quel dans le plugin et dans le mod.
 *
 * Principe : le serveur garde toute la logique des modèles animés (quelle animation, quel fondu, où regarde la tête). Il
 * n'envoie plus au mod des poses toutes faites, mais ce qui sert à les calculer : le squelette, les animations, et à chaque
 * image la liste des couches d'animation (laquelle, à quel instant, avec quel poids). Le mod recalcule alors la pose à
 * chaque image de l'écran (60 fois par seconde et plus) avec le même {@link fr.vorace.modeles.Animateur} que le serveur,
 * au lieu de glisser d'une pose à l'autre dix fois par seconde. Un joueur sans le mod ne reçoit rien de tout cela.
 *
 * Un message : un octet de type, puis son contenu (grands entiers en gros-boutiste, comme DataOutputStream).
 */
public final class Protocole {

    public static final String CANAL = "vorace:mod";
    /** Version du protocole : le serveur ne parle qu'aux mods de la même version. */
    public static final int VERSION = 5;

    /** Client → serveur et serveur → client : version du protocole (int), version du mod ou du plugin (texte). */
    public static final byte BONJOUR = 0;
    /** Squelette d'un modèle (compressé). */
    public static final byte SQUELETTE = 2;
    /** Une animation (compressée). */
    public static final byte ANIMATION = 3;
    /** Un modèle affiché : son squelette et ses entités d'affichage. */
    public static final byte PANTIN = 4;
    /** Place de chaque entité d'affichage par rapport à son os. */
    public static final byte LIAISONS = 5;
    /** Images : l'état des couches d'animation d'un ou plusieurs modèles. */
    public static final byte IMAGES = 6;
    /** Le modèle n'existe plus. */
    public static final byte FIN = 7;
    /** Arrêt sur l'impact : les animations du modèle se figent pendant tant de tics. */
    public static final byte GEL = 8;
    /**
     * Coups prévus (au joueur lui-même) : les animations que son pantin jouera s'il clique, pour que le mod les fasse partir
     * dès le clic, sans attendre la réponse du serveur.
     */
    public static final byte PREVU = 9;

    /** Le modèle passe en veille : ses entités restent, cachées, et il n'est plus piloté jusqu'à sa prochaine image. */
    public static final byte VEILLE = 10;

    /**
     * Départ d'une animation sur le pantin du joueur (à lui seul) : si son mod avait fait partir la même au clic, il la garde
     * avec son avance ; si c'en est une autre, il lâche la sienne et suit le serveur.
     */
    public static final byte DEPART = 11;

    /**
     * Un objet du jeu (tel que le serveur l'écrit : ItemStack.serializeAsBytes), sous un numéro : les morceaux d'un pantin
     * dessiné par le mod y renvoient. Envoyé une fois par joueur.
     */
    public static final byte OBJET = 12;
    /**
     * Pantin dessiné par le mod : pour chaque morceau (numéro d'entité du serveur, que le jeu ne reçoit pas), son objet et
     * son réglage d'affichage. Le mod dessine alors lui-même ces morceaux sur le joueur, à la place d'entités d'affichage.
     */
    public static final byte PARTIES = 13;
    /** Place d'un pantin dessiné par le mod quand il n'est pas porté par son joueur (caméra de cinéma : il reste où il était). */
    public static final byte PLACE = 14;

    /** Le corps du joueur pour un squelette de pantin : ses boîtes et leurs zones dans le skin ({@link Corps}), bras larges et fins. */
    public static final byte PEAU = 15;
    /**
     * Ce pantin est celui d'un joueur dont le mod dessine le corps avec son vrai skin ({@link Corps}) : les morceaux du skin
     * ne sont plus des objets. Suivi de la teinte du corps (0 : aucune, 1 : éclair blanc d'un coup reçu, 2 : rouge des dégâts).
     */
    public static final byte CORPS = 16;

    /**
     * (1.21.0) Un sort projeté part (Javelot de foudre, Faisceau...) : le mod le dessine lui-même, en vol droit à vitesse
     * fixe, comme le serveur le fait avancer ; le lanceur qui l'a déjà fait partir au clic le reconnaît et garde son avance.
     */
    public static final byte SORT = 17;
    /** Un sort projeté s'arrête : sur une cible, sur un bloc, ou au bout de sa portée (point exact donné par le serveur). */
    public static final byte SORT_FIN = 18;

    /**
     * (1.28.0) Traînée d'un coup (modèle d'apparition qui porte un « vorace_ruban ») : le mod la dessine lui-même en
     * lumière blanche le long de la lame, au lieu des plaques du modèle (cachées à ce joueur). Un mod plus ancien l'ignore.
     */
    public static final byte RUBAN = 19;

    /**
     * (1.29.0 / mod 0.11.0) Détails d'un squelette de mob ({@link Details}) : ses yeux, ses jambes, ses petits os. Envoyé une
     * fois par squelette, après lui. Un mod plus ancien l'ignore (comme les quatre messages suivants).
     */
    public static final byte DETAILS = 20;
    /** (1.29.0) État d'un modèle pour le mod : {@link #AGGRO} (le mob a une cible : ses yeux luisent doucement). */
    public static final byte ETAT = 21;
    /** (1.29.0) Le mob du modèle meurt : à sa fin, le mod le laisse s'effondrer (sans animation « mort ») puis s'effriter. */
    public static final byte MORT = 22;
    /** (1.29.0) Zone d'une attaque de mob annoncée au sol (cercle, cône, ligne), qui se remplit jusqu'au coup. */
    public static final byte SIGNAL = 23;
    /** (1.29.0) Fin d'une zone annoncée : le coup tombe (éclair de la zone), ou l'attaque est annulée (elle s'efface). */
    public static final byte SIGNAL_FIN = 24;
    /**
     * (1.30.0) Un grand effet maison dessiné par le mod (ultime d'une classe : « aube », « colosse », « tempete », « avatar »),
     * posé sur un point ou attaché à une entité, pour une durée donnée.
     */
    public static final byte EFFET = 25;

    /** État d'un modèle : le mob a une cible. */
    public static final int AGGRO = 1;
    /** Formes des zones annoncées. */
    public static final int CERCLE = 0, CONE = 1, LIGNE = 2;

    /** Fin d'un sort : au bout de sa portée, sur un bloc, sur une cible. */
    public static final int FIN_PORTEE = 0, FIN_BLOC = 1, FIN_CIBLE = 2;

    /** Coups prévus : le clic ne compte pas quand le joueur vise un bloc (il mine). */
    public static final int PAS_SUR_BLOC = 1;

    /** Affichage : copie que le joueur voit de lui-même (reculée de {@link Pantin#recul()}). */
    public static final int SOI = 1;
    /** Affichage : passager du joueur (le jeu le pose au sommet de sa boîte : on redescend de sa hauteur). */
    public static final int PORTE = 2;
    /** Affichage de la copie pour soi qui se voit à la première personne (bras, objets tenus) ; le reste ne s'y dessine pas. */
    public static final int PREMIERE = 4;

    private Protocole() {}

    // ------------------------------------------------------------------ données

    /** @param entiteBase entité qui porte le modèle (joueur, mob), ou -1 ; @param regard vrai si c'est le pantin d'un joueur */
    public record Pantin(int instance, int modele, int entiteBase, float taille, float recul, boolean joueur, int[] entites) {}

    /**
     * Place d'une entité d'affichage dans le repère de son os : à partir de la pose p de l'os,
     * translation = p.translation + avant + p.rotation(decalage × p.echelle), rotation gauche = p.rotation × rotation,
     * échelle = p.echelle × rapport, rotation droite = droite. « avant » : la hauteur du porteur et le recul de la copie pour soi.
     */
    public record Liaison(int entite, int os, int drapeaux, Vector3f decalage, Quaternionf rotation, Vector3f rapport, Quaternionf droite) {

        /** Vrai si les deux liaisons donnent la même image à l'œil. */
        public boolean proche(Liaison o) {
            return o != null && os == o.os && drapeaux == o.drapeaux && decalage.distanceSquared(o.decalage) < 1e-8f
                && rapport.distanceSquared(o.rapport) < 1e-8f && pareil(rotation, o.rotation) && pareil(droite, o.droite);
        }

        private static boolean pareil(Quaternionf a, Quaternionf b) {
            // moins de 0,16° d'écart : le bruit des calculs en flottants (de l'ordre de 1e-7 sur ce produit) ne compte pas
            double p = Math.abs((double) a.x * b.x + (double) a.y * b.y + (double) a.z * b.z + (double) a.w * b.w);
            return p > 0.999999;
        }
    }

    /** @param anim identifiant de l'animation, ou -1 pour la pose de base ; @param vitesse secondes d'animation par seconde */
    public record CoucheImage(int anim, float temps, float poids, float vitesse, boolean partielle) {}

    /**
     * @param regard lacet du regard du joueur au moment de l'image (NaN : le modèle n'est pas le pantin d'un joueur)
     * @param siege  hauteur de la boîte du porteur (0 : les morceaux ne sont pas ses passagers)
     */
    public record Image(int instance, float yaw, float teteYaw, float tetePitch, float leve, float inclinaison, float regard, float siege,
                        List<CoucheImage> couches) {}

    /**
     * Un coup que le serveur jouera si le joueur clique entre debutMs et finMs (millisecondes après l'arrivée du message ;
     * finMs négatif : sans limite).
     */
    public record Coup(int anim, int debutMs, int finMs, Sort sort) {
        public Coup(int anim, int debutMs, int finMs) {
            this(anim, debutMs, finMs, null);
        }
    }

    /**
     * Un sort projeté, tel que le mod le dessine et le fait voler.
     *
     * @param style    dessin : « foudre », « faisceau »... (le mod dessine une boule de lumière pour un style qu'il ne connaît pas)
     * @param couleur  couleur de la lueur (0xRRGGBB)
     * @param taille   épaisseur (blocs)
     * @param vitesse  blocs par tic du serveur (vol droit à vitesse fixe)
     * @param portee   distance maximale (blocs, depuis son départ)
     * @param rayon    rayon de ce qu'il touche (blocs)
     * @param delaiMs  après le clic, le temps que le geste le lance (pour le faire partir au clic)
     * @param depart   distance devant l'œil où il part (blocs)
     */
    public record Sort(String style, int couleur, float taille, float vitesse, float portee, float rayon, int delaiMs, float depart,
                       boolean traverse) {}

    /** Un sort projeté qui part : numéro, lanceur (entité), point de départ et direction (unitaire). */
    public record Vol(int id, int lanceur, Sort sort, double x, double y, double z, float dx, float dy, float dz) {}

    /**
     * Une traînée : modèle qu'elle remplace (numéro d'instance du serveur), durée du passage de la lame (s), vie de chaque
     * morceau après le passage (s), couleurs du cœur et du bord (0xRRGGBB), origine (monde) et points : pour chaque pas de
     * la lame, le point intérieur puis le point extérieur (6 nombres, en blocs depuis l'origine), dans l'ordre du coup.
     */
    public record Ruban(int instance, float duree, float vie, int coeur, int bord, double x, double y, double z, float[] points) {
        public int pas() { return points.length / 6; }
    }

    /** Fin d'un sort : numéro, genre ({@link #FIN_PORTEE}, {@link #FIN_BLOC}, {@link #FIN_CIBLE}), point exact, entité touchée (-1). */
    public record FinSort(int id, int genre, double x, double y, double z, int entite) {}

    /**
     * @param memoireMs un clic donné jusqu'à tant de millisecondes avant le début du premier coup est retenu : il part à son début
     * @param drapeaux  {@link #PAS_SUR_BLOC}
     */
    public record Prevu(int instance, List<Coup> coups, int memoireMs, int drapeaux) {}

    /**
     * Un morceau d'un pantin dessiné par le mod.
     * @param objet    numéro de l'objet ({@link #OBJET}), 0 : rien à dessiner
     * @param contexte réglage d'affichage de l'objet (0 : aucun, 1 et 2 : en main gauche et droite à la 3e personne, 5 : tête...)
     * @param lumiere  toujours éclairé à fond
     */
    public record Morceau(int entite, int objet, int contexte, boolean lumiere) {}

    // ------------------------------------------------------------------ liaisons

    /**
     * La liaison qui redonne la transformation (t, gauche, echelle, droite) à partir de la pose p de l'os.
     * @param avant décalage du monde déjà compris dans t (hauteur du porteur, recul) ; null s'il n'y en a pas
     * @return null si l'os est réduit à rien (échelle nulle) : on garde alors la liaison d'avant
     */
    public static Liaison lier(int entite, int os, int drapeaux, Pose p, Vector3f avant, Vector3f t, Quaternionf gauche, Vector3f echelle,
                               Quaternionf droite) {
        Vector3f e = p.echelle();
        if (Math.abs(e.x) < 1e-6f || Math.abs(e.y) < 1e-6f || Math.abs(e.z) < 1e-6f) return null;
        Quaternionf inv = new Quaternionf(p.rotation()).invert();
        Vector3f d = new Vector3f(t).sub(p.translation());
        if (avant != null) d.sub(avant);
        d.rotate(inv).div(e);
        return new Liaison(entite, os, drapeaux, d, new Quaternionf(inv).mul(gauche), new Vector3f(echelle).div(e), new Quaternionf(droite));
    }

    /** Le décalage du monde d'un affichage : hauteur du porteur et recul de la copie pour soi (vers l'arrière du corps). */
    public static Vector3f avant(int drapeaux, float siege, float recul, float yaw) {
        Vector3f a = new Vector3f();
        if ((drapeaux & SOI) != 0 && recul != 0f) new Quaternionf().rotateY((float) (Math.PI - Math.toRadians(yaw))).transform(a.set(0, 0, recul));
        if ((drapeaux & PORTE) != 0) a.y -= siege;
        return a;
    }

    /** Applique une liaison à la pose de son os : remplit t, gauche et echelle (la rotation droite est celle de la liaison). */
    public static void poser(Liaison l, Pose p, Vector3f avant, Vector3f t, Quaternionf gauche, Vector3f echelle) {
        t.set(l.decalage()).mul(p.echelle()).rotate(p.rotation()).add(p.translation()).add(avant);
        gauche.set(p.rotation()).mul(l.rotation());
        echelle.set(p.echelle()).mul(l.rapport());
    }

    // ------------------------------------------------------------------ écriture

    public static byte[] bonjour(String version) {
        return ecrire(BONJOUR, o -> { o.writeInt(VERSION); o.writeUTF(version == null ? "" : version); });
    }

    public static byte[] squelette(int cle, ModeleBB m) {
        byte[] corps = ecrire((byte) 0, o -> {
            o.writeUTF(m.id() == null ? "" : m.id());
            o.writeShort(m.parties().size());
            for (ModeleBB.Partie p : m.parties()) {
                o.writeUTF(p.nom() == null ? "" : p.nom());
                o.writeUTF(p.uuid() == null ? "" : p.uuid());
                o.writeShort(p.parent());
                for (int k = 0; k < 3; k++) o.writeDouble(p.pivot()[k]);
                for (int k = 0; k < 3; k++) o.writeDouble(p.rotation()[k]);
                o.writeDouble(p.echelle());
            }
        });
        return ecrire(SQUELETTE, o -> { o.writeInt(cle); ecrireCompresse(o, corps); });
    }

    public static byte[] animation(int id, Animation a) {
        byte[] corps = ecrire((byte) 0, o -> {
            o.writeUTF(a.nom() == null ? "" : a.nom());
            o.writeDouble(a.duree());
            o.writeUTF(a.boucle() == null ? "once" : a.boucle());
            o.writeShort(a.os().size());
            for (Map.Entry<String, Canaux> e : a.os().entrySet()) {
                o.writeUTF(e.getKey());
                ecrireCles(o, e.getValue().position());
                ecrireCles(o, e.getValue().rotation());
                ecrireCles(o, e.getValue().echelle());
            }
        });
        return ecrire(ANIMATION, o -> { o.writeInt(id); ecrireCompresse(o, corps); });
    }

    private static void ecrireCles(DataOutputStream o, List<Cle> cles) throws IOException {
        o.writeShort(cles == null ? 0 : cles.size());
        if (cles == null) return;
        for (Cle c : cles) {
            o.writeDouble(c.temps());
            o.writeDouble(c.x());
            o.writeDouble(c.y());
            o.writeDouble(c.z());
            o.writeUTF(c.interpolation() == null ? "linear" : c.interpolation());
            Molang[] e = c.expressions();
            int masque = 0;
            if (e != null) for (int k = 0; k < 3; k++) if (e[k] != null) masque |= 1 << k;
            o.writeByte(masque);
            for (int k = 0; k < 3; k++) if ((masque & (1 << k)) != 0) o.writeUTF(e[k].source());
        }
    }

    public static byte[] pantin(Pantin p) {
        return ecrire(PANTIN, o -> {
            o.writeInt(p.instance());
            o.writeInt(p.modele());
            o.writeInt(p.entiteBase());
            o.writeFloat(p.taille());
            o.writeFloat(p.recul());
            o.writeBoolean(p.joueur());
            o.writeShort(p.entites().length);
            for (int e : p.entites()) o.writeInt(e);
        });
    }

    public static byte[] liaisons(int instance, List<Liaison> liaisons) {
        return ecrire(LIAISONS, o -> {
            o.writeInt(instance);
            o.writeShort(liaisons.size());
            for (Liaison l : liaisons) {
                o.writeInt(l.entite());
                o.writeShort(l.os());
                o.writeByte(l.drapeaux());
                ecrire(o, l.decalage());
                ecrire(o, l.rotation());
                ecrire(o, l.rapport());
                ecrire(o, l.droite());
            }
        });
    }

    public static byte[] images(List<Image> images) {
        return ecrire(IMAGES, o -> {
            o.writeShort(images.size());
            for (Image i : images) {
                o.writeInt(i.instance());
                o.writeFloat(i.yaw());
                o.writeFloat(i.teteYaw());
                o.writeFloat(i.tetePitch());
                o.writeFloat(i.leve());
                o.writeFloat(i.inclinaison());
                o.writeFloat(i.regard());
                o.writeFloat(i.siege());
                o.writeByte(i.couches().size());
                for (CoucheImage c : i.couches()) {
                    o.writeInt(c.anim());
                    o.writeFloat(c.temps());
                    o.writeFloat(c.poids());
                    o.writeFloat(c.vitesse());
                    o.writeBoolean(c.partielle());
                }
            }
        });
    }

    public static byte[] prevu(Prevu p) {
        return ecrire(PREVU, o -> {
            o.writeInt(p.instance());
            o.writeByte(p.coups().size());
            for (Coup c : p.coups()) {
                o.writeInt(c.anim());
                o.writeInt(c.debutMs());
                o.writeInt(c.finMs());
                o.writeBoolean(c.sort() != null);
                if (c.sort() != null) ecrireSort(o, c.sort());
            }
            o.writeShort(p.memoireMs());
            o.writeByte(p.drapeaux());
        });
    }

    public static Prevu lirePrevu(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int instance = i.readInt();
        int n = i.readUnsignedByte();
        List<Coup> coups = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            int anim = i.readInt(), debut = i.readInt(), fin = i.readInt();
            coups.add(new Coup(anim, debut, fin, i.readBoolean() ? lireSort(i) : null));
        }
        return new Prevu(instance, coups, i.readUnsignedShort(), i.readUnsignedByte());
    }

    private static void ecrireSort(DataOutputStream o, Sort s) throws IOException {
        o.writeUTF(s.style() == null ? "" : s.style());
        o.writeInt(s.couleur());
        o.writeFloat(s.taille());
        o.writeFloat(s.vitesse());
        o.writeFloat(s.portee());
        o.writeFloat(s.rayon());
        o.writeInt(s.delaiMs());
        o.writeFloat(s.depart());
        o.writeBoolean(s.traverse());
    }

    private static Sort lireSort(DataInputStream i) throws IOException {
        return new Sort(i.readUTF(), i.readInt(), i.readFloat(), i.readFloat(), i.readFloat(), i.readFloat(), i.readInt(), i.readFloat(), i.readBoolean());
    }

    public static byte[] sort(Vol v) {
        return ecrire(SORT, o -> {
            o.writeInt(v.id());
            o.writeInt(v.lanceur());
            ecrireSort(o, v.sort());
            o.writeDouble(v.x());
            o.writeDouble(v.y());
            o.writeDouble(v.z());
            o.writeFloat(v.dx());
            o.writeFloat(v.dy());
            o.writeFloat(v.dz());
        });
    }

    public static Vol lireSort(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int id = i.readInt(), lanceur = i.readInt();
        Sort s = lireSort(i);
        return new Vol(id, lanceur, s, i.readDouble(), i.readDouble(), i.readDouble(), i.readFloat(), i.readFloat(), i.readFloat());
    }

    public static byte[] finSort(FinSort f) {
        return ecrire(SORT_FIN, o -> {
            o.writeInt(f.id());
            o.writeByte(f.genre());
            o.writeDouble(f.x());
            o.writeDouble(f.y());
            o.writeDouble(f.z());
            o.writeInt(f.entite());
        });
    }

    public static FinSort lireFinSort(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new FinSort(i.readInt(), i.readUnsignedByte(), i.readDouble(), i.readDouble(), i.readDouble(), i.readInt());
    }

    public static byte[] ruban(Ruban r) {
        return ecrire(RUBAN, o -> {
            o.writeInt(r.instance());
            o.writeFloat(r.duree());
            o.writeFloat(r.vie());
            o.writeInt(r.coeur());
            o.writeInt(r.bord());
            o.writeDouble(r.x());
            o.writeDouble(r.y());
            o.writeDouble(r.z());
            o.writeShort(r.pas());
            for (int k = 0; k < r.pas() * 6; k++) o.writeFloat(r.points()[k]);
        });
    }

    public static Ruban lireRuban(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int instance = i.readInt();
        float duree = i.readFloat(), vie = i.readFloat();
        int coeur = i.readInt(), bord = i.readInt();
        double x = i.readDouble(), y = i.readDouble(), z = i.readDouble();
        int n = i.readUnsignedShort();
        float[] pts = new float[n * 6];
        for (int k = 0; k < pts.length; k++) pts[k] = i.readFloat();
        return new Ruban(instance, duree, vie, coeur, bord, x, y, z, pts);
    }

    /** @param siege hauteur du siège du modèle (voir {@link Image}), pour que le mod puisse le poser sans image du serveur */
    public static byte[] veille(int instance, float siege) {
        return ecrire(VEILLE, o -> {
            o.writeInt(instance);
            o.writeFloat(siege);
        });
    }

    /** {numéro du modèle, siège (bits du float)} */
    public static int[] lireVeille(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), Float.floatToIntBits(i.readFloat())};
    }

    public static byte[] depart(int instance, int anim) {
        return ecrire(DEPART, o -> {
            o.writeInt(instance);
            o.writeInt(anim);
        });
    }

    /** {numéro du modèle, animation} */
    public static int[] lireDepart(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), i.readInt()};
    }

    public static byte[] fin(int instance) {
        return ecrire(FIN, o -> o.writeInt(instance));
    }

    public static byte[] objet(int id, byte[] donnees) {
        return ecrire(OBJET, o -> {
            o.writeInt(id);
            o.writeInt(donnees.length);
            o.write(donnees);
        });
    }

    /** {numéro (Integer), données (byte[])} */
    public static Object[] lireObjet(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int id = i.readInt();
        byte[] d = new byte[i.readInt()];
        i.readFully(d);
        return new Object[]{id, d};
    }

    public static byte[] parties(int instance, List<Morceau> morceaux) {
        return ecrire(PARTIES, o -> {
            o.writeInt(instance);
            o.writeShort(morceaux.size());
            for (Morceau m : morceaux) {
                o.writeInt(m.entite());
                o.writeInt(m.objet());
                o.writeByte(m.contexte());
                o.writeBoolean(m.lumiere());
            }
        });
    }

    public static Map.Entry<Integer, List<Morceau>> lireParties(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int instance = i.readInt();
        int n = i.readUnsignedShort();
        List<Morceau> l = new ArrayList<>(n);
        for (int k = 0; k < n; k++) l.add(new Morceau(i.readInt(), i.readInt(), i.readUnsignedByte(), i.readBoolean()));
        return Map.entry(instance, l);
    }

    public static byte[] place(int instance, double x, double y, double z) {
        return ecrire(PLACE, o -> {
            o.writeInt(instance);
            o.writeDouble(x);
            o.writeDouble(y);
            o.writeDouble(z);
        });
    }

    /** {numéro du modèle, x, y, z} */
    public static double[] lirePlace(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new double[]{i.readInt(), i.readDouble(), i.readDouble(), i.readDouble()};
    }

    private static void ecrireBoites(DataOutputStream o, List<Corps.Boite> boites) throws IOException {
        o.writeShort(boites.size());
        for (Corps.Boite b : boites) {
            o.writeShort(b.os());
            for (float f : b.de()) o.writeFloat(f);
            for (float f : b.a()) o.writeFloat(f);
            for (int v : b.base()) o.writeByte(v);
            for (int v : b.couche()) o.writeByte(v);
            o.writeByte(b.r0());
            o.writeByte(b.rh());
            o.writeByte((b.dessus() ? 1 : 0) | (b.dessous() ? 2 : 0) | (b.jointEnHaut() ? 4 : 0) | (b.bras() ? 8 : 0));
            o.writeFloat(b.gonfle());
            o.writeShort(b.partenaire());
        }
    }

    private static List<Corps.Boite> lireBoites(DataInputStream i) throws IOException {
        int n = i.readUnsignedShort();
        List<Corps.Boite> l = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            int os = i.readShort();
            float[] de = {i.readFloat(), i.readFloat(), i.readFloat()}, a = {i.readFloat(), i.readFloat(), i.readFloat()};
            int[] base = {i.readUnsignedByte(), i.readUnsignedByte(), i.readUnsignedByte(), i.readUnsignedByte()};
            int[] couche = {i.readUnsignedByte(), i.readUnsignedByte()};
            int r0 = i.readUnsignedByte(), rh = i.readUnsignedByte(), d = i.readUnsignedByte();
            l.add(new Corps.Boite(os, de, a, base, couche, r0, rh, (d & 1) != 0, (d & 2) != 0, i.readFloat(), i.readShort(), (d & 4) != 0, (d & 8) != 0));
        }
        return l;
    }

    public static byte[] peau(int modele, Corps.Peau p) {
        return ecrire(PEAU, o -> {
            o.writeInt(modele);
            ecrireBoites(o, p.large());
            ecrireBoites(o, p.fin());
        });
    }

    public static Map.Entry<Integer, Corps.Peau> lirePeau(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int modele = i.readInt();
        return Map.entry(modele, new Corps.Peau(lireBoites(i), lireBoites(i)));
    }

    public static byte[] corps(int instance, int teinte) {
        return ecrire(CORPS, o -> {
            o.writeInt(instance);
            o.writeByte(teinte);
        });
    }

    /** {numéro du modèle, teinte} */
    public static int[] lireCorps(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), i.readUnsignedByte()};
    }

    public static byte[] gel(int instance, int tics) {
        return ecrire(GEL, o -> { o.writeInt(instance); o.writeShort(tics); });
    }

    // ------------------------------------------------------------------ mobs (1.29.0 / mod 0.11.0)

    /**
     * Zone d'attaque annoncée au sol. Cercle : centré en x, y, z, de {@code rayon}. Cône : part de x, y, z dans la direction
     * (dx, dz), long de {@code rayon}, ouvert de {@code largeur} degrés. Ligne : part de x, y, z dans la direction (dx, dz),
     * longue de {@code rayon}, large de {@code largeur} blocs. Elle se remplit en {@code dureeMs} (déjà {@code ecouleMs}).
     */
    public record Signal(int id, int forme, double x, double y, double z, float dx, float dz, float rayon, float largeur, int couleur,
                         int dureeMs, int ecouleMs) {}

    /**
     * (1.30.0) Un grand effet maison. {@code entite} : l'entité qu'il suit (-1 : posé au point) ; (dx, dz) : direction au sol ;
     * {@code rayon} en blocs ; {@code duree} en secondes ; {@code couleur} 0xRRGGBB (-1 : celle de l'effet).
     */
    public record Effet(String nom, int entite, double x, double y, double z, float dx, float dz, float rayon, float duree, int couleur) {}

    public static byte[] effet(Effet e) {
        return ecrire(EFFET, o -> {
            o.writeUTF(e.nom());
            o.writeInt(e.entite());
            o.writeDouble(e.x());
            o.writeDouble(e.y());
            o.writeDouble(e.z());
            o.writeFloat(e.dx());
            o.writeFloat(e.dz());
            o.writeFloat(e.rayon());
            o.writeFloat(e.duree());
            o.writeInt(e.couleur());
        });
    }

    public static Effet lireEffet(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new Effet(i.readUTF(), i.readInt(), i.readDouble(), i.readDouble(), i.readDouble(), i.readFloat(), i.readFloat(), i.readFloat(),
            i.readFloat(), i.readInt());
    }

    public static byte[] details(int cle, Details.Info d) {
        byte[] corps = ecrire((byte) 0, o -> {
            o.writeShort(d.yeux().size());
            for (Details.Oeil y : d.yeux()) {
                o.writeShort(y.os());
                o.writeFloat(y.x());
                o.writeFloat(y.y());
                o.writeFloat(y.z());
                o.writeInt(y.couleur());
                o.writeFloat(y.taille());
            }
            o.writeShort(d.jambes().size());
            for (Details.Jambe j : d.jambes()) {
                o.writeShort(j.cuisse());
                o.writeShort(j.tibia());
                o.writeShort(j.pied());
                o.writeFloat(j.semelle());
            }
            o.writeShort(d.petits().length);
            for (int p : d.petits()) o.writeShort(p);
        });
        return ecrire(DETAILS, o -> { o.writeInt(cle); ecrireCompresse(o, corps); });
    }

    public static Map.Entry<Integer, Details.Info> lireDetails(byte[] message) throws IOException {
        DataInputStream tete = contenu(message);
        int cle = tete.readInt();
        DataInputStream i = new DataInputStream(new ByteArrayInputStream(lireCompresse(tete)));
        i.readByte();
        int n = i.readUnsignedShort();
        List<Details.Oeil> yeux = new ArrayList<>(n);
        for (int k = 0; k < n; k++) yeux.add(new Details.Oeil(i.readUnsignedShort(), i.readFloat(), i.readFloat(), i.readFloat(), i.readInt(), i.readFloat()));
        n = i.readUnsignedShort();
        List<Details.Jambe> jambes = new ArrayList<>(n);
        for (int k = 0; k < n; k++) jambes.add(new Details.Jambe(i.readUnsignedShort(), i.readUnsignedShort(), i.readUnsignedShort(), i.readFloat()));
        n = i.readUnsignedShort();
        int[] petits = new int[n];
        for (int k = 0; k < n; k++) petits[k] = i.readUnsignedShort();
        return Map.entry(cle, new Details.Info(yeux, jambes, petits));
    }

    public static byte[] etat(int instance, int drapeaux) {
        return ecrire(ETAT, o -> { o.writeInt(instance); o.writeInt(drapeaux); });
    }

    /** {numéro du modèle, drapeaux} */
    public static int[] lireEtat(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), i.readInt()};
    }

    /** @param animee vrai si le modèle joue une animation « mort » (le mod ne le fait pas tomber lui-même) */
    public static byte[] mort(int instance, boolean animee) {
        return ecrire(MORT, o -> { o.writeInt(instance); o.writeBoolean(animee); });
    }

    /** {numéro du modèle, 1 si animée} */
    public static int[] lireMort(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), i.readBoolean() ? 1 : 0};
    }

    public static byte[] signal(Signal s) {
        return ecrire(SIGNAL, o -> {
            o.writeInt(s.id());
            o.writeByte(s.forme());
            o.writeDouble(s.x());
            o.writeDouble(s.y());
            o.writeDouble(s.z());
            o.writeFloat(s.dx());
            o.writeFloat(s.dz());
            o.writeFloat(s.rayon());
            o.writeFloat(s.largeur());
            o.writeInt(s.couleur());
            o.writeInt(s.dureeMs());
            o.writeInt(s.ecouleMs());
        });
    }

    public static Signal lireSignal(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new Signal(i.readInt(), i.readUnsignedByte(), i.readDouble(), i.readDouble(), i.readDouble(), i.readFloat(), i.readFloat(),
            i.readFloat(), i.readFloat(), i.readInt(), i.readInt(), i.readInt());
    }

    /** @param frappe vrai : le coup tombe (la zone éclate) ; faux : l'attaque est annulée (la zone s'efface) */
    public static byte[] finSignal(int id, boolean frappe) {
        return ecrire(SIGNAL_FIN, o -> { o.writeInt(id); o.writeBoolean(frappe); });
    }

    /** {numéro, 1 si le coup tombe} */
    public static int[] lireFinSignal(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), i.readBoolean() ? 1 : 0};
    }

    // ------------------------------------------------------------------ lecture

    /** Type du message (son premier octet), ou -1 s'il est vide. */
    public static int type(byte[] message) {
        return message == null || message.length == 0 ? -1 : message[0];
    }

    public static DataInputStream contenu(byte[] message) {
        return new DataInputStream(new ByteArrayInputStream(message, 1, message.length - 1));
    }

    /** @return {version du protocole, version du mod ou du plugin} */
    public static Object[] lireBonjour(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new Object[]{i.readInt(), i.readUTF()};
    }

    /** Le squelette d'un modèle : ses os sans leurs cubes ni ses textures (le mod n'en a pas besoin pour calculer les poses). */
    public static Map.Entry<Integer, ModeleBB> lireSquelette(byte[] message) throws IOException {
        DataInputStream tete = contenu(message);
        int cle = tete.readInt();
        DataInputStream i = new DataInputStream(new ByteArrayInputStream(lireCompresse(tete)));
        i.readByte();
        String id = i.readUTF();
        int n = i.readUnsignedShort();
        List<ModeleBB.Partie> parties = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            String nom = i.readUTF(), uuid = i.readUTF();
            int parent = i.readShort();
            double[] pivot = {i.readDouble(), i.readDouble(), i.readDouble()};
            double[] rotation = {i.readDouble(), i.readDouble(), i.readDouble()};
            double echelle = i.readDouble();
            parties.add(new ModeleBB.Partie(nom.isEmpty() ? null : nom, uuid.isEmpty() ? null : uuid, parent, pivot, rotation, List.of(), echelle));
        }
        return Map.entry(cle, new ModeleBB(id, parties, List.of(), Map.of(), 0, 0));
    }

    public static Map.Entry<Integer, Animation> lireAnimation(byte[] message) throws IOException {
        DataInputStream tete = contenu(message);
        int id = tete.readInt();
        DataInputStream i = new DataInputStream(new ByteArrayInputStream(lireCompresse(tete)));
        i.readByte();
        String nom = i.readUTF();
        double duree = i.readDouble();
        String boucle = i.readUTF();
        int n = i.readUnsignedShort();
        Map<String, Canaux> os = new LinkedHashMap<>();
        for (int k = 0; k < n; k++) {
            String uuid = i.readUTF();
            os.put(uuid, new Canaux(lireCles(i), lireCles(i), lireCles(i)));
        }
        return Map.entry(id, new Animation(nom, duree, boucle, os));
    }

    private static List<Cle> lireCles(DataInputStream i) throws IOException {
        int n = i.readUnsignedShort();
        List<Cle> cles = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            double temps = i.readDouble(), x = i.readDouble(), y = i.readDouble(), z = i.readDouble();
            String interpolation = i.readUTF();
            int masque = i.readUnsignedByte();
            Molang[] e = null;
            if (masque != 0) {
                e = new Molang[3];
                for (int a = 0; a < 3; a++) if ((masque & (1 << a)) != 0) e[a] = Molang.compiler(i.readUTF());
            }
            cles.add(new Cle(temps, x, y, z, interpolation, e));
        }
        return cles;
    }

    public static Pantin lirePantin(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int instance = i.readInt(), modele = i.readInt(), base = i.readInt();
        float taille = i.readFloat(), recul = i.readFloat();
        boolean joueur = i.readBoolean();
        int[] entites = new int[i.readUnsignedShort()];
        for (int k = 0; k < entites.length; k++) entites[k] = i.readInt();
        return new Pantin(instance, modele, base, taille, recul, joueur, entites);
    }

    /** @return {identifiant du modèle affiché, liste des liaisons} */
    public static Map.Entry<Integer, List<Liaison>> lireLiaisons(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int instance = i.readInt();
        int n = i.readUnsignedShort();
        List<Liaison> l = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            int entite = i.readInt(), os = i.readShort(), drapeaux = i.readUnsignedByte();
            l.add(new Liaison(entite, os, drapeaux, lireVecteur(i), lireRotation(i), lireVecteur(i), lireRotation(i)));
        }
        return Map.entry(instance, l);
    }

    public static List<Image> lireImages(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        int n = i.readUnsignedShort();
        List<Image> images = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            int instance = i.readInt();
            float yaw = i.readFloat(), teteYaw = i.readFloat(), tetePitch = i.readFloat(), leve = i.readFloat(), inclinaison = i.readFloat();
            float regard = i.readFloat(), siege = i.readFloat();
            int nc = i.readUnsignedByte();
            List<CoucheImage> couches = new ArrayList<>(nc);
            for (int c = 0; c < nc; c++) couches.add(new CoucheImage(i.readInt(), i.readFloat(), i.readFloat(), i.readFloat(), i.readBoolean()));
            images.add(new Image(instance, yaw, teteYaw, tetePitch, leve, inclinaison, regard, siege, couches));
        }
        return images;
    }

    public static int lireFin(byte[] message) throws IOException {
        return contenu(message).readInt();
    }

    /** @return {identifiant du modèle affiché, tics} */
    public static int[] lireGel(byte[] message) throws IOException {
        DataInputStream i = contenu(message);
        return new int[]{i.readInt(), i.readUnsignedShort()};
    }

    // ------------------------------------------------------------------ outils

    private interface Ecrivain { void ecrire(DataOutputStream o) throws IOException; }

    private static byte[] ecrire(byte type, Ecrivain e) {
        ByteArrayOutputStream b = new ByteArrayOutputStream(64);
        try (DataOutputStream o = new DataOutputStream(b)) {
            o.writeByte(type);
            e.ecrire(o);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);   // jamais : on écrit en mémoire
        }
        return b.toByteArray();
    }

    private static void ecrire(DataOutputStream o, Vector3f v) throws IOException {
        o.writeFloat(v.x);
        o.writeFloat(v.y);
        o.writeFloat(v.z);
    }

    private static void ecrire(DataOutputStream o, Quaternionf q) throws IOException {
        o.writeFloat(q.x);
        o.writeFloat(q.y);
        o.writeFloat(q.z);
        o.writeFloat(q.w);
    }

    private static Vector3f lireVecteur(DataInputStream i) throws IOException {
        return new Vector3f(i.readFloat(), i.readFloat(), i.readFloat());
    }

    private static Quaternionf lireRotation(DataInputStream i) throws IOException {
        return new Quaternionf(i.readFloat(), i.readFloat(), i.readFloat(), i.readFloat());
    }

    private static void ecrireCompresse(DataOutputStream o, byte[] clair) throws IOException {
        Deflater d = new Deflater(Deflater.BEST_SPEED);
        d.setInput(clair);
        d.finish();
        ByteArrayOutputStream b = new ByteArrayOutputStream(clair.length / 2 + 16);
        byte[] tampon = new byte[4096];
        while (!d.finished()) b.write(tampon, 0, d.deflate(tampon));
        d.end();
        o.writeInt(clair.length);
        o.writeInt(b.size());
        b.writeTo(o);
    }

    private static byte[] lireCompresse(DataInputStream i) throws IOException {
        int clair = i.readInt(), n = i.readInt();
        if (clair < 0 || clair > 16 * 1024 * 1024 || n < 0 || n > 16 * 1024 * 1024) throw new IOException("taille refusée : " + clair);
        byte[] donnees = new byte[n];
        i.readFully(donnees);
        Inflater inf = new Inflater();
        inf.setInput(donnees);
        byte[] res = new byte[clair];
        try {
            int lu = 0;
            while (lu < clair && !inf.finished()) {
                int k = inf.inflate(res, lu, clair - lu);
                if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                lu += k;
            }
            if (lu != clair) throw new IOException("message compressé incomplet");
        } catch (DataFormatException ex) {
            throw new IOException(ex);
        } finally {
            inf.end();
        }
        return res;
    }
}

package ma.ensi.messagerie.commun.video;

/**
 * Constantes du flux video (plan commun, section 4.6). Les deux cotes d'un appel et le relais les partagent.
 */
public final class ConfigurationVideo {

    /** Largeur des images envoyees, en pixels. */
    public static final int LARGEUR = 320;
    /** Hauteur des images envoyees, en pixels. */
    public static final int HAUTEUR = 240;
    /** Cadence d'emission visee. */
    public static final int IMAGES_PAR_SECONDE = 15;
    /** Qualite JPEG, entre 0 et 1. */
    public static final float QUALITE_JPEG = 0.6f;
    /** Qualite de secours quand une image est trop lourde pour {@link #FRAGMENTS_MAX} fragments. */
    public static final float QUALITE_JPEG_REDUITE = 0.35f;
    /** Taille maximale des donnees JPEG d'un fragment, en octets. */
    public static final int TAILLE_MAX_FRAGMENT = 1_200;
    /** Taille maximale d'un paquet TCP video complet (en-tete + donnees chiffrees), en octets. */
    public static final int TAILLE_MAX_PAQUET = 1_400;
    /** Nombre maximal de fragments par image (soit 57 Ko de JPEG au plus). */
    public static final int FRAGMENTS_MAX = 48;
    /** Nombre maximal d'images en cours de reassemblage chez le recepteur. */
    public static final int IMAGES_EN_COURS_MAX = 3;
    /** Intervalle des paquets de maintien quand la camera est coupee, en millisecondes. */
    public static final long INTERVALLE_MAINTIEN_MS = 1_000L;

    private ConfigurationVideo() {
    }
}

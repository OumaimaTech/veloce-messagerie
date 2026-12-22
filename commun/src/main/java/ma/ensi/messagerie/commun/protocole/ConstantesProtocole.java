package ma.ensi.messagerie.commun.protocole;

public final class ConstantesProtocole {

    public static final int VERSION_PROTOCOLE = 1;
    public static final int TAILLE_MAX_CONTENU = 4000;
    public static final int TAILLE_PAGE_HISTORIQUE = 50;
    public static final int TAILLE_MAX_FICHIER = 10 * 1024 * 1024;
    public static final int TAILLE_MAX_PHOTO_PROFIL = 300 * 1024;
    /** Un fichier met plus longtemps à passer qu'un message. */
    public static final long DELAI_FICHIER_MS = 60_000L;
    public static final int TAILLE_MAX_DONNEES = 65_536;
    public static final int DELAI_CONNEXION_MS = 5_000;
    public static final int DELAI_LECTURE_MS = 45_000;
    public static final long DELAI_REPONSE_MS = 10_000L;
    public static final long INTERVALLE_PING_MS = 15_000L;
    public static final int RECONNEXION_TENTATIVES_MAX = 10;
    public static final long RECONNEXION_DELAI_INITIAL_MS = 500L;
    public static final long RECONNEXION_DELAI_MAX_MS = 10_000L;
    public static final int PROFONDEUR_MAX_DESERIALISATION = 12;
    public static final long REFERENCES_MAX_DESERIALISATION = 10_000L;
    public static final int LONGUEUR_MAX_TABLEAU_DESERIALISATION = 100_000;
    public static final int TAILLE_MAX_DONNEES_AUDIO = ConfigurationAudio.OCTETS_PAR_BLOC * 2;
    public static final int TAILLE_MAX_PAQUET_AUDIO = 1_500;

    private ConstantesProtocole() {
    }
}

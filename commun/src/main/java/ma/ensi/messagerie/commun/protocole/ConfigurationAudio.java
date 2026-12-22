package ma.ensi.messagerie.commun.protocole;

public final class ConfigurationAudio {

    public static final float FREQUENCE_ECHANTILLONNAGE = 16_000f;
    public static final int RESOLUTION_BITS = 16;
    public static final int CANAUX = 1;
    public static final boolean SIGNE = true;
    public static final boolean BIG_ENDIAN = false;
    public static final int TAILLE_BLOC_MS = 20;
    public static final int OCTETS_PAR_ECHANTILLON = RESOLUTION_BITS / 8;
    public static final int ECHANTILLONS_PAR_BLOC = (int) (FREQUENCE_ECHANTILLONNAGE * TAILLE_BLOC_MS / 1000);
    public static final int OCTETS_PAR_BLOC = ECHANTILLONS_PAR_BLOC * CANAUX * OCTETS_PAR_ECHANTILLON;

    private ConfigurationAudio() {
    }
}

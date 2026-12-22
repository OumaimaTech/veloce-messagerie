package ma.ensi.messagerie.audio;

import javax.sound.sampled.AudioFormat;
import static ma.ensi.messagerie.commun.protocole.ConfigurationAudio.*;

/** Format commun à la capture du micro et à la lecture du son. */
public final class ConfigurationAudio {
    public static final AudioFormat FORMAT = new AudioFormat(
            FREQUENCE_ECHANTILLONNAGE, RESOLUTION_BITS, CANAUX, SIGNE, BIG_ENDIAN);

    public static final int DUREE_BLOC_MS = TAILLE_BLOC_MS;
    public static final int OCTETS_PAR_BLOC = ma.ensi.messagerie.commun.protocole.ConfigurationAudio.OCTETS_PAR_BLOC;

    // Trois blocs de 20 ms pour borner la latence demandée à Java Sound.
    static final int TAMPON_OCTETS = 3 * OCTETS_PAR_BLOC;

    private ConfigurationAudio() {
    }
}

package ma.ensi.messagerie.commun.protocole;

import java.util.Objects;

public record PaquetAudio(
        String appelId,
        String expediteur,
        String jeton,
        long sequence,
        long horodatage,
        byte[] donnees
) {

    public PaquetAudio {
        Objects.requireNonNull(appelId, "appelId");
        Objects.requireNonNull(expediteur, "expediteur");
        Objects.requireNonNull(jeton, "jeton");
        Objects.requireNonNull(donnees, "donnees");
        if (donnees.length == 0 || donnees.length > ConstantesProtocole.TAILLE_MAX_DONNEES_AUDIO) {
            throw new IllegalArgumentException("Taille de donnees audio invalide");
        }
        donnees = donnees.clone();
    }

    @Override
    public byte[] donnees() {
        return donnees.clone();
    }
}

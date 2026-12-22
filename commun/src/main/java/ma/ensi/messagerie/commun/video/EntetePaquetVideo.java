package ma.ensi.messagerie.commun.video;

import java.util.Objects;

/**
 * Partie en clair d'un paquet video : ce que le relais lit pour savoir a qui le transmettre, sans dechiffrer.
 */
public record EntetePaquetVideo(
        String appelId,
        String jeton,
        String expediteur,
        int numeroImage,
        int indexFragment,
        int nombreFragments
) {

    public EntetePaquetVideo {
        Objects.requireNonNull(appelId, "appelId");
        Objects.requireNonNull(jeton, "jeton");
        Objects.requireNonNull(expediteur, "expediteur");
    }

    /** Vrai pour un paquet de maintien (camera coupee). */
    public boolean estMaintien() {
        return nombreFragments == 0;
    }
}

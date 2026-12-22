package ma.ensi.messagerie.commun.video;

import java.util.Objects;

/**
 * Un fragment d'image JPEG, ou un paquet de maintien quand {@code nombreFragments == 0} (camera coupee).
 *
 * @param appelId         identifiant de l'appel
 * @param expediteur      nom d'utilisateur de l'emetteur
 * @param jeton           jeton du canal video donne par le serveur
 * @param numeroImage     numero de l'image, croissant pendant la session
 * @param indexFragment   position du fragment dans l'image (0 pour un maintien)
 * @param nombreFragments nombre de fragments de l'image, ou 0 pour un maintien
 * @param horodatage      heure de capture, en millisecondes
 * @param donnees         morceau du JPEG (vide pour un maintien)
 */
public record PaquetVideo(
        String appelId,
        String expediteur,
        String jeton,
        int numeroImage,
        int indexFragment,
        int nombreFragments,
        long horodatage,
        byte[] donnees
) {

    public PaquetVideo {
        Objects.requireNonNull(appelId, "appelId");
        Objects.requireNonNull(expediteur, "expediteur");
        Objects.requireNonNull(jeton, "jeton");
        Objects.requireNonNull(donnees, "donnees");
        if (numeroImage < 0) {
            throw new IllegalArgumentException("Numero d'image video invalide");
        }
        if (nombreFragments < 0 || nombreFragments > ConfigurationVideo.FRAGMENTS_MAX) {
            throw new IllegalArgumentException("Nombre de fragments video invalide");
        }
        if (nombreFragments == 0) {
            if (indexFragment != 0 || donnees.length != 0) {
                throw new IllegalArgumentException("Un paquet de maintien ne porte pas de donnees");
            }
        } else {
            if (indexFragment < 0 || indexFragment >= nombreFragments) {
                throw new IllegalArgumentException("Index de fragment video invalide");
            }
            if (donnees.length == 0 || donnees.length > ConfigurationVideo.TAILLE_MAX_FRAGMENT) {
                throw new IllegalArgumentException("Taille de fragment video invalide");
            }
        }
        donnees = donnees.clone();
    }

    /** Paquet de maintien : dit au relais ou se trouve l'emetteur quand sa camera est coupee. */
    public static PaquetVideo maintien(String appelId, String expediteur, String jeton, int numeroImage,
                                       long horodatage) {
        return new PaquetVideo(appelId, expediteur, jeton, numeroImage, 0, 0, horodatage, new byte[0]);
    }

    /** Vrai pour un paquet de maintien (aucune donnee d'image). */
    public boolean estMaintien() {
        return nombreFragments == 0;
    }

    @Override
    public byte[] donnees() {
        return donnees.clone();
    }
}

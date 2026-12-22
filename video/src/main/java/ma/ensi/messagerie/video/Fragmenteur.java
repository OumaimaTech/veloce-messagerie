package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.CodecPaquetVideo;
import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import ma.ensi.messagerie.commun.video.PaquetVideo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Decoupe un JPEG en fragments qui tiennent chacun dans un paquet TCP de 1 400 octets au plus.
 */
public final class Fragmenteur {

    private final String appelId;
    private final String expediteur;
    private final String jeton;
    private final int tailleFragment;

    /** Prepare le decoupage pour un emetteur : la taille des fragments depend de la longueur de l'en-tete. */
    public Fragmenteur(String appelId, String expediteur, String jeton) {
        this.appelId = Objects.requireNonNull(appelId, "appelId");
        this.expediteur = Objects.requireNonNull(expediteur, "expediteur");
        this.jeton = Objects.requireNonNull(jeton, "jeton");
        this.tailleFragment = CodecPaquetVideo.tailleMaxDonnees(appelId, jeton, expediteur);
    }

    /** Taille des donnees d'un fragment (1 200 octets en general). */
    public int tailleFragment() {
        return tailleFragment;
    }

    /** Taille maximale d'un JPEG qu'on peut envoyer ({@link ConfigurationVideo#FRAGMENTS_MAX} fragments). */
    public int tailleMaxImage() {
        return tailleFragment * ConfigurationVideo.FRAGMENTS_MAX;
    }

    /**
     * Decoupe une image.
     *
     * @throws IllegalArgumentException si l'image est vide ou depasse {@link #tailleMaxImage()}
     */
    public List<PaquetVideo> fragmenter(int numeroImage, long horodatage, byte[] jpeg) {
        Objects.requireNonNull(jpeg, "jpeg");
        if (jpeg.length == 0 || jpeg.length > tailleMaxImage()) {
            throw new IllegalArgumentException("Image de " + jpeg.length + " octets : trop grande pour "
                    + ConfigurationVideo.FRAGMENTS_MAX + " fragments");
        }
        int nombre = (jpeg.length + tailleFragment - 1) / tailleFragment;
        List<PaquetVideo> fragments = new ArrayList<>(nombre);
        for (int i = 0; i < nombre; i++) {
            int debut = i * tailleFragment;
            int fin = Math.min(debut + tailleFragment, jpeg.length);
            fragments.add(new PaquetVideo(appelId, expediteur, jeton, numeroImage, i, nombre, horodatage,
                    Arrays.copyOfRange(jpeg, debut, fin)));
        }
        return fragments;
    }
}

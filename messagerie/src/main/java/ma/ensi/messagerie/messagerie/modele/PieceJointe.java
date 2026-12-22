package ma.ensi.messagerie.messagerie.modele;

import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

public final class PieceJointe implements Serializable {

    private static final long serialVersionUID = 1L;

//taille max d'un fichier
    public static final int TAILLE_MAX = 10 * 1024 * 1024;

    private final String nomFichier;
    private final String typeMime;
    private final byte[] donnees;
    private final int taille;

    public PieceJointe(String nomFichier, String typeMime, byte[] donnees) {
        if (nomFichier == null || nomFichier.isBlank()) {
            throw new IllegalArgumentException("Nom de fichier vide");
        }
        Objects.requireNonNull(donnees, "donnees");
        if (donnees.length == 0) {
            throw new IllegalArgumentException("Fichier vide : " + nomFichier);
        }
        if (donnees.length > TAILLE_MAX) {
            throw new IllegalArgumentException("Fichier trop gros (" + donnees.length + " octets, max "
                    + TAILLE_MAX + ") : " + nomFichier);
        }
        this.nomFichier = nomFichier.strip();
        this.typeMime = (typeMime == null || typeMime.isBlank()) ? "application/octet-stream" : typeMime;
        this.donnees = donnees.clone();
        this.taille = donnees.length;
    }

    private PieceJointe(String nomFichier, String typeMime, int taille) {
        this.nomFichier = nomFichier;
        this.typeMime = typeMime;
        this.donnees = new byte[0];
        this.taille = taille;
    }

    /** Pour les listes de messages : le contenu n'est lu dans la base que si quelqu'un le demande. */
    public static PieceJointe sansContenu(String nomFichier, String typeMime, int taille) {
        return new PieceJointe(nomFichier, typeMime, taille);
    }

    public static PieceJointe depuisFichier(Path chemin) throws IOException {
        String type = Files.probeContentType(chemin);
        return new PieceJointe(chemin.getFileName().toString(), type, Files.readAllBytes(chemin));
    }

    public String getNomFichier() {
        return nomFichier;
    }

    public String getTypeMime() {
        return typeMime;
    }


    public byte[] getDonnees() {
        return donnees.clone();
    }

    public int getTaille() {
        return taille;
    }

    public boolean estImage() {
        return typeMime.startsWith("image/");
    }

    @Override
    public String toString() {
        return nomFichier + " (" + typeMime + ", " + taille + " octets)";
    }
}

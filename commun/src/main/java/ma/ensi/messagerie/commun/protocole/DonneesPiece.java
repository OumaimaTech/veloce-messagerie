package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;

/** Description d'une pièce jointe, sans son contenu. */
public record DonneesPiece(String nom, String type, int taille) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}

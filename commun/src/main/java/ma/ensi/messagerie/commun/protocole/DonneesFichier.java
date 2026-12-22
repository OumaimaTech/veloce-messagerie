package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/** Fichier complet. Dans la liste des messages, seul {@link DonneesPiece} est envoyé : le contenu est demandé à part. */
public record DonneesFichier(String nom, String type, byte[] contenu) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public DonneesFichier {
        Objects.requireNonNull(nom, "nom");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(contenu, "contenu");
    }
}

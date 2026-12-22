package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Ce que la version 2 ajoute à un message.
 *
 * @param piece          pièce jointe, ou null
 * @param reponseA       message cité, ou 0
 * @param auteurReponse  auteur du message cité
 * @param extraitReponse début du message cité
 * @param contact        nom d'utilisateur du contact partagé, ou vide
 * @param etoile         vrai si le lecteur l'a marqué comme important
 */
public record DetailsMessage(DonneesPiece piece, long reponseA, String auteurReponse, String extraitReponse,
                             String contact, boolean transfere, boolean epingle, boolean etoile, List<Reaction> reactions)
        implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final DetailsMessage VIDE = new DetailsMessage(null, 0L, "", "", "", false, false, false, List.of());

    public record Reaction(String auteur, String emoji) implements Serializable {
    }

    public DetailsMessage {
        reactions = new ArrayList<>(reactions);
    }
}

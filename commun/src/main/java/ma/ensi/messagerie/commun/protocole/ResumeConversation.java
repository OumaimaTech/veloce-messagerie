package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * Une ligne de la liste des discussions.
 *
 * @param contact interlocuteur, ou identifiant et nom du groupe
 * @param dernier dernier message visible, ou null si tout a été supprimé
 * @param nonLue  vrai si l'utilisateur l'a lui-même marquée comme non lue
 * @param groupe  membres et administrateur, ou null pour une discussion à deux
 */
public record ResumeConversation(UtilisateurConnecte contact, DonneesMessage dernier, int nonLus,
                                 boolean archivee, boolean nonLue, DonneesGroupe groupe) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public ResumeConversation {
        Objects.requireNonNull(contact, "contact");
    }
}

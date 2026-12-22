package ma.ensi.messagerie.client.facade;

import java.io.Serializable;

/**
 * @param nomUtilisateur identifiant unique construit par le serveur à l'inscription
 * @param nomComplet     nom affiché aux autres utilisateurs
 */
public record Contact(String nomUtilisateur, String nomComplet, boolean enLigne) implements Serializable {

    public Contact avecPresence(boolean enLigne) {
        return new Contact(nomUtilisateur, nomComplet, enLigne);
    }
}

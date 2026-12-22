package ma.ensi.messagerie.commun.protocole;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Actions de la version 2, une par record. L'interface est scellée : le compilateur vérifie que le serveur
 * traite toutes les commandes. « conversation » désigne un contact ou un groupe (identifiant « groupe:… »).
 */
public sealed interface Commande extends Serializable {

    String PREFIXE_GROUPE = "groupe:";

    enum ActionGroupe { RENOMMER, AJOUTER, RETIRER, QUITTER, SUPPRIMER }

    enum Reglage { ARCHIVEE, NON_LUE }

    /**
     * @param fichier   pièce jointe, ou null
     * @param reponseA  message auquel on répond, ou 0
     * @param contact   contact partagé, ou vide
     */
    record Envoyer(String conversation, String texte, DonneesFichier fichier, long reponseA, String contact)
            implements Commande {
    }

    record Transferer(long idMessage, List<String> conversations) implements Commande {
        public Transferer {
            conversations = new ArrayList<>(conversations);
        }
    }

    /** Un emoji vide retire la réaction. */
    record Reagir(long idMessage, String emoji) implements Commande {
    }

    record Epingler(long idMessage, boolean actif) implements Commande {
    }

    record Etoiler(long idMessage, boolean actif) implements Commande {
    }

    record MessagesEpingles(String conversation) implements Commande {
    }

    record MessagesEtoiles() implements Commande {
    }

    record Rechercher(String texte) implements Commande {
    }

    record Telecharger(long idMessage) implements Commande {
    }

    record CreerGroupe(String nom, List<String> membres) implements Commande {
        public CreerGroupe {
            membres = new ArrayList<>(membres);
        }
    }

    /** @param valeur nouveau nom du groupe ou membre concerné, selon l'action */
    record ModifierGroupe(String groupe, ActionGroupe action, String valeur) implements Commande {
    }

    record Regler(String conversation, Reglage reglage, boolean actif) implements Commande {
    }

    /** Vide la discussion pour le demandeur seulement. */
    record ViderConversation(String conversation) implements Commande {
    }

    record Repertoire() implements Commande {
    }

    /** @param cle numéro de téléphone ou nom d'utilisateur */
    record AjouterContact(String cle) implements Commande {
    }

    record RetirerContact(String nomUtilisateur) implements Commande {
    }

    /** Une image vide retire la photo. */
    record ChangerPhoto(byte[] image) implements Commande {
    }

    record Photo(String nomUtilisateur) implements Commande {
    }
}

package ma.ensi.messagerie.client.facade;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Set;

/** Ce que le service signale aux écrans, depuis ses propres threads. */
public interface EcouteurFacade {

    default void onConnexionReussie(Contact moi) {}

    default void onConnexionEchouee(String raison) {}

    default void onDeconnexion(String raison) {}

    /** Message pour l'utilisateur qui n'interrompt pas la session. */
    default void onInformation(String texte) {}

    default void onListeUtilisateurs(List<Contact> utilisateurs) {}

    default void onMessageRecu(MessageChat message) {}

    /** Le serveur a enregistré le message : son identifiant définitif remplace l'identifiant local. */
    default void onMessageConfirme(String idLocal, MessageChat message) {}

    /**
     * Anciens messages d'une conversation, du plus ancien au plus récent.
     *
     * @param encore vrai s'il reste peut-être des messages plus anciens sur le serveur
     */
    default void onHistorique(String contact, List<MessageChat> messages, boolean encore) {}

    /** Messages non lus trouvés à la connexion. */
    default void onNonLus(String contact, int nombre) {}

    default void onEcriture(String contact) {}

    default void onStatutMessage(String messageId, MessageChat.Statut statut) {}

    /** Message supprimé pour tout le monde, par moi ou par mon contact. */
    default void onMessageSupprime(String messageId) {}

    /** Réaction, épingle ou étoile : ce message remplace celui qui est affiché. */
    default void onMessageModifie(MessageChat message) {}

    /** Message que j'ai envoyé sans passer par la zone de saisie (transfert). */
    default void onMessageEnvoye(MessageChat message) {}

    /** Nouvelle discussion, ou réglages et membres modifiés. */
    default void onDiscussion(Discussion discussion) {}

    /** Groupe supprimé, ou dont je ne fais plus partie. */
    default void onDiscussionSupprimee(String conversation) {}

    /** Noms d'utilisateur enregistrés dans mon répertoire. */
    default void onRepertoire(Set<String> nomsUtilisateurs) {}

    /** @param image tableau vide si la photo a été retirée */
    default void onPhoto(String nomUtilisateur, byte[] image) {}

    default void onAppelEntrant(InfoAppel appel) {}

    default void onAppelAccepte(InfoAppel appel) {}

    default void onAppelRefuse(InfoAppel appel) {}

    default void onAppelTermine(String appelId) {}

    default void onImageVideoDistante(String appelId, BufferedImage image) {}

    default void onImageVideoLocale(BufferedImage image) {}
}

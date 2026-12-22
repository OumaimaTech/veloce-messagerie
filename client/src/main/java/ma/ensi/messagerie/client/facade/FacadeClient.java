package ma.ensi.messagerie.client.facade;

import ma.ensi.messagerie.commun.protocole.Commande.ActionGroupe;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Ce que les écrans demandent. Aucune méthode ne bloque : les réponses arrivent par {@link EcouteurFacade},
 * ou par un CompletableFuture quand un seul écran attend le résultat. En cas d'échec, l'utilisateur est prévenu
 * par {@link EcouteurFacade#onInformation}. « conversation » désigne un contact ou un groupe.
 * Implémenté par FacadeReseau (vrai serveur) et MockFacade (démo).
 */
public interface FacadeClient extends AutoCloseable {
    @Override default void close() { deconnecter(); }

    void setListener(EcouteurFacade listener);

    void seConnecter(String hote, int port, String telephone, String motDePasse);

    /** Crée le compte et ouvre la session. */
    void inscrire(String hote, int port, String prenom, String nom, String telephone, String motDePasse);

    void deconnecter();

    default MessageChat envoyerMessage(String conversation, String texte) {
        return envoyer(conversation, texte, null, null, null);
    }

    /**
     * @param fichier  pièce jointe, ou null
     * @param reponseA message auquel on répond, ou null
     * @param contact  contact partagé, ou null
     * @return le message à afficher tout de suite, avec un identifiant provisoire
     */
    MessageChat envoyer(String conversation, String texte, DonneesFichier fichier, MessageChat reponseA,
                        Contact contact);

    void transferer(String messageId, List<String> conversations);

    /** Un emoji vide retire ma réaction. */
    void reagir(String messageId, String emoji);

    /** Pour tous les membres de la discussion. */
    void epingler(String messageId, boolean actif);

    /** Message important, pour moi seulement. */
    void etoiler(String messageId, boolean actif);

    CompletableFuture<List<MessageChat>> messagesEpingles(String conversation);

    CompletableFuture<List<MessageChat>> messagesImportants();

    CompletableFuture<List<MessageChat>> rechercher(String texte);

    CompletableFuture<byte[]> telecharger(String messageId);

    void creerGroupe(String nom, List<String> membres);

    /** @param valeur nouveau nom ou membre concerné, selon l'action */
    void modifierGroupe(String groupe, ActionGroupe action, String valeur);

    void archiver(String conversation, boolean archivee);

    void marquerNonLue(String conversation);

    /** Supprime tous les messages de la discussion, pour moi seulement. */
    void viderConversation(String conversation);

    /** @param cle numéro de téléphone ou nom d'utilisateur */
    void ajouterContact(String cle);

    void retirerContact(String nomUtilisateur);

    /** @param image PNG ou JPEG, tableau vide pour retirer la photo */
    void changerPhoto(byte[] image);

    void marquerLu(String messageId);

    /** Tous les messages reçus de ce contact, même ceux qui ne sont pas affichés. */
    void marquerConversationLue(String contact);

    /** Supprime un message pour moi seulement, y compris dans l'historique. */
    void supprimerPourMoi(String messageId);

    /** Supprime un de mes messages des deux côtés ; réponse par {@link EcouteurFacade#onMessageSupprime}. */
    void supprimerPourTous(String messageId);

    /** Demande les derniers messages ; réponse par {@link EcouteurFacade#onHistorique}. */
    void chargerHistorique(String contact);

    /** Demande la page qui précède ce message ; même réponse. */
    void chargerPlusAncien(String contact, String avantMessageId);

    void signalerEcriture(String destinataire);

    InfoAppel lancerAppel(String destinataire, boolean video);

    void accepterAppel(String appelId);

    void refuserAppel(String appelId);

    void raccrocher(String appelId);

    default boolean microCoupe() { return false; }
    void couperMicro(boolean coupe);

    void couperCamera(boolean coupee);
    boolean cameraCoupee();

    /** Faux tant que le module vidéo n'est pas branché : l'appel se fait alors en audio. */
    boolean videoDisponible();
}

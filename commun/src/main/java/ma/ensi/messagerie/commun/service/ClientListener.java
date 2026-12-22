package ma.ensi.messagerie.commun.service;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.ResumeConversation;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;

import java.util.List;

public interface ClientListener {

    default void onConnexion(String nomUtilisateur) {
    }

    default void onDeconnexion(CodeErreur raison, String message) {
    }

    default void onReconnexion(boolean reussie) {
    }

    default void onMessageRecu(DonneesMessage message) {
    }

    default void onMessageLivre(long idMessage) {
    }

    default void onMessageLu(long idMessage) {
    }

    /** L'autre participant a supprimé un message qu'il avait envoyé. */
    default void onMessageSupprime(long idMessage) {
    }

    /** Réaction ou épinglage par un autre membre. */
    default void onMessageModifie(DonneesMessage message) {
    }

    /** Groupe créé, renommé, ou dont les membres ont changé. */
    default void onConversationModifiee(ResumeConversation conversation) {
    }

    default void onConversationSupprimee(String conversation) {
    }

    default void onListeConnectes(List<UtilisateurConnecte> connectes) {
    }

    default void onSignalAppel(DonneesSignalAppel signal) {
    }

    default void onCodeSmsEnvoye(String numeroTelephone) {
    }

    default void onTelephoneVerifie(String numeroTelephone) {
    }

    default void onErreur(CodeErreur code, String message) {
    }
}

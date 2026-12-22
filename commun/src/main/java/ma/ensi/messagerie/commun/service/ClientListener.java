package ma.ensi.messagerie.commun.service;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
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

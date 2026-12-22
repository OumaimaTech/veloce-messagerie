package ma.ensi.messagerie.messagerie.service;

import ma.ensi.messagerie.messagerie.modele.Message;

import java.util.List;

/**
 * Resultat d'un envoi : le message enregistre (avec son id) et les pseudos a qui le serveur
 * doit maintenant le transmettre (tous les membres sauf l'expediteur).
 */
public record Envoi(Message message, List<String> destinataires) {

    public Envoi {
        destinataires = List.copyOf(destinataires);
    }
}

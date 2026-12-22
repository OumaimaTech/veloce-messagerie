package ma.ensi.messagerie.client.facade;

import java.io.Serializable;
import java.time.Instant;

public record MessageChat(String id, String expediteur, String destinataire,
                          String texte, Instant date, Statut statut) implements Serializable {

    public enum Statut { ENVOYE, LIVRE, LU, ECHEC }

    public MessageChat avecStatut(Statut nouveau) {
        return new MessageChat(id, expediteur, destinataire, texte, date, nouveau);
    }
}

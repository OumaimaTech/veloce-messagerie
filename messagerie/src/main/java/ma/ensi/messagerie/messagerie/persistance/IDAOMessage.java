package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.StatutMessage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IDAOMessage {
    void ajouter(Message message, Collection<String> destinataires);
    Optional<Message> getById(long id);
    List<Message> historique(String conversationId, int limite, long avantId);
    int compter(String conversationId);

    List<Message> enAttente(String destinataire);
    List<Long> nonLus(String conversationId, String destinataire);
    List<String> destinataires(long messageId);
    Optional<StatutMessage> statutPour(long messageId, String destinataire);
    boolean avancerReception(long messageId, String destinataire, StatutMessage nouveau);
    void oublierReceptions(String conversationId, String destinataire);
}

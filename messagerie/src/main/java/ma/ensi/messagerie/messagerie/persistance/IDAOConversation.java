package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Conversation;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface IDAOConversation {
    void ajouter(Conversation conv);
    void renommer(String conversationId, String nom);
    void supprimer(String conversationId);
    Optional<Conversation> getById(String id);
    List<Conversation> conversationsDe(String pseudo);

    Set<String> membres(String conversationId);
    boolean ajouterMembre(String conversationId, String pseudo);
    boolean retirerMembre(String conversationId, String pseudo);
}

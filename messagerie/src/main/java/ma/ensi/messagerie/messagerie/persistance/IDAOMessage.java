package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.StatutMessage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IDAOMessage {
    void ajouter(Message message, Collection<String> destinataires);
    Optional<Message> getById(long id);
    /** Comme {@link #getById}, sans le contenu de la piece jointe. */
    Optional<Message> apercu(long id);
    /** Sans les messages que ce lecteur a supprimes pour lui. */
    List<Message> historique(String conversationId, String lecteur, int limite, long avantId);
    /** Efface le contenu et la piece jointe. Faux si le message l'etait deja. */
    boolean supprimer(long messageId);
    void masquer(long messageId, String pseudo);
    int compter(String conversationId);

    List<Message> enAttente(String destinataire);
    List<Long> nonLus(String conversationId, String destinataire);
    List<String> destinataires(long messageId);
    Optional<StatutMessage> statutPour(long messageId, String destinataire);
    boolean avancerReception(long messageId, String destinataire, StatutMessage nouveau);
    void oublierReceptions(String conversationId, String destinataire);
}

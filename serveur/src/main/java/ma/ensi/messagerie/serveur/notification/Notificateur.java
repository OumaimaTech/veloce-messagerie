package ma.ensi.messagerie.serveur.notification;

/** Prévient un service extérieur de ce qui se passe sur le serveur. Ne doit jamais bloquer l'appelant. */
public interface Notificateur extends AutoCloseable {

    enum Evenement { NOUVEAU_MESSAGE, APPEL_ENTRANT }

    Notificateur AUCUN = (evenement, expediteur, destinataire, enLigne) -> { };

    /**
     * Le texte des messages n'est volontairement pas transmis : il ne doit pas sortir du serveur.
     *
     * @param enLigne vrai si le destinataire était connecté
     */
    void notifier(Evenement evenement, String expediteur, String destinataire, boolean enLigne);

    @Override
    default void close() {
    }
}

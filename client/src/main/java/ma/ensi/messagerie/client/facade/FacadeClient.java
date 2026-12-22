package ma.ensi.messagerie.client.facade;

/**
 * Ce que les écrans demandent. Aucune méthode ne bloque : les réponses arrivent par {@link EcouteurFacade}.
 * Implémenté par FacadeReseau (vrai serveur) et MockFacade (démo).
 */
public interface FacadeClient extends AutoCloseable {
    @Override default void close() { deconnecter(); }

    void setListener(EcouteurFacade listener);

    void seConnecter(String hote, int port, String telephone, String motDePasse);

    /** Crée le compte et ouvre la session. */
    void inscrire(String hote, int port, String prenom, String nom, String telephone, String motDePasse);

    void deconnecter();

    MessageChat envoyerMessage(String destinataire, String texte);

    void marquerLu(String messageId);

    /** Demande les anciens messages ; réponse par {@link EcouteurFacade#onHistorique}. */
    void chargerHistorique(String contact);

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

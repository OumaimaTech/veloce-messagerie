package ma.ensi.messagerie.messagerie.service;

/**
 * Operation refusee par une regle metier (destinataire inconnu, pas membre du groupe,
 * pas administrateur...). Le message est en francais et peut etre affiche tel quel au client.
 */
public class ErreurMessagerie extends RuntimeException {

    public ErreurMessagerie(String message) {
        super(message);
    }
}

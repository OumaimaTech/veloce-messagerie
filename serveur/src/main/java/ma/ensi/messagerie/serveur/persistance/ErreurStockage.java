package ma.ensi.messagerie.serveur.persistance;

public class ErreurStockage extends RuntimeException {

    public ErreurStockage(String message, Throwable cause) {
        super(message, cause);
    }
}

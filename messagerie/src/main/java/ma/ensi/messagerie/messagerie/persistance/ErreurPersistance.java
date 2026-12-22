package ma.ensi.messagerie.messagerie.persistance;

/** Erreur technique d'acces a la base (fichier illisible, contrainte SQL violee...). */
public class ErreurPersistance extends RuntimeException {

    public ErreurPersistance(String message, Throwable cause) {
        super(message, cause);
    }
}

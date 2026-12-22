package ma.ensi.messagerie.commun.service;

import ma.ensi.messagerie.commun.protocole.CodeErreur;

public class ServiceClientException extends Exception {

    private final CodeErreur code;

    public ServiceClientException(CodeErreur code, String message) {
        super(message);
        this.code = code == null ? CodeErreur.ERREUR_INTERNE : code;
    }

    public ServiceClientException(CodeErreur code, String message, Throwable cause) {
        super(message, cause);
        this.code = code == null ? CodeErreur.ERREUR_INTERNE : code;
    }

    public CodeErreur getCode() {
        return code;
    }
}

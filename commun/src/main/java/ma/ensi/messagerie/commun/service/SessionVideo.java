package ma.ensi.messagerie.commun.service;

public interface SessionVideo extends AutoCloseable {

    String getAppelId();

    String getDestinataire();

    String getUtilisateur();

    boolean estActif();

    @Override
    void close();
}

package ma.ensi.messagerie.commun.service;

public interface SessionAudio extends AutoCloseable {

    String getAppelId();

    String getDestinataire();

    String getUtilisateur();

    void couperMicrophone(boolean coupe);

    boolean estMicrophoneCoupe();

    boolean estActif();

    long getPaquetsEnvoyes();

    long getPaquetsRecus();

    @Override
    void close();
}

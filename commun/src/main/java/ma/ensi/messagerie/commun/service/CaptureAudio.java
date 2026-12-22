package ma.ensi.messagerie.commun.service;

import java.io.IOException;

public interface CaptureAudio extends AutoCloseable {

    int lire(byte[] tampon, int offset, int longueur) throws IOException;

    /** Le thread d’émission avertit les sources qui peuvent libérer le micro. */
    default void couperMicro(boolean coupe) {}

    @Override
    void close();
}

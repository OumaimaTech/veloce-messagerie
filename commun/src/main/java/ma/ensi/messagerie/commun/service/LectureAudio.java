package ma.ensi.messagerie.commun.service;

import java.io.IOException;

public interface LectureAudio extends AutoCloseable {

    void ecrire(byte[] donnees, int offset, int longueur) throws IOException;

    @Override
    void close();
}

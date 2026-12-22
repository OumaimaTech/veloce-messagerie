package ma.ensi.messagerie.client.reseau;

import java.io.IOException;

public interface SourceAudio extends AutoCloseable {

    int lire(byte[] tampon, int offset, int longueur) throws IOException;

    @Override
    void close();
}

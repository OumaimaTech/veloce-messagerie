package ma.ensi.messagerie.client.reseau;

import java.io.IOException;

public interface SortieAudio extends AutoCloseable {

    void ecrire(byte[] donnees, int offset, int longueur) throws IOException;

    @Override
    void close();
}

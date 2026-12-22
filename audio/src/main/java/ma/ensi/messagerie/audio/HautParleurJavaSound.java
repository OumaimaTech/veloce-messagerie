package ma.ensi.messagerie.audio;

import ma.ensi.messagerie.commun.media.SortieAudio;
import java.util.Arrays;
import java.util.Objects;

public final class HautParleurJavaSound implements SortieAudio {
    private final GestionnaireAudio audio;

    public HautParleurJavaSound(GestionnaireAudio audio) { this.audio = audio; }

    @Override
    public void ecrire(byte[] donnees, int offset, int longueur) {
        Objects.checkFromIndexSize(offset, longueur, donnees.length);
        audio.jouerSon(offset == 0 ? donnees : Arrays.copyOfRange(donnees, offset, offset + longueur), longueur);
    }

    @Override public void close() { audio.close(); }
}

package ma.ensi.messagerie.audio;

import ma.ensi.messagerie.commun.media.SourceAudio;
import javax.sound.sampled.LineUnavailableException;
import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;

public final class MicrophoneJavaSound implements SourceAudio {
    private final GestionnaireAudio audio;
    private final Consumer<String> avertir;
    private boolean ferme;

    public MicrophoneJavaSound(GestionnaireAudio audio, Consumer<String> avertir) {
        this.audio = audio;
        this.avertir = avertir;
    }

    @Override
    public synchronized void couperMicro(boolean coupe) {
        if (ferme) return;
        if (coupe) {
            audio.desactiverMicro();
            return;
        }
        try {
            audio.activerMicro();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            avertir.accept("Micro indisponible, ton contact ne t’entendra pas.");
        }
    }

    @Override
    public int lire(byte[] tampon, int offset, int longueur) throws IOException {
        Objects.checkFromIndexSize(offset, longueur, tampon.length);
        if (longueur == 0) return 0;
        if (!audio.microActif()) {
            // Sans micro, le premier paquet silencieux permet au relais d'identifier ce client.
            try {
                Thread.sleep(ConfigurationAudio.DUREE_BLOC_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
            Arrays.fill(tampon, offset, offset + longueur, (byte) 0);
            return longueur;
        }
        if (offset == 0 && longueur == tampon.length) return audio.lireMicro(tampon);
        byte[] bloc = new byte[longueur];
        int n = audio.lireMicro(bloc);
        System.arraycopy(bloc, 0, tampon, offset, n);
        return n;
    }

    @Override public synchronized void close() {
        if (!ferme) audio.desactiverMicro();
        ferme = true;
    }
}

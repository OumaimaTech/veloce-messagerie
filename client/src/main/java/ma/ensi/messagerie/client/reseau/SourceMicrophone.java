package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.media.SourceAudio;
import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import java.io.IOException;

public final class SourceMicrophone implements SourceAudio {

    private final TargetDataLine ligne;

    public SourceMicrophone() throws IOException {
        AudioFormat format = new AudioFormat(ConfigurationAudio.FREQUENCE_ECHANTILLONNAGE,
                ConfigurationAudio.RESOLUTION_BITS, ConfigurationAudio.CANAUX, ConfigurationAudio.SIGNE,
                ConfigurationAudio.BIG_ENDIAN);
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            throw new IOException("Microphone indisponible pour le format audio configure");
        }
        try {
            ligne = (TargetDataLine) AudioSystem.getLine(info);
            ligne.open(format, ConfigurationAudio.OCTETS_PAR_BLOC * 8);
            ligne.start();
        } catch (LineUnavailableException | IllegalArgumentException e) {
            throw new IOException("Microphone indisponible : " + e.getMessage(), e);
        }
    }

    @Override
    public int lire(byte[] tampon, int offset, int longueur) throws IOException {
        if (!ligne.isOpen()) {
            throw new IOException("Microphone ferme");
        }
        return ligne.read(tampon, offset, longueur);
    }

    @Override
    public void close() {
        try {
            ligne.stop();
            ligne.flush();
            ligne.close();
        } catch (RuntimeException ignored) {
        }
    }
}

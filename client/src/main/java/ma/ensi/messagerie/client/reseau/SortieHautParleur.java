package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.media.SortieAudio;
import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.IOException;

public final class SortieHautParleur implements SortieAudio {

    private final SourceDataLine ligne;

    public SortieHautParleur() throws IOException {
        AudioFormat format = new AudioFormat(ConfigurationAudio.FREQUENCE_ECHANTILLONNAGE,
                ConfigurationAudio.RESOLUTION_BITS, ConfigurationAudio.CANAUX, ConfigurationAudio.SIGNE,
                ConfigurationAudio.BIG_ENDIAN);
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
        if (!AudioSystem.isLineSupported(info)) {
            throw new IOException("Sortie audio indisponible pour le format audio configure");
        }
        try {
            ligne = (SourceDataLine) AudioSystem.getLine(info);
            ligne.open(format, ConfigurationAudio.OCTETS_PAR_BLOC * 8);
            ligne.start();
        } catch (LineUnavailableException | IllegalArgumentException e) {
            throw new IOException("Sortie audio indisponible : " + e.getMessage(), e);
        }
    }

    @Override
    public void ecrire(byte[] donnees, int offset, int longueur) throws IOException {
        if (!ligne.isOpen()) {
            throw new IOException("Sortie audio fermee");
        }
        ligne.write(donnees, offset, longueur);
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

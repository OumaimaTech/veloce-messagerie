package ma.ensi.messagerie.audio;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

public class CaptureAudio {
    private volatile TargetDataLine microphone;

    public synchronized void demarrer() throws LineUnavailableException {
        if (microphone != null) return;
        TargetDataLine ligne = AudioSystem.getTargetDataLine(ConfigurationAudio.FORMAT);
        try {
            ligne.open(ConfigurationAudio.FORMAT, ConfigurationAudio.TAMPON_OCTETS);
            ligne.start();
            microphone = ligne;
        } catch (LineUnavailableException | RuntimeException e) {
            ligne.close();
            throw e;
        }
    }

    public int lire(byte[] tampon) {
        // Ne pas garder le verrou pendant la lecture bloquante.
        TargetDataLine ligne = microphone;
        return ligne == null ? 0 : ligne.read(tampon, 0, tampon.length);
    }

    public synchronized void arreter() {
        TargetDataLine ligne = microphone;
        microphone = null;
        if (ligne != null) ligne.close();
    }

    public boolean estActif() {
        return microphone != null;
    }
}

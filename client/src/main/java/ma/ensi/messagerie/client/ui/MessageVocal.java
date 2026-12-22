package ma.ensi.messagerie.client.ui;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineEvent;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Enregistre et relit les messages vocaux, au format WAV : 16 kHz, mono, 16 bits, comme les appels. */
public final class MessageVocal {

    public static final String TYPE = "audio/wav";
    public static final int DUREE_MAX_S = 180;

    private static final AudioFormat FORMAT = new AudioFormat(16_000f, 16, 1, true, false);
    private static final int OCTETS_PAR_SECONDE = 32_000;
    private static final int ENTETE_WAV = 44;

    private static Clip lecture;

    private final ByteArrayOutputStream son = new ByteArrayOutputStream();
    private TargetDataLine micro;
    private Thread capture;

    /** Le micro est lu dans un thread à part : la lecture bloque jusqu'à l'arrivée du son. */
    public void demarrer() throws LineUnavailableException {
        micro = AudioSystem.getTargetDataLine(FORMAT);
        micro.open(FORMAT);
        micro.start();
        capture = new Thread(() -> {
            byte[] bloc = new byte[OCTETS_PAR_SECONDE / 10];
            int n;
            while ((n = micro.read(bloc, 0, bloc.length)) > 0) {
                if (son.size() < DUREE_MAX_S * OCTETS_PAR_SECONDE) son.write(bloc, 0, n);
            }
        }, "message-vocal");
        capture.setDaemon(true);
        capture.start();
    }

    /** @return le fichier WAV, ou un tableau vide si rien n'a été enregistré */
    public byte[] arreter() {
        micro.stop();
        micro.close();
        try {
            capture.join(1_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return son.size() == 0 ? new byte[0] : versWav(son.toByteArray());
    }

    static byte[] versWav(byte[] echantillons) {
        ByteArrayOutputStream wav = new ByteArrayOutputStream();
        try {
            AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(echantillons), FORMAT,
                    echantillons.length / FORMAT.getFrameSize()), AudioFileFormat.Type.WAVE, wav);
        } catch (IOException e) {
            throw new IllegalStateException("Écriture en mémoire impossible", e);
        }
        return wav.toByteArray();
    }

    /** Durée « 0:07 » d'un message vocal d'après la taille de son fichier. */
    public static String duree(int octets) {
        return enMinutes(Math.max(1, Math.round((octets - ENTETE_WAV) / (float) OCTETS_PAR_SECONDE)));
    }

    public static String enMinutes(int secondes) {
        return secondes / 60 + ":" + String.format("%02d", secondes % 60);
    }

    /**
     * Joue un message vocal ; celui qui était en cours s'arrête.
     *
     * @param fin appelé à la fin, depuis un thread du son
     */
    public static synchronized void jouer(byte[] wav, Runnable fin)
            throws LineUnavailableException, UnsupportedAudioFileException, IOException {
        stopper();
        Clip clip = AudioSystem.getClip();
        clip.addLineListener(e -> {
            if (e.getType() == LineEvent.Type.STOP) {
                clip.close();
                fin.run();
            }
        });
        clip.open(AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav)));
        lecture = clip;
        clip.start();
    }

    public static synchronized void stopper() {
        if (lecture != null && lecture.isOpen()) lecture.stop();
        lecture = null;
    }
}

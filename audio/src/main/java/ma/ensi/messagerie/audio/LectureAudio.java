package ma.ensi.messagerie.audio;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

public class LectureAudio implements AutoCloseable {

    private volatile SourceDataLine sortie;

    // Démarrer la sortie audio
    public synchronized void demarrer() throws LineUnavailableException {

        if (sortie != null) {
            return;
        }

        sortie = AudioSystem.getSourceDataLine(
                ConfigurationAudio.FORMAT
        );

        try {

            sortie.open(ConfigurationAudio.FORMAT, ConfigurationAudio.TAMPON_OCTETS);
            sortie.start();

        } catch (LineUnavailableException | RuntimeException e) {

            close();
            throw e;
        }
    }

    // Envoyer les données aux haut-parleurs
    public int ecrire(byte[] tampon, int n) {

        SourceDataLine ligne = sortie;
        if (ligne == null) {
            throw new IllegalStateException(
                    "Lecture non démarrée"
            );
        }

        return ligne.write(tampon, 0, n);
    }

    // Attendre la fin de la lecture
    public void attendreFin() {

        SourceDataLine ligne = sortie;
        if (ligne != null) {
            ligne.drain();
        }
    }

    // Libérer les ressources audio
    @Override
    public synchronized void close() {

        if (sortie != null) {
            sortie.close();
            sortie = null;
        }
    }
}
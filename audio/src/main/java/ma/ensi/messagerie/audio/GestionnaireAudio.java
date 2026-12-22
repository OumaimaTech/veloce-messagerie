package ma.ensi.messagerie.audio;

import javax.sound.sampled.LineUnavailableException;
import java.util.Arrays;
import java.util.function.Consumer;

public class GestionnaireAudio implements AutoCloseable {
    private final CaptureAudio capture;
    private final LectureAudio lecture;
    private volatile boolean enCours;
    private volatile boolean sortieActive;
    private long generation;

    public GestionnaireAudio() {
        this(new CaptureAudio(), new LectureAudio());
    }

    protected GestionnaireAudio(CaptureAudio capture, LectureAudio lecture) {
        this.capture = capture;
        this.lecture = lecture;
    }

    public synchronized void demarrer() throws LineUnavailableException {
        if (enCours) return;
        try {
            lecture.demarrer();
            sortieActive = true;
            capture.demarrer();
            enCours = true;
            notifyAll();
        } catch (LineUnavailableException | RuntimeException e) {
            close();
            throw e;
        }
    }

    /** En appel, un périphérique indisponible ne doit pas bloquer l'autre sens. */
    public void demarrerEnAppel(Consumer<String> avertir) {
        demarrerEnAppel(avertir, false);
    }

    public synchronized void demarrerEnAppel(Consumer<String> avertir, boolean microCoupe) {
        if (enCours) return;
        try {
            lecture.demarrer();
            sortieActive = true;
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            avertir.accept("Haut-parleurs indisponibles, tu n’entendras pas ton contact.");
        }
        if (!microCoupe) {
            try {
                capture.demarrer();
            } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
                avertir.accept("Micro indisponible, ton contact ne t’entendra pas.");
            }
        }
        enCours = true;
        notifyAll();
    }

    public boolean microActif() {
        return capture.estActif();
    }

    public synchronized void desactiverMicro() {
        generation++;
        capture.arreter();
    }

    public synchronized void activerMicro() throws LineUnavailableException {
        verifierDemarrage();
        capture.demarrer();
        notifyAll();
    }

    // Le thread d'émission dort tant que le micro est coupé.
    synchronized boolean attendreMicro() throws InterruptedException {
        while (enCours && !microActif()) wait();
        return enCours;
    }

    public int lireMicro(byte[] tampon) {
        long debut;
        synchronized (this) {
            verifierDemarrage();
            debut = generation;
            if (!microActif()) {
                Arrays.fill(tampon, (byte) 0);
                return 0;
            }
        }
        int n = capture.lire(tampon);
        synchronized (this) {
            // Une coupure pendant la lecture invalide tout le bloc, même après réactivation.
            if (generation != debut) {
                Arrays.fill(tampon, (byte) 0);
                return 0;
            }
            return n;
        }
    }

    public int jouerSon(byte[] donnees, int n) {
        verifierDemarrage();
        return sortieActive ? lecture.ecrire(donnees, n) : 0;
    }

    private void verifierDemarrage() {
        if (!enCours) throw new IllegalStateException("Audio non démarré");
    }

    @Override
    public synchronized void close() {
        enCours = false;
        sortieActive = false;
        notifyAll();
        try {
            desactiverMicro();
        } finally {
            lecture.close();
        }
    }
}

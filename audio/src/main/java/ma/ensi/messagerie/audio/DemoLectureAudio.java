package ma.ensi.messagerie.audio;

import javax.sound.sampled.LineUnavailableException;

public class DemoLectureAudio {

    public static void main(String[] args)
            throws LineUnavailableException {

        CaptureAudio capture = new CaptureAudio();

        // Stocker deux secondes de son en mémoire
        byte[] voix = new byte[
                100 * ConfigurationAudio.OCTETS_PAR_BLOC
                ];

        int n;

        try {

            capture.demarrer();

            System.out.println("Parle pendant deux secondes...");

            n = capture.lire(voix);

        } finally {

            capture.arreter();
        }

        if (n <= 0) {
            System.out.println("Aucun son capturé.");
            return;
        }

        System.out.println("Lecture de ta voix...");

        try (LectureAudio lecture = new LectureAudio()) {

            lecture.demarrer();

            lecture.ecrire(voix, n);

            lecture.attendreFin();
        }

        System.out.println("Fin du test.");
    }
}
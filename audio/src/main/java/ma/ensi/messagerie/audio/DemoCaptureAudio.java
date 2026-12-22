package ma.ensi.messagerie.audio;

import javax.sound.sampled.LineUnavailableException;

public class DemoCaptureAudio {

    public static void main(String[] args) {

        // Création de l'objet de capture
        CaptureAudio capture = new CaptureAudio();

        // Tableau de 640 octets
        byte[] tampon = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];

        try {

            // Démarrage du microphone
            capture.demarrer();

            System.out.println("Micro actif pendant 10 secondes.");

            int pic = 0;

            // Capture pendant environ 10 secondes
            for (int bloc = 1; bloc <= 500; bloc++) {

                int n = capture.lire(tampon);

                if (n <= 0) {
                    System.err.println("Aucune donnée reçue.");
                    break;
                }

                // Calcul du niveau sonore maximal
                for (int i = 0; i + 1 < n; i += 2) {

                    int valeur = (tampon[i] & 255)
                            | (tampon[i + 1] << 8);

                    pic = Math.max(pic, Math.abs(valeur));
                }

                // Affichage toutes les 200 millisecondes
                if (bloc % 10 == 0) {

                    System.out.printf(
                            "Pic %5d | %s%n",
                            pic,
                            "#".repeat(pic / 512)
                    );

                    pic = 0;
                }
            }

        } catch (LineUnavailableException | IllegalArgumentException
                 | SecurityException e) {

            System.err.println("Micro indisponible : " + e);

        } finally {

            // Libération du microphone
            capture.arreter();

            System.out.println("Fin du test.");
        }
    }
}
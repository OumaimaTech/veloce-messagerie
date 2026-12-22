package ma.ensi.messagerie.audio;

import java.util.Arrays;
import javax.sound.sampled.LineUnavailableException;

public class DemoGestionnaireAudio {

    public static void main(String[] args)
            throws LineUnavailableException, InterruptedException {

        try (GestionnaireAudio audio = new GestionnaireAudio()) {

            // Phase 1 : démarrage du microphone
            audio.demarrer();

            System.out.println(
                    "1. Micro actif : parle pendant 3 secondes."
            );

            mesurer(audio);

            // Phase 2 : désactivation du microphone
            audio.desactiverMicro();

            System.out.println(
                    "2. Micro coupé : continue de parler."
            );

            verifierCoupure(audio);

            // Phase 3 : réactivation du microphone
            audio.activerMicro();

            System.out.println(
                    "3. Micro réactivé : parle à nouveau."
            );

            mesurer(audio);
        }

        System.out.println("Fin du test.");
    }

    // Mesurer le niveau sonore pendant 3 secondes
    private static void mesurer(GestionnaireAudio audio) {

        byte[] tampon = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];

        int blocs = 1000 / ConfigurationAudio.DUREE_BLOC_MS;

        for (int seconde = 1; seconde <= 3; seconde++) {

            int pic = 0;

            for (int b = 0; b < blocs; b++) {

                int n = audio.lireMicro(tampon);

                if (!audio.microActif() || n <= 0) {

                    throw new IllegalStateException(
                            "Capture interrompue"
                    );
                }

                for (int i = 0; i + 1 < n; i += 2) {

                    int valeur = (tampon[i] & 255)
                            | (tampon[i + 1] << 8);

                    pic = Math.max(pic, Math.abs(valeur));
                }
            }

            System.out.println(
                    seconde + " s | pic = " + pic
            );
        }
    }

    // Vérifier la désactivation du microphone
    private static void verifierCoupure(GestionnaireAudio audio)
            throws InterruptedException {

        byte[] tampon = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];

        byte[] silence = new byte[tampon.length];

        for (int seconde = 1; seconde <= 3; seconde++) {

            Thread.sleep(1000);

            Arrays.fill(tampon, (byte) 42);

            int n = audio.lireMicro(tampon);

            if (audio.microActif() || n != 0
                    || !Arrays.equals(tampon, silence)) {

                throw new IllegalStateException(
                        "Coupure incorrecte"
                );
            }

            System.out.println(
                    seconde + " s | 0 octet, tampon effacé"
            );
        }
    }
}
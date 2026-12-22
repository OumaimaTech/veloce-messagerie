package ma.ensi.messagerie.commun.video;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodecPaquetVideoTest {

    private static final String APPEL = "6f1c2a9e-1d2b-4c3d-9e8f-0a1b2c3d4e5f";
    private static final String JETON = "a".repeat(64);
    private static final String ALICE = "alice";

    private static byte[] donnees(int taille) {
        byte[] octets = new byte[taille];
        new Random(taille).nextBytes(octets);
        return octets;
    }

    @Test
    void allerRetourConserveTousLesChamps() {
        byte[] jpeg = donnees(1_000);
        PaquetVideo paquet = new PaquetVideo(APPEL, ALICE, JETON, 42, 3, 9, 1_700_000_000_123L, jpeg);

        PaquetVideo relu = CodecPaquetVideo.decoder(CodecPaquetVideo.encoder(paquet));

        assertEquals(APPEL, relu.appelId());
        assertEquals(ALICE, relu.expediteur());
        assertEquals(JETON, relu.jeton());
        assertEquals(42, relu.numeroImage());
        assertEquals(3, relu.indexFragment());
        assertEquals(9, relu.nombreFragments());
        assertEquals(1_700_000_000_123L, relu.horodatage());
        assertArrayEquals(jpeg, relu.donnees());
        assertFalse(relu.estMaintien());
    }

    @Test
    void paquetDeMaintienFaitLAllerRetour() {
        PaquetVideo maintien = PaquetVideo.maintien(APPEL, ALICE, JETON, 7, 123L);

        byte[] octets = CodecPaquetVideo.encoder(maintien);
        PaquetVideo relu = CodecPaquetVideo.decoder(octets);
        EntetePaquetVideo entete = CodecPaquetVideo.lireEntete(octets);

        assertTrue(relu.estMaintien());
        assertEquals(0, relu.donnees().length);
        assertTrue(entete.estMaintien());
        assertEquals(ALICE, entete.expediteur());
    }

    @Test
    void lireEnteteNeDechiffrePasMaisDonneLesChampsDuRelais() {
        byte[] octets = CodecPaquetVideo.encoder(new PaquetVideo(APPEL, ALICE, JETON, 5, 1, 4, 9L, donnees(500)));

        EntetePaquetVideo entete = CodecPaquetVideo.lireEntete(octets);

        assertEquals(APPEL, entete.appelId());
        assertEquals(JETON, entete.jeton());
        assertEquals(ALICE, entete.expediteur());
        assertEquals(5, entete.numeroImage());
        assertEquals(1, entete.indexFragment());
        assertEquals(4, entete.nombreFragments());
    }

    @Test
    void paquetTronqueEstRefuse() {
        byte[] octets = CodecPaquetVideo.encoder(new PaquetVideo(APPEL, ALICE, JETON, 1, 0, 1, 1L, donnees(300)));

        for (int coupe : new int[]{1, 5, 20, octets.length / 2, octets.length - 1}) {
            byte[] tronque = Arrays.copyOf(octets, coupe);
            assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.decoder(tronque));
            assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.lireEntete(tronque));
        }
    }

    @Test
    void mauvaisJetonEstRefuse() {
        byte[] octets = CodecPaquetVideo.encoder(new PaquetVideo(APPEL, ALICE, JETON, 1, 0, 1, 1L, donnees(300)));
        // Le jeton est le deuxieme champ texte : on remplace un de ses caracteres.
        int position = indexDe(octets, JETON.getBytes());
        octets[position] = 'b';

        assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.decoder(octets));
    }

    @Test
    void enteteOuDonneesModifiesSontRefuses() {
        byte[] original = CodecPaquetVideo.encoder(new PaquetVideo(APPEL, ALICE, JETON, 1, 0, 2, 1L, donnees(300)));

        byte[] numeroModifie = original.clone();
        int positionNumero = 5 + 1 + APPEL.length() + 1 + JETON.length() + 1 + ALICE.length() + 3;
        numeroModifie[positionNumero] ^= 0x01;
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.decoder(numeroModifie));

        byte[] donneesModifiees = original.clone();
        donneesModifiees[donneesModifiees.length - 20] ^= 0x01;
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.decoder(donneesModifiees));
    }

    @Test
    void paquetTropGrandEstRefuse() {
        assertThrows(IllegalArgumentException.class,
                () -> new PaquetVideo(APPEL, ALICE, JETON, 1, 0, 1, 1L, donnees(ConfigurationVideo.TAILLE_MAX_FRAGMENT + 1)));

        String appelLong = "x".repeat(128);
        PaquetVideo lourd = new PaquetVideo(appelLong, "y".repeat(128), "z".repeat(128), 1, 0, 1, 1L,
                donnees(ConfigurationVideo.TAILLE_MAX_FRAGMENT));
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.encoder(lourd));

        byte[] enorme = new byte[ConfigurationVideo.TAILLE_MAX_PAQUET + 1];
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.decoder(enorme));
    }

    @Test
    void tailleMaxDonneesGarantitUnPaquetDe1400OctetsAuPlus() {
        String[][] cas = {
                {APPEL, JETON, ALICE},
                {"x".repeat(64), JETON, "y".repeat(32)},
                {"x".repeat(128), "z".repeat(128), "y".repeat(128)},
        };
        for (String[] c : cas) {
            int taille = CodecPaquetVideo.tailleMaxDonnees(c[0], c[1], c[2]);
            assertTrue(taille > 0 && taille <= ConfigurationVideo.TAILLE_MAX_FRAGMENT);
            byte[] octets = CodecPaquetVideo.encoder(new PaquetVideo(c[0], c[2], c[1], Integer.MAX_VALUE,
                    ConfigurationVideo.FRAGMENTS_MAX - 1, ConfigurationVideo.FRAGMENTS_MAX, Long.MAX_VALUE,
                    donnees(taille)));
            assertTrue(octets.length <= ConfigurationVideo.TAILLE_MAX_PAQUET, "taille " + octets.length);
        }
        assertEquals(ConfigurationVideo.TAILLE_MAX_FRAGMENT, CodecPaquetVideo.tailleMaxDonnees(APPEL, JETON, ALICE));
    }

    @Test
    void positionsDeFragmentIncoherentesSontRefusees() {
        assertThrows(IllegalArgumentException.class,
                () -> new PaquetVideo(APPEL, ALICE, JETON, 1, 2, 2, 1L, donnees(10)));
        assertThrows(IllegalArgumentException.class,
                () -> new PaquetVideo(APPEL, ALICE, JETON, 1, 0, ConfigurationVideo.FRAGMENTS_MAX + 1, 1L, donnees(10)));
        assertThrows(IllegalArgumentException.class,
                () -> new PaquetVideo(APPEL, ALICE, JETON, 1, 0, 0, 1L, donnees(10)));
        assertThrows(IllegalArgumentException.class,
                () -> new PaquetVideo(APPEL, ALICE, JETON, -1, 0, 1, 1L, donnees(10)));
    }

    @Test
    void autreMagieEstRefusee() {
        byte[] octets = CodecPaquetVideo.encoder(new PaquetVideo(APPEL, ALICE, JETON, 1, 0, 1, 1L, donnees(100)));
        octets[3] = 'A'; // "MSGA" : un paquet audio n'est pas un paquet video

        assertThrows(IllegalArgumentException.class, () -> CodecPaquetVideo.lireEntete(octets));
    }

    private static int indexDe(byte[] tableau, byte[] motif) {
        for (int i = 0; i + motif.length <= tableau.length; i++) {
            if (Arrays.equals(tableau, i, i + motif.length, motif, 0, motif.length)) {
                return i;
            }
        }
        throw new AssertionError("motif absent");
    }
}

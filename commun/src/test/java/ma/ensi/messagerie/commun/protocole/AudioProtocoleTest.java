package ma.ensi.messagerie.commun.protocole;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioProtocoleTest {

    @Test
    void codecAudioChiffreEtDechiffreLesBlocs() {
        byte[] donnees = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];
        for (int i = 0; i < donnees.length; i++) {
            donnees[i] = (byte) (i % 251);
        }
        PaquetAudio original = new PaquetAudio("appel-1", "ahlam", "jeton-secret-123", 42L, 1_700_000_000_000L,
                donnees);
        byte[] paquet = CodecPaquetAudio.encoder(original);
        assertTrue(paquet.length > donnees.length);
        EntetePaquetAudio entete = CodecPaquetAudio.lireEntete(paquet);
        assertEquals("appel-1", entete.appelId());
        assertEquals("ahlam", entete.expediteur());
        assertEquals("jeton-secret-123", entete.jeton());
        PaquetAudio decode = CodecPaquetAudio.decoder(paquet);
        assertEquals(original.appelId(), decode.appelId());
        assertEquals(original.expediteur(), decode.expediteur());
        assertEquals(original.jeton(), decode.jeton());
        assertEquals(original.sequence(), decode.sequence());
        assertEquals(original.horodatage(), decode.horodatage());
        assertArrayEquals(donnees, decode.donnees());
    }

    @Test
    void codecAudioRefuseMauvaisJetonEtAlteration() {
        byte[] donnees = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];
        Arrays.fill(donnees, (byte) 0x5A);
        PaquetAudio original = new PaquetAudio("appel-2", "karim", "jeton-valide", 7L, 123L, donnees);
        byte[] paquet = CodecPaquetAudio.encoder(original);
        byte[] paquetAltere = paquet.clone();
        int position = paquetAltere.length - 10;
        paquetAltere[position] = (byte) (paquetAltere[position] ^ 0xFF);
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetAudio.decoder(paquetAltere));
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetAudio.decoder(new byte[]{1, 2, 3, 4, 5}));
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetAudio.lireEntete(paquet, 0, 6));
        byte[] enteteAltere = paquet.clone();
        enteteAltere[5] = (byte) (enteteAltere[5] ^ 0xFF);
        assertThrows(IllegalArgumentException.class, () -> CodecPaquetAudio.decoder(enteteAltere));
    }

    @Test
    void paquetAudioValideTailleEtEntete() {
        assertThrows(NullPointerException.class, () -> new PaquetAudio(null, "ahlam", "jeton", 1L, 1L,
                new byte[10]));
        assertThrows(IllegalArgumentException.class, () -> new PaquetAudio("appel", "ahlam", "jeton", 1L, 1L,
                new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> new PaquetAudio("appel", "ahlam", "jeton", 1L, 1L,
                new byte[ConstantesProtocole.TAILLE_MAX_DONNEES_AUDIO + 1]));
        assertTrue(ConstantesProtocole.TAILLE_MAX_DONNEES_AUDIO >= ConfigurationAudio.OCTETS_PAR_BLOC);
        assertEquals(640, ConfigurationAudio.OCTETS_PAR_BLOC);
        assertEquals(20, ConfigurationAudio.TAILLE_BLOC_MS);
    }
}

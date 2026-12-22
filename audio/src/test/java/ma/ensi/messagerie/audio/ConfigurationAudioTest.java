package ma.ensi.messagerie.audio;

import org.junit.jupiter.api.Test;
import javax.sound.sampled.AudioFormat;

import static org.junit.jupiter.api.Assertions.*;

class ConfigurationAudioTest {
    @Test
    void utiliseLeFormatVocalPrevu() {
        AudioFormat format = ConfigurationAudio.FORMAT;
        assertEquals(AudioFormat.Encoding.PCM_SIGNED, format.getEncoding());
        assertEquals(16_000f, format.getSampleRate());
        assertEquals(16, format.getSampleSizeInBits());
        assertEquals(1, format.getChannels());
        assertFalse(format.isBigEndian());
    }

    @Test
    void vingtMillisecondesOccupent640Octets() {
        assertEquals(20, ConfigurationAudio.DUREE_BLOC_MS);
        assertEquals(ma.ensi.messagerie.commun.protocole.ConfigurationAudio.OCTETS_PAR_BLOC, ConfigurationAudio.OCTETS_PAR_BLOC);
        assertEquals(640, ConfigurationAudio.OCTETS_PAR_BLOC);
    }
}

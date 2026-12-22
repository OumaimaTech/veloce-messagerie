package ma.ensi.messagerie.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.sound.sampled.LineUnavailableException;
import java.util.Arrays;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(8)
class MicrophoneJavaSoundTest {
    private static final int TAILLE = ConfigurationAudio.OCTETS_PAR_BLOC;

    // Une file par ouverture reproduit une lecture bloquée, libérée à la coupure.
    static class Micro extends CaptureAudio {
        volatile BlockingQueue<Integer> file;
        final Semaphore lectures = new Semaphore(0);
        @Override public void demarrer() { file = new LinkedBlockingQueue<>(); }
        @Override public boolean estActif() { return file != null; }
        @Override public void arreter() {
            var ancienne = file;
            file = null;
            if (ancienne != null) ancienne.add(99);
        }
        @Override public int lire(byte[] bloc) {
            var source = file;
            if (source == null) return 0;
            lectures.release();
            try {
                Arrays.fill(bloc, source.take().byteValue());
                return bloc.length;
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
    }

    static class Sortie extends LectureAudio {
        volatile boolean ouverte;
        final BlockingQueue<Integer> sons = new LinkedBlockingQueue<>();
        @Override public void demarrer() { ouverte = true; }
        @Override public int ecrire(byte[] bloc, int n) {
            sons.add((int) bloc[0]);
            return n;
        }
        @Override public void close() { ouverte = false; }
    }

    @Test
    void ecouteSeuleSansOuvrirLeMicroPuisActivation() throws Exception {
        Micro micro = new Micro();
        Sortie sortie = new Sortie();
        try (var audio = new GestionnaireAudio(micro, sortie)) {
            audio.demarrerEnAppel(message -> fail(message), true);
            assertFalse(micro.estActif());
            assertTrue(sortie.ouverte);
            audio.jouerSon(new byte[]{17, 0}, 2);
            assertEquals(17, sortie.sons.poll());
            audio.activerMicro();
            assertTrue(micro.estActif());
        }
        assertFalse(micro.estActif());
        assertFalse(sortie.ouverte);
    }

    @Test
    void effaceLeTamponEtLibereLaSortieEnCasDEchec() throws Exception {
        var sortie = new Sortie();
        try (var audio = new GestionnaireAudio(new Micro(), sortie)) {
            audio.demarrer();
            audio.desactiverMicro();
            byte[] t = new byte[TAILLE];
            Arrays.fill(t, (byte) 7);
            assertEquals(0, audio.lireMicro(t));
            assertArrayEquals(new byte[TAILLE], t);
        }
        var indisponible = new CaptureAudio() {
            @Override public void demarrer() throws LineUnavailableException {
                throw new LineUnavailableException();
            }
        };
        var audio = new GestionnaireAudio(indisponible, sortie);
        assertThrows(LineUnavailableException.class, audio::demarrer);
        assertFalse(sortie.ouverte);
    }

    @Test
    void microEtSortieRespectentLesTranchesEtLaCoupure() throws Exception {
        Micro micro = new Micro();
        Sortie sortie = new Sortie();
        var audio = new GestionnaireAudio(micro, sortie);
        audio.demarrerEnAppel(message -> fail(message), false);
        try (var hp = new HautParleurJavaSound(audio);
             var source = new MicrophoneJavaSound(audio, message -> fail(message))) {
            byte[] bloc = {7, 0, 0, 8};
            micro.file.add(23);
            assertEquals(2, source.lire(bloc, 1, 2));
            assertArrayEquals(new byte[]{7, 23, 23, 8}, bloc);
            source.couperMicro(true);
            hp.ecrire(bloc, 1, 2);
            assertEquals(23, sortie.sons.poll());
            assertFalse(micro.estActif());
            source.couperMicro(false);
            assertTrue(micro.estActif());
        }
        assertFalse(sortie.ouverte);
        assertFalse(micro.estActif());
    }
}

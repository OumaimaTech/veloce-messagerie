package ma.ensi.messagerie.video;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Webcam lente ou occupee : on n'attend pas OpenCV 40 s, et une webcam ouverte trop tard est refermee. */
class OuvertureAvecDelaiTest {

    /** Fausse webcam qui ne s'ouvre que quand le test la libere, et compte ses fermetures. */
    private static final class WebcamBloquee implements OuvreurSource {

        final CountDownLatch liberation = new CountDownLatch(1);
        final AtomicInteger fermetures = new AtomicInteger();

        @Override
        public SourceVideo ouvrir(String utilisateur, BooleanSupplier voulue) throws IOException {
            try {
                if (!liberation.await(30, TimeUnit.SECONDS)) {
                    throw new IOException("jamais liberee");
                }
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            return new SourceVideo() {
                @Override
                public BufferedImage lireImage() {
                    return new BufferedImage(320, 240, BufferedImage.TYPE_INT_RGB);
                }

                @Override
                public void close() {
                    fermetures.incrementAndGet();
                }
            };
        }
    }

    private static boolean attendre(BooleanSupplier condition, long delaiMs) throws InterruptedException {
        long fin = System.currentTimeMillis() + delaiMs;
        while (System.currentTimeMillis() < fin) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(20);
        }
        return condition.getAsBoolean();
    }

    @Test
    void webcamQuiSOuvreDansLeDelaiEstRendue() throws Exception {
        WebcamBloquee webcam = new WebcamBloquee();
        webcam.liberation.countDown();
        SourceVideo source = new OuvertureAvecDelai(webcam, 5_000).ouvrir("alice", () -> true);
        assertNotNull(source.lireImage());
        source.close();
        assertEquals(1, webcam.fermetures.get());
    }

    @Test
    void webcamOccupeeAbandonneeAuBoutDuDelaiPuisRefermeeSiElleSOuvreTard() throws Exception {
        WebcamBloquee webcam = new WebcamBloquee();
        IOException e = assertThrows(IOException.class,
                () -> new OuvertureAvecDelai(webcam, 300).ouvrir("alice", () -> true));
        assertTrue(e.getMessage().contains("ne repond pas"), e.getMessage());
        assertEquals(0, webcam.fermetures.get());

        webcam.liberation.countDown();

        assertTrue(attendre(() -> webcam.fermetures.get() == 1, 3_000), "la webcam ouverte trop tard est refermee");
    }

    @Test
    void appelTermineOuCameraCoupeePendantLOuvertureOnNAttendPas() throws Exception {
        WebcamBloquee webcam = new WebcamBloquee();
        AtomicBoolean voulue = new AtomicBoolean(true);
        Thread finAppel = new Thread(() -> {
            try {
                Thread.sleep(200);
            } catch (InterruptedException ignore) {
            }
            voulue.set(false);
        });
        finAppel.start();
        // Delai de 30 s : seule la fin de l'appel peut faire revenir ouvrir() avant la liberation.
        IOException e = assertThrows(IOException.class,
                () -> new OuvertureAvecDelai(webcam, 30_000).ouvrir("alice", voulue::get));
        assertEquals("Camera plus demandee", e.getMessage());

        webcam.liberation.countDown();

        assertTrue(attendre(() -> webcam.fermetures.get() == 1, 3_000), "webcam refermee : l'appel est fini");
    }

    @Test
    void erreurDeLaWebcamTransmiseTelleQuelle() {
        OuvreurSource absente = (utilisateur, voulue) -> {
            throw new IOException("Could not read frame in start()");
        };
        IOException e = assertThrows(IOException.class,
                () -> new OuvertureAvecDelai(absente, 2_000).ouvrir("alice", () -> true));
        assertEquals("Could not read frame in start()", e.getMessage());
    }

    @Test
    void apresUneOuvertureAbandonneeLaSuivanteMarche() throws Exception {
        WebcamBloquee occupee = new WebcamBloquee();
        WebcamBloquee libre = new WebcamBloquee();
        libre.liberation.countDown();
        AtomicInteger appel = new AtomicInteger();
        OuvertureAvecDelai ouverture = new OuvertureAvecDelai(
                (u, v) -> appel.getAndIncrement() == 0 ? occupee.ouvrir(u, v) : libre.ouvrir(u, v), 300);

        assertThrows(IOException.class, () -> ouverture.ouvrir("alice", () -> true));
        occupee.liberation.countDown();
        SourceVideo source = new OuvertureAvecDelai(libre, 5_000).ouvrir("alice", () -> true);
        assertNotNull(source);
        SourceVideo deuxieme = ouverture.ouvrir("alice", () -> true);

        assertNotNull(deuxieme);
        assertTrue(attendre(() -> occupee.fermetures.get() == 1, 3_000), "l'ancienne ouverture a ete refermee");
    }
}

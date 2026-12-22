package ma.ensi.messagerie.video;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * Ouvre la webcam sur un thread a part et n'attend pas plus de {@link #DELAI_WEBCAM_MS} (15 s) : quand une autre
 * application tient deja la webcam, OpenCV attend pres de 40 s avant d'echouer. Si la webcam finit par s'ouvrir
 * trop tard, elle est refermee aussitot. Une seule ouverture a la fois, sur le thread {@code video-ouverture-camera}.
 */
final class OuvertureAvecDelai implements OuvreurSource {

    /**
     * Assez pour charger OpenCV et demarrer une webcam lente. Mesure sur un PC portable (webcam integree) :
     * 7,5 s a la premiere ouverture, 4,3 s ensuite ; webcam occupee : echec d'OpenCV en 37,5 s.
     */
    static final long DELAI_WEBCAM_MS = 15_000L;

    private static final Logger LOG = LoggerFactory.getLogger(OuvertureAvecDelai.class);
    private static final long PAS_MS = 100L;
    private static final long INACTIVITE_THREAD_S = 30L;

    private final OuvreurSource camera;
    private final long delaiMs;
    /** Un seul thread, qui s'arrete apres 30 s sans ouverture. */
    private final ThreadPoolExecutor executeur = new ThreadPoolExecutor(1, 1, INACTIVITE_THREAD_S, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), tache -> {
        Thread thread = new Thread(tache, "video-ouverture-camera");
        thread.setDaemon(true);
        return thread;
    });

    OuvertureAvecDelai(OuvreurSource camera, long delaiMs) {
        this.camera = Objects.requireNonNull(camera, "camera");
        if (delaiMs <= 0) {
            throw new IllegalArgumentException("Delai invalide : " + delaiMs);
        }
        this.delaiMs = delaiMs;
        executeur.allowCoreThreadTimeOut(true);
    }

    @Override
    public SourceVideo ouvrir(String utilisateur, BooleanSupplier toujoursVoulue) throws IOException {
        Future<SourceVideo> ouverture = executeur.submit(() -> camera.ouvrir(utilisateur, toujoursVoulue));
        long limite = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delaiMs);
        try {
            while (true) {
                try {
                    SourceVideo source = ouverture.get(PAS_MS, TimeUnit.MILLISECONDS);
                    if (!toujoursVoulue.getAsBoolean()) {
                        source.close();
                        throw new IOException("Camera plus demandee");
                    }
                    return source;
                } catch (TimeoutException e) {
                    if (!toujoursVoulue.getAsBoolean()) {
                        abandonner(ouverture);
                        throw new IOException("Camera plus demandee");
                    }
                    if (System.nanoTime() - limite >= 0) {
                        abandonner(ouverture);
                        throw new IOException("La webcam ne repond pas apres " + delaiMs / 1000
                                + " s (deja utilisee par une autre application ?)");
                    }
                }
            }
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof Error erreur) {
                throw erreur; // LinkageError : traitee par OuvreurSource.avecAutorisation
            }
            throw new IOException("Webcam indisponible : " + cause.getMessage(), cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            abandonner(ouverture);
            throw new IOException("Ouverture de la webcam interrompue", e);
        }
    }

    /** Referme la webcam si elle finit par s'ouvrir : passe juste apres l'ouverture en cours, sur le meme thread. */
    private void abandonner(Future<SourceVideo> ouverture) {
        executeur.execute(() -> {
            try {
                ouverture.get().close();
                LOG.info("Webcam ouverte trop tard : refermee");
            } catch (ExecutionException | RuntimeException e) {
                // L'ouverture a echoue : rien a fermer.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }
}

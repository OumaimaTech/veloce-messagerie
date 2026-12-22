package ma.ensi.messagerie.video;

import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * Ouvre une source d'images. La session l'appelle a chaque reactivation de la camera, depuis son thread
 * d'emission (jamais depuis le thread JavaFX).
 */
@FunctionalInterface
interface OuvreurSource {

    /**
     * @param utilisateur    nom de l'utilisateur local, affiche par la mire factice
     * @param toujoursVoulue faux si l'appel s'est termine ou si la camera a ete coupee entre-temps
     *                       (par exemple pendant que la fenetre d'autorisation etait ouverte)
     * @throws CameraRefuseeException si l'utilisateur refuse la camera
     * @throws IOException            si la camera ne s'ouvre pas
     */
    SourceVideo ouvrir(String utilisateur, BooleanSupplier toujoursVoulue) throws IOException;

    /**
     * La vraie webcam, apres autorisation, en 15 s au plus. Jamais de mire : sans webcam, la camera de l'appel est
     * coupee.
     */
    static OuvreurSource systeme(AutorisationCamera autorisation) {
        return avecAutorisation(new OuvertureAvecDelai((utilisateur, voulue) -> new CameraJavaCV(),
                OuvertureAvecDelai.DELAI_WEBCAM_MS), autorisation);
    }

    /** Toujours la mire factice (tests, demonstrations). */
    static OuvreurSource factice() {
        return (utilisateur, voulue) -> new CameraFactice(utilisateur);
    }

    /**
     * Demande l'autorisation avant la premiere ouverture (un « oui » vaut pour toute l'application, un « non »
     * fait redemander a la prochaine ouverture), et previent l'utilisateur quand la camera ne s'ouvre pas.
     */
    static OuvreurSource avecAutorisation(OuvreurSource camera, AutorisationCamera autorisation) {
        Objects.requireNonNull(camera, "camera");
        Objects.requireNonNull(autorisation, "autorisation");
        AtomicBoolean autorisee = new AtomicBoolean(false);
        return (utilisateur, toujoursVoulue) -> {
            if (!autorisee.get()) {
                boolean oui;
                try {
                    oui = autorisation.demander();
                } catch (RuntimeException e) {
                    LoggerFactory.getLogger(OuvreurSource.class).warn("Demande d'autorisation camera impossible", e);
                    oui = false;
                }
                if (!oui) {
                    throw new CameraRefuseeException();
                }
                autorisee.set(true);
            }
            if (!toujoursVoulue.getAsBoolean()) {
                throw new IOException("Camera plus demandee");
            }
            try {
                return camera.ouvrir(utilisateur, toujoursVoulue);
            } catch (IOException | LinkageError e) {
                // LinkageError : classes ou natifs JavaCV absents du jar.
                try {
                    autorisation.cameraIndisponible(ParametresCamera.messageIndisponible());
                } catch (RuntimeException ignoree) {
                    LoggerFactory.getLogger(OuvreurSource.class).debug("Avertissement camera impossible", ignoree);
                }
                throw e instanceof IOException io ? io : new IOException("Webcam indisponible : " + e.getMessage(), e);
            }
        };
    }
}

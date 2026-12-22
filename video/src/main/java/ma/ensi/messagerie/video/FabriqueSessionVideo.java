package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.media.CanalMedia;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Cree et demarre les sessions video (plan 4.5 e). GestionnaireAppels (Akram) en recoit une : {@link #systeme()}
 * dans l'application (vraie webcam, apres autorisation), {@link #factice()} dans les tests (mire de couleurs).
 */
public interface FabriqueSessionVideo {

    /**
     * Ouvre le flux video d'un appel vers le relais et le demarre. A appeler hors du thread JavaFX.
     *
     * @param canal         le canal donne par le serveur ({@code ClientService.preparerCanalVideo}) : adresse et port
     *                      du relais video, jeton, appel, utilisateur local et autre participant
     * @param imageDistante recoit chaque image de l'autre participant (thread video-reception)
     * @param imageLocale   recoit chaque image de sa propre camera, pour l'apercu (thread video-emission)
     */
    SessionVideo demarrer(CanalMedia canal, Consumer<BufferedImage> imageDistante,
                          Consumer<BufferedImage> imageLocale) throws IOException;

    /**
     * La webcam du PC, comme dans une vraie application d'appel : avant la premiere ouverture, l'interface demande
     * « Autoriser l'accès à la caméra ? » ; si la webcam ne s'ouvre pas, elle previent l'utilisateur et rien n'est envoye
     * (l'autre personne voit « caméra coupée »). Une seule fabrique pour toute l'application : le « oui » est
     * retenu jusqu'a sa fermeture.
     *
     * @param autorisation la fenetre d'autorisation de l'interface
     */
    static FabriqueSessionVideo systeme(AutorisationCamera autorisation) {
        return parSource(OuvreurSource.systeme(autorisation));
    }

    /** La webcam du PC, avec les fenetres Swing « Autoriser l'accès à la caméra ? » de {@link AutorisationCamera#fenetre()}. */
    static FabriqueSessionVideo systeme() {
        return systeme(AutorisationCamera.fenetre());
    }

    /** Toujours la mire {@link CameraFactice} : pour les tests et les demonstrations sans webcam. */
    static FabriqueSessionVideo factice() {
        return parSource(OuvreurSource.factice());
    }

    private static FabriqueSessionVideo parSource(OuvreurSource ouvreur) {
        return (canal, imageDistante, imageLocale) -> {
            Objects.requireNonNull(canal, "canal");
            SessionVideo session = new SessionVideo(canal.hote(), canal.port(), canal.jeton(), canal.appelId(),
                    canal.utilisateur(), canal.destinataire(), ouvreur, imageDistante, imageLocale);
            session.demarrer();
            return session;
        };
    }
}

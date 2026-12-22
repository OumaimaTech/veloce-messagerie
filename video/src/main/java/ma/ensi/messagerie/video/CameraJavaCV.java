package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import org.bytedeco.javacv.Frame;
import org.bytedeco.javacv.Java2DFrameConverter;
import org.bytedeco.javacv.OpenCVFrameGrabber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.IOException;

/**
 * La webcam, lue avec JavaCV ({@code OpenCVFrameGrabber}). Chaque image est ramenee a 320x240.
 * Ouvrir la camera peut prendre une ou deux secondes : ne jamais construire cet objet sur le thread JavaFX.
 */
public final class CameraJavaCV implements SourceVideo {

    private static final Logger LOG = LoggerFactory.getLogger(CameraJavaCV.class);
    private static final int ESSAIS_PREMIERE_IMAGE = 30;

    private final OpenCVFrameGrabber capture;
    private final Java2DFrameConverter convertisseur = new Java2DFrameConverter();
    private boolean fermee;

    /** Ouvre la premiere webcam du PC. */
    public CameraJavaCV() throws IOException {
        this(0);
    }

    /**
     * Ouvre une webcam et verifie qu'elle donne une image.
     *
     * @param indexPeripherique 0 pour la premiere webcam, 1 pour la deuxieme...
     * @throws IOException si la webcam est absente, occupee, ou si les bibliotheques natives manquent
     */
    public CameraJavaCV(int indexPeripherique) throws IOException {
        OpenCVFrameGrabber nouvelle = null;
        try {
            nouvelle = new OpenCVFrameGrabber(indexPeripherique);
            nouvelle.setImageWidth(ConfigurationVideo.LARGEUR * 2);
            nouvelle.setImageHeight(ConfigurationVideo.HAUTEUR * 2);
            nouvelle.start();
            if (!donneUneImage(nouvelle)) {
                throw new IOException("La webcam " + indexPeripherique + " ne donne aucune image");
            }
        } catch (IOException e) {
            liberer(nouvelle);
            throw e;
        } catch (Exception | LinkageError e) {
            // LinkageError : bibliotheques natives OpenCV absentes ou pour une autre plateforme.
            liberer(nouvelle);
            throw new IOException("Webcam indisponible : " + e.getMessage(), e);
        }
        this.capture = nouvelle;
        LOG.info("Webcam {} ouverte", indexPeripherique);
    }

    private static boolean donneUneImage(OpenCVFrameGrabber capture) throws IOException {
        for (int i = 0; i < ESSAIS_PREMIERE_IMAGE; i++) {
            Frame image = capture.grab();
            if (image != null && image.image != null) {
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized BufferedImage lireImage() throws IOException {
        if (fermee) {
            throw new IOException("Webcam fermee");
        }
        Frame image;
        try {
            image = capture.grab();
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("Lecture de la webcam impossible", e);
        }
        if (image == null || image.image == null) {
            throw new IOException("La webcam n'a pas donne d'image");
        }
        BufferedImage brute = convertisseur.convert(image);
        if (brute == null) {
            throw new IOException("Image de la webcam illisible");
        }
        // Le convertisseur reutilise son tampon : ajuster() en fait toujours une copie.
        return CodecImage.ajuster(brute, ConfigurationVideo.LARGEUR, ConfigurationVideo.HAUTEUR);
    }

    @Override
    public synchronized void close() {
        if (fermee) {
            return;
        }
        fermee = true;
        liberer(capture);
        LOG.info("Webcam fermee");
    }

    private static void liberer(OpenCVFrameGrabber capture) {
        if (capture == null) {
            return;
        }
        try {
            capture.stop();
        } catch (Exception | LinkageError e) {
            LOG.debug("Arret de la webcam : {}", e.getMessage());
        }
        try {
            capture.release();
        } catch (Exception | LinkageError e) {
            LOG.debug("Liberation de la webcam : {}", e.getMessage());
        }
    }
}

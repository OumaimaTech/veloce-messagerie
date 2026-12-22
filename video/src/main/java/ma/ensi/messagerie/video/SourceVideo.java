package ma.ensi.messagerie.video;

import java.awt.image.BufferedImage;
import java.io.IOException;

/** Une source d'images : la webcam ({@link CameraJavaCV}) ou une mire ({@link CameraFactice}). */
public interface SourceVideo extends AutoCloseable {

    /**
     * Renvoie l'image suivante. Peut bloquer le temps qu'une image arrive : ne jamais l'appeler sur le thread JavaFX.
     * L'image renvoyee n'est plus modifiee par la source ensuite.
     */
    BufferedImage lireImage() throws IOException;

    /** Libere le peripherique (la webcam s'eteint). Sans effet si deja fermee. */
    @Override
    void close();
}

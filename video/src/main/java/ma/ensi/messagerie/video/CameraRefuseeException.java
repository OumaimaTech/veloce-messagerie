package ma.ensi.messagerie.video;

import java.io.IOException;

/** L'utilisateur a refuse l'acces a la camera : la session reste camera coupee sans redemander. */
final class CameraRefuseeException extends IOException {

    CameraRefuseeException() {
        super("Camera refusee par l'utilisateur");
    }
}

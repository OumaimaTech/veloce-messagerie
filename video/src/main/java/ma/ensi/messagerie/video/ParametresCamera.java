package ma.ensi.messagerie.video;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Locale;

/**
 * Ouvre la page du systeme ou l'on autorise la camera, pour le bouton « Ouvrir les paramètres » de la fenetre
 * « Caméra indisponible ». Sous Windows : Confidentialité et sécurité > Caméra.
 */
public final class ParametresCamera {

    private static final Logger LOG = LoggerFactory.getLogger(ParametresCamera.class);

    private ParametresCamera() {
    }

    /** Message a afficher quand la webcam ne s'ouvre pas. */
    public static String messageIndisponible() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String conseil;
        if (os.contains("win")) {
            conseil = "Vérifie que la webcam n'est pas utilisée par une autre application, puis dans Windows : "
                    + "Paramètres > Confidentialité et sécurité > Caméra > « Autoriser les applications de bureau "
                    + "à accéder à votre caméra ».";
        } else if (os.contains("mac")) {
            conseil = "Vérifie que la webcam n'est pas utilisée par une autre application, puis dans macOS : "
                    + "Réglages Système > Confidentialité et sécurité > Caméra.";
        } else {
            conseil = "Vérifie que la webcam est branchée et qu'aucune autre application ne l'utilise.";
        }
        return "Impossible d'utiliser la caméra. " + conseil + " Ton contact voit « caméra coupée ».";
    }

    /** Ouvre la page des autorisations de la camera. Renvoie faux si le systeme n'est pas pris en charge. */
    public static boolean ouvrir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.contains("win")) {
                new ProcessBuilder("cmd", "/c", "start", "", "ms-settings:privacy-webcam").start();
                return true;
            }
            if (os.contains("mac")) {
                new ProcessBuilder("open",
                        "x-apple.systempreferences:com.apple.preference.security?Privacy_Camera").start();
                return true;
            }
        } catch (IOException e) {
            LOG.debug("Ouverture des parametres camera impossible : {}", e.getMessage());
        }
        return false;
    }
}

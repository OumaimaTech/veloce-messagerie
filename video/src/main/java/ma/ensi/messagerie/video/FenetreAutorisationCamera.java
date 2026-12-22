package ma.ensi.messagerie.video;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Les fenetres de {@link AutorisationCamera#fenetre()}, au premier plan et avec l'apparence du systeme
 * (Windows, macOS) : elles s'affichent aussi par-dessus l'application JavaFX.
 */
final class FenetreAutorisationCamera implements AutorisationCamera {

    private static final Logger LOG = LoggerFactory.getLogger(FenetreAutorisationCamera.class);
    private static final String AUTORISER = "Autoriser";
    private static final String REFUSER = "Refuser";
    private static final String PARAMETRES = "Ouvrir les paramètres";
    private static final String OK = "OK";

    @Override
    public boolean demander() {
        if (GraphicsEnvironment.isHeadless()) {
            LOG.warn("Aucun ecran pour demander l'autorisation : camera refusee");
            return false;
        }
        AtomicBoolean oui = new AtomicBoolean(false);
        executerEtAttendre(() -> oui.set(AUTORISER.equals(afficher(
                "<b>Autoriser l'accès à la caméra ?</b><br><br>"
                        + "L'application veut utiliser ta caméra pour cet appel vidéo.<br>"
                        + "Tu pourras la couper à tout moment pendant l'appel.",
                "Caméra", JOptionPane.QUESTION_MESSAGE, AUTORISER, REFUSER, AUTORISER))));
        return oui.get();
    }

    @Override
    public void cameraIndisponible(String raison) {
        if (GraphicsEnvironment.isHeadless()) {
            LOG.warn(raison);
            return;
        }
        // Sans attendre : le thread d'emission continue d'envoyer ses paquets de maintien.
        SwingUtilities.invokeLater(() -> fenetreIndisponible(raison));
    }

    /** « Caméra indisponible » en attendant que l'utilisateur la ferme (demonstrations). */
    static void afficherIndisponibleEtAttendre(String raison) {
        if (!GraphicsEnvironment.isHeadless()) {
            executerEtAttendre(() -> fenetreIndisponible(raison));
        }
    }

    private static void fenetreIndisponible(String raison) {
        if (PARAMETRES.equals(afficher(echapper(raison), "Caméra indisponible", JOptionPane.WARNING_MESSAGE,
                PARAMETRES, OK, OK))) {
            ParametresCamera.ouvrir();
        }
    }

    /** Fenetre modale au premier plan ; renvoie le bouton choisi (null si fermee). A appeler sur le thread Swing. */
    private static Object afficher(String html, String titre, int type, String bouton1, String bouton2,
                                   String parDefaut) {
        apparenceSysteme();
        Object[] boutons = {bouton1, bouton2};
        JOptionPane panneau = new JOptionPane("<html><body style='width:340px'>" + html + "</body></html>", type,
                JOptionPane.YES_NO_OPTION, null, boutons, parDefaut);
        JDialog dialogue = panneau.createDialog(titre);
        dialogue.setAlwaysOnTop(true);
        dialogue.setVisible(true);
        dialogue.dispose();
        return panneau.getValue();
    }

    private static void executerEtAttendre(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException e) {
            LOG.warn("Fenetre camera impossible", e.getCause());
        }
    }

    /** L'apparence Swing par defaut (Metal) fait date : on prend celle du systeme, une seule fois. */
    private static void apparenceSysteme() {
        if ("Metal".equals(UIManager.getLookAndFeel().getID())) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
                LOG.debug("Apparence du systeme indisponible : {}", e.getMessage());
            }
        }
    }

    private static String echapper(String texte) {
        return texte.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}

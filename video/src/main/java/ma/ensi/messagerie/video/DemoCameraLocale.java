package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.ConfigurationVideo;

import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Affiche sa propre webcam a 15 images/s, pour verifier JavaCV et la camera sans serveur. Comme dans
 * l'application : fenetre « Autoriser l'accès à la caméra ? », puis « Caméra indisponible » si elle ne s'ouvre pas.
 * Argument facultatif : numero de la webcam (0 par defaut).
 */
public final class DemoCameraLocale {

    private DemoCameraLocale() {
    }

    public static void main(String[] args) throws Exception {
        int index = args.length > 0 ? Integer.parseInt(args[0]) : 0;
        if (!AutorisationCamera.fenetre().demander()) {
            System.out.println("Camera refusee.");
            System.exit(0);
        }
        SourceVideo source;
        try {
            System.out.println("Ouverture de la webcam " + index + "...");
            source = new OuvertureAvecDelai((utilisateur, voulue) -> new CameraJavaCV(index),
                    OuvertureAvecDelai.DELAI_WEBCAM_MS).ouvrir("demo", () -> true);
            System.out.println("Webcam ouverte.");
        } catch (IOException | LinkageError e) {
            System.out.println("Webcam indisponible : " + e.getMessage());
            FenetreAutorisationCamera.afficherIndisponibleEtAttendre(ParametresCamera.messageIndisponible());
            System.exit(1);
            return;
        }
        AtomicBoolean actif = new AtomicBoolean(true);
        JLabel ecran = new JLabel();
        JFrame fenetre = new JFrame("Camera locale");
        SwingUtilities.invokeAndWait(() -> {
            fenetre.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            ecran.setPreferredSize(new java.awt.Dimension(ConfigurationVideo.LARGEUR * 2, ConfigurationVideo.HAUTEUR * 2));
            fenetre.add(ecran);
            fenetre.pack();
            fenetre.setLocationRelativeTo(null);
            fenetre.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent e) {
                    actif.set(false);
                }
            });
            fenetre.setVisible(true);
        });

        long periodeMs = 1_000L / ConfigurationVideo.IMAGES_PAR_SECONDE;
        long debutMesure = System.currentTimeMillis();
        int images = 0;
        try (SourceVideo camera = source) {
            while (actif.get()) {
                long debut = System.currentTimeMillis();
                BufferedImage image = camera.lireImage();
                BufferedImage agrandie = CodecImage.ajuster(image, ConfigurationVideo.LARGEUR * 2,
                        ConfigurationVideo.HAUTEUR * 2);
                SwingUtilities.invokeLater(() -> ecran.setIcon(new ImageIcon(agrandie)));
                images++;
                long ecoule = System.currentTimeMillis() - debutMesure;
                if (ecoule >= 1_000L) {
                    String titre = String.format("Camera locale - %.1f images/s", images * 1_000.0 / ecoule);
                    SwingUtilities.invokeLater(() -> fenetre.setTitle(titre));
                    images = 0;
                    debutMesure = System.currentTimeMillis();
                }
                long reste = periodeMs - (System.currentTimeMillis() - debut);
                if (reste > 0) {
                    Thread.sleep(reste);
                }
            }
        }
        System.out.println("Camera fermee.");
        System.exit(0);
    }
}

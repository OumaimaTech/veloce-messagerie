package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.media.CanalMedia;
import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import ma.ensi.messagerie.serveur.video.ServeurVideo;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

/**
 * Un appel video complet sur une seule machine : le vrai relais {@link ServeurVideo} et deux sessions
 * (alice et bob), chacune dans sa fenetre. Alice utilise la webcam, comme dans l'application : fenetre
 * « Autoriser l'accès à la caméra ? », puis l'image. Bob montre la mire de couleurs, car un PC n'a qu'une webcam.
 * Avec {@code --factice}, les deux montrent la mire (aucune webcam, aucune fenetre). Fermer une fenetre arrete tout.
 */
public final class DemoAppelVideoLocal {

    private DemoAppelVideoLocal() {
    }

    public static void main(String[] args) throws Exception {
        boolean webcam = !List.of(args).contains("--factice");
        ServeurVideo relais = new ServeurVideo(0);
        relais.demarrer();
        String appelId = UUID.randomUUID().toString();
        String jeton = relais.creerOuObtenirAppel(appelId, "alice", "bob");
        System.out.println("Relais video sur le port " + relais.getPort());

        FenetreAppel fenetreAlice = new FenetreAppel(webcam ? "alice (webcam)" : "alice (mire de test)", 80);
        FenetreAppel fenetreBob = new FenetreAppel("bob (mire de test : un PC n'a qu'une webcam)",
                80 + ConfigurationVideo.LARGEUR * 2 + 40);
        FabriqueSessionVideo fabriqueAlice = webcam ? FabriqueSessionVideo.systeme() : FabriqueSessionVideo.factice();

        // Ce que ClientService.preparerCanalVideo donne a chacun dans l'application.
        CanalMedia canalAlice = new CanalMedia("127.0.0.1", relais.getPort(), jeton, appelId, "alice", "bob");
        CanalMedia canalBob = new CanalMedia("127.0.0.1", relais.getPort(), jeton, appelId, "bob", "alice");
        SessionVideo alice = fabriqueAlice.demarrer(canalAlice, fenetreAlice::afficherDistante,
                fenetreAlice::afficherLocale);
        SessionVideo bob = FabriqueSessionVideo.factice().demarrer(canalBob, fenetreBob::afficherDistante,
                fenetreBob::afficherLocale);
        fenetreAlice.relier(alice);
        fenetreBob.relier(bob);

        CountDownLatch fin = new CountDownLatch(1);
        fenetreAlice.quandFermee(fin::countDown);
        fenetreBob.quandFermee(fin::countDown);

        long avantAlice = 0;
        long avantBob = 0;
        while (!fin.await(2, java.util.concurrent.TimeUnit.SECONDS)) {
            long recusAlice = alice.imagesRecues();
            long recusBob = bob.imagesRecues();
            System.out.printf("alice recoit %.1f images/s (retard %d ms), bob recoit %.1f images/s (retard %d ms),"
                            + " images perdues : %d / %d%n",
                    (recusAlice - avantAlice) / 2.0, alice.retardDerniereImageMs(), (recusBob - avantBob) / 2.0,
                    bob.retardDerniereImageMs(), alice.imagesPerdues(), bob.imagesPerdues());
            avantAlice = recusAlice;
            avantBob = recusBob;
        }
        alice.close();
        bob.close();
        relais.arreter();
        System.out.println("Appel termine.");
        System.exit(0);
    }

    /** Une fenetre d'appel : image distante en grand, apercu local en petit, bouton camera. */
    private static final class FenetreAppel {

        private final JFrame fenetre;
        private final JLabel distante = new JLabel("en attente d'image...", JLabel.CENTER);
        private final JLabel locale = new JLabel();
        private final JToggleButton boutonCamera = new JToggleButton("Couper la camera");

        FenetreAppel(String nom, int x) throws Exception {
            fenetre = new JFrame("Appel video - " + nom);
            SwingUtilities.invokeAndWait(() -> {
                int l = ConfigurationVideo.LARGEUR * 2;
                int h = ConfigurationVideo.HAUTEUR * 2;
                JLayeredPane calques = new JLayeredPane();
                calques.setPreferredSize(new Dimension(l, h));
                distante.setBounds(0, 0, l, h);
                distante.setOpaque(true);
                distante.setBackground(Color.DARK_GRAY);
                distante.setForeground(Color.WHITE);
                locale.setBounds(l - 170, h - 130, 160, 120);
                locale.setBorder(BorderFactory.createLineBorder(Color.WHITE, 2));
                calques.add(distante, JLayeredPane.DEFAULT_LAYER);
                calques.add(locale, JLayeredPane.PALETTE_LAYER);
                JPanel bas = new JPanel();
                bas.add(boutonCamera);
                fenetre.add(calques, BorderLayout.CENTER);
                fenetre.add(bas, BorderLayout.SOUTH);
                fenetre.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
                fenetre.pack();
                fenetre.setLocation(x, 120);
                fenetre.setVisible(true);
            });
        }

        void relier(SessionVideo session) {
            SwingUtilities.invokeLater(() -> {
                boutonCamera.addActionListener(e -> {
                    session.couperCamera(boutonCamera.isSelected());
                    afficherEtatCamera(boutonCamera.isSelected());
                });
                // La session peut couper la camera elle-meme (refus, webcam indisponible) : le bouton suit.
                new Timer(250, e -> {
                    boolean coupee = session.estCameraCoupee();
                    if (coupee != boutonCamera.isSelected()) {
                        boutonCamera.setSelected(coupee);
                        afficherEtatCamera(coupee);
                    }
                }).start();
            });
        }

        private void afficherEtatCamera(boolean coupee) {
            boutonCamera.setText(coupee ? "Activer la camera" : "Couper la camera");
            if (coupee) {
                locale.setIcon(null);
            }
        }

        void quandFermee(Runnable action) {
            fenetre.addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent e) {
                    action.run();
                }
            });
        }

        void afficherDistante(BufferedImage image) {
            BufferedImage agrandie = CodecImage.ajuster(image, ConfigurationVideo.LARGEUR * 2,
                    ConfigurationVideo.HAUTEUR * 2);
            SwingUtilities.invokeLater(() -> {
                distante.setText(null);
                distante.setIcon(new ImageIcon(agrandie));
            });
        }

        void afficherLocale(BufferedImage image) {
            BufferedImage petite = CodecImage.ajuster(image, 160, 120);
            SwingUtilities.invokeLater(() -> {
                if (!boutonCamera.isSelected()) {
                    locale.setIcon(new ImageIcon(petite));
                }
            });
        }
    }
}

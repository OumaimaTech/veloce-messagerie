package ma.ensi.messagerie.client.ui;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;
import ma.ensi.messagerie.client.ui.controleur.AppelControleur;
import ma.ensi.messagerie.client.ui.controleur.AppelEntrantControleur;
import ma.ensi.messagerie.client.ui.controleur.ConnexionControleur;
import ma.ensi.messagerie.client.ui.controleur.PrincipalControleur;
import ma.ensi.messagerie.client.facade.InfoAppel;

import javax.imageio.ImageIO;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Produit les captures d'écran du rapport sans ouvrir de fenêtre :
 * mvn -pl client javafx:run@captures
 */
public class CapturesEcrans {

    private static final String YASMINE = "yasmine.a";

    private final File dossier;
    private final MockFacade mock = new MockFacade();
    private final Navigation nav = new Navigation(new Stage(), mock);

    public CapturesEcrans(File dossier) {
        this.dossier = dossier;
    }

    public void lancer() {
        dossier.mkdirs();
        nav.allerConnexion();
        ConnexionControleur c = (ConnexionControleur) nav.controleurCourant();
        c.demoConnexion("6 12 34 56 78", "motdepasse");
        apres(0.5, () -> {
            capturer(nav.stage().getScene(), "1-connexion");
            c.demoInscription("Oumaima", "Alami", "6 12 34 56 78", "motdepasse");
            apres(0.5, () -> {
                capturer(nav.stage().getScene(), "2-inscription");
                c.demoInscrire();
                apres(3.6, this::principal);
            });
        });
    }

    private void principal() {
        capturer(nav.stage().getScene(), "3-accueil");
        PrincipalControleur p = (PrincipalControleur) nav.controleurCourant();
        p.ouvrir(YASMINE);
        p.ecrire("Oui ! Je m'occupe de l'interface, les écrans arrivent.");
        apres(3.0, () -> {
            p.ecrire("Je t'envoie les captures pour le rapport.");
            apres(1.6, () -> {
                capturer(nav.stage().getScene(), "4-chat");
                appelEntrant();
            });
        });
    }

    private void appelEntrant() {
        Navigation.Vue<AppelEntrantControleur> v = nav.charger("appel-entrant");
        Scene s = nav.scene(v.racine(), 400, 540);
        v.controleur().preparer(new InfoAppel("demo", YASMINE, nav.moi().nomUtilisateur(), true), null);
        apres(1.0, () -> {
            capturer(s, "5-appel-entrant");
            v.controleur().arreter();
            appelVideo();
        });
    }

    private void appelVideo() {
        Navigation.Vue<AppelControleur> v = nav.charger("appel");
        Scene s = nav.scene(v.racine(), 920, 620);
        InfoAppel a = mock.lancerAppel(YASMINE, true);
        v.controleur().preparer(a, true);
        nav.relais().abonner(v.controleur());
        s.snapshot(null);
        apres(3.6, () -> {
            capturer(s, "6-appel-video");
            mock.raccrocher(a.id());
            v.controleur().arreter();
            System.out.println("Captures enregistrées dans " + dossier.getAbsolutePath());
            Platform.exit();
        });
    }

    private void capturer(Scene scene, String nom) {
        try {
            ImageIO.write(SwingFXUtils.fromFXImage(scene.snapshot(null), null), "png", new File(dossier, nom + ".png"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void apres(double secondes, Runnable action) {
        PauseTransition p = new PauseTransition(Duration.seconds(secondes));
        p.setOnFinished(e -> action.run());
        p.play();
    }
}

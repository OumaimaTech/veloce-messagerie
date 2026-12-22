package ma.ensi.messagerie.client.ui.controleur;

import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.embed.swing.SwingFXUtils;
import javafx.fxml.FXML;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;
import ma.ensi.messagerie.client.ui.Navigation;
import ma.ensi.messagerie.client.ui.Textures;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.InfoAppel;

import java.awt.image.BufferedImage;

public class AppelControleur implements EcouteurFacade {

    private static final double LARGEUR_VIDEO = 320;
    private static final double HAUTEUR_VIDEO = 240;

    private final Navigation nav;
    private InfoAppel appel;
    private Timeline chrono;
    private int secondes;
    private boolean finAffichee;
    private boolean enCours;
    private final PauseTransition attenteImage = new PauseTransition(Duration.seconds(2));

    @FXML private StackPane racine;
    @FXML private StackPane zoneVideo;
    @FXML private Canvas videoDistante;
    @FXML private Label sansImage;
    @FXML private VBox zoneAudio;
    @FXML private ImageView avatar;
    @FXML private Label nomAudio;
    @FXML private Label mentionAppel;
    @FXML private Label nom;
    @FXML private Label etat;
    @FXML private StackPane cadreLocal;
    @FXML private Canvas videoLocale;
    @FXML private ToggleButton boutonMicro;
    @FXML private ToggleButton boutonCamera;

    public AppelControleur(Navigation nav) {
        this.nav = nav;
    }

    @FXML
    private void initialize() {
        zoneVideo.widthProperty().addListener((o, a, n) -> ajusterVideo());
        zoneVideo.heightProperty().addListener((o, a, n) -> ajusterVideo());
        effacer(videoDistante);
        attenteImage.setOnFinished(e -> {
            effacer(videoDistante);
            sansImage.setVisible(true);
        });
        effacer(videoLocale);
        videoDistante.setClip(arrondi(LARGEUR_VIDEO, HAUTEUR_VIDEO, 14));
        videoLocale.setClip(arrondi(videoLocale.getWidth(), videoLocale.getHeight(), 24));
    }

    private static Rectangle arrondi(double l, double h, double rayon) {
        Rectangle r = new Rectangle(l, h);
        r.setArcWidth(rayon);
        r.setArcHeight(rayon);
        return r;
    }

    public void preparer(InfoAppel appel, boolean sortant) {
        this.appel = appel;
        boolean coupe = nav.service().microCoupe();
        boutonMicro.setSelected(coupe);
        boutonMicro.setText(coupe ? "Micro coupé" : "Micro");
        String autre = nav.nomDe(appel.autre(nav.moi().nomUtilisateur()));
        nom.setText(autre);
        nomAudio.setText(autre);
        avatar.setImage(nav.avatar(appel.autre(nav.moi().nomUtilisateur()), 320));

        boolean video = appel.video() && nav.service().videoDisponible();
        if (appel.video() && !video) mentionAppel.setText("vidéo pas encore disponible · appel en audio");
        zoneVideo.setVisible(video);
        cadreLocal.setVisible(video);
        boutonCamera.setVisible(video);
        boutonCamera.setManaged(video);
        zoneAudio.setVisible(!video);

        if (sortant) {
            etat.setText("appel en cours · ça sonne");
        } else {
            demarrer();
        }
    }

    private void demarrer() {
        enCours = true;
        secondes = 0;
        etat.setText("00:00");
        chrono = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            secondes++;
            boolean coupee = nav.service().cameraCoupee();
            if (zoneVideo.isVisible() && boutonCamera.isSelected() != coupee) {
                boutonCamera.setSelected(coupee);
                boutonCamera.setText(coupee ? "Caméra coupée" : "Caméra");
                if (coupee) effacer(videoLocale);
            }
            etat.setText(String.format("%02d:%02d", secondes / 60, secondes % 60));
        }));
        chrono.setCycleCount(Timeline.INDEFINITE);
        chrono.play();
        if (zoneVideo.isVisible()) attenteImage.playFromStart();
    }

    @Override
    public void onAppelAccepte(InfoAppel a) {
        if (estCetAppel(a.id())) demarrer();
    }

    @Override
    public void onInformation(String texte) {
        mentionAppel.setText(texte);
    }

    @Override
    public void onAppelRefuse(InfoAppel a) {
        if (estCetAppel(a.id())) terminerAvecMessage("appel refusé ou contact indisponible");
    }

    @Override
    public void onAppelTermine(String appelId) {
        if (estCetAppel(appelId)) terminerAvecMessage("appel terminé");
    }

    @Override
    public void onImageVideoDistante(String appelId, BufferedImage image) {
        if (!estCetAppel(appelId) || !enCours) return;
        sansImage.setVisible(false);
        attenteImage.playFromStart();
        WritableImage fx = SwingFXUtils.toFXImage(image, null);
        GraphicsContext g = videoDistante.getGraphicsContext2D();
        g.clearRect(0, 0, LARGEUR_VIDEO, HAUTEUR_VIDEO);
        g.drawImage(fx, 0, 0, LARGEUR_VIDEO, HAUTEUR_VIDEO);
    }

    @Override
    public void onImageVideoLocale(BufferedImage image) {
        if (!enCours || boutonCamera.isSelected()) return;
        WritableImage fx = SwingFXUtils.toFXImage(image, null);
        videoLocale.getGraphicsContext2D().drawImage(fx, 0, 0, videoLocale.getWidth(), videoLocale.getHeight());
    }

    @FXML
    private void basculerMicro() {
        boolean coupe = boutonMicro.isSelected();
        nav.service().couperMicro(coupe);
        boutonMicro.setText(coupe ? "Micro coupé" : "Micro");
    }

    @FXML
    private void basculerCamera() {
        boolean coupee = boutonCamera.isSelected();
        nav.service().couperCamera(coupee);
        boutonCamera.setText(coupee ? "Caméra coupée" : "Caméra");
        if (coupee) effacer(videoLocale);
    }

    @FXML
    public void raccrocher() {
        if (appel != null) nav.service().raccrocher(appel.id());
        arreter();
        nav.fermerAppel();
    }

    public void arreter() {
        enCours = false;
        attenteImage.stop();
        if (chrono != null) chrono.stop();
    }

    private void terminerAvecMessage(String message) {
        if (finAffichee) return;
        finAffichee = true;
        arreter();
        etat.setText(message);
        PauseTransition p = new PauseTransition(Duration.seconds(1.6));
        p.setOnFinished(e -> nav.fermerAppel());
        p.play();
    }

    private boolean estCetAppel(String id) {
        return appel != null && appel.id().equals(id);
    }

    private void ajusterVideo() {
        double echelle = Math.min(zoneVideo.getWidth() / LARGEUR_VIDEO, zoneVideo.getHeight() / HAUTEUR_VIDEO);
        if (echelle > 0) {
            videoDistante.setScaleX(echelle);
            videoDistante.setScaleY(echelle);
        }
    }

    private static void effacer(Canvas c) {
        GraphicsContext g = c.getGraphicsContext2D();
        g.setFill(Color.rgb(28, 28, 28));
        g.fillRect(0, 0, c.getWidth(), c.getHeight());
    }
}

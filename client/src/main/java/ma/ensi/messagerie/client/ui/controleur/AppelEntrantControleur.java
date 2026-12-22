package ma.ensi.messagerie.client.ui.controleur;

import javafx.animation.FadeTransition;
import javafx.animation.KeyFrame;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Animation;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;
import java.util.ArrayList;
import java.util.List;
import javafx.stage.Stage;
import javafx.util.Duration;
import ma.ensi.messagerie.client.ui.Navigation;
import ma.ensi.messagerie.client.ui.Textures;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.InfoAppel;

public class AppelEntrantControleur implements EcouteurFacade {

    private final Navigation nav;
    private InfoAppel appel;
    private Stage stage;
    private Timeline sonnerie;
    private final List<Animation> ondes = new ArrayList<>();

    @FXML private StackPane racine;
    @FXML private StackPane cadreAvatar;
    @FXML private ImageView avatar;
    @FXML private Label nom;
    @FXML private Label type;
    @FXML private Label anneaux;

    public AppelEntrantControleur(Navigation nav) {
        this.nav = nav;
    }

    @FXML
    private void initialize() {
        Textures.fondCiel(racine);
    }

    public void preparer(InfoAppel appel, Stage stage) {
        this.appel = appel;
        this.stage = stage;
        String nomAppelant = nav.nomDe(appel.appelant());
        avatar.setImage(nav.avatar(appel.appelant(), 240));
        nom.setText(nomAppelant);
        type.setText(appel.video() ? "appel vidéo entrant" : "appel audio entrant");
        String[] etapes = {"ça sonne ·", "ça sonne · ·", "ça sonne · · ·"};
        int[] i = {0};
        sonnerie = new Timeline(new KeyFrame(Duration.millis(450), e -> anneaux.setText(etapes[i[0]++ % 3])));
        sonnerie.setCycleCount(Timeline.INDEFINITE);
        sonnerie.play();
        for (int k = 0; k < 3; k++) {
            Circle onde = new Circle(60);
            onde.getStyleClass().add("onde-appel");
            onde.setMouseTransparent(true);
            cadreAvatar.getChildren().add(0, onde);
            ScaleTransition grandir = new ScaleTransition(Duration.millis(2100), onde);
            grandir.setFromX(1);
            grandir.setFromY(1);
            grandir.setToX(1.55);
            grandir.setToY(1.55);
            FadeTransition pali = new FadeTransition(Duration.millis(2100), onde);
            pali.setFromValue(0.55);
            pali.setToValue(0);
            ParallelTransition t = new ParallelTransition(grandir, pali);
            t.setCycleCount(Animation.INDEFINITE);
            t.setDelay(Duration.millis(k * 700));
            t.play();
            ondes.add(t);
        }
    }

    @FXML
    private void accepter() {
        nav.service().accepterAppel(appel.id());
        fermer();
        nav.ouvrirAppel(appel, false);
    }

    @FXML
    private void refuser() {
        nav.service().refuserAppel(appel.id());
        fermer();
    }

    @Override
    public void onAppelTermine(String appelId) {
        if (appel != null && appel.id().equals(appelId)) fermer();
    }

    public void arreter() {
        if (sonnerie != null) sonnerie.stop();
        ondes.forEach(Animation::stop);
    }

    private void fermer() {
        arreter();
        if (stage != null) stage.close();
    }
}

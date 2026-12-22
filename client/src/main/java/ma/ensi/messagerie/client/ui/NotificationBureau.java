package ma.ensi.messagerie.client.ui;

import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.WindowEvent;
import javafx.util.Duration;

/**
 * Petite carte en bas à droite de l'écran, même si Veloce est réduit.
 * C'est un Popup et non une fenêtre : il ne prend pas le clavier à l'application en cours d'utilisation.
 */
public final class NotificationBureau {

    private static final double LARGEUR = 340;
    private static final double MARGE = 16;

    private final Stage fenetre;
    /** Fenêtre invisible qui porte la carte : liée à la fenêtre principale, elle disparaîtrait avec elle une fois réduite. */
    private Stage support;
    private Popup carte;
    private PauseTransition fin;

    public NotificationBureau(Stage fenetre) {
        this.fenetre = fenetre;
        fenetre.addEventHandler(WindowEvent.WINDOW_HIDDEN, e -> {
            fermer();
            if (support != null) support.close();
            support = null;
        });
    }

    /** À appeler quand Veloce est au premier plan : ouvrir le support plus tard volerait le clavier. */
    public void preparer() {
        if (support != null || !fenetre.isShowing()) return;
        support = new Stage(StageStyle.UTILITY);
        support.setOpacity(0);
        support.setWidth(1);
        support.setHeight(1);
        support.setX(-10_000);
        support.setY(-10_000);
        support.setAlwaysOnTop(true);
        support.setScene(new Scene(new Region(), 1, 1));
        support.show();
        fenetre.requestFocus();
    }

    /** Sans effet si l'utilisateur regarde déjà Veloce. */
    public void montrer(Image photo, String nom, String texte, Duration duree, Runnable auClic) {
        if (support == null || fenetre.isFocused()) return;
        fermer();
        Label titre = new Label(nom);
        titre.getStyleClass().add("nom");
        Label detail = new Label();
        Emojis.ecrire(detail, texte.replaceAll("\\s+", " "), 260, 70);
        detail.getStyleClass().add("sous-titre");
        VBox lignes = new VBox(2, titre, detail);
        lignes.setAlignment(Pos.CENTER_LEFT);
        ImageView avatar = new ImageView(photo);
        avatar.setFitWidth(44);
        avatar.setFitHeight(44);
        HBox racine = new HBox(12, avatar, lignes);
        racine.setAlignment(Pos.CENTER_LEFT);
        racine.getStyleClass().addAll("root", "notification");
        racine.getStylesheets().add(Navigation.class.getResource("css/style.css").toExternalForm());
        racine.setPrefWidth(LARGEUR);
        racine.setMaxWidth(LARGEUR);
        racine.setOnMouseClicked(e -> {
            fermer();
            fenetre.setIconified(false);
            fenetre.toFront();
            fenetre.requestFocus();
            auClic.run();
        });
        carte = new Popup();
        carte.getContent().add(racine);
        carte.show(support);
        Rectangle2D ecran = Screen.getPrimary().getVisualBounds();
        carte.setX(ecran.getMaxX() - carte.getWidth() - MARGE);
        carte.setY(ecran.getMaxY() - carte.getHeight() - MARGE);
        fin = new PauseTransition(duree);
        fin.setOnFinished(e -> fermer());
        fin.play();
    }

    public void fermer() {
        if (fin != null) fin.stop();
        if (carte != null) carte.hide();
        carte = null;
    }
}

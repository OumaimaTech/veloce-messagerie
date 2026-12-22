package ma.ensi.messagerie.client.ui.composant;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import ma.ensi.messagerie.client.ui.Textures;
import ma.ensi.messagerie.client.facade.Contact;

import java.util.function.Function;
import java.util.function.Predicate;

/** Une ligne de la liste des contacts : avatar, nom, aperçu ou « en train d'écrire… », heure et badge de non-lus. */
public class CelluleContact extends ListCell<Contact> {

    private final Function<String, Integer> nonLus;
    private final Function<String, String> apercu;
    private final Predicate<String> ecrit;
    private final Function<String, String> heureDernier;
    private final Label heure = new Label();

    private final ImageView avatar = new ImageView();
    private final Circle point = new Circle(6);
    private final Label nom = new Label();
    private final Label sousTitre = new Label();
    private final Label badge = new Label();
    private final HBox ligne;

    public CelluleContact(Function<String, Integer> nonLus, Function<String, String> apercu,
                          Predicate<String> ecrit, Function<String, String> heureDernier) {
        this.nonLus = nonLus;
        this.apercu = apercu;
        this.ecrit = ecrit;
        this.heureDernier = heureDernier;

        avatar.setFitWidth(42);
        avatar.setFitHeight(42);
        point.getStyleClass().add("point-presence");
        StackPane.setAlignment(point, Pos.BOTTOM_RIGHT);
        StackPane cadre = new StackPane(avatar, point);
        cadre.setMaxSize(42, 42);

        nom.getStyleClass().add("nom");
        sousTitre.getStyleClass().add("apercu");
        sousTitre.setMaxWidth(170);
        VBox textes = new VBox(2, nom, sousTitre);

        Region espace = new Region();
        HBox.setHgrow(espace, Priority.ALWAYS);
        badge.getStyleClass().add("badge");
        heure.getStyleClass().add("heure-contact");
        VBox droite = new VBox(4, heure, badge);
        droite.setAlignment(Pos.TOP_RIGHT);

        ligne = new HBox(12, cadre, textes, espace, droite);
        ligne.setAlignment(Pos.CENTER_LEFT);
        setText(null);
    }

    @Override
    protected void updateItem(Contact c, boolean vide) {
        super.updateItem(c, vide);
        if (vide || c == null) {
            setGraphic(null);
            return;
        }
        avatar.setImage(Textures.avatar(c.nomComplet(), 84));
        point.setVisible(c.enLigne());
        nom.setText(c.nomComplet());
        String dernier = apercu.apply(c.nomUtilisateur());
        boolean ecritMaintenant = ecrit.test(c.nomUtilisateur());
        sousTitre.getStyleClass().remove("apercu-ecrit");
        if (ecritMaintenant) {
            sousTitre.setText("en train d'écrire…");
            sousTitre.getStyleClass().add("apercu-ecrit");
        } else {
            sousTitre.setText(dernier != null ? dernier : (c.enLigne() ? "en ligne" : "hors ligne"));
        }
        int n = nonLus.apply(c.nomUtilisateur());
        heure.setText(heureDernier.apply(c.nomUtilisateur()));
        heure.getStyleClass().remove("heure-non-lu");
        if (n > 0) heure.getStyleClass().add("heure-non-lu");
        badge.setText(String.valueOf(n));
        badge.setVisible(n > 0);
        setGraphic(ligne);
    }
}

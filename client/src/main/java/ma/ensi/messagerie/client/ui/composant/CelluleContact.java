package ma.ensi.messagerie.client.ui.composant;

import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.client.ui.Emojis;

/** Une ligne de la liste des discussions : avatar, nom, aperçu ou « en train d'écrire… », heure et badge de non-lus. */
public class CelluleContact extends ListCell<Contact> {

    /** Ce que la cellule affiche, à part le contact lui-même. */
    public interface Source {
        int nonLus(String conversation);

        /** Vrai si l'utilisateur l'a lui-même marquée comme non lue. */
        boolean marqueeNonLue(String conversation);

        String apercu(String conversation);

        String heureDernier(String conversation);

        boolean ecrit(String conversation);

        Image avatar(String conversation, int taille);

        ContextMenu menu(Contact contact);

        boolean modeSelection();

        boolean estSelectionnee(String conversation);

        void basculerSelection(String conversation);
    }

    private final Source source;
    private final CheckBox coche = new CheckBox();
    private final ImageView avatar = new ImageView();
    private final Circle point = new Circle(6);
    private final Label nom = new Label();
    private final Label sousTitre = new Label();
    private final Label heure = new Label();
    private final Label badge = new Label();
    private final HBox ligne;

    public CelluleContact(Source source) {
        this.source = source;
        avatar.setFitWidth(42);
        avatar.setFitHeight(42);
        point.getStyleClass().add("point-presence");
        StackPane.setAlignment(point, Pos.BOTTOM_RIGHT);
        StackPane cadre = new StackPane(avatar, point);
        cadre.setMinSize(42, 42);
        cadre.setMaxSize(42, 42);

        nom.getStyleClass().add("nom");
        nom.setMaxWidth(180);
        sousTitre.getStyleClass().add("apercu");
        sousTitre.setMaxWidth(180);
        VBox textes = new VBox(2, nom, sousTitre);

        Region espace = new Region();
        HBox.setHgrow(espace, Priority.ALWAYS);
        badge.getStyleClass().add("badge");
        heure.getStyleClass().add("heure-contact");
        heure.setMinWidth(Region.USE_PREF_SIZE);
        VBox droite = new VBox(4, heure, badge);
        droite.setAlignment(Pos.TOP_RIGHT);

        // Toute la ligne est cliquable : la case ne fait qu'afficher l'état.
        coche.setMouseTransparent(true);
        coche.setFocusTraversable(false);
        ligne = new HBox(12, coche, cadre, textes, espace, droite);
        ligne.setAlignment(Pos.CENTER_LEFT);
        setText(null);
        // La ligne suit la largeur de la liste au lieu de faire apparaître une barre horizontale.
        setPrefWidth(0);
        textes.setMinWidth(0);
        setOnMouseClicked(e -> {
            if (!isEmpty() && source.modeSelection()) source.basculerSelection(getItem().nomUtilisateur());
        });
        setOnContextMenuRequested(e -> {
            if (!isEmpty()) source.menu(getItem()).show(this, e.getScreenX(), e.getScreenY());
        });
    }

    @Override
    protected void updateItem(Contact c, boolean vide) {
        super.updateItem(c, vide);
        if (vide || c == null) {
            setGraphic(null);
            return;
        }
        String id = c.nomUtilisateur();
        coche.setVisible(source.modeSelection());
        coche.setManaged(source.modeSelection());
        coche.setSelected(source.estSelectionnee(id));
        avatar.setImage(source.avatar(id, 84));
        point.setVisible(c.enLigne());
        nom.setText(c.nomComplet());
        sousTitre.getStyleClass().remove("apercu-ecrit");
        if (source.ecrit(id)) {
            sousTitre.setGraphic(null);
            sousTitre.setText("en train d'écrire…");
            sousTitre.getStyleClass().add("apercu-ecrit");
        } else {
            String dernier = source.apercu(id);
            Emojis.ecrire(sousTitre, dernier != null ? dernier.replaceAll("\\s+", " ")
                    : MessageChat.estGroupe(id) ? "Nouveau groupe" : c.enLigne() ? "en ligne" : "hors ligne", 180, 26);
        }
        int n = source.nonLus(id);
        boolean aLire = n > 0 || source.marqueeNonLue(id);
        heure.setText(source.heureDernier(id));
        heure.getStyleClass().remove("heure-non-lu");
        if (aLire) heure.getStyleClass().add("heure-non-lu");
        badge.setText(n > 0 ? String.valueOf(n) : " ");
        badge.setVisible(aLire);
        setGraphic(ligne);
    }
}

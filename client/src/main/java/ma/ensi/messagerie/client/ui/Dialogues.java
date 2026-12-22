package ma.ensi.messagerie.client.ui;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.CheckBoxListCell;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.Discussion;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.commun.protocole.Commande.ActionGroupe;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Petites fenêtres de choix, posées sur la fenêtre principale. */
public final class Dialogues {

    public record NouveauGroupe(String nom, List<String> membres) {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());

    private final Navigation nav;

    public Dialogues(Navigation nav) {
        this.nav = nav;
    }

    private <T> Dialog<T> dialogue(String titre, Node contenu, ButtonType... boutons) {
        Dialog<T> d = new Dialog<>();
        d.initOwner(nav.stage());
        d.setTitle(titre + " · Veloce");
        Label entete = new Label(titre);
        entete.getStyleClass().add("titre-dialogue");
        VBox corps = new VBox(12, entete, contenu);
        corps.setPrefWidth(380);
        VBox.setVgrow(contenu, Priority.ALWAYS);
        d.getDialogPane().getStylesheets().add(Navigation.class.getResource("css/style.css").toExternalForm());
        d.getDialogPane().setContent(corps);
        d.getDialogPane().getButtonTypes().addAll(boutons);
        return d;
    }

    private static ButtonType valider(String texte) {
        return new ButtonType(texte, ButtonBar.ButtonData.OK_DONE);
    }

    private static ButtonType annuler() {
        return new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
    }

    public boolean confirmer(String titre, String question, String action) {
        Label texte = new Label(question);
        texte.setWrapText(true);
        ButtonType oui = valider(action);
        return this.<ButtonType>dialogue(titre, texte, oui, annuler()).showAndWait().filter(b -> b == oui).isPresent();
    }

    public Optional<String> demanderTexte(String titre, String aide, String valeur, String action) {
        TextField champ = new TextField(valeur);
        champ.setPromptText(aide);
        ButtonType ok = valider(action);
        Dialog<String> d = dialogue(titre, champ, ok, annuler());
        d.getDialogPane().lookupButton(ok).disableProperty().bind(champ.textProperty().map(String::isBlank));
        d.setResultConverter(b -> b == ok ? champ.getText().strip() : null);
        d.setOnShown(e -> champ.requestFocus());
        return d.showAndWait();
    }

    /** Liste à cocher avec un champ de recherche. */
    private static final class ListeACocher extends VBox {
        private final Map<String, BooleanProperty> coches = new HashMap<>();
        private final BooleanProperty auMoinsUn = new SimpleBooleanProperty();

        ListeACocher(List<Contact> contacts) {
            super(8);
            FilteredList<Contact> visibles = new FilteredList<>(FXCollections.observableArrayList(contacts));
            TextField recherche = new TextField();
            recherche.setPromptText("Rechercher");
            recherche.textProperty().addListener((o, a, t) -> visibles.setPredicate(
                    c -> c.nomComplet().toLowerCase().contains(t.toLowerCase().strip())));
            for (Contact c : contacts) {
                BooleanProperty p = new SimpleBooleanProperty();
                p.addListener((o, a, n) -> auMoinsUn.set(!choisis().isEmpty()));
                coches.put(c.nomUtilisateur(), p);
            }
            ListView<Contact> liste = new ListView<>(visibles);
            liste.setPlaceholder(new Label("Aucun contact"));
            liste.setPrefHeight(260);
            liste.setCellFactory(CheckBoxListCell.forListView(c -> coches.get(c.nomUtilisateur()), new StringConverter<>() {
                @Override public String toString(Contact c) { return c == null ? "" : c.nomComplet(); }
                @Override public Contact fromString(String s) { return null; }
            }));
            getChildren().addAll(recherche, liste);
        }

        List<String> choisis() {
            return coches.entrySet().stream().filter(e -> e.getValue().get()).map(Map.Entry::getKey).toList();
        }
    }

    public Optional<List<String>> choisirPlusieurs(String titre, List<Contact> contacts, String action) {
        ListeACocher liste = new ListeACocher(contacts);
        ButtonType ok = valider(action);
        Dialog<List<String>> d = dialogue(titre, liste, ok, annuler());
        d.getDialogPane().lookupButton(ok).disableProperty().bind(liste.auMoinsUn.not());
        d.setResultConverter(b -> b == ok ? liste.choisis() : null);
        return d.showAndWait();
    }

    public Optional<NouveauGroupe> nouveauGroupe(List<Contact> contacts) {
        TextField nom = new TextField();
        nom.setPromptText("Nom du groupe");
        ListeACocher liste = new ListeACocher(contacts);
        ButtonType ok = valider("Créer");
        Dialog<NouveauGroupe> d = dialogue("Nouveau groupe", new VBox(12, nom, liste), ok, annuler());
        d.getDialogPane().lookupButton(ok).disableProperty()
                .bind(liste.auMoinsUn.not().or(javafx.beans.binding.Bindings.createBooleanBinding(
                        () -> nom.getText().isBlank(), nom.textProperty())));
        d.setResultConverter(b -> b == ok ? new NouveauGroupe(nom.getText().strip(), liste.choisis()) : null);
        d.setOnShown(e -> nom.requestFocus());
        return d.showAndWait();
    }

    public Optional<Contact> choisirContact(String titre, List<Contact> contacts) {
        ListView<Contact> liste = new ListView<>(FXCollections.observableArrayList(contacts));
        liste.setPlaceholder(new Label("Aucun contact"));
        liste.setPrefHeight(280);
        liste.setCellFactory(l -> new ListCell<>() {
            @Override
            protected void updateItem(Contact c, boolean vide) {
                super.updateItem(c, vide);
                setText(vide || c == null ? null : c.nomComplet());
            }
        });
        ButtonType ok = valider("Envoyer");
        Dialog<Contact> d = dialogue(titre, liste, ok, annuler());
        d.getDialogPane().lookupButton(ok).disableProperty()
                .bind(liste.getSelectionModel().selectedItemProperty().isNull());
        d.setResultConverter(b -> b == ok ? liste.getSelectionModel().getSelectedItem() : null);
        return d.showAndWait();
    }

    /** @return le message choisi, à montrer dans sa discussion */
    public Optional<MessageChat> choisirMessage(String titre, List<MessageChat> messages, String siVide) {
        ListView<MessageChat> liste = new ListView<>(FXCollections.observableArrayList(messages));
        liste.setPlaceholder(new Label(siVide));
        liste.setPrefHeight(340);
        liste.setCellFactory(l -> new CelluleMessage(nav));
        ButtonType fermer = new ButtonType("Fermer", ButtonBar.ButtonData.CANCEL_CLOSE);
        Dialog<MessageChat> d = dialogue(titre, liste, fermer);
        liste.getSelectionModel().selectedItemProperty().addListener((o, a, m) -> {
            if (m != null) d.setResult(m);
        });
        d.setResultConverter(b -> null);
        return d.showAndWait();
    }

    /** Un message hors de sa discussion : où, quand et quoi. */
    public static final class CelluleMessage extends ListCell<MessageChat> {
        private final Navigation nav;
        private final Label ou = new Label();
        private final Label quand = new Label();
        private final Label quoi = new Label();
        private final VBox bloc;

        public CelluleMessage(Navigation nav) {
            this.nav = nav;
            ou.getStyleClass().add("nom-resultat");
            quand.getStyleClass().add("heure-contact");
            quand.setMinWidth(Region.USE_PREF_SIZE);
            quoi.getStyleClass().add("apercu");
            quoi.setMaxWidth(270);
            Region espace = new Region();
            HBox.setHgrow(espace, Priority.ALWAYS);
            bloc = new VBox(2, new HBox(8, ou, espace, quand), quoi);
        }

        @Override
        protected void updateItem(MessageChat m, boolean vide) {
            super.updateItem(m, vide);
            if (vide || m == null) {
                setGraphic(null);
                return;
            }
            String moi = nav.moi().nomUtilisateur();
            ou.setText(nav.nomDe(m.conversation(moi)));
            quand.setText(DATE.format(m.date()));
            Emojis.ecrire(quoi, (m.expediteur().equals(moi) ? "Toi" : nav.nomDe(m.expediteur())) + " : "
                    + m.resume().replaceAll("\\s+", " "), 270, 40);
            setGraphic(bloc);
        }
    }

    /** Membres du groupe ; seul l'administrateur peut les modifier. */
    public void infosGroupe(Discussion d, List<Contact> contacts) {
        String moi = nav.moi().nomUtilisateur();
        String id = d.contact().nomUtilisateur();
        boolean admin = d.groupe().administrateur().equals(moi);
        List<UtilisateurConnecte> membres = d.groupe().membres();

        VBox liste = new VBox(8);
        ScrollPane defilement = new ScrollPane(liste);
        defilement.setFitToWidth(true);
        defilement.setPrefHeight(230);
        HBox boutons = new HBox(8);
        VBox contenu = new VBox(12, new Label(membres.size() + " membres"), defilement, boutons);
        Dialog<Void> fenetre = dialogue(d.contact().nomComplet(), contenu,
                new ButtonType("Fermer", ButtonBar.ButtonData.CANCEL_CLOSE));

        for (UtilisateurConnecte m : membres) {
            ImageView avatar = new ImageView(nav.avatar(m.nomUtilisateur(), 64));
            avatar.setFitWidth(32);
            avatar.setFitHeight(32);
            Label nom = new Label(m.nomUtilisateur().equals(moi) ? "Toi" : m.nomComplet());
            Region espace = new Region();
            HBox.setHgrow(espace, Priority.ALWAYS);
            HBox ligne = new HBox(10, avatar, nom, espace);
            ligne.setAlignment(Pos.CENTER_LEFT);
            if (m.nomUtilisateur().equals(d.groupe().administrateur())) {
                Label role = new Label("Administrateur");
                role.getStyleClass().add("mention");
                ligne.getChildren().add(role);
            } else if (admin) {
                ligne.getChildren().add(petitBouton("Retirer", "bouton-danger", () -> {
                    nav.service().modifierGroupe(id, ActionGroupe.RETIRER, m.nomUtilisateur());
                    liste.getChildren().remove(ligne);
                }));
            }
            liste.getChildren().add(ligne);
        }
        if (admin) {
            boutons.getChildren().addAll(
                    petitBouton("Renommer", "bouton-secondaire", () -> demanderTexte("Renommer le groupe", "Nom du groupe",
                            d.contact().nomComplet(), "Renommer").ifPresent(nom -> {
                        nav.service().modifierGroupe(id, ActionGroupe.RENOMMER, nom);
                        fenetre.close();
                    })),
                    petitBouton("Ajouter", "bouton-secondaire", () -> {
                        List<Contact> autres = contacts.stream().filter(c -> membres.stream()
                                .noneMatch(m -> m.nomUtilisateur().equals(c.nomUtilisateur()))).toList();
                        choisirPlusieurs("Ajouter des membres", autres, "Ajouter").ifPresent(noms -> {
                            noms.forEach(n -> nav.service().modifierGroupe(id, ActionGroupe.AJOUTER, n));
                            fenetre.close();
                        });
                    }),
                    petitBouton("Supprimer", "bouton-danger", () -> {
                        if (confirmer("Supprimer le groupe", "Le groupe et tous ses messages seront supprimés"
                                + " pour tous les membres. C'est définitif.", "Supprimer")) {
                            nav.service().modifierGroupe(id, ActionGroupe.SUPPRIMER, "");
                            fenetre.close();
                        }
                    }));
        } else {
            boutons.getChildren().add(petitBouton("Quitter le groupe", "bouton-danger", () -> {
                if (confirmer("Quitter le groupe", "Tu ne recevras plus les messages de « "
                        + d.contact().nomComplet() + " ».", "Quitter")) {
                    nav.service().modifierGroupe(id, ActionGroupe.QUITTER, "");
                    fenetre.close();
                }
            }));
        }
        fenetre.setResultConverter(b -> null);
        fenetre.showAndWait();
    }

    private static Button petitBouton(String texte, String style, Runnable action) {
        Button b = new Button(texte);
        b.getStyleClass().addAll(style, "petit-bouton");
        b.setOnAction(e -> action.run());
        return b;
    }

    public void voirImage(Image image, String nom, Runnable enregistrer) {
        var ecran = Screen.getPrimary().getVisualBounds();
        ImageView vue = new ImageView(image);
        vue.setPreserveRatio(true);
        vue.setFitWidth(Math.min(image.getWidth(), ecran.getWidth() * 0.7));
        vue.setFitHeight(Math.min(image.getHeight(), ecran.getHeight() * 0.7));
        Button bouton = petitBouton("Enregistrer", "bouton-principal", enregistrer);
        StackPane.setAlignment(bouton, Pos.BOTTOM_RIGHT);
        StackPane racine = new StackPane(vue, bouton);
        racine.getStyleClass().add("visionneuse");
        Stage s = new Stage();
        s.initOwner(nav.stage());
        s.setTitle(nom + " · Veloce");
        s.getIcons().add(Textures.icone());
        s.setScene(nav.scene(racine, vue.getLayoutBounds().getWidth() + 40, vue.getLayoutBounds().getHeight() + 40));
        s.show();
    }
}

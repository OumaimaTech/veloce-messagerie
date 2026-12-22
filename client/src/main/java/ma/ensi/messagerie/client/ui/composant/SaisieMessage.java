package ma.ensi.messagerie.client.ui.composant;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.client.ui.Emojis;
import ma.ensi.messagerie.client.ui.MessageVocal;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;

import javax.sound.sampled.LineUnavailableException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

/** Bas de la conversation : texte, émojis, pièces jointes, message vocal et réponse en cours. */
public class SaisieMessage extends VBox {

    public interface Actions {
        /** @param fichier pièce jointe ou null ; @param reponseA message cité ou null */
        void envoyer(String texte, DonneesFichier fichier, MessageChat reponseA);

        void partagerContact(MessageChat reponseA);

        void frappe(String texte);

        void informer(String texte);

        boolean enAppel();
    }

    public static final String[] EMOJIS = ("😀 😃 😄 😁 😅 😂 😊 😇 😉 😍 😘 😋 😜 😎 😏 😒 😔 😢 😭 😤 😡 😱 😮 😴 😷 🤔 "
            + "👍 👎 👌 ✌ 👏 🙏 💪 👋 ❤ 💔 🔥 🎉 🎂 🎁 ⚽ 🎮 🎵 📚 💻 📱 ✅ ❌ ⭐ ☀ 🌙 ☕ 🍕 🚗 ✈ 🏠").split(" ");
    private static final DateTimeFormatter NOM_VOCAL = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private Actions actions;
    private MessageChat reponseA;
    private final TextField champ = new TextField();
    private final HBox bandeauReponse = new HBox(10);
    private final Label auteurReponse = new Label();
    private final Label extraitReponse = new Label();
    private final HBox ligneTexte;
    private final HBox ligneVocal;
    private final Label duree = new Label();
    private final ContextMenu menuEmojis = grilleEmojis(e -> {
        champ.requestFocus();
        champ.insertText(champ.getCaretPosition(), e);
    });
    private MessageVocal enregistrement;
    private Timeline chrono;
    private int secondes;

    public SaisieMessage() {
        getStyleClass().add("saisie");
        setSpacing(8);

        auteurReponse.getStyleClass().add("auteur-reponse");
        extraitReponse.getStyleClass().add("mention");
        VBox cite = new VBox(1, auteurReponse, extraitReponse);
        cite.setMinWidth(0);
        HBox.setHgrow(cite, Priority.ALWAYS);
        bandeauReponse.getChildren().addAll(cite, icone("✕", "Annuler la réponse", this::annulerReponse));
        bandeauReponse.setAlignment(Pos.CENTER_LEFT);
        bandeauReponse.getStyleClass().add("bandeau-reponse");
        annulerReponse();

        champ.setPromptText("Écris un message");
        HBox.setHgrow(champ, Priority.ALWAYS);
        champ.setOnAction(e -> envoyerTexte());
        champ.textProperty().addListener((o, a, t) -> actions.frappe(t));

        Button emoji = icone("", "Émojis", null);
        Emojis.poser(emoji, "😊", 22);
        emoji.setOnAction(e -> menuEmojis.show(emoji, Side.TOP, 0, 0));
        Button joindre = icone("📎", "Joindre", null);
        joindre.setOnAction(e -> menuJoindre().show(joindre, Side.TOP, 0, 0));
        Button micro = icone("", "Message vocal", this::demarrerVocal);
        micro.setGraphic(dessinMicro());
        Button envoyer = new Button("Envoyer");
        envoyer.getStyleClass().add("bouton-principal");
        envoyer.setMinWidth(Region.USE_PREF_SIZE);
        envoyer.setOnAction(e -> envoyerTexte());
        ligneTexte = new HBox(6, emoji, joindre, champ, micro, envoyer);
        ligneTexte.setAlignment(Pos.CENTER_LEFT);

        Label rouge = new Label("●");
        rouge.getStyleClass().add("erreur");
        Region espace = new Region();
        HBox.setHgrow(espace, Priority.ALWAYS);
        Button annuler = new Button("Annuler");
        annuler.getStyleClass().add("bouton-danger");
        annuler.setOnAction(e -> annulerVocal());
        Button envoyerVocal = new Button("Envoyer le vocal");
        envoyerVocal.getStyleClass().add("bouton-principal");
        envoyerVocal.setOnAction(e -> envoyerVocal());
        ligneVocal = new HBox(10, rouge, duree, espace, annuler, envoyerVocal);
        ligneVocal.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(bandeauReponse, ligneTexte);
    }

    public void setActions(Actions actions) {
        this.actions = actions;
    }

    public void prendreLeClavier() {
        champ.requestFocus();
    }

    /** Utilisé par les captures d'écran. */
    public void ecrire(String texte) {
        champ.setText(texte);
        envoyerTexte();
    }

    public void repondre(MessageChat m, String auteur) {
        reponseA = m;
        auteurReponse.setText("Réponse à " + auteur);
        Emojis.ecrire(extraitReponse, m.resume().replaceAll("\\s+", " "), 600, 80);
        bandeauReponse.setVisible(true);
        bandeauReponse.setManaged(true);
        champ.requestFocus();
    }

    /** À appeler quand on change de discussion. */
    public void reinitialiser() {
        annulerReponse();
        annulerVocal();
    }

    private void annulerReponse() {
        reponseA = null;
        bandeauReponse.setVisible(false);
        bandeauReponse.setManaged(false);
    }

    private MessageChat prendreReponse() {
        MessageChat m = reponseA;
        annulerReponse();
        return m;
    }

    private void envoyerTexte() {
        String texte = champ.getText().trim();
        if (texte.isEmpty()) return;
        champ.clear();
        actions.envoyer(texte, null, prendreReponse());
    }

    // ---- Pièces jointes ----

    private ContextMenu menuJoindre() {
        MenuItem photo = new MenuItem("Photo");
        photo.setOnAction(e -> joindre(true));
        MenuItem document = new MenuItem("Document");
        document.setOnAction(e -> joindre(false));
        MenuItem contact = new MenuItem("Contact");
        contact.setOnAction(e -> actions.partagerContact(prendreReponse()));
        return new ContextMenu(photo, document, contact);
    }

    private void joindre(boolean photo) {
        FileChooser choix = new FileChooser();
        choix.setTitle(photo ? "Choisir une photo" : "Choisir un document");
        if (photo) {
            choix.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images",
                    "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"));
        }
        File f = choix.showOpenDialog(getScene().getWindow());
        if (f != null) envoyerFichier(f);
    }

    /** Le texte déjà écrit devient la légende du fichier. */
    void envoyerFichier(File f) {
        try {
            long taille = Files.size(f.toPath());
            if (taille == 0 || taille > ConstantesProtocole.TAILLE_MAX_FICHIER) {
                actions.informer(taille == 0 ? "Ce fichier est vide."
                        : "Fichier trop gros : 10 Mo au maximum.");
                return;
            }
            String type = Files.probeContentType(f.toPath());
            // Seuls les messages enregistrés ici sont lus dans la bulle ; un autre son reste un document.
            if (type == null || type.startsWith("audio/")) type = "application/octet-stream";
            DonneesFichier fichier = new DonneesFichier(f.getName(), type, Files.readAllBytes(f.toPath()));
            String legende = champ.getText().trim();
            champ.clear();
            actions.envoyer(legende, fichier, prendreReponse());
        } catch (IOException e) {
            actions.informer("Fichier illisible : " + f.getName());
        }
    }

    // ---- Message vocal ----

    private void demarrerVocal() {
        if (actions.enAppel()) {
            actions.informer("Le micro est utilisé par l'appel en cours.");
            return;
        }
        MessageVocal nouveau = new MessageVocal();
        try {
            nouveau.demarrer();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            actions.informer("Micro indisponible. Vérifie qu'il est branché et autorisé dans Windows.");
            return;
        }
        MessageVocal.stopper();
        enregistrement = nouveau;
        secondes = 0;
        duree.setText("Enregistrement 0:00");
        chrono = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            duree.setText("Enregistrement " + MessageVocal.enMinutes(++secondes));
            if (secondes >= MessageVocal.DUREE_MAX_S) envoyerVocal();
        }));
        chrono.setCycleCount(Timeline.INDEFINITE);
        chrono.play();
        getChildren().set(1, ligneVocal);
    }

    private byte[] finirVocal() {
        if (enregistrement == null) return new byte[0];
        chrono.stop();
        byte[] wav = enregistrement.arreter();
        enregistrement = null;
        getChildren().set(1, ligneTexte);
        return wav;
    }

    private void annulerVocal() {
        finirVocal();
    }

    private void envoyerVocal() {
        byte[] wav = finirVocal();
        if (wav.length == 0) {
            actions.informer("Rien n'a été enregistré.");
            return;
        }
        String nom = "vocal-" + NOM_VOCAL.format(LocalDateTime.now()) + ".wav";
        actions.envoyer("", new DonneesFichier(nom, MessageVocal.TYPE, wav), prendreReponse());
    }

    /** Dessiné ici, car l'émoji micro est peu reconnaissable en noir et blanc. */
    private static SVGPath dessinMicro() {
        SVGPath micro = new SVGPath();
        micro.setContent("M9 1a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z"
                + "M3 8.5h1.6a4.4 4.4 0 0 0 8.8 0H15a6 6 0 0 1-5.2 5.9V17H8.2v-2.6A6 6 0 0 1 3 8.5z");
        micro.getStyleClass().add("dessin-micro");
        return micro;
    }

    // ---- Émojis ----

    private static Button icone(String texte, String aide, Runnable action) {
        Button b = new Button(texte);
        b.getStyleClass().add("bouton-icone");
        b.setTooltip(new Tooltip(aide));
        b.setMinWidth(Region.USE_PREF_SIZE);
        if (action != null) b.setOnAction(e -> action.run());
        return b;
    }

    private static ContextMenu grilleEmojis(Consumer<String> choix) {
        FlowPane grille = new FlowPane(2, 2);
        grille.setPrefWrapLength(330);
        for (String e : EMOJIS) grille.getChildren().add(boutonEmoji(e, choix));
        CustomMenuItem item = new CustomMenuItem(grille, false);
        item.getStyleClass().add("menu-emojis");
        return new ContextMenu(item);
    }

    public static Node boutonEmoji(String emoji, Consumer<String> choix) {
        Button b = new Button();
        Emojis.poser(b, emoji, 26);
        b.setAccessibleText(emoji);
        b.getStyleClass().add("bouton-emoji");
        b.setOnAction(e -> choix.accept(emoji));
        return b;
    }
}

package ma.ensi.messagerie.client.ui.composant;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.client.ui.Emojis;
import ma.ensi.messagerie.client.ui.MessageVocal;
import ma.ensi.messagerie.commun.protocole.DetailsMessage;
import ma.ensi.messagerie.commun.protocole.DonneesPiece;

import java.io.ByteArrayInputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Une bulle de chat : à droite en bleu pour mes messages, à gauche en blanc pour les autres.
 * La première bulle d'une série a une petite pointe vers l'expéditeur.
 */
public class BulleMessage extends HBox {

    /** Ce que la bulle demande à l'écran qui l'affiche. */
    public interface Actions {
        String nomDe(String nomUtilisateur);

        Image avatar(String nomUtilisateur, int taille);

        ContextMenu menu(MessageChat message);

        /** Contenu de la pièce jointe, demandé au serveur si besoin. */
        CompletableFuture<byte[]> contenu(MessageChat message);

        void enregistrer(MessageChat message);

        void voirImage(MessageChat message, Image image);

        /** Lit le message vocal, ou l'arrête s'il était en cours ; {@code enLecture} suit l'état. */
        void lire(MessageChat message, Button bouton);

        void allerA(String messageId);

        void ouvrirDiscussion(String nomUtilisateur, String nomComplet);
    }

    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final double POINTE = 8;
    private static final double LARGEUR_IMAGE = 280;

    private MessageChat message;
    private final boolean deMoi;
    private final Actions actions;
    private final Label transfere = new Label("↪ Transféré");
    private final VBox citation = new VBox(1);
    private final StackPane piece = new StackPane();
    private final Label texte = new Label();
    private final Label marques = new Label();
    private final Label heure = new Label();
    private final Label coches = new Label();
    private final Label options = new Label("▾");
    private final Label reactions = new Label();
    private final VBox bulle;

    /** @param auteur nom à afficher au-dessus du message, ou null */
    public BulleMessage(MessageChat message, boolean deMoi, boolean debutSerie, String auteur, Actions actions) {
        this.message = message;
        this.deMoi = deMoi;
        this.actions = actions;

        texte.setWrapText(true);
        texte.getStyleClass().add("texte-bulle");
        transfere.getStyleClass().addAll("meta", "transfere");
        citation.getStyleClass().add("citation");
        citation.setOnMouseClicked(e -> actions.allerA(String.valueOf(this.message.details().reponseA())));
        for (Label l : new Label[]{marques, heure, coches, options}) l.getStyleClass().add("meta");
        coches.getStyleClass().add("coches");
        options.getStyleClass().add("options-bulle");
        options.setVisible(false);
        HBox meta = new HBox(4, options, marques, heure);
        if (deMoi) meta.getChildren().add(coches);
        meta.setAlignment(Pos.CENTER_RIGHT);

        bulle = new VBox(3);
        if (auteur != null) {
            Label nom = new Label(auteur);
            nom.getStyleClass().add("auteur-bulle");
            bulle.getChildren().add(nom);
        }
        bulle.getChildren().addAll(transfere, citation, piece, texte, meta);
        bulle.getStyleClass().addAll("bulle", deMoi ? "bulle-moi" : "bulle-autre");
        if (debutSerie) bulle.getStyleClass().add(deMoi ? "debut-moi" : "debut-autre");
        bulle.setMaxWidth(440);
        bulle.setMinWidth(Region.USE_PREF_SIZE);
        bulle.setOnMouseEntered(e -> options.setVisible(true));
        bulle.setOnMouseExited(e -> options.setVisible(false));
        options.setOnMouseClicked(e -> actions.menu(this.message).show(options, e.getScreenX(), e.getScreenY()));
        bulle.setOnContextMenuRequested(e -> actions.menu(this.message).show(bulle, e.getScreenX(), e.getScreenY()));

        reactions.getStyleClass().add("reactions");
        VBox colonne = new VBox(2, bulle, reactions);
        colonne.setAlignment(deMoi ? Pos.TOP_RIGHT : Pos.TOP_LEFT);
        colonne.setFillWidth(false);

        Region pointe = debutSerie ? pointe() : espace();
        if (deMoi) getChildren().addAll(colonne, pointe);
        else getChildren().addAll(pointe, colonne);
        setAlignment(deMoi ? Pos.TOP_RIGHT : Pos.TOP_LEFT);
        setPadding(new Insets(debutSerie ? 6 : 0, 0, 0, 0));
        actualiser();
    }

    private Region pointe() {
        Polygon p = deMoi
                ? new Polygon(0, 0, POINTE, 0, 0, POINTE + 2)
                : new Polygon(0, 0, POINTE, 0, POINTE, POINTE + 2);
        p.getStyleClass().add(deMoi ? "pointe-moi" : "pointe-autre");
        HBox boite = new HBox(p);
        boite.setMinWidth(POINTE);
        boite.setMaxWidth(POINTE);
        return boite;
    }

    private static Region espace() {
        Region r = new Region();
        r.setMinWidth(POINTE);
        r.setMaxWidth(POINTE);
        return r;
    }

    public MessageChat message() {
        return message;
    }

    public void setMessage(MessageChat nouveau) {
        message = nouveau;
        actualiser();
    }

    /** Attire l'œil sur le message quand on y arrive par une recherche ou une citation. */
    public void surligner(boolean actif) {
        bulle.getStyleClass().remove("bulle-cible");
        if (actif) bulle.getStyleClass().add("bulle-cible");
    }

    private static void afficher(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    private void actualiser() {
        MessageChat.Statut statut = message.statut();
        DetailsMessage d = message.details();
        boolean supprime = message.estSupprime();
        heure.setText(HEURE.format(message.date()));
        afficher(transfere, d.transfere());
        afficher(citation, d.reponseA() != 0);
        if (d.reponseA() != 0) {
            Label auteur = new Label(actions.nomDe(d.auteurReponse()));
            auteur.getStyleClass().add("auteur-citation");
            Label extrait = new Label();
            Emojis.ecrire(extrait, d.extraitReponse().replaceAll("\\s+", " "), 380, 55);
            extrait.getStyleClass().add("extrait-citation");
            extrait.setMaxWidth(380);
            citation.getChildren().setAll(auteur, extrait);
        }
        boolean aPiece = d.piece() != null || !d.contact().isEmpty();
        afficher(piece, aPiece);
        // La pièce ne change jamais : la garder évite de recharger l'image à chaque accusé.
        if (!aPiece) piece.getChildren().clear();
        else if (piece.getChildren().isEmpty()) piece.getChildren().add(d.piece() == null ? carteContact() : nouvellePiece(d.piece()));

        Emojis.ecrire(texte, !supprime ? message.texte()
                : deMoi ? "Tu as supprimé ce message" : "Ce message a été supprimé", 410);
        afficher(texte, supprime || d.contact().isEmpty() && !message.texte().isEmpty());
        texte.getStyleClass().remove("texte-supprime");
        if (supprime) texte.getStyleClass().add("texte-supprime");

        marques.setText((d.epingle() ? "📌" : "") + (d.etoile() ? "★" : ""));
        afficher(marques, d.epingle() || d.etoile());
        actualiserReactions(d);
        if (deMoi) actualiserCoches(statut);
    }

    private void actualiserReactions(DetailsMessage d) {
        afficher(reactions, !d.reactions().isEmpty());
        if (d.reactions().isEmpty()) return;
        Map<String, Integer> nombres = new LinkedHashMap<>();
        d.reactions().forEach(r -> nombres.merge(r.emoji(), 1, Integer::sum));
        Emojis.ecrire(reactions, nombres.entrySet().stream()
                .map(e -> e.getKey() + (e.getValue() > 1 ? " " + e.getValue() : "")).collect(Collectors.joining("  ")), 400, 200);
        reactions.setTooltip(new Tooltip(d.reactions().stream()
                .map(r -> actions.nomDe(r.auteur()) + " " + r.emoji()).collect(Collectors.joining("\n"))));
    }

    private void actualiserCoches(MessageChat.Statut statut) {
        coches.setText(switch (statut) {
            case ENVOYE -> "✓";
            case LIVRE, LU -> "✓✓";
            case ECHEC -> "non envoyé";
            case SUPPRIME -> "";
        });
        coches.getStyleClass().remove("meta-lu");
        bulle.getStyleClass().remove("bulle-echec");
        if (statut == MessageChat.Statut.ECHEC) bulle.getStyleClass().add("bulle-echec");
        if (statut == MessageChat.Statut.LU) coches.getStyleClass().add("meta-lu");
        coches.setTooltip(new Tooltip(switch (statut) {
            case ENVOYE -> "Envoyé";
            case LIVRE -> "Distribué";
            case LU -> "Lu";
            case ECHEC -> "Le message n'est pas parti";
            case SUPPRIME -> "Supprimé";
        }));
    }

    // ---- Pièces jointes ----

    private Node nouvellePiece(DonneesPiece p) {
        if (message.estImage()) return image();
        if (message.estVocal()) {
            Button lecture = new Button("▶");
            lecture.getStyleClass().add("bouton-lecture");
            lecture.setOnAction(e -> actions.lire(message, lecture));
            Label duree = new Label("Message vocal · " + MessageVocal.duree(p.taille()));
            duree.getStyleClass().add("texte-bulle");
            return ligne(lecture, duree);
        }
        Label icone = new Label();
        Emojis.poser(icone, "📄", 30);
        icone.getStyleClass().addAll("texte-bulle", "icone-document");
        Label nom = new Label(p.nom());
        nom.getStyleClass().add("texte-bulle");
        nom.setMaxWidth(260);
        Label taille = new Label(taille(p.taille()));
        taille.getStyleClass().add("meta");
        Hyperlink enregistrer = new Hyperlink("Enregistrer");
        enregistrer.getStyleClass().add("lien-bulle");
        enregistrer.setOnAction(e -> actions.enregistrer(message));
        HBox bas = new HBox(8, taille, enregistrer);
        bas.setAlignment(Pos.CENTER_LEFT);
        return ligne(icone, new VBox(nom, bas));
    }

    private Node image() {
        Label attente = new Label("Chargement de la photo…");
        attente.getStyleClass().add("meta");
        StackPane cadre = new StackPane(attente);
        cadre.setMinSize(LARGEUR_IMAGE, 120);
        // Le décodage d'une grande photo prend du temps : il se fait hors du thread JavaFX.
        actions.contenu(message).thenApplyAsync(octets ->
                new Image(new ByteArrayInputStream(octets), 2 * LARGEUR_IMAGE, 0, true, true)
        ).whenComplete((image, erreur) -> Platform.runLater(() -> {
            if (erreur != null || image.isError()) {
                attente.setText("Photo illisible");
                return;
            }
            ImageView vue = new ImageView(image);
            vue.setPreserveRatio(true);
            vue.setFitWidth(LARGEUR_IMAGE);
            vue.setFitHeight(320);
            Rectangle coins = new Rectangle(vue.getLayoutBounds().getWidth(), vue.getLayoutBounds().getHeight());
            coins.setArcWidth(20);
            coins.setArcHeight(20);
            vue.setClip(coins);
            vue.getStyleClass().add("photo-bulle");
            vue.setOnMouseClicked(e -> actions.voirImage(message, image));
            cadre.setMinSize(Region.USE_COMPUTED_SIZE, Region.USE_COMPUTED_SIZE);
            cadre.getChildren().setAll(vue);
        }));
        return cadre;
    }

    private Node carteContact() {
        String nomUtilisateur = message.details().contact();
        ImageView avatar = new ImageView(actions.avatar(nomUtilisateur, 80));
        avatar.setFitWidth(40);
        avatar.setFitHeight(40);
        Label nom = new Label(message.texte());
        nom.getStyleClass().addAll("texte-bulle", "nom-contact");
        Hyperlink ecrire = new Hyperlink("Ouvrir la discussion");
        ecrire.getStyleClass().add("lien-bulle");
        ecrire.setOnAction(e -> actions.ouvrirDiscussion(nomUtilisateur, message.texte()));
        return ligne(avatar, new VBox(nom, ecrire));
    }

    private static HBox ligne(Node... noeuds) {
        HBox h = new HBox(10, noeuds);
        h.setAlignment(Pos.CENTER_LEFT);
        h.setPadding(new Insets(2, 4, 2, 0));
        return h;
    }

    private static String taille(int octets) {
        if (octets < 1024) return octets + " octets";
        if (octets < 1024 * 1024) return octets / 1024 + " Ko";
        return String.format("%.1f Mo", octets / (1024.0 * 1024));
    }
}

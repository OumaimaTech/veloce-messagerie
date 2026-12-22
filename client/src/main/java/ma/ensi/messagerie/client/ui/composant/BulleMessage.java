package ma.ensi.messagerie.client.ui.composant;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Polygon;
import ma.ensi.messagerie.client.facade.MessageChat;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Une bulle de chat : à droite en bleu pour mes messages, à gauche en blanc pour les autres.
 * La première bulle d'une série a une petite pointe vers l'expéditeur.
 */
public class BulleMessage extends HBox {

    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final double POINTE = 8;

    private final MessageChat message;
    private final boolean deMoi;
    private final Label heure = new Label();
    private final Label coches = new Label();
    private final VBox bulle;

    public BulleMessage(MessageChat message, boolean deMoi, boolean debutSerie) {
        this.message = message;
        this.deMoi = deMoi;

        Label texte = new Label(message.texte());
        texte.setWrapText(true);
        texte.getStyleClass().add("texte-bulle");
        heure.getStyleClass().add("meta");
        coches.getStyleClass().addAll("meta", "coches");
        HBox meta = new HBox(4, heure);
        if (deMoi) meta.getChildren().add(coches);
        meta.setAlignment(Pos.CENTER_RIGHT);

        bulle = new VBox(2, texte, meta);
        bulle.getStyleClass().addAll("bulle", deMoi ? "bulle-moi" : "bulle-autre");
        if (debutSerie) bulle.getStyleClass().add(deMoi ? "debut-moi" : "debut-autre");
        bulle.setMaxWidth(440);
        bulle.setMinWidth(Region.USE_PREF_SIZE);

        Region pointe = debutSerie ? pointe() : espace();
        if (deMoi) getChildren().addAll(bulle, pointe);
        else getChildren().addAll(pointe, bulle);
        setAlignment(deMoi ? Pos.TOP_RIGHT : Pos.TOP_LEFT);
        setPadding(new Insets(debutSerie ? 6 : 0, 0, 0, 0));
        setStatut(message.statut());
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

    public void setStatut(MessageChat.Statut statut) {
        heure.setText(HEURE.format(message.date()));
        if (!deMoi) return;
        coches.setText(switch (statut) {
            case ENVOYE -> "✓";
            case LIVRE, LU -> "✓✓";
            case ECHEC -> "non envoyé";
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
        }));
    }
}

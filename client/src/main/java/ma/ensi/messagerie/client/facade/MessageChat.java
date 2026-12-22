package ma.ensi.messagerie.client.facade;

import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.DetailsMessage;
import ma.ensi.messagerie.commun.protocole.DonneesPiece;

import java.io.Serializable;
import java.time.Instant;
import java.util.Set;

/** @param destinataire nom d'utilisateur, ou identifiant du groupe */
public record MessageChat(String id, String expediteur, String destinataire, String texte, Instant date,
                          Statut statut, DetailsMessage details) implements Serializable {

    /** Formats que JavaFX sait afficher ; les autres images restent des documents. */
    private static final Set<String> IMAGES = Set.of("image/png", "image/jpeg", "image/gif", "image/bmp");

    public enum Statut { ENVOYE, LIVRE, LU, ECHEC, SUPPRIME }

    public MessageChat(String id, String expediteur, String destinataire, String texte, Instant date, Statut statut) {
        this(id, expediteur, destinataire, texte, date, statut, DetailsMessage.VIDE);
    }

    /** Un message supprimé perd son texte et le reste : un accusé en retard ne change plus son statut. */
    public MessageChat supprime() {
        return new MessageChat(id, expediteur, destinataire, "", date, Statut.SUPPRIME);
    }

    public boolean estSupprime() {
        return statut == Statut.SUPPRIME;
    }

    /** Vrai tant que le serveur n'a pas donné son identifiant définitif. */
    public boolean estLocal() {
        return id.startsWith("local-");
    }

    public MessageChat avecStatut(Statut nouveau) {
        if (estSupprime()) return this;
        // Les accusés peuvent arriver dans le désordre : un message lu ne redevient pas « livré ».
        boolean recul = statut != Statut.ECHEC && nouveau.ordinal() < statut.ordinal();
        if (recul) return this;
        return new MessageChat(id, expediteur, destinataire, texte, date, nouveau, details);
    }

    public MessageChat avecDetails(DetailsMessage nouveaux) {
        return new MessageChat(id, expediteur, destinataire, texte, date, statut, nouveaux);
    }

    public static boolean estGroupe(String conversation) {
        return conversation.startsWith(Commande.PREFIXE_GROUPE);
    }

    /** Discussion à laquelle appartient ce message : le groupe, ou l'autre personne. */
    public String conversation(String moi) {
        return estGroupe(destinataire) || expediteur.equals(moi) ? destinataire : expediteur;
    }

    public boolean estImage() {
        return details.piece() != null && IMAGES.contains(details.piece().type());
    }

    public boolean estVocal() {
        return details.piece() != null && details.piece().type().startsWith("audio/");
    }

    /** Une ligne pour la liste des discussions, les notifications et les citations. */
    public String resume() {
        if (estSupprime()) return "Message supprimé";
        if (!details.contact().isEmpty()) return "👤 " + texte;
        DonneesPiece piece = details.piece();
        if (piece == null) return texte;
        if (estVocal()) return "▶ Message vocal";
        String libelle = estImage() ? "📷 Photo" : "📄 " + piece.nom();
        return texte.isEmpty() ? libelle : libelle + " · " + texte;
    }
}

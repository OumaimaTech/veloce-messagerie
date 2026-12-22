package ma.ensi.messagerie.messagerie.modele;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;


public final class Message implements Serializable {

    private static final long serialVersionUID = 1L;

//nombre max des caractere
    public static final int LONGUEUR_MAX = 4096;

    private long id;
    private final String conversationId;
    private final String expediteur;
    private final String contenu;
    private final Instant dateEnvoi;
    private StatutMessage statut;
    private final PieceJointe pieceJointe;
    private final boolean supprime;

    public Message(long id, String conversationId, String expediteur, String contenu,
                   Instant dateEnvoi, StatutMessage statut, PieceJointe pieceJointe) {
        this(id, conversationId, expediteur, contenu, dateEnvoi, statut, pieceJointe, false);
    }

    /** Un message supprime garde sa place dans la conversation, mais n'a plus de contenu. */
    public Message(long id, String conversationId, String expediteur, String contenu,
                   Instant dateEnvoi, StatutMessage statut, PieceJointe pieceJointe, boolean supprime) {
        this.supprime = supprime;
        this.id = id;
        this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
        this.expediteur = Utilisateur.verifierPseudo(expediteur);
        this.contenu = contenu == null ? "" : contenu.strip();
        if (this.contenu.isEmpty() && pieceJointe == null && !supprime) {
            throw new IllegalArgumentException("Un message doit contenir du texte ou une piece jointe");
        }
        if (this.contenu.length() > LONGUEUR_MAX) {
            throw new IllegalArgumentException("Message trop long (" + this.contenu.length()
                    + " caracteres, max " + LONGUEUR_MAX + ")");
        }
        this.dateEnvoi = Objects.requireNonNull(dateEnvoi, "dateEnvoi");
        this.statut = Objects.requireNonNull(statut, "statut");
        this.pieceJointe = pieceJointe;
    }

    /** Nouveau message, pas encore enregistre (id = 0, statut ENVOYE). */
    public static Message nouveau(String conversationId, String expediteur, String contenu, PieceJointe pj) {
        return new Message(0, conversationId, expediteur, contenu, Instant.now(), StatutMessage.ENVOYE, pj);
    }

    public long getId() {
        return id;
    }

    /** Appele par la couche persistance une fois le message enregistre. */
    public void setId(long id) {
        if (this.id != 0) {
            throw new IllegalStateException("Le message a deja un identifiant : " + this.id);
        }
        this.id = id;
    }

    public boolean estEnregistre() {
        return id != 0;
    }

    public String getConversationId() {
        return conversationId;
    }

    public String getExpediteur() {
        return expediteur;
    }

    public String getContenu() {
        return contenu;
    }

    public Instant getDateEnvoi() {
        return dateEnvoi;
    }

    public StatutMessage getStatut() {
        return statut;
    }

    public void setStatut(StatutMessage statut) {
        this.statut = Objects.requireNonNull(statut, "statut");
    }

    public PieceJointe getPieceJointe() {
        return pieceJointe;
    }

    public boolean estSupprime() {
        return supprime;
    }

    public boolean aPieceJointe() {
        return pieceJointe != null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Message autre)) return false;
        // Deux messages non enregistres ne sont egaux que s'il s'agit du meme objet.
        return id != 0 && id == autre.id;
    }

    @Override
    public int hashCode() {
        return id != 0 ? Long.hashCode(id) : System.identityHashCode(this);
    }

    @Override
    public String toString() {
        String texte = contenu.isEmpty() ? "" : contenu;
        if (pieceJointe != null) {
            texte = (texte.isEmpty() ? "" : texte + " ") + "[" + pieceJointe.getNomFichier() + "]";
        }
        return "#" + id + " " + expediteur + " : " + texte + " (" + statut + ")";
    }
}

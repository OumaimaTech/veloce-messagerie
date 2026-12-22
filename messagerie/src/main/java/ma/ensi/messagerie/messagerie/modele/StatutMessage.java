package ma.ensi.messagerie.messagerie.modele;

/**
 * Cycle de vie d'un message, comme les coches de WhatsApp.
 * L'ordre compte : un statut ne peut qu'avancer (ENVOYE -> LIVRE -> LU).
 */
public enum StatutMessage {
    /** Enregistre par le serveur (une coche). */
    ENVOYE,
    /** Recu par l'application du destinataire (deux coches). */
    LIVRE,
    /** Ouvert par le destinataire (deux coches bleues). */
    LU;

    public boolean estAvant(StatutMessage autre) {
        return this.ordinal() < autre.ordinal();
    }

    /** Le statut le moins avance des deux (utile pour un message de groupe). */
    public static StatutMessage min(StatutMessage a, StatutMessage b) {
        return a.ordinal() <= b.ordinal() ? a : b;
    }
}

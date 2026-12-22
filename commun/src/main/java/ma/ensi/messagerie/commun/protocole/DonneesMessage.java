package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

public record DonneesMessage(
        long id,
        String expediteur,
        String destinataire,
        String contenu,
        long dateEnvoi,
        String statut,
        String type,
        DetailsMessage details
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String STATUT_ENVOYE = "ENVOYE";
    public static final String STATUT_LIVRE = "LIVRE";
    public static final String STATUT_LU = "LU";
    public static final String STATUT_SUPPRIME = "SUPPRIME";
    public static final String TYPE_CONTACT = "CONTACT";
    public static final String TYPE_TEXTE = "TEXTE";

    public DonneesMessage {
        Objects.requireNonNull(expediteur, "expediteur");
        Objects.requireNonNull(destinataire, "destinataire");
        Objects.requireNonNull(contenu, "contenu");
        Objects.requireNonNull(statut, "statut");
        Objects.requireNonNull(type, "type");
        details = details == null ? DetailsMessage.VIDE : details;
    }

    public DonneesMessage(long id, String expediteur, String destinataire, String contenu, long dateEnvoi,
                          String statut, String type) {
        this(id, expediteur, destinataire, contenu, dateEnvoi, statut, type, DetailsMessage.VIDE);
    }

    public static DonneesMessage texte(long id, String expediteur, String destinataire, String contenu, long dateEnvoi) {
        return new DonneesMessage(id, expediteur, destinataire, contenu, dateEnvoi, STATUT_ENVOYE, TYPE_TEXTE);
    }

    public DonneesMessage avecStatut(String nouveauStatut) {
        return new DonneesMessage(id, expediteur, destinataire, contenu, dateEnvoi, nouveauStatut, type, details);
    }

    public DonneesMessage avecId(long nouvelId) {
        return new DonneesMessage(nouvelId, expediteur, destinataire, contenu, dateEnvoi, statut, type, details);
    }
}

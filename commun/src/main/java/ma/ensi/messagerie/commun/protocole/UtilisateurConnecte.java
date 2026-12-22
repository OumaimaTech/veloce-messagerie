package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

public record UtilisateurConnecte(
        String nomUtilisateur,
        String nomComplet,
        boolean enLigne,
        long connecteDepuis,
        String numeroTelephone,
        boolean telephoneVerifie,
        long versionPhoto
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public UtilisateurConnecte {
        Objects.requireNonNull(nomUtilisateur, "nomUtilisateur");
        Objects.requireNonNull(nomComplet, "nomComplet");
        numeroTelephone = numeroTelephone == null ? "" : numeroTelephone;
    }

    public UtilisateurConnecte(String nomUtilisateur, String nomComplet, boolean enLigne, long connecteDepuis,
                               String numeroTelephone, boolean telephoneVerifie) {
        this(nomUtilisateur, nomComplet, enLigne, connecteDepuis, numeroTelephone, telephoneVerifie, 0L);
    }

    /** @param version change à chaque nouvelle photo de profil, 0 sans photo */
    public UtilisateurConnecte avecPhoto(long version) {
        return new UtilisateurConnecte(nomUtilisateur, nomComplet, enLigne, connecteDepuis, numeroTelephone,
                telephoneVerifie, version);
    }

    public UtilisateurConnecte(String nomUtilisateur, String nomComplet, boolean enLigne, long connecteDepuis) {
        this(nomUtilisateur, nomComplet, enLigne, connecteDepuis, "", false);
    }

    public static UtilisateurConnecte enLigne(String nomUtilisateur, String nomComplet, long connecteDepuis) {
        return new UtilisateurConnecte(nomUtilisateur, nomComplet, true, connecteDepuis, "", false);
    }

    public static UtilisateurConnecte enLigne(String nomUtilisateur, String nomComplet, long connecteDepuis,
                                              String numeroTelephone, boolean telephoneVerifie) {
        return new UtilisateurConnecte(nomUtilisateur, nomComplet, true, connecteDepuis, numeroTelephone,
                telephoneVerifie);
    }
}

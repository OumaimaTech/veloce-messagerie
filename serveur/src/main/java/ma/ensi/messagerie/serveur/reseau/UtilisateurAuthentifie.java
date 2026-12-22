package ma.ensi.messagerie.serveur.reseau;

import java.util.Objects;

public record UtilisateurAuthentifie(
        String nomUtilisateur,
        String nomComplet,
        String numeroTelephone,
        boolean telephoneVerifie
) {

    public UtilisateurAuthentifie {
        Objects.requireNonNull(nomUtilisateur, "nomUtilisateur");
        Objects.requireNonNull(nomComplet, "nomComplet");
        numeroTelephone = numeroTelephone == null ? "" : numeroTelephone;
    }

    public UtilisateurAuthentifie(String nomUtilisateur, String nomComplet) {
        this(nomUtilisateur, nomComplet, "", false);
    }
}

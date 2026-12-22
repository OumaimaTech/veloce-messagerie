package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public record DonneesGroupe(String administrateur, List<UtilisateurConnecte> membres) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public DonneesGroupe {
        membres = new ArrayList<>(membres);
    }
}

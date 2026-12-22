package ma.ensi.messagerie.commun.protocole;

import java.util.Objects;

public record EntetePaquetAudio(String appelId, String jeton, String expediteur) {

    public EntetePaquetAudio {
        Objects.requireNonNull(appelId, "appelId");
        Objects.requireNonNull(jeton, "jeton");
        Objects.requireNonNull(expediteur, "expediteur");
    }
}

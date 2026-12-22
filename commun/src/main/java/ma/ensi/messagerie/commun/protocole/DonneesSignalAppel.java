package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

public record DonneesSignalAppel(
        String appelId,
        TypeSignalAppel type,
        String appelant,
        String destinataire,
        boolean video,
        long horodatage
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public DonneesSignalAppel {
        Objects.requireNonNull(appelId, "appelId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(appelant, "appelant");
        Objects.requireNonNull(destinataire, "destinataire");
    }

    public DonneesSignalAppel avecAppelant(String nouvelAppelant) {
        return new DonneesSignalAppel(appelId, type, nouvelAppelant, destinataire, video, horodatage);
    }
}

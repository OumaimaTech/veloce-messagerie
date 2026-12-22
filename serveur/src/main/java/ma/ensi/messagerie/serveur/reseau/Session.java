package ma.ensi.messagerie.serveur.reseau;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

public final class Session {

    private final String id;
    private final String nomUtilisateur;
    private final long dateConnexion;
    private final AtomicLong derniereActivite;

    Session(String id, String nomUtilisateur, long dateConnexion) {
        this.id = Objects.requireNonNull(id, "id");
        this.nomUtilisateur = Objects.requireNonNull(nomUtilisateur, "nomUtilisateur");
        this.dateConnexion = dateConnexion;
        this.derniereActivite = new AtomicLong(dateConnexion);
    }

    public String getId() {
        return id;
    }

    public String getNomUtilisateur() {
        return nomUtilisateur;
    }

    public long getDateConnexion() {
        return dateConnexion;
    }

    public long getDerniereActivite() {
        return derniereActivite.get();
    }

    void toucher(long instant) {
        derniereActivite.set(instant);
    }
}

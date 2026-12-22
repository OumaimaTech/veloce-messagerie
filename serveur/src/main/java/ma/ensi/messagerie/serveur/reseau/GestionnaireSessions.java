package ma.ensi.messagerie.serveur.reseau;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GestionnaireSessions {

    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

    public Session creer(String nomUtilisateur) {
        Session session = new Session(UUID.randomUUID().toString(), nomUtilisateur, System.currentTimeMillis());
        sessions.put(session.getId(), session);
        return session;
    }

    public void fermer(String idSession) {
        if (idSession != null) {
            sessions.remove(idSession);
        }
    }

    public boolean estActive(String idSession) {
        return idSession != null && sessions.containsKey(idSession);
    }

    public Optional<Session> trouver(String idSession) {
        return idSession == null ? Optional.empty() : Optional.ofNullable(sessions.get(idSession));
    }

    public void toucher(String idSession) {
        Session session = idSession == null ? null : sessions.get(idSession);
        if (session != null) {
            session.toucher(System.currentTimeMillis());
        }
    }

    public int nombreSessionsActives() {
        return sessions.size();
    }

    public List<Session> sessionsActives() {
        return List.copyOf(sessions.values());
    }
}

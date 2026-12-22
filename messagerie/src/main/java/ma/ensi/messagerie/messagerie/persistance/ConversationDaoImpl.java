package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Conversation;
import ma.ensi.messagerie.messagerie.modele.TypeConversation;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class ConversationDaoImpl implements IDAOConversation {

    private final ConnectionBDD base;

    public ConversationDaoImpl(ConnectionBDD base) {
        this.base = base;
    }

    @Override
    public void ajouter(Conversation conv) {
        base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO conversation(id, type, nom, createur, date_creation) VALUES (?, ?, ?, ?, ?)")) {
                ps.setString(1, conv.getId());
                ps.setString(2, conv.getType().name());
                ps.setString(3, conv.getNom());
                ps.setString(4, conv.getCreateur());
                ps.setLong(5, conv.getDateCreation().toEpochMilli());
                ps.executeUpdate();
            }
            for (String membre : conv.getMembres()) {
                insererMembre(c, conv.getId(), membre);
            }
            return null;
        });
    }

    @Override
    public Optional<Conversation> getById(String id) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, type, nom, createur, date_creation FROM conversation WHERE id = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(lire(c, rs)) : Optional.empty();
                }
            }
        });
    }


    @Override
    public List<Conversation> conversationsDe(String pseudo) {
        return base.executer(c -> {
            List<Conversation> liste = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT c.id, c.type, c.nom, c.createur, c.date_creation,
                           COALESCE((SELECT MAX(m.date_envoi) FROM message m WHERE m.conversation_id = c.id),
                                    c.date_creation) AS activite
                    FROM conversation c
                    JOIN membre mb ON mb.conversation_id = c.id
                    WHERE mb.pseudo = ?
                    ORDER BY activite DESC, c.id""")) {
                ps.setString(1, pseudo);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        liste.add(lire(c, rs));
                    }
                }
            }
            return liste;
        });
    }

    @Override
    public Set<String> membres(String conversationId) {
        return base.executer(c -> lireMembres(c, conversationId));
    }

    @Override
    public boolean ajouterMembre(String conversationId, String pseudo) {
        return base.executer(c -> insererMembre(c, conversationId, pseudo));
    }

    @Override
    public boolean retirerMembre(String conversationId, String pseudo) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "DELETE FROM membre WHERE conversation_id = ? AND pseudo = ?")) {
                ps.setString(1, conversationId);
                ps.setString(2, pseudo);
                return ps.executeUpdate() == 1;
            }
        });
    }

    @Override
    public void renommer(String conversationId, String nom) {
        base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE conversation SET nom = ? WHERE id = ?")) {
                ps.setString(1, nom);
                ps.setString(2, conversationId);
                return ps.executeUpdate();
            }
        });
    }

    @Override
    public void supprimer(String conversationId) {
        base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM conversation WHERE id = ?")) {
                ps.setString(1, conversationId);
                return ps.executeUpdate();
            }
        });
    }

    private static boolean insererMembre(Connection c, String conversationId, String pseudo) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT OR IGNORE INTO membre(conversation_id, pseudo, date_ajout) VALUES (?, ?, ?)")) {
            ps.setString(1, conversationId);
            ps.setString(2, pseudo);
            ps.setLong(3, System.currentTimeMillis());
            return ps.executeUpdate() == 1;
        }
    }

    private static Set<String> lireMembres(Connection c, String conversationId) throws SQLException {
        Set<String> membres = new LinkedHashSet<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT pseudo FROM membre WHERE conversation_id = ? ORDER BY date_ajout, pseudo")) {
            ps.setString(1, conversationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    membres.add(rs.getString(1));
                }
            }
        }
        return membres;
    }

    private static Conversation lire(Connection c, ResultSet rs) throws SQLException {
        String id = rs.getString("id");
        TypeConversation type = TypeConversation.valueOf(rs.getString("type"));
        return new Conversation(id, type, rs.getString("nom"), rs.getString("createur"),
                Instant.ofEpochMilli(rs.getLong("date_creation")), lireMembres(c, id));
    }
}

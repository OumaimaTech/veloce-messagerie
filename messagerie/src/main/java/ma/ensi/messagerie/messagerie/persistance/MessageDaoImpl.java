package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.PieceJointe;
import ma.ensi.messagerie.messagerie.modele.StatutMessage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class MessageDaoImpl implements IDAOMessage {

    private static final String SELECT_MESSAGE = """
            SELECT m.id, m.conversation_id, m.expediteur, m.contenu, m.date_envoi, m.statut, m.supprime,
                   pj.nom_fichier, pj.type_mime, length(pj.donnees) AS taille
            FROM message m
            LEFT JOIN piece_jointe pj ON pj.message_id = m.id
            """;

    private static final String SELECT_COMPLET = SELECT_MESSAGE.replace(" AS taille", " AS taille, pj.donnees");

    private final ConnectionBDD base;

    public MessageDaoImpl(ConnectionBDD base) {
        this.base = base;
    }

    @Override
    public void ajouter(Message message, Collection<String> destinataires) {
        base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO message(conversation_id, expediteur, contenu, date_envoi, statut) VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, message.getConversationId());
                ps.setString(2, message.getExpediteur());
                ps.setString(3, message.getContenu());
                ps.setLong(4, message.getDateEnvoi().toEpochMilli());
                ps.setString(5, message.getStatut().name());
                ps.executeUpdate();
                try (ResultSet cles = ps.getGeneratedKeys()) {
                    cles.next();
                    message.setId(cles.getLong(1));
                }
            }
            if (message.aPieceJointe()) {
                PieceJointe pj = message.getPieceJointe();
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO piece_jointe(message_id, nom_fichier, type_mime, donnees) VALUES (?, ?, ?, ?)")) {
                    ps.setLong(1, message.getId());
                    ps.setString(2, pj.getNomFichier());
                    ps.setString(3, pj.getTypeMime());
                    ps.setBytes(4, pj.getDonnees());
                    ps.executeUpdate();
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO reception(message_id, destinataire, statut, date_maj) VALUES (?, ?, ?, ?)")) {
                for (String dest : destinataires) {
                    ps.setLong(1, message.getId());
                    ps.setString(2, dest);
                    ps.setString(3, StatutMessage.ENVOYE.name());
                    ps.setLong(4, message.getDateEnvoi().toEpochMilli());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            return null;
        });
    }

    @Override
    public Optional<Message> getById(long id) {
        return trouver(id, true);
    }

    @Override
    public Optional<Message> apercu(long id) {
        return trouver(id, false);
    }

    private Optional<Message> trouver(long id, boolean complet) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    (complet ? SELECT_COMPLET : SELECT_MESSAGE) + " WHERE m.id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(lire(rs, complet)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public List<Message> historique(String conversationId, String lecteur, int limite, long avantId) {
        return base.executer(c -> {
            List<Message> liste = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_MESSAGE
                    + " WHERE m.conversation_id = ? AND (? = 0 OR m.id < ?)"
                    + " AND NOT EXISTS (SELECT 1 FROM masque x WHERE x.message_id = m.id AND x.pseudo = ?)"
                    + " ORDER BY m.id DESC LIMIT ?")) {
                ps.setString(1, conversationId);
                ps.setLong(2, avantId);
                ps.setLong(3, avantId);
                ps.setString(4, lecteur);
                ps.setInt(5, limite);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        liste.add(lire(rs));
                    }
                }
            }
            Collections.reverse(liste);
            return liste;
        });
    }

    /** Messages pas encore livres a ce destinataire (il etait hors ligne), du plus ancien au plus recent. */
    @Override
    public List<Message> enAttente(String destinataire) {
        return base.executer(c -> {
            List<Message> liste = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(SELECT_MESSAGE + """
                     JOIN reception r ON r.message_id = m.id
                     WHERE r.destinataire = ? AND r.statut = 'ENVOYE' AND m.supprime = 0
                     ORDER BY m.id""")) {
                ps.setString(1, destinataire);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        liste.add(lire(rs));
                    }
                }
            }
            return liste;
        });
    }

    /** Identifiants des messages d'une conversation que ce destinataire n'a pas encore lus. */
    @Override
    public List<Long> nonLus(String conversationId, String destinataire) {
        return base.executer(c -> {
            List<Long> ids = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT m.id FROM message m JOIN reception r ON r.message_id = m.id
                    WHERE m.conversation_id = ? AND r.destinataire = ? AND r.statut <> 'LU' AND m.supprime = 0
                      AND NOT EXISTS (SELECT 1 FROM masque x WHERE x.message_id = m.id AND x.pseudo = r.destinataire)
                    ORDER BY m.id""")) {
                ps.setString(1, conversationId);
                ps.setString(2, destinataire);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getLong(1));
                    }
                }
            }
            return ids;
        });
    }

    /** Statut du message pour un destinataire, vide s'il n'est pas destinataire. */
    @Override
    public Optional<StatutMessage> statutPour(long messageId, String destinataire) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT statut FROM reception WHERE message_id = ? AND destinataire = ?")) {
                ps.setLong(1, messageId);
                ps.setString(2, destinataire);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(StatutMessage.valueOf(rs.getString(1))) : Optional.empty();
                }
            }
        });
    }

    /**
     * Fait avancer l'accuse d'un destinataire (jamais de retour en arriere : un message LU ne
     * redevient pas LIVRE), puis recalcule le statut global du message = le moins avance de tous
     * les destinataires.
     *
     * @return true si l'accuse a change
     */
    @Override
    public boolean avancerReception(long messageId, String destinataire, StatutMessage nouveau) {
        return base.executer(c -> {
            Optional<StatutMessage> actuel = statutPour(messageId, destinataire);
            if (actuel.isEmpty() || !actuel.get().estAvant(nouveau)) {
                return false;
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE reception SET statut = ?, date_maj = ? WHERE message_id = ? AND destinataire = ?")) {
                ps.setString(1, nouveau.name());
                ps.setLong(2, System.currentTimeMillis());
                ps.setLong(3, messageId);
                ps.setString(4, destinataire);
                ps.executeUpdate();
            }
            recalculerStatut(c, messageId);
            return true;
        });
    }

    @Override
    public boolean supprimer(long messageId) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM piece_jointe WHERE message_id = ?")) {
                ps.setLong(1, messageId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE message SET supprime = 1, contenu = '', contact = '', epingle = 0 WHERE id = ? AND supprime = 0")) {
                ps.setLong(1, messageId);
                return ps.executeUpdate() == 1;
            }
        });
    }

    @Override
    public void masquer(long messageId, String pseudo) {
        base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT OR IGNORE INTO masque(message_id, pseudo) VALUES (?, ?)")) {
                ps.setLong(1, messageId);
                ps.setString(2, pseudo);
                return ps.executeUpdate();
            }
        });
    }

    /** Destinataires d'un message (pour savoir a qui l'envoyer). */
    @Override
    public List<String> destinataires(long messageId) {
        return base.executer(c -> {
            List<String> liste = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT destinataire FROM reception WHERE message_id = ? ORDER BY destinataire")) {
                ps.setLong(1, messageId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        liste.add(rs.getString(1));
                    }
                }
            }
            return liste;
        });
    }

    /** Retire les accuses d'un membre qui quitte un groupe (il ne recevra plus ces messages). */
    @Override
    public void oublierReceptions(String conversationId, String destinataire) {
        base.executer(c -> {
            List<Long> touches = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                    SELECT r.message_id FROM reception r JOIN message m ON m.id = r.message_id
                    WHERE m.conversation_id = ? AND r.destinataire = ? AND r.statut <> 'LU'""")) {
                ps.setString(1, conversationId);
                ps.setString(2, destinataire);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        touches.add(rs.getLong(1));
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "DELETE FROM reception WHERE message_id = ? AND destinataire = ?")) {
                for (long id : touches) {
                    ps.setLong(1, id);
                    ps.setString(2, destinataire);
                    ps.executeUpdate();
                    recalculerStatut(c, id);
                }
            }
            return null;
        });
    }

    @Override
    public int compter(String conversationId) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COUNT(*) FROM message WHERE conversation_id = ?")) {
                ps.setString(1, conversationId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }

    private static void recalculerStatut(Connection c, long messageId) throws SQLException {
        StatutMessage global = StatutMessage.LU;
        try (PreparedStatement ps = c.prepareStatement("SELECT statut FROM reception WHERE message_id = ?")) {
            ps.setLong(1, messageId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    global = StatutMessage.min(global, StatutMessage.valueOf(rs.getString(1)));
                }
            }
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE message SET statut = ? WHERE id = ?")) {
            ps.setString(1, global.name());
            ps.setLong(2, messageId);
            ps.executeUpdate();
        }
    }

    private static Message lire(ResultSet rs) throws SQLException {
        return lire(rs, false);
    }

    private static Message lire(ResultSet rs, boolean complet) throws SQLException {
        PieceJointe pj = null;
        String nomFichier = rs.getString("nom_fichier");
        if (nomFichier != null) {
            String type = rs.getString("type_mime");
            pj = complet ? new PieceJointe(nomFichier, type, rs.getBytes("donnees"))
                    : PieceJointe.sansContenu(nomFichier, type, rs.getInt("taille"));
        }
        return new Message(rs.getLong("id"), rs.getString("conversation_id"), rs.getString("expediteur"),
                rs.getString("contenu"), Instant.ofEpochMilli(rs.getLong("date_envoi")),
                StatutMessage.valueOf(rs.getString("statut")), pj, rs.getInt("supprime") == 1);
    }
}

package ma.ensi.messagerie.messagerie.persistance;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tout ce qui s'ajoute aux messages et aux discussions : reactions, etoiles, epingles, reglages, repertoire, photos. */
public final class ActionsDao {

    /** Reglages d'une discussion, propres a chaque membre. */
    public record Reglages(boolean archivee, boolean nonLue) {
    }

    /**
     * Ce qui s'ajoute au texte d'un message.
     *
     * @param reponseA message cite, ou 0
     * @param contact  utilisateur partage, ou vide
     */
    public record Supplement(long reponseA, boolean transfere, boolean epingle, String contact) {
        public static final Supplement AUCUN = new Supplement(0, false, false, "");
    }

    /** Messages que ce lecteur a le droit de voir : il est membre et ne les a pas supprimes pour lui. */
    private static final String VISIBLES = """
             FROM message m
             JOIN membre mb ON mb.conversation_id = m.conversation_id AND mb.pseudo = ?
             WHERE m.supprime = 0
               AND NOT EXISTS (SELECT 1 FROM masque x WHERE x.message_id = m.id AND x.pseudo = mb.pseudo)
            """;

    @FunctionalInterface
    private interface Lecture<T> {
        T lire(ResultSet rs) throws SQLException;
    }

    private final ConnectionBDD base;

    public ActionsDao(ConnectionBDD base) {
        this.base = base;
    }

    private int modifier(String sql, Object... parametres) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                remplir(ps, parametres);
                return ps.executeUpdate();
            }
        });
    }

    private <T> List<T> lire(Lecture<T> lecture, String sql, Object... parametres) {
        return base.executer(c -> {
            List<T> liste = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                remplir(ps, parametres);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        liste.add(lecture.lire(rs));
                    }
                }
            }
            return liste;
        });
    }

    private static void remplir(PreparedStatement ps, Object... parametres) throws SQLException {
        for (int i = 0; i < parametres.length; i++) {
            ps.setObject(i + 1, parametres[i]);
        }
    }

    // ---- Messages ----

    public void completer(long messageId, Supplement s) {
        modifier("UPDATE message SET reponse_a = ?, transfere = ?, contact = ? WHERE id = ?",
                s.reponseA(), s.transfere() ? 1 : 0, s.contact(), messageId);
    }

    public Supplement supplement(long messageId) {
        return lire(rs -> new Supplement(rs.getLong(1), rs.getInt(2) == 1, rs.getInt(3) == 1, rs.getString(4)),
                "SELECT reponse_a, transfere, epingle, contact FROM message WHERE id = ?", messageId)
                .stream().findFirst().orElse(Supplement.AUCUN);
    }

    /** Une seule reaction par personne ; un emoji vide la retire. */
    public void reagir(long messageId, String pseudo, String emoji) {
        if (emoji.isEmpty()) {
            modifier("DELETE FROM reaction WHERE message_id = ? AND pseudo = ?", messageId, pseudo);
        } else {
            modifier("INSERT OR REPLACE INTO reaction(message_id, pseudo, emoji) VALUES (?, ?, ?)",
                    messageId, pseudo, emoji);
        }
    }

    /** Emoji choisi par chaque membre. */
    public Map<String, String> reactions(long messageId) {
        Map<String, String> r = new LinkedHashMap<>();
        lire(rs -> r.put(rs.getString(1), rs.getString(2)),
                "SELECT pseudo, emoji FROM reaction WHERE message_id = ? ORDER BY pseudo", messageId);
        return r;
    }

    public void etoiler(long messageId, String pseudo, boolean actif) {
        modifier(actif ? "INSERT OR IGNORE INTO etoile(message_id, pseudo) VALUES (?, ?)"
                : "DELETE FROM etoile WHERE message_id = ? AND pseudo = ?", messageId, pseudo);
    }

    public boolean estEtoile(long messageId, String pseudo) {
        return !lire(rs -> 1, "SELECT 1 FROM etoile WHERE message_id = ? AND pseudo = ?", messageId, pseudo).isEmpty();
    }

    public List<Long> etoiles(String pseudo, int limite) {
        return lire(rs -> rs.getLong(1), "SELECT m.id" + VISIBLES
                + " AND EXISTS (SELECT 1 FROM etoile e WHERE e.message_id = m.id AND e.pseudo = mb.pseudo)"
                + " ORDER BY m.id DESC LIMIT ?", pseudo, limite);
    }

    public void epingler(long messageId, boolean actif) {
        modifier("UPDATE message SET epingle = ? WHERE id = ?", actif ? 1 : 0, messageId);
    }

    public List<Long> epingles(String conversationId, String pseudo) {
        return lire(rs -> rs.getLong(1), "SELECT m.id" + VISIBLES
                + " AND m.epingle = 1 AND m.conversation_id = ? ORDER BY m.id DESC LIMIT 20", pseudo, conversationId);
    }

    /** Cherche un texte dans toutes les discussions de cette personne, du plus recent au plus ancien. */
    public List<Long> rechercher(String pseudo, String texte, int limite) {
        String motif = "%" + texte.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return lire(rs -> rs.getLong(1), "SELECT m.id" + VISIBLES
                + " AND (m.contenu LIKE ? ESCAPE '\\' OR EXISTS (SELECT 1 FROM piece_jointe p"
                + " WHERE p.message_id = m.id AND p.nom_fichier LIKE ? ESCAPE '\\'))"
                + " ORDER BY m.id DESC LIMIT ?", pseudo, motif, motif, limite);
    }

    public boolean estVisible(long messageId, String pseudo) {
        return !lire(rs -> 1, "SELECT 1" + VISIBLES + " AND m.id = ?", pseudo, messageId).isEmpty();
    }

    // ---- Discussions ----

    public Reglages reglages(String conversationId, String pseudo) {
        return lire(rs -> new Reglages(rs.getInt(1) == 1, rs.getInt(2) == 1),
                "SELECT archivee, non_lue FROM reglage WHERE conversation_id = ? AND pseudo = ?",
                conversationId, pseudo).stream().findFirst().orElse(new Reglages(false, false));
    }

    public void regler(String conversationId, String pseudo, Reglages r) {
        modifier("INSERT OR REPLACE INTO reglage(conversation_id, pseudo, archivee, non_lue) VALUES (?, ?, ?, ?)",
                conversationId, pseudo, r.archivee() ? 1 : 0, r.nonLue() ? 1 : 0);
    }

    /** Vide la discussion pour cette personne seulement. */
    public void masquerConversation(String conversationId, String pseudo) {
        modifier("INSERT OR IGNORE INTO masque(message_id, pseudo) SELECT id, ? FROM message WHERE conversation_id = ?",
                pseudo, conversationId);
    }

    // ---- Repertoire et profil ----

    public void ajouterContact(String proprietaire, String contact) {
        modifier("INSERT OR IGNORE INTO contact(proprietaire, contact) VALUES (?, ?)", proprietaire, contact);
    }

    public void retirerContact(String proprietaire, String contact) {
        modifier("DELETE FROM contact WHERE proprietaire = ? AND contact = ?", proprietaire, contact);
    }

    public List<String> contacts(String proprietaire) {
        return lire(rs -> rs.getString(1), "SELECT contact FROM contact WHERE proprietaire = ? ORDER BY contact",
                proprietaire);
    }

    /** Une image vide retire la photo. */
    public void definirPhoto(String pseudo, byte[] image) {
        if (image.length == 0) {
            modifier("DELETE FROM photo WHERE pseudo = ?", pseudo);
        } else {
            modifier("INSERT OR REPLACE INTO photo(pseudo, image, version) VALUES (?, ?, ?)",
                    pseudo, image, System.currentTimeMillis());
        }
    }

    public byte[] photo(String pseudo) {
        return lire(rs -> rs.getBytes(1), "SELECT image FROM photo WHERE pseudo = ?", pseudo)
                .stream().findFirst().orElse(new byte[0]);
    }

    /** Change a chaque nouvelle photo ; 0 sans photo. */
    public long versionPhoto(String pseudo) {
        return lire(rs -> rs.getLong(1), "SELECT version FROM photo WHERE pseudo = ?", pseudo)
                .stream().findFirst().orElse(0L);
    }
}

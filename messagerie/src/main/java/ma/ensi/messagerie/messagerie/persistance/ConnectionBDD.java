package ma.ensi.messagerie.messagerie.persistance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
public final class ConnectionBDD implements AutoCloseable {

    /** Un travail sur la base, qui peut lever SQLException. */
    @FunctionalInterface
    public interface Travail<T> {
        T executer(Connection connexion) throws SQLException;
    }

    private static final String[] SCHEMA = {
        """
        CREATE TABLE IF NOT EXISTS utilisateur (
            pseudo           TEXT PRIMARY KEY,
            nom_affiche      TEXT NOT NULL,
            date_inscription INTEGER NOT NULL
        )""",
        """
        CREATE TABLE IF NOT EXISTS conversation (
            id            TEXT PRIMARY KEY,
            type          TEXT NOT NULL CHECK (type IN ('PRIVEE', 'GROUPE')),
            nom           TEXT,
            createur      TEXT NOT NULL REFERENCES utilisateur(pseudo),
            date_creation INTEGER NOT NULL
        )""",
        """
        CREATE TABLE IF NOT EXISTS membre (
            conversation_id TEXT NOT NULL REFERENCES conversation(id) ON DELETE CASCADE,
            pseudo          TEXT NOT NULL REFERENCES utilisateur(pseudo),
            date_ajout      INTEGER NOT NULL,
            PRIMARY KEY (conversation_id, pseudo)
        )""",
        "CREATE INDEX IF NOT EXISTS idx_membre_pseudo ON membre(pseudo)",
        """
        CREATE TABLE IF NOT EXISTS message (
            id              INTEGER PRIMARY KEY AUTOINCREMENT,
            conversation_id TEXT NOT NULL REFERENCES conversation(id) ON DELETE CASCADE,
            expediteur      TEXT NOT NULL REFERENCES utilisateur(pseudo),
            contenu         TEXT NOT NULL,
            date_envoi      INTEGER NOT NULL,
            statut          TEXT NOT NULL
        )""",
        "CREATE INDEX IF NOT EXISTS idx_message_conversation ON message(conversation_id, id)",
        // Un accuse par destinataire : sert aux coches et aux messages en attente (hors ligne).
        """
        CREATE TABLE IF NOT EXISTS reception (
            message_id   INTEGER NOT NULL REFERENCES message(id) ON DELETE CASCADE,
            destinataire TEXT NOT NULL REFERENCES utilisateur(pseudo),
            statut       TEXT NOT NULL,
            date_maj     INTEGER NOT NULL,
            PRIMARY KEY (message_id, destinataire)
        )""",
        "CREATE INDEX IF NOT EXISTS idx_reception_destinataire ON reception(destinataire, statut)",
        """
        CREATE TABLE IF NOT EXISTS piece_jointe (
            message_id  INTEGER PRIMARY KEY REFERENCES message(id) ON DELETE CASCADE,
            nom_fichier TEXT NOT NULL,
            type_mime   TEXT NOT NULL,
            donnees     BLOB NOT NULL
        )""",
        // « Supprimer pour moi » : le message reste visible pour les autres membres.
        """
        CREATE TABLE IF NOT EXISTS masque (
            message_id INTEGER NOT NULL REFERENCES message(id) ON DELETE CASCADE,
            pseudo     TEXT NOT NULL REFERENCES utilisateur(pseudo),
            PRIMARY KEY (message_id, pseudo)
        )""",
        """
        CREATE TABLE IF NOT EXISTS reaction (
            message_id INTEGER NOT NULL REFERENCES message(id) ON DELETE CASCADE,
            pseudo     TEXT NOT NULL REFERENCES utilisateur(pseudo),
            emoji      TEXT NOT NULL,
            PRIMARY KEY (message_id, pseudo)
        )""",
        // Messages importants, propres a chaque lecteur.
        """
        CREATE TABLE IF NOT EXISTS etoile (
            message_id INTEGER NOT NULL REFERENCES message(id) ON DELETE CASCADE,
            pseudo     TEXT NOT NULL REFERENCES utilisateur(pseudo),
            PRIMARY KEY (message_id, pseudo)
        )""",
        // Reglages d'une discussion, propres a chaque membre.
        """
        CREATE TABLE IF NOT EXISTS reglage (
            conversation_id TEXT NOT NULL REFERENCES conversation(id) ON DELETE CASCADE,
            pseudo          TEXT NOT NULL REFERENCES utilisateur(pseudo),
            archivee        INTEGER NOT NULL DEFAULT 0,
            non_lue         INTEGER NOT NULL DEFAULT 0,
            PRIMARY KEY (conversation_id, pseudo)
        )""",
        """
        CREATE TABLE IF NOT EXISTS contact (
            proprietaire TEXT NOT NULL REFERENCES utilisateur(pseudo),
            contact      TEXT NOT NULL REFERENCES utilisateur(pseudo),
            PRIMARY KEY (proprietaire, contact)
        )""",
        """
        CREATE TABLE IF NOT EXISTS photo (
            pseudo  TEXT PRIMARY KEY REFERENCES utilisateur(pseudo),
            image   BLOB NOT NULL,
            version INTEGER NOT NULL
        )"""
    };

    private final Connection connexion;
    private int profondeurTransaction = 0;

    public ConnectionBDD(String cheminFichier) {
        this(cheminFichier, true);
    }

    private ConnectionBDD(String chemin, boolean fichier) {
        try {
            connexion = DriverManager.getConnection("jdbc:sqlite:" + chemin);
            try (Statement st = connexion.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA busy_timeout = 5000");
                if (fichier) {
                    st.execute("PRAGMA journal_mode = WAL");
                }
                for (String sql : SCHEMA) {
                    st.execute(sql);
                }
                ajouterColonne(st, "message", "supprime", "INTEGER NOT NULL DEFAULT 0");
                ajouterColonne(st, "message", "epingle", "INTEGER NOT NULL DEFAULT 0");
                ajouterColonne(st, "message", "transfere", "INTEGER NOT NULL DEFAULT 0");
                ajouterColonne(st, "message", "reponse_a", "INTEGER NOT NULL DEFAULT 0");
                ajouterColonne(st, "message", "contact", "TEXT NOT NULL DEFAULT ''");
            }
        } catch (SQLException e) {
            throw new ErreurPersistance("Impossible d'ouvrir la base " + chemin, e);
        }
    }

    /** Met a jour une base creee par une version precedente. */
    private static void ajouterColonne(Statement st, String table, String colonne, String type) throws SQLException {
        try (var rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                if (colonne.equals(rs.getString("name"))) {
                    return;
                }
            }
        }
        st.execute("ALTER TABLE " + table + " ADD COLUMN " + colonne + " " + type);
    }

    public static ConnectionBDD enMemoire() {
        return new ConnectionBDD(":memory:", false);
    }


    public synchronized <T> T executer(Travail<T> travail) {
        boolean externe = profondeurTransaction == 0;
        try {
            if (externe) {
                connexion.setAutoCommit(false);
            }
            profondeurTransaction++;
            T resultat;
            try {
                resultat = travail.executer(connexion);
            } finally {
                profondeurTransaction--;
            }
            if (externe) {
                connexion.commit();
            }
            return resultat;
        } catch (SQLException | RuntimeException e) {
            if (externe) {
                annuler();
            }
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw new ErreurPersistance("Erreur SQL : " + e.getMessage(), (SQLException) e);
        } finally {
            if (externe) {
                try {
                    connexion.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // la connexion est peut-etre deja fermee
                }
            }
        }
    }

    private void annuler() {
        try {
            connexion.rollback();
        } catch (SQLException ignored) {
            // rien de plus a faire
        }
    }

    @Override
    public synchronized void close() {
        try {
            connexion.close();
        } catch (SQLException e) {
            throw new ErreurPersistance("Fermeture de la base impossible", e);
        }
    }
}

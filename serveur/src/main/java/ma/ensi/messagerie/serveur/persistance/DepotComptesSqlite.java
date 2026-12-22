package ma.ensi.messagerie.serveur.persistance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Comptes dans la table « compte » d'un fichier SQLite.
 * Le fichier peut être celui du module messagerie : nom_utilisateur y correspond à utilisateur.pseudo.
 */
public final class DepotComptesSqlite implements DepotComptes {

    private static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS compte (
                nom_utilisateur   TEXT PRIMARY KEY,
                prenom            TEXT NOT NULL,
                nom               TEXT NOT NULL,
                telephone         TEXT UNIQUE,
                telephone_verifie INTEGER NOT NULL DEFAULT 0,
                sel               BLOB NOT NULL,
                empreinte         BLOB NOT NULL,
                iterations        INTEGER NOT NULL,
                date_inscription  INTEGER NOT NULL
            )""";

    private final Connection connexion;

    public DepotComptesSqlite(String fichier) {
        try {
            connexion = DriverManager.getConnection("jdbc:sqlite:" + fichier);
            try (Statement st = connexion.createStatement()) {
                st.execute("PRAGMA busy_timeout = 5000");
                st.execute(SCHEMA);
            }
        } catch (SQLException e) {
            throw new ErreurStockage("Impossible d'ouvrir la base " + fichier, e);
        }
    }

    @Override
    public synchronized List<CompteEnregistre> charger() {
        List<CompteEnregistre> comptes = new ArrayList<>();
        try (Statement st = connexion.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM compte")) {
            while (rs.next()) {
                String telephone = rs.getString("telephone");
                comptes.add(new CompteEnregistre(rs.getString("nom_utilisateur"), rs.getString("prenom"),
                        rs.getString("nom"), telephone == null ? "" : telephone,
                        rs.getInt("telephone_verifie") == 1, rs.getBytes("sel"), rs.getBytes("empreinte"),
                        rs.getInt("iterations")));
            }
            return comptes;
        } catch (SQLException e) {
            throw new ErreurStockage("Lecture des comptes impossible", e);
        }
    }

    @Override
    public synchronized void ajouter(CompteEnregistre c) {
        try (PreparedStatement ps = connexion.prepareStatement("""
                INSERT INTO compte(nom_utilisateur, prenom, nom, telephone, telephone_verifie,
                                   sel, empreinte, iterations, date_inscription)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")) {
            ps.setString(1, c.nomUtilisateur());
            ps.setString(2, c.prenom());
            ps.setString(3, c.nom());
            ps.setString(4, c.telephone().isEmpty() ? null : c.telephone());
            ps.setInt(5, c.telephoneVerifie() ? 1 : 0);
            ps.setBytes(6, c.sel());
            ps.setBytes(7, c.empreinte());
            ps.setInt(8, c.iterations());
            ps.setLong(9, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new ErreurStockage("Enregistrement du compte impossible", e);
        }
    }

    @Override
    public synchronized void marquerTelephoneVerifie(String nomUtilisateur) {
        try (PreparedStatement ps = connexion.prepareStatement(
                "UPDATE compte SET telephone_verifie = 1 WHERE nom_utilisateur = ?")) {
            ps.setString(1, nomUtilisateur);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new ErreurStockage("Mise à jour du compte impossible", e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            connexion.close();
        } catch (SQLException e) {
            throw new ErreurStockage("Fermeture de la base impossible", e);
        }
    }
}

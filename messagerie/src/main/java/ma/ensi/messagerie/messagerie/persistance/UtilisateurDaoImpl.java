package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Utilisateur;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UtilisateurDaoImpl implements IDAOUtilisateur {

    private final ConnectionBDD base;

    public UtilisateurDaoImpl(ConnectionBDD base) {
        this.base = base;
    }

    @Override
    public boolean ajouter(Utilisateur u) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT OR IGNORE INTO utilisateur(pseudo, nom_affiche, date_inscription) VALUES (?, ?, ?)")) {
                ps.setString(1, u.getPseudo());
                ps.setString(2, u.getNomAffiche());
                ps.setLong(3, u.getDateInscription().toEpochMilli());
                return ps.executeUpdate() == 1;
            }
        });
    }

    @Override
    public Optional<Utilisateur> getById(String pseudo) {
        return base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT pseudo, nom_affiche, date_inscription FROM utilisateur WHERE pseudo = ?")) {
                ps.setString(1, pseudo);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public boolean existe(String pseudo) {
        return getById(pseudo).isPresent();
    }

    @Override
    public List<Utilisateur> findAll() {
        return base.executer(c -> {
            List<Utilisateur> liste = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT pseudo, nom_affiche, date_inscription FROM utilisateur ORDER BY pseudo");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    liste.add(lire(rs));
                }
            }
            return liste;
        });
    }

    @Override
    public void modifierNomAffiche(String pseudo, String nomAffiche) {
        base.executer(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE utilisateur SET nom_affiche = ? WHERE pseudo = ?")) {
                ps.setString(1, nomAffiche);
                ps.setString(2, pseudo);
                return ps.executeUpdate();
            }
        });
    }

    private static Utilisateur lire(ResultSet rs) throws SQLException {
        return new Utilisateur(rs.getString("pseudo"), rs.getString("nom_affiche"),
                Instant.ofEpochMilli(rs.getLong("date_inscription")));
    }
}

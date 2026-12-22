package ma.ensi.messagerie.messagerie.persistance;

import ma.ensi.messagerie.messagerie.modele.Utilisateur;

import java.util.List;
import java.util.Optional;

public interface IDAOUtilisateur {
    /** Renvoie false si le pseudo existait deja. */
    boolean ajouter(Utilisateur u);
    void modifierNomAffiche(String pseudo, String nomAffiche);
    Optional<Utilisateur> getById(String pseudo);
    boolean existe(String pseudo);
    List<Utilisateur> findAll();
}

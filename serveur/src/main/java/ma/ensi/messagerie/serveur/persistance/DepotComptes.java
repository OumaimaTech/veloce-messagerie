package ma.ensi.messagerie.serveur.persistance;

import java.util.List;

/** Où les comptes sont conservés entre deux démarrages du serveur. */
public interface DepotComptes extends AutoCloseable {

    /** Le mot de passe n'est jamais stocké : seulement son empreinte PBKDF2, avec le sel et le nombre d'itérations. */
    record CompteEnregistre(String nomUtilisateur, String prenom, String nom, String telephone,
                            boolean telephoneVerifie, byte[] sel, byte[] empreinte, int iterations) {
    }

    List<CompteEnregistre> charger();

    void ajouter(CompteEnregistre compte);

    void marquerTelephoneVerifie(String nomUtilisateur);

    @Override
    void close();

    /** Sans conservation : les comptes ne vivent que le temps du serveur (tests). */
    static DepotComptes enMemoire() {
        return new DepotComptes() {
            @Override
            public List<CompteEnregistre> charger() {
                return List.of();
            }

            @Override
            public void ajouter(CompteEnregistre compte) {
            }

            @Override
            public void marquerTelephoneVerifie(String nomUtilisateur) {
            }

            @Override
            public void close() {
            }
        };
    }
}

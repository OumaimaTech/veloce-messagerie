package ma.ensi.messagerie.serveur.persistance;

import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.ResultatInscription;
import ma.ensi.messagerie.serveur.reseau.UtilisateurAuthentifie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComptesPersistantsTest {

    private static final String MOT_DE_PASSE = "motdepasse1";

    @TempDir
    Path dossier;

    @Test
    void unCompteSurvitAuRedemarrage() throws Exception {
        Path fichier = dossier.resolve("messagerie.db");
        try (DepotComptes depot = new DepotComptesSqlite(fichier.toString())) {
            GestionnaireAuthentification auth = new GestionnaireAuthentification(1_000, depot);
            assertEquals(ResultatInscription.CREE,
                    auth.creerCompte("Fatima Zahra", "El Idrissi", MOT_DE_PASSE, "0612345678"));
            auth.marquerTelephoneVerifie("0612345678");
        }
        try (DepotComptes depot = new DepotComptesSqlite(fichier.toString())) {
            DepotComptes.CompteEnregistre enregistre = depot.charger().get(0);
            assertEquals("Fatima Zahra", enregistre.prenom());
            assertEquals("El Idrissi", enregistre.nom());

            GestionnaireAuthentification auth = new GestionnaireAuthentification(1_000, depot);
            UtilisateurAuthentifie u = auth.authentifierParTelephone("+212612345678", MOT_DE_PASSE).orElseThrow();
            assertEquals("Fatima Zahra El Idrissi", u.nomComplet());
            assertTrue(u.telephoneVerifie());
            assertTrue(auth.authentifierParTelephone("+212612345678", "autremotdepasse").isEmpty());
            assertEquals(ResultatInscription.TELEPHONE_EXISTANT,
                    auth.creerCompte("Autre", "Personne", MOT_DE_PASSE, "0612345678"));
        }
        assertFalse(new String(Files.readAllBytes(fichier), StandardCharsets.ISO_8859_1).contains(MOT_DE_PASSE));
    }

    @Test
    void deuxPersonnesPeuventAvoirLeMemeNom() {
        GestionnaireAuthentification auth = new GestionnaireAuthentification(1_000);
        auth.creerCompte("Élodie", "Aït-Saïd", MOT_DE_PASSE, "0611111111");
        auth.creerCompte("Élodie", "Aït-Saïd", MOT_DE_PASSE, "0622222222");
        auth.creerCompte("محمد", "العلوي", MOT_DE_PASSE, "0633333333");
        assertEquals("elodie.aitsaid", auth.trouverParTelephone("0611111111").orElseThrow().nomUtilisateur());
        assertEquals("elodie.aitsaid2", auth.trouverParTelephone("0622222222").orElseThrow().nomUtilisateur());
        assertEquals("محمد العلوي", auth.trouverParTelephone("0633333333").orElseThrow().nomComplet());
    }
}

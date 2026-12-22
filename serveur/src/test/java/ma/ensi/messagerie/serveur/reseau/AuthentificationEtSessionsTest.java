package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.Ports;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthentificationEtSessionsTest {

    @Test
    void inscritEtAuthentifieUnUtilisateur() {
        GestionnaireAuthentification authentification = new GestionnaireAuthentification(1_000);
        assertTrue(authentification.inscrire("  Ahlam El Idrissi ", " Ahlam ", "motdepasse1"));
        assertFalse(authentification.inscrire("Autre", "ahlam", "autreMotDePasse"));
        assertTrue(authentification.existe("AHLAM"));
        assertEquals(1, authentification.nombreComptes());

        Optional<UtilisateurAuthentifie> profil = authentification.authentifier("AHLAM", "motdepasse1");
        assertTrue(profil.isPresent());
        assertEquals("ahlam", profil.get().nomUtilisateur());
        assertEquals("Ahlam El Idrissi", profil.get().nomComplet());

        assertTrue(authentification.authentifier("ahlam", "mauvaisMotDePasse").isEmpty());
        assertTrue(authentification.authentifier("inconnu", "motdepasse1").isEmpty());
        assertTrue(authentification.authentifier("", "").isEmpty());
        assertTrue(authentification.authentifier("a b", "motdepasse1").isEmpty());
    }

    @Test
    void refuseLesInscriptionsInvalides() {
        GestionnaireAuthentification authentification = new GestionnaireAuthentification(1_000);
        assertThrows(IllegalArgumentException.class,
                () -> authentification.inscrire("Ahlam", "ab", "motdepasse1"));
        assertThrows(IllegalArgumentException.class,
                () -> authentification.inscrire("Ahlam", "ahlam", "court"));
        assertThrows(IllegalArgumentException.class,
                () -> authentification.inscrire("  ", "ahlam", "motdepasse1"));
        assertEquals(0, authentification.nombreComptes());
        assertThrows(IllegalArgumentException.class, () -> new GestionnaireAuthentification(999));
    }

    @Test
    void gereLeCycleDeVieDesSessions() throws InterruptedException {
        GestionnaireSessions sessions = new GestionnaireSessions();
        Session premiere = sessions.creer("ahlam");
        Session seconde = sessions.creer("karim");
        assertNotEquals(premiere.getId(), seconde.getId());
        assertTrue(sessions.estActive(premiere.getId()));
        assertEquals(2, sessions.nombreSessionsActives());

        long avant = premiere.getDerniereActivite();
        Thread.sleep(5L);
        sessions.toucher(premiere.getId());
        assertTrue(premiere.getDerniereActivite() >= avant);
        assertTrue(sessions.trouver(premiere.getId()).isPresent());
        assertTrue(sessions.trouver("inconnue").isEmpty());

        sessions.fermer(premiere.getId());
        assertFalse(sessions.estActive(premiere.getId()));
        assertEquals(1, sessions.nombreSessionsActives());
        sessions.fermer(null);
        sessions.toucher("inconnue");
        assertEquals(1, sessions.nombreSessionsActives());
    }

    @Test
    void valideLaConfigurationServeur() {
        ConfigurationServeur configuration = ConfigurationServeur.parDefaut();
        assertEquals(Ports.CONTROLE, configuration.port());
        assertEquals(100, configuration.maxClients());
        assertEquals(5000, configuration.avecPort(5000).port());
        assertEquals(5, configuration.avecMaxClients(5).maxClients());
        assertEquals(10, configuration.avecMaxRequetesParSeconde(10).maxRequetesParSeconde());
        assertEquals(2_000L, configuration.avecDelaiInactiviteMs(2_000L).delaiInactiviteMs());
        assertEquals(1_500, configuration.avecIterationsPbkdf2(1_500).iterationsPbkdf2());

        assertThrows(IllegalArgumentException.class, () -> configuration.avecPort(-1));
        assertThrows(IllegalArgumentException.class, () -> configuration.avecPort(70_000));
        assertThrows(IllegalArgumentException.class, () -> configuration.avecMaxClients(0));
        assertThrows(IllegalArgumentException.class, () -> configuration.avecMaxRequetesParSeconde(0));
        assertThrows(IllegalArgumentException.class, () -> configuration.avecDelaiInactiviteMs(999L));
        assertThrows(IllegalArgumentException.class, () -> configuration.avecIterationsPbkdf2(999));
    }
}

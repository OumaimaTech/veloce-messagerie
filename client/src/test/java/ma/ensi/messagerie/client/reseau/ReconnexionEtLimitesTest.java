package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.serveur.reseau.ClientHandler;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.util.concurrent.TimeUnit;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReconnexionEtLimitesTest {

    private static ClientServiceImpl inscrireEtAuthentifier(Serveur serveur,
                                                            ServeurTestSupport.EcouteurTest ecouteur,
                                                            ConfigurationClient configuration, String nomComplet,
                                                            String nom, String motDePasse) throws Exception {
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, configuration);
        client.connecter("localhost", serveur.getPort());
        client.inscrire(nomComplet, nom, motDePasse);
        client.authentifier(nom, motDePasse);
        assertEquals(nom, ecouteur.connexions.poll(2, TimeUnit.SECONDS));
        return client;
    }

    @Test
    void reconnecteAutomatiquementApresCoupure() throws Exception {
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = new ClientServiceImpl(ecouteur,
                ServeurTestSupport.configurationReconnexionRapide());
        try {
            client.connecter("localhost", serveur.getPort());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
            client.authentifier("ahlam", "motdepasse1");
            assertEquals("ahlam", ecouteur.connexions.poll(2, TimeUnit.SECONDS));
            attendre(() -> serveur.getClientsConnectes().containsKey("ahlam"), 3_000L, "session initiale");
            ClientHandler premier = serveur.getClientsConnectes().get("ahlam");

            premier.fermer();

            assertEquals(Boolean.TRUE, ecouteur.reconnexions.poll(5, TimeUnit.SECONDS));
            assertEquals("ahlam", ecouteur.connexions.poll(2, TimeUnit.SECONDS));
            assertEquals(EtatConnexion.AUTHENTIFIE, client.etatConnexion());
            assertTrue(client.estAuthentifie());
            assertTrue(client.estConnecte());
            assertEquals("ahlam", client.nomUtilisateurCourant());
            assertEquals("Ahlam El Idrissi", client.nomCompletCourant());
            attendre(() -> {
                ClientHandler courant = serveur.getClientsConnectes().get("ahlam");
                return courant != null && courant != premier && courant.estAuthentifie();
            }, 3_000L, "nouveau gestionnaire authentifie");
            assertNotSame(premier, serveur.getClientsConnectes().get("ahlam"));
            attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un client connecte");
            attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une session active");
            assertTrue(serveur.listeConnectes().stream()
                    .anyMatch(utilisateur -> "ahlam".equals(utilisateur.nomUtilisateur())));
            assertNull(ecouteur.deconnexions.poll(300L, TimeUnit.MILLISECONDS));
            assertTrue(client.mesurerLatence() >= 0L);
            client.demanderListeConnectes();
            ecouteur.attendreListe(liste -> liste.size() == 1
                    && "ahlam".equals(liste.get(0).nomUtilisateur()), 3_000L);
        } finally {
            client.close();
            serveur.arreter();
        }
    }

    @Test
    void notifieLaPerteDeConnexionSansReconnexionAutomatique() throws Exception {
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
        try {
            client.connecter("localhost", serveur.getPort());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
            client.authentifier("ahlam", "motdepasse1");
            assertEquals("ahlam", ecouteur.connexions.poll(2, TimeUnit.SECONDS));
            attendre(() -> serveur.getClientsConnectes().containsKey("ahlam"), 3_000L, "session initiale");
            serveur.getClientsConnectes().get("ahlam").fermer();

            assertEquals(CodeErreur.CONNEXION_PERDUE, ecouteur.deconnexions.poll(3, TimeUnit.SECONDS));
            attendre(() -> client.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L, "client deconnecte");
            assertFalse(client.estConnecte());
            assertFalse(client.estAuthentifie());
            assertNull(client.nomUtilisateurCourant());
            assertNull(client.nomCompletCourant());
            assertNull(ecouteur.reconnexions.poll(300L, TimeUnit.MILLISECONDS));
            attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "plus aucun client connecte");
            attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "plus aucune session active");
            ServiceClientException apresPerte = assertThrows(ServiceClientException.class,
                    () -> client.envoyerMessage("karim", "Bonjour"));
            assertEquals(CodeErreur.NON_AUTHENTIFIE, apresPerte.getCode());
        } finally {
            client.close();
            serveur.arreter();
        }
    }

    @Test
    void limiteLeNombreDeClientsConnectes() throws Exception {
        ConfigurationServeur configuration = new ConfigurationServeur(0, 1, 100, 60_000L, 1_000);
        Serveur serveur = ServeurTestSupport.demarrer(configuration);
        ClientServiceImpl client1 = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                ServeurTestSupport.configurationSansReconnexion());
        ClientServiceImpl client2 = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                ServeurTestSupport.configurationSansReconnexion());
        ClientServiceImpl client3 = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                ServeurTestSupport.configurationSansReconnexion());
        try {
            client1.connecter("localhost", serveur.getPort());
            assertTrue(client1.estConnecte());
            attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "premiere connexion active");

            ServiceClientException refus = assertThrows(ServiceClientException.class,
                    () -> client2.connecter("localhost", serveur.getPort()));
            assertEquals(CodeErreur.CONNEXION_ECHOUEE, refus.getCode());
            assertFalse(client2.estConnecte());
            assertEquals(EtatConnexion.DECONNECTE, client2.etatConnexion());
            assertEquals(1, serveur.getNombreConnexionsActives());

            client1.deconnecter();
            attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "place liberee");
            client3.connecter("localhost", serveur.getPort());
            assertTrue(client3.estConnecte());
            attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "nouvelle connexion active");
        } finally {
            client1.close();
            client2.close();
            client3.close();
            serveur.arreter();
        }
    }

    @Test
    void limiteLeDebitDeRequetesParClient() throws Exception {
        ConfigurationServeur configuration = new ConfigurationServeur(0, 10, 5, 60_000L, 1_000);
        Serveur serveur = ServeurTestSupport.demarrer(configuration);
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
        try {
            client.connecter("localhost", serveur.getPort());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
            client.authentifier("ahlam", "motdepasse1");
            CodeErreur observee = null;
            for (int i = 0; i < 40 && observee == null; i++) {
                try {
                    client.mesurerLatence();
                } catch (ServiceClientException e) {
                    observee = e.getCode();
                }
            }
            assertEquals(CodeErreur.TROP_DE_REQUETES, observee);
            assertTrue(client.estAuthentifie());
            assertEquals(EtatConnexion.AUTHENTIFIE, client.etatConnexion());

            Thread.sleep(1_100L);
            assertTrue(client.mesurerLatence() >= 0L);
        } finally {
            client.close();
            serveur.arreter();
        }
    }

    @Test
    void fermeLaSessionApresInactivite() throws Exception {
        ConfigurationServeur configuration = new ConfigurationServeur(0, 10, 100, 1_000L, 1_000);
        Serveur serveur = ServeurTestSupport.demarrer(configuration);
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
        try {
            client.connecter("localhost", serveur.getPort());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
            client.authentifier("ahlam", "motdepasse1");
            assertEquals("ahlam", ecouteur.connexions.poll(2, TimeUnit.SECONDS));
            attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte");

            assertEquals(CodeErreur.CONNEXION_PERDUE, ecouteur.deconnexions.poll(5, TimeUnit.SECONDS));
            attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "client expire retirees");
            attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "session expiree fermee");
            attendre(() -> client.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L, "client deconnecte");
            assertFalse(client.estAuthentifie());
        } finally {
            client.close();
            serveur.arreter();
        }
    }

    @Test
    void echoueProprementQuandLeServeurEstIndisponible() throws Exception {
        int portLibre;
        try (ServerSocket socket = new ServerSocket(0)) {
            portLibre = socket.getLocalPort();
        }
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationReconnexionRapide());
        try {
            ServiceClientException erreur = assertThrows(ServiceClientException.class,
                    () -> client.connecter("localhost", portLibre));
            assertEquals(CodeErreur.CONNEXION_ECHOUEE, erreur.getCode());
            assertEquals(EtatConnexion.DECONNECTE, client.etatConnexion());
            assertFalse(client.estConnecte());
            assertFalse(client.estAuthentifie());
            assertThrows(ServiceClientException.class, () -> client.connecter("local host", portLibre));
            ServiceClientException horsConnexion = assertThrows(ServiceClientException.class,
                    () -> client.mesurerLatence());
            assertEquals(CodeErreur.CONNEXION_ECHOUEE, horsConnexion.getCode());
            assertNull(ecouteur.deconnexions.poll(200L, TimeUnit.MILLISECONDS));
            assertNull(ecouteur.reconnexions.poll(200L, TimeUnit.MILLISECONDS));
        } finally {
            client.close();
        }
    }
}

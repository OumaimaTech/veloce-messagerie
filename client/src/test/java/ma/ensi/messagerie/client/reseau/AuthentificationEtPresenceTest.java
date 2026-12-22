package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthentificationEtPresenceTest {

    private Serveur serveur;
    private final List<ClientServiceImpl> clients = new ArrayList<>();

    @BeforeEach
    void demarrerServeur() {
        serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
    }

    @AfterEach
    void arreterServeur() {
        for (ClientServiceImpl client : clients) {
            client.close();
        }
        clients.clear();
        serveur.arreter();
    }

    private ClientServiceImpl nouveauClient(ServeurTestSupport.EcouteurTest ecouteur) {
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
        clients.add(client);
        return client;
    }

    private void connecter(ClientServiceImpl client) throws Exception {
        client.connecter("localhost", serveur.getPort());
    }

    private void inscrireEtAuthentifier(ClientServiceImpl client, String nomComplet, String nom, String motDePasse)
            throws Exception {
        connecter(client);
        client.inscrire(nomComplet, nom, motDePasse);
        client.authentifier(nom, motDePasse);
    }

    @Test
    void inscriptionAuthentificationEtDiffusionDeLaPresence() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl clientA = nouveauClient(ecouteurA);
        connecter(clientA);
        assertEquals(EtatConnexion.CONNECTE, clientA.etatConnexion());
        assertTrue(clientA.estConnecte());
        assertFalse(clientA.estAuthentifie());
        assertNull(clientA.nomUtilisateurCourant());

        clientA.inscrire("Ahlam El Idrissi", "Ahlam", "motdepasse1");
        ServiceClientException doublon = assertThrows(ServiceClientException.class,
                () -> clientA.inscrire("Autre Personne", "ahlam", "motdepasse2"));
        assertEquals(CodeErreur.UTILISATEUR_EXISTANT, doublon.getCode());

        ServiceClientException mauvaisMotDePasse = assertThrows(ServiceClientException.class,
                () -> clientA.authentifier("ahlam", "mauvaisMotDePasse"));
        assertEquals(CodeErreur.IDENTIFIANTS_INVALIDES, mauvaisMotDePasse.getCode());
        assertEquals(EtatConnexion.CONNECTE, clientA.etatConnexion());

        clientA.authentifier("AHLAM", "motdepasse1");
        assertEquals(EtatConnexion.AUTHENTIFIE, clientA.etatConnexion());
        assertTrue(clientA.estAuthentifie());
        assertEquals("ahlam", clientA.nomUtilisateurCourant());
        assertEquals("Ahlam El Idrissi", clientA.nomCompletCourant());
        assertEquals("ahlam", ecouteurA.connexions.poll(2, TimeUnit.SECONDS));
        ecouteurA.attendreListe(liste -> liste.size() == 1
                && "ahlam".equals(liste.get(0).nomUtilisateur()), 3_000L);

        ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl clientB = nouveauClient(ecouteurB);
        inscrireEtAuthentifier(clientB, "Karim Bennani", "karim", "motdepasse2");
        ecouteurA.attendreListe(liste -> liste.size() == 2
                && contient(liste, "ahlam") && contient(liste, "karim"), 3_000L);
        ecouteurB.attendreListe(liste -> liste.size() == 2
                && contient(liste, "ahlam") && contient(liste, "karim"), 3_000L);
        assertEquals(2, serveur.getNombreClientsConnectes());
        assertEquals(2, serveur.getSessions().nombreSessionsActives());
        assertTrue(serveur.getClientsConnectes().containsKey("ahlam"));
        assertTrue(serveur.getClientsConnectes().containsKey("karim"));
        assertEquals(2, serveur.getClientsConnectes().size());

        clientB.demanderListeConnectes();
        ecouteurB.attendreListe(liste -> liste.size() == 2 && contient(liste, "karim"), 3_000L);

        clientB.deconnecter();
        ecouteurA.attendreListe(liste -> liste.size() == 1 && contient(liste, "ahlam"), 3_000L);
        attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un seul client connecte");
        attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une seule session active");
        assertEquals(EtatConnexion.DECONNECTE, clientB.etatConnexion());
        assertFalse(clientB.estConnecte());

        clientA.deconnecter();
        attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "plus aucun client connecte");
        attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "plus aucune session active");
        attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "plus aucune connexion active");
    }

    @Test
    void refuseLesRequetesAvantAuthentificationEtApresDeconnexion() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = nouveauClient(ecouteur);
        connecter(client);
        ServiceClientException nonAuthentifie = assertThrows(ServiceClientException.class,
                () -> client.envoyerMessage("karim", "Bonjour"));
        assertEquals(CodeErreur.NON_AUTHENTIFIE, nonAuthentifie.getCode());
        ServiceClientException signalNonAuthentifie = assertThrows(ServiceClientException.class,
                () -> client.envoyerSignalAppel("karim", "appel-1",
                        ma.ensi.messagerie.commun.protocole.TypeSignalAppel.INVITATION, true));
        assertEquals(CodeErreur.NON_AUTHENTIFIE, signalNonAuthentifie.getCode());

        client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
        client.authentifier("ahlam", "motdepasse1");
        client.deconnecter();
        assertEquals(EtatConnexion.DECONNECTE, client.etatConnexion());
        ServiceClientException apresDeconnexion = assertThrows(ServiceClientException.class,
                () -> client.envoyerMessage("karim", "Bonjour"));
        assertEquals(CodeErreur.NON_AUTHENTIFIE, apresDeconnexion.getCode());
        assertThrows(ServiceClientException.class, () -> client.authentifier("ahlam", "motdepasse1"));
    }

    @Test
    void remplaceLaSessionExistanteSansReconnexionAutomatique() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteur1 = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client1 = new ClientServiceImpl(ecouteur1, ServeurTestSupport.configurationReconnexionRapide());
        clients.add(client1);
        inscrireEtAuthentifier(client1, "Ahlam El Idrissi", "ahlam", "motdepasse1");

        ServeurTestSupport.EcouteurTest ecouteur2 = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client2 = nouveauClient(ecouteur2);
        connecter(client2);
        client2.authentifier("ahlam", "motdepasse1");
        assertEquals("ahlam", client2.nomUtilisateurCourant());

        CodeErreur raison = ecouteur1.deconnexions.poll(3, TimeUnit.SECONDS);
        assertEquals(CodeErreur.SESSION_REMPLACEE, raison);
        attendre(() -> client1.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L, "client remplace deconnecte");
        assertFalse(client1.estAuthentifie());
        assertNull(ecouteur1.reconnexions.poll(400L, TimeUnit.MILLISECONDS));
        attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un seul client actif");
        attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une seule session active");
        assertNotNull(serveur.getClientsConnectes().get("ahlam"));
        assertEquals(EtatConnexion.AUTHENTIFIE, client2.etatConnexion());
        assertEquals("ahlam", serveur.listeConnectes().get(0).nomUtilisateur());
    }

    @Test
    void refuseLesInscriptionsEtSignauxInvalidesCoteClient() throws Exception {
        ClientServiceImpl client = nouveauClient(new ServeurTestSupport.EcouteurTest());
        connecter(client);
        ServiceClientException nomCourt = assertThrows(ServiceClientException.class,
                () -> client.inscrire("Ahlam", "ab", "motdepasse1"));
        assertEquals(CodeErreur.DONNEES_INVALIDES, nomCourt.getCode());
        ServiceClientException motDePasseCourt = assertThrows(ServiceClientException.class,
                () -> client.inscrire("Ahlam", "ahlam", "court"));
        assertEquals(CodeErreur.DONNEES_INVALIDES, motDePasseCourt.getCode());
        client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
        client.authentifier("ahlam", "motdepasse1");
        ServiceClientException autoDestinataire = assertThrows(ServiceClientException.class,
                () -> client.envoyerSignalAppel("ahlam", "appel-1",
                        ma.ensi.messagerie.commun.protocole.TypeSignalAppel.INVITATION, true));
        assertEquals(CodeErreur.SIGNAL_INVALIDE, autoDestinataire.getCode());
        ServiceClientException signalInconnu = assertThrows(ServiceClientException.class,
                () -> client.envoyerSignalAppel("inconnu", "appel-1",
                        ma.ensi.messagerie.commun.protocole.TypeSignalAppel.INVITATION, true));
        assertEquals(CodeErreur.DESTINATAIRE_INTROUVABLE, signalInconnu.getCode());
    }

    private static boolean contient(List<UtilisateurConnecte> liste, String nomUtilisateur) {
        return liste.stream().anyMatch(utilisateur -> nomUtilisateur.equals(utilisateur.nomUtilisateur()));
    }
}

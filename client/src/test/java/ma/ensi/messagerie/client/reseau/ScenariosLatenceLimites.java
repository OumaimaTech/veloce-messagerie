package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.net.ServerSocket;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosLatenceLimites {

    private ScenariosLatenceLimites() {
    }

    static void executerLatence() {
        titre("Latence et pings");
        executerLat01();
        executerLat02();
    }

    static void executerLimites() {
        titre("Limites de charge, debit, inactivite et cycle de vie");
        executerLim01();
        executerLim02();
        executerLim03();
        executerLim04();
        executerLim05();
        executerLim06();
    }

    private static void executerLat01() {
        executer("LAT-01", "Mesure de latence avant et apres authentification", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                egal(-1L, client.derniereLatenceMs(), "latence initiale");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, client::mesurerLatence);
                egal(-1L, client.derniereLatenceMs(), "latence inchangee apres echec");
                client.connecter("localhost", serveur.getPort());
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres connexion");
                long avantAuth = client.mesurerLatence();
                verifier(avantAuth >= 0L, "latence avant authentification positive");
                egal(avantAuth, client.derniereLatenceMs(), "derniere latence avant authentification");
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                long derniere = avantAuth;
                for (int i = 0; i < 5; i++) {
                    derniere = client.mesurerLatence();
                    verifier(derniere >= 0L, "latence authentifiee positive");
                    egal(derniere, client.derniereLatenceMs(), "derniere latence mise a jour");
                }
                verifier(client.estAuthentifie(), "client toujours authentifie");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerLat02() {
        executer("LAT-02", "Ping periodique automatique apres authentification", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ConfigurationClient configuration = new ConfigurationClient(false, 3, 50L, 200L, 2_000L, 150L);
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, configuration);
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                egal(-1L, client.derniereLatenceMs(), "aucun ping periodique avant authentification");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                attendre(() -> client.derniereLatenceMs() >= 0L, 3_000L, "ping periodique execute");
                verifier(client.derniereLatenceMs() <= 1_500L, "latence periodique plausible");
                verifier(client.estAuthentifie(), "client authentifie apres ping periodique");
                Thread.sleep(400L);
                verifier(client.estAuthentifie(), "client authentifie apres plusieurs pings periodiques");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat inchange");
                aucunEvenement(ecouteur.deconnexions, 100L, "aucune deconnexion pendant les pings");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerLim01() {
        executer("LIM-01", "Limite maxClients : refus, liberation de place et reconnexion", () -> {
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
                verifier(client1.estConnecte(), "premier client connecte");
                attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "premiere connexion active");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client2.connecter("localhost", serveur.getPort()));
                verifier(!client2.estConnecte(), "second client refuse");
                egal(EtatConnexion.DECONNECTE, client2.etatConnexion(), "etat du second client refuse");
                egal(1, serveur.getNombreConnexionsActives(), "une seule connexion active");
                client1.deconnecter();
                attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "place liberee");
                client2.connecter("localhost", serveur.getPort());
                verifier(client2.estConnecte(), "second client connecte apres liberation");
                attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "seconde connexion active");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client3.connecter("localhost", serveur.getPort()));
                verifier(!client3.estConnecte(), "troisieme client refuse");
                egal(1, serveur.getNombreConnexionsActives(), "toujours une seule connexion active");
                client2.deconnecter();
                attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "place liberee une seconde fois");
                client3.connecter("localhost", serveur.getPort());
                verifier(client3.estConnecte(), "troisieme client connecte apres liberation");
                attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "troisieme connexion active");
            } finally {
                nettoyer(serveur, client1, client2, client3);
            }
        });
    }

    private static void executerLim02() {
        executer("LIM-02", "Limitation de debit par client : TROP_DE_REQUETES puis retablissement", () -> {
            ConfigurationServeur configuration = new ConfigurationServeur(0, 10, 5, 60_000L, 1_000);
            Serveur serveur = ServeurTestSupport.demarrer(configuration);
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                CodeErreur observee = null;
                for (int i = 0; i < 40 && observee == null; i++) {
                    try {
                        client.mesurerLatence();
                    } catch (ServiceClientException e) {
                        if (e.getCode() != CodeErreur.TROP_DE_REQUETES) {
                            throw e;
                        }
                        observee = e.getCode();
                    }
                }
                egal(CodeErreur.TROP_DE_REQUETES, observee, "code de limitation de debit");
                verifier(client.estAuthentifie(), "client toujours authentifie apres limitation");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat inchange apres limitation");
                egal("ahlam", client.nomUtilisateurCourant(), "nom courant conserve");
                aucunEvenement(ecouteur.deconnexions, 150L, "aucune deconnexion pour limitation de debit");
                Thread.sleep(1_100L);
                verifier(client.mesurerLatence() >= 0L, "ping accepte apres la fenetre");
                verifier(client.estAuthentifie(), "client toujours authentifie apres retablissement");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerLim03() {
        executer("LIM-03", "Limitation de debit isolee par client", () -> {
            ConfigurationServeur configuration = new ConfigurationServeur(0, 10, 5, 60_000L, 1_000);
            Serveur serveur = ServeurTestSupport.demarrer(configuration);
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                attendre(() -> serveur.getNombreClientsConnectes() == 2, 3_000L, "deux clients connectes");
                CodeErreur observee = null;
                for (int i = 0; i < 40 && observee == null; i++) {
                    try {
                        clientA.mesurerLatence();
                    } catch (ServiceClientException e) {
                        if (e.getCode() != CodeErreur.TROP_DE_REQUETES) {
                            throw e;
                        }
                        observee = e.getCode();
                    }
                }
                egal(CodeErreur.TROP_DE_REQUETES, observee, "client A limite");
                verifier(clientB.mesurerLatence() >= 0L, "client B non affecte par la limitation de A");
                verifier(clientA.estAuthentifie() && clientB.estAuthentifie(), "les deux clients restent authentifies");
                aucunEvenement(ecouteurA.deconnexions, 150L, "pas de deconnexion chez A");
                aucunEvenement(ecouteurB.deconnexions, 100L, "pas de deconnexion chez B");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerLim04() {
        executer("LIM-04", "Expiration de session apres inactivite", () -> {
            ConfigurationServeur configuration = new ConfigurationServeur(0, 10, 100, 1_000L, 1_000);
            Serveur serveur = ServeurTestSupport.demarrer(configuration);
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte cote serveur");
                egal(CodeErreur.CONNEXION_PERDUE, recevoir(ecouteur.deconnexions, 5_000L, "deconnexion inactivite"),
                        "raison de deconnexion apres inactivite");
                attendre(() -> client.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L, "client deconnecte");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client nettoye apres inactivite");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites effacees apres inactivite");
                attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "client expire retire");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "session expiree fermee");
                attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "connexion expiree fermee");
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage("karim", "Bonjour"));
                aucunEvenement(ecouteur.reconnexions, 150L, "aucune reconnexion automatique desactivee");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerLim05() {
        executer("LIM-05", "Fermeture definitive du client (close) et operations refusees", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur,
                    ServeurTestSupport.configurationReconnexionRapide());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte");
                client.close();
                egal(EtatConnexion.FERME, client.etatConnexion(), "etat ferme");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client ferme");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites effacees apres fermeture");
                client.close();
                egal(EtatConnexion.FERME, client.etatConnexion(), "fermeture idempotente");
                attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "client retire du serveur");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "session fermee");
                attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "connexion fermee");
                attendreErreur(CodeErreur.SERVICE_FERME, () -> client.connecter("localhost", serveur.getPort()));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage("karim", "Bonjour"));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, client::mesurerLatence);
                aucunEvenement(ecouteur.deconnexions, 150L, "aucune notification pour fermeture volontaire");
                aucunEvenement(ecouteur.reconnexions, 50L, "aucune reconnexion apres fermeture");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerLim06() {
        executer("LIM-06", "Cycle de vie serveur : double demarrage, port occupe, arret et redemarrage", () -> {
            int portLibre;
            try (ServerSocket socket = new ServerSocket(0)) {
                portLibre = socket.getLocalPort();
            }
            ConfigurationServeur configuration = new ConfigurationServeur(portLibre, 5, 100, 60_000L, 1_000);
            Serveur premier = new Serveur(TlsSupport.contexteServeurParDefaut(), configuration);
            Serveur second = null;
            try {
                premier.demarrer();
                verifier(premier.estDemarre(), "serveur demarre");
                egal(portLibre, premier.getPort(), "port d'ecoute");
                attendreIllegalState(premier::demarrer);
                second = new Serveur(TlsSupport.contexteServeurParDefaut(), configuration);
                Serveur secondLocal = second;
                attendreIllegalState(secondLocal::demarrer);
                verifier(!second.estDemarre(), "second serveur non demarre");
                premier.arreter();
                premier.arreter();
                verifier(!premier.estDemarre(), "serveur arrete");
                Serveur troisieme = new Serveur(TlsSupport.contexteServeurParDefaut(), configuration);
                try {
                    troisieme.demarrer();
                    verifier(troisieme.estDemarre(), "serveur redemarre sur le meme port");
                    egal(portLibre, troisieme.getPort(), "port conserve apres redemarrage");
                } finally {
                    troisieme.arreter();
                    verifier(!troisieme.estDemarre(), "serveur redemarre arrete");
                }
            } finally {
                premier.arreter();
                if (second != null) {
                    second.arreter();
                }
            }
        });
    }
}

package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.serveur.reseau.ClientHandler;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.net.ServerSocket;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosReconnexion {

    private ScenariosReconnexion() {
    }

    static void executerReconnexion() {
        titre("Reconnexion automatique et pertes de connexion");
        executerRec01();
        executerRec02();
        executerRec03();
        executerRec04();
        executerRec05();
        executerRec06();
    }

    private static void executerRec01() {
        executer("REC-01", "Reconnexion automatique apres fermeture du gestionnaire serveur", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur,
                    ServeurTestSupport.configurationReconnexionRapide());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion initiale");
                ecouteur.attendreListe(liste -> liste.size() == 1
                        && "ahlam".equals(liste.get(0).nomUtilisateur()), 3_000L);
                attendre(() -> {
                    ClientHandler handler = serveur.getClientsConnectes().get("ahlam");
                    return handler != null && handler.estAuthentifie();
                }, 3_000L, "session initiale");
                int listesAvant = ecouteur.notificationsListe.get();
                ClientHandler premier = serveur.getClientsConnectes().get("ahlam");
                premier.fermer();
                egal(Boolean.TRUE, recevoir(ecouteur.reconnexions, 5_000L, "onReconnexion(true)"),
                        "reconnexion reussie");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion apres reconnexion"),
                        "onConnexion apres reconnexion");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat apres reconnexion");
                verifier(client.estAuthentifie() && client.estConnecte(), "client reconnecte et authentifie");
                egal("ahlam", client.nomUtilisateurCourant(), "nom courant");
                egal("Ahlam El Idrissi", client.nomCompletCourant(), "nom complet courant");
                attendre(() -> {
                    ClientHandler courant = serveur.getClientsConnectes().get("ahlam");
                    return courant != null && courant != premier && courant.estAuthentifie();
                }, 3_000L, "nouveau gestionnaire authentifie");
                verifier(serveur.getClientsConnectes().get("ahlam") != premier, "gestionnaire remplace");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une session active");
                verifier(serveur.listeConnectes().stream()
                        .anyMatch(utilisateur -> "ahlam".equals(utilisateur.nomUtilisateur())),
                        "ahlam present dans la liste serveur");
                attendre(() -> ecouteur.notificationsListe.get() > listesAvant, 3_000L, "liste rediffusee");
                aucunEvenement(ecouteur.deconnexions, 300L, "aucune deconnexion pendant la reconnexion");
                verifier(client.mesurerLatence() >= 0L, "ping apres reconnexion");
                client.demanderListeConnectes();
                ecouteur.attendreListe(liste -> liste.size() == 1
                        && "ahlam".equals(liste.get(0).nomUtilisateur()), 3_000L);
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerRec02() {
        executer("REC-02", "Perte de connexion sans reconnexion automatique puis reconnexion manuelle", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion initiale");
                attendre(() -> serveur.getClientsConnectes().containsKey("ahlam"), 3_000L, "session initiale");
                serveur.getClientsConnectes().get("ahlam").fermer();
                egal(CodeErreur.CONNEXION_PERDUE, recevoir(ecouteur.deconnexions, 3_000L, "deconnexion"),
                        "raison de la perte");
                attendre(() -> client.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L, "client deconnecte");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client deconnecte et non authentifie");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites effacees apres perte");
                aucunEvenement(ecouteur.reconnexions, 300L, "aucune reconnexion automatique");
                attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "plus aucun client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "plus aucune session active");
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage("karim", "Bonjour"));
                client.connecter("localhost", serveur.getPort());
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "reconnexion manuelle etablie");
                client.authentifier("ahlam", "motdepasse1");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "reauthentification manuelle");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "second onConnexion"), "second onConnexion");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client de nouveau connecte");
                verifier(client.mesurerLatence() >= 0L, "ping apres reconnexion manuelle");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerRec03() {
        executer("REC-03", "Serveur arrete : echec definitif de reconnexion et notification", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ConfigurationClient configuration = new ConfigurationClient(true, 2, 50L, 100L, 1_000L, 60_000L);
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, configuration);
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion initiale");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte");
                int port = serveur.getPort();
                serveur.arreter();
                egal(Boolean.FALSE, recevoir(ecouteur.reconnexions, 5_000L, "onReconnexion(false)"),
                        "echec de reconnexion signale");
                egal(CodeErreur.CONNEXION_PERDUE, recevoir(ecouteur.deconnexions, 2_000L, "deconnexion finale"),
                        "code de deconnexion finale");
                attendre(() -> client.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L, "client deconnecte");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client non connecte");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites effacees apres echec definitif");
                aucunEvenement(ecouteur.reconnexions, 400L, "aucune tentative supplementaire");
                aucunEvenement(ecouteur.deconnexions, 100L, "aucune notification supplementaire");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE,
                        () -> client.connecter("localhost", port));
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres tentative sur serveur arrete");
                verifier(!client.estConnecte(), "toujours non connecte");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerRec04() {
        executer("REC-04", "Redemarrage du serveur sur le meme port : reconnexion automatique reussie", () -> {
            int portLibre;
            try (ServerSocket socket = new ServerSocket(0)) {
                portLibre = socket.getLocalPort();
            }
            ConfigurationServeur configuration = new ConfigurationServeur(portLibre, 10, 100, 60_000L, 1_000);
            GestionnaireAuthentification authentification = new GestionnaireAuthentification(1_000);
            Serveur premier = new Serveur(TlsSupport.contexteServeurParDefaut(), configuration, authentification);
            Serveur second = null;
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ConfigurationClient configurationClient = new ConfigurationClient(true, 20, 50L, 200L, 2_000L, 60_000L);
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, configurationClient);
            try {
                premier.demarrer();
                client.connecter("localhost", premier.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion initiale");
                attendre(() -> premier.getNombreClientsConnectes() == 1, 3_000L, "client connecte au premier serveur");
                premier.arreter();
                for (int tentative = 0; tentative < 30 && second == null; tentative++) {
                    Serveur candidat = new Serveur(TlsSupport.contexteServeurParDefaut(), configuration, authentification);
                    try {
                        candidat.demarrer();
                        second = candidat;
                    } catch (IllegalStateException e) {
                        candidat.arreter();
                        Thread.sleep(50L);
                    }
                }
                verifier(second != null, "redemarrage du serveur sur le meme port");
                egal(Boolean.TRUE, recevoir(ecouteur.reconnexions, 6_000L, "onReconnexion(true) apres redemarrage"),
                        "reconnexion reussie apres redemarrage");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion apres redemarrage"),
                        "onConnexion apres redemarrage");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat apres redemarrage");
                verifier(client.estAuthentifie(), "client reauthentifie aupres du nouveau serveur");
                Serveur serveurActif = second;
                attendre(() -> serveurActif.getClientsConnectes().containsKey("ahlam"), 3_000L,
                        "client present sur le second serveur");
                attendre(() -> serveurActif.getSessions().nombreSessionsActives() == 1, 3_000L,
                        "session active sur le second serveur");
                verifier(client.mesurerLatence() >= 0L, "ping sur le second serveur");
                client.demanderListeConnectes();
                ecouteur.attendreListe(liste -> liste.size() == 1
                        && "ahlam".equals(liste.get(0).nomUtilisateur()), 3_000L);
                aucunEvenement(ecouteur.deconnexions, 200L, "aucune deconnexion pendant la reprise");
            } finally {
                if (second != null) {
                    second.arreter();
                }
                premier.arreter();
                client.close();
            }
        });
    }

    private static void executerRec05() {
        executer("REC-05", "Fermeture du client pendant la boucle de reconnexion", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ConfigurationClient configuration = new ConfigurationClient(true, 5, 150L, 600L, 2_000L, 60_000L);
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, configuration);
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion initiale");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte");
                serveur.arreter();
                attendre(() -> client.etatConnexion() == EtatConnexion.RECONNEXION, 3_000L, "etat reconnexion");
                client.close();
                egal(EtatConnexion.FERME, client.etatConnexion(), "etat ferme apres close");
                Thread.sleep(700L);
                aucunEvenement(ecouteur.reconnexions, 200L, "aucune notification de reconnexion");
                aucunEvenement(ecouteur.deconnexions, 100L, "aucune notification de deconnexion");
                egal(EtatConnexion.FERME, client.etatConnexion(), "etat ferme conserve");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client ferme");
                attendreErreur(CodeErreur.SERVICE_FERME, () -> client.connecter("localhost", serveur.getPort()));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage("karim", "Bonjour"));
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerRec06() {
        executer("REC-06", "Reconnexions automatiques successives", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur,
                    ServeurTestSupport.configurationReconnexionRapide());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion initiale");
                attendre(() -> {
                    ClientHandler handler = serveur.getClientsConnectes().get("ahlam");
                    return handler != null && handler.estAuthentifie();
                }, 3_000L, "session initiale");
                for (int cycle = 1; cycle <= 2; cycle++) {
                    ClientHandler ancien = serveur.getClientsConnectes().get("ahlam");
                    ancien.fermer();
                    egal(Boolean.TRUE, recevoir(ecouteur.reconnexions, 5_000L, "onReconnexion(true) cycle " + cycle),
                            "reconnexion cycle " + cycle);
                    egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion cycle " + cycle),
                            "onConnexion cycle " + cycle);
                    int numero = cycle;
                    attendre(() -> {
                        ClientHandler courant = serveur.getClientsConnectes().get("ahlam");
                        return courant != null && courant != ancien && courant.estAuthentifie();
                    }, 3_000L, "nouveau gestionnaire cycle " + numero);
                    attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un client cycle " + numero);
                    attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L,
                            "une session cycle " + numero);
                    verifier(client.estAuthentifie() && client.estConnecte(), "client authentifie cycle " + numero);
                    verifier(client.mesurerLatence() >= 0L, "ping cycle " + numero);
                }
                aucunEvenement(ecouteur.deconnexions, 250L, "aucune deconnexion pendant les reconnexions");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }
}

package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.net.ServerSocket;
import java.util.concurrent.TimeUnit;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosConnexionAuth {

    private ScenariosConnexionAuth() {
    }

    static void executerConnexion() {
        titre("Connexion TLS");
        executerConn01();
        executerConn02();
        executerConn03();
        executerConn04();
        executerConn05();
    }

    static void executerAuth() {
        titre("Inscription et authentification");
        executerAuth01();
        executerAuth02();
        executerAuth03();
        executerAuth04();
        executerAuth05();
        executerAuth06();
        executerAuth07();
    }

    private static void executerConn01() {
        executer("CONN-01", "Connexion TLS localhost, ping de verification et latence", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                verifier(client.estConnecte(), "client connecte");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres connexion");
                verifier(!client.estAuthentifie(), "non authentifie avant connexion");
                long latence = client.mesurerLatence();
                verifier(latence >= 0L, "latence positive");
                attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "connexion active cote serveur");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerConn02() {
        executer("CONN-02", "Connexion TLS via 127.0.0.1 (SAN IP du certificat)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("127.0.0.1", serveur.getPort());
                verifier(client.estConnecte(), "client connecte par adresse IP");
                verifier(client.mesurerLatence() >= 0L, "ping via IP");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerConn03() {
        executer("CONN-03", "Adresse ou port invalide refuse proprement", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter("local host", serveur.getPort()));
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres adresse invalide");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter("localhost", 0));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter("localhost", 70_000));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter(null, serveur.getPort()));
                verifier(!client.estConnecte(), "toujours deconnecte apres refus");
                client.connecter("localhost", serveur.getPort());
                verifier(client.estConnecte(), "connexion valide possible ensuite");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerConn04() {
        executer("CONN-04", "Serveur indisponible : erreur CONNEXION_ECHOUEE sans reconnexion", () -> {
            int portFerme;
            try (ServerSocket socket = new ServerSocket(0)) {
                portFerme = socket.getLocalPort();
            }
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur,
                    ServeurTestSupport.configurationReconnexionRapide());
            try {
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter("localhost", portFerme));
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres echec");
                verifier(!client.estConnecte(), "non connecte apres echec");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, client::mesurerLatence);
                aucunEvenement(ecouteur.deconnexions, 250L, "aucune notification de deconnexion");
                aucunEvenement(ecouteur.reconnexions, 50L, "aucune tentative de reconnexion");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerConn05() {
        executer("CONN-05", "Double appel a connecter refuse (REQUETE_INVALIDE)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                attendreErreur(CodeErreur.REQUETE_INVALIDE, () -> client.connecter("localhost", serveur.getPort()));
                verifier(client.estConnecte(), "toujours connecte apres refus");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth01() {
        executer("AUTH-01", "Inscription reussie sans authentification automatique", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres inscription");
                verifier(!client.estAuthentifie(), "inscription ne authentifie pas");
                verifier(client.nomUtilisateurCourant() == null, "aucun nom courant");
                aucunEvenement(ecouteur.connexions, 150L, "pas de callback onConnexion");
                egal(0, ecouteur.notificationsListe.get(), "pas de diffusion de liste");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth02() {
        executer("AUTH-02", "Inscription en doublon refusee (UTILISATEUR_EXISTANT)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                attendreErreur(CodeErreur.UTILISATEUR_EXISTANT,
                        () -> client.inscrire("Autre Personne", "ahlam", "motdepasse2"));
                attendreErreur(CodeErreur.UTILISATEUR_EXISTANT,
                        () -> client.inscrire("Autre Personne", "AHLAM", "motdepasse2"));
                egal(1, serveur.getAuthentification().nombreComptes(), "un seul compte cree");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth03() {
        executer("AUTH-03", "Inscription invalide refusee (DONNEES_INVALIDES)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> client.inscrire("   ", "ahlam", "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> client.inscrire(null, "ahlam", "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> client.inscrire("Ahlam", "ab", "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> client.inscrire("Ahlam", "ah lam", "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> client.inscrire("Ahlam", "ahlam", "court"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire("Ahlam", "ahlam", "x".repeat(129)));
                egal(0, serveur.getAuthentification().nombreComptes(), "aucun compte cree");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth04() {
        executer("AUTH-04", "Identifiants invalides refuses (IDENTIFIANTS_INVALIDES)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier("ahlam", "mauvaisMotDePasse"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier("inconnu", "motdepasse1"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier("", "motdepasse1"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier(null, "motdepasse1"));
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres echecs");
                verifier(!client.estAuthentifie(), "toujours non authentifie");
                verifier(client.nomUtilisateurCourant() == null, "aucun nom courant");
                aucunEvenement(ecouteur.connexions, 150L, "pas de callback onConnexion");
                client.authentifier("ahlam", "motdepasse1");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "authentification valide apres echecs");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth05() {
        executer("AUTH-05", "Authentification reussie avec normalisation du nom et callback", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier(" AHLAM ", "motdepasse1");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat authentifie");
                verifier(client.estAuthentifie(), "estAuthentifie");
                verifier(client.estConnecte(), "estConnecte");
                egal("ahlam", client.nomUtilisateurCourant(), "nom normalise");
                egal("Ahlam El Idrissi", client.nomCompletCourant(), "nom complet");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                ecouteur.attendreListe(liste -> liste.size() == 1
                        && "ahlam".equals(liste.get(0).nomUtilisateur()), 3_000L);
                UtilisateurConnecte ahlam = ecouteur.derniersConnectes.get().get(0);
                egal("Ahlam El Idrissi", ahlam.nomComplet(), "nom complet dans la liste");
                verifier(ahlam.enLigne(), "enLigne");
                verifier(ahlam.connecteDepuis() > 0L, "connecteDepuis");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte cote serveur");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "session active");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth06() {
        executer("AUTH-06", "Requetes protegees refusees avant auth, apres auth et apres deconnexion", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ClientServiceImpl client = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                    ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage("karim", "Bonjour"));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.marquerCommeLu(1L));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, client::demanderListeConnectes);
                attendreErreur(CodeErreur.NON_AUTHENTIFIE,
                        () -> client.envoyerSignalAppel("karim", "appel-1", TypeSignalAppel.INVITATION, true));
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                attendreErreur(CodeErreur.REQUETE_INVALIDE,
                        () -> client.authentifier("ahlam", "motdepasse1"));
                attendreErreur(CodeErreur.REQUETE_INVALIDE,
                        () -> client.inscrire("Autre Personne", "autre", "motdepasse2"));
                client.deconnecter();
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres deconnexion");
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage("karim", "Bonjour"));
                attendreErreur(CodeErreur.REQUETE_INVALIDE,
                        () -> client.authentifier("ahlam", "motdepasse1"));
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerAuth07() {
        executer("AUTH-07", "Deconnexion volontaire, nettoyage serveur et re-connexion", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter("localhost", serveur.getPort());
                client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
                client.authentifier("ahlam", "motdepasse1");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "onConnexion initiale"), "onConnexion");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "session active");
                client.deconnecter();
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat deconnecte");
                verifier(!client.estConnecte(), "non connecte");
                verifier(!client.estAuthentifie(), "non authentifie");
                verifier(client.nomUtilisateurCourant() == null, "nom efface");
                verifier(client.nomCompletCourant() == null, "nom complet efface");
                aucunEvenement(ecouteur.deconnexions, 250L, "pas de notification pour deconnexion volontaire");
                aucunEvenement(ecouteur.reconnexions, 50L, "pas de reconnexion automatique");
                attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "zero client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "zero session active");
                attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "zero connexion active");
                client.connecter("localhost", serveur.getPort());
                verifier(client.estConnecte(), "re-connexion apres deconnexion");
                client.authentifier("ahlam", "motdepasse1");
                verifier(client.estAuthentifie(), "re-authentification apres deconnexion");
                egal("ahlam", recevoir(ecouteur.connexions, 2_000L, "second onConnexion"), "second onConnexion");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "client reconnecte");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }
}

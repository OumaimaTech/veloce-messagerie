package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.EtatConnexion;
import ma.ensi.messagerie.serveur.reseau.ClientHandler;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.util.List;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosPresenceSession {

    private ScenariosPresenceSession() {
    }

    static void executerPresence() {
        titre("Presence et liste des connectes");
        executerPres01();
        executerPres02();
        executerPres03();
        executerPres04();
    }

    static void executerSession() {
        titre("Sessions et remplacement");
        executerSess01();
        executerSess02();
    }

    private static boolean listeContient(List<UtilisateurConnecte> liste, String... noms) {
        if (liste.size() != noms.length) {
            return false;
        }
        for (int i = 0; i < noms.length; i++) {
            if (!noms[i].equals(liste.get(i).nomUtilisateur())) {
                return false;
            }
        }
        return true;
    }

    private static void executerPres01() {
        executer("PRES-01", "Diffusion de la liste des connectes a chaque authentification", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                ecouteurA.attendreListe(liste -> listeContient(liste, "ahlam"), 3_000L);
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                ecouteurA.attendreListe(liste -> listeContient(liste, "ahlam", "karim"), 3_000L);
                ecouteurB.attendreListe(liste -> listeContient(liste, "ahlam", "karim"), 3_000L);
                UtilisateurConnecte ahlam = ecouteurA.derniersConnectes.get().get(0);
                UtilisateurConnecte karim = ecouteurA.derniersConnectes.get().get(1);
                egal("Ahlam El Idrissi", ahlam.nomComplet(), "nom complet ahlam");
                egal("Karim Bennani", karim.nomComplet(), "nom complet karim");
                verifier(ahlam.enLigne() && karim.enLigne(), "utilisateurs en ligne");
                verifier(ahlam.connecteDepuis() > 0L && karim.connecteDepuis() > 0L, "date de connexion");
                attendre(() -> serveur.getNombreClientsConnectes() == 2, 3_000L, "deux clients connectes");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 2, 3_000L, "deux sessions actives");
                verifier(serveur.getClientsConnectes().containsKey("ahlam"), "ahlam dans la map serveur");
                verifier(serveur.getClientsConnectes().containsKey("karim"), "karim dans la map serveur");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerPres02() {
        executer("PRES-02", "Demande explicite de la liste des connectes", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                ecouteurB.attendreListe(liste -> listeContient(liste, "ahlam", "karim"), 3_000L);
                int avant = ecouteurB.notificationsListe.get();
                clientB.demanderListeConnectes();
                attendre(() -> ecouteurB.notificationsListe.get() > avant, 3_000L, "callback liste apres demande");
                verifier(listeContient(ecouteurB.derniersConnectes.get(), "ahlam", "karim"),
                        "liste demandee a jour");
                egal(2, serveur.listeConnectes().size(), "liste serveur");
                egal("ahlam", serveur.listeConnectes().get(0).nomUtilisateur(), "tri de la liste");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerPres03() {
        executer("PRES-03", "Deconnexion d'un client : liste diffusee et compteurs mis a jour", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                ecouteurA.attendreListe(liste -> listeContient(liste, "ahlam", "karim"), 3_000L);
                clientB.deconnecter();
                ecouteurA.attendreListe(liste -> listeContient(liste, "ahlam"), 3_000L);
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une session active");
                attendre(() -> serveur.getNombreConnexionsActives() == 1, 3_000L, "une connexion active");
                verifier(!serveur.getClientsConnectes().containsKey("karim"), "karim retire de la map");
                verifier(serveur.getClientsConnectes().containsKey("ahlam"), "ahlam toujours connecte");
                egal(EtatConnexion.DECONNECTE, clientB.etatConnexion(), "client B deconnecte");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerPres04() {
        executer("PRES-04", "Deconnexion de tous les clients : serveur vide", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                attendre(() -> serveur.getNombreClientsConnectes() == 2, 3_000L, "deux clients connectes");
                clientB.deconnecter();
                clientA.deconnecter();
                attendre(() -> serveur.getNombreClientsConnectes() == 0, 3_000L, "zero client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 0, 3_000L, "zero session active");
                attendre(() -> serveur.getNombreConnexionsActives() == 0, 3_000L, "zero connexion active");
                verifier(serveur.listeConnectes().isEmpty(), "liste serveur vide");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static ClientServiceImpl[] preparerRemplacement(Serveur serveur, ServeurTestSupport.EcouteurTest ecouteur1,
                                                         ServeurTestSupport.EcouteurTest ecouteur2,
                                                         ClientHandler[] premierGestionnaire) throws Exception {
        ClientServiceImpl client1 = connecterInscrireAuthentifier(serveur, ecouteur1,
                ServeurTestSupport.configurationReconnexionRapide(), "Ahlam El Idrissi", "ahlam", "motdepasse1");
        ClientServiceImpl client2 = new ClientServiceImpl(ecouteur2, ServeurTestSupport.configurationSansReconnexion());
        try {
            attendre(() -> {
                ClientHandler handler = serveur.getClientsConnectes().get("ahlam");
                return handler != null && handler.estAuthentifie();
            }, 3_000L, "session initiale");
            premierGestionnaire[0] = serveur.getClientsConnectes().get("ahlam");
            client2.connecter("localhost", serveur.getPort());
            client2.authentifier("ahlam", "motdepasse1");
            egal(EtatConnexion.AUTHENTIFIE, client2.etatConnexion(), "second client authentifie");
            egal("ahlam", client2.nomUtilisateurCourant(), "nom du second client");
            egal(CodeErreur.SESSION_REMPLACEE, recevoir(ecouteur1.deconnexions, 3_000L, "SESSION_REMPLACEE"),
                    "raison de deconnexion du premier client");
            attendre(() -> client1.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L,
                    "premier client deconnecte");
            return new ClientServiceImpl[]{client1, client2};
        } catch (Exception e) {
            client1.close();
            client2.close();
            throw e;
        }
    }

    private static void executerSess01() {
        executer("SESS-01", "Remplacement de session : ancien client remplace, nouveau operationnel", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur1 = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteur2 = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl[] clients = null;
            try {
                ClientHandler[] premier = new ClientHandler[1];
                clients = preparerRemplacement(serveur, ecouteur1, ecouteur2, premier);
                ClientServiceImpl client1 = clients[0];
                ClientServiceImpl client2 = clients[1];
                verifier(!client1.estAuthentifie(), "premier client non authentifie");
                verifier(client1.nomUtilisateurCourant() == null, "premier client sans nom courant");
                aucunEvenement(ecouteur1.reconnexions, 400L, "aucune reconnexion automatique apres remplacement");
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "un seul client connecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une seule session active");
                ClientHandler second = serveur.getClientsConnectes().get("ahlam");
                verifier(second != null && second != premier[0] && second.estAuthentifie(),
                        "nouveau gestionnaire authentifie");
                verifier(client2.mesurerLatence() >= 0L, "ping du nouveau client");
                client2.demanderListeConnectes();
                ecouteur2.attendreListe(liste -> listeContient(liste, "ahlam"), 3_000L);
            } finally {
                if (clients != null) {
                    nettoyer(serveur, clients[0], clients[1]);
                } else {
                    nettoyer(serveur);
                }
            }
        });
    }

    private static void executerSess02() {
        executer("SESS-02", "Ancien client remplace : requetes refusees apres remplacement", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur1 = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteur2 = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl[] clients = null;
            try {
                ClientHandler[] premier = new ClientHandler[1];
                clients = preparerRemplacement(serveur, ecouteur1, ecouteur2, premier);
                ClientServiceImpl client1 = clients[0];
                ClientServiceImpl client2 = clients[1];
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client1.envoyerMessage("karim", "Test"));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, client1::mesurerLatence);
                verifier(client2.estAuthentifie(), "nouveau client toujours authentifie");
                verifier(client2.mesurerLatence() >= 0L, "nouveau client operationnel");
            } finally {
                if (clients != null) {
                    nettoyer(serveur, clients[0], clients[1]);
                } else {
                    nettoyer(serveur);
                }
            }
        });
    }
}

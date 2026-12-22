package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.EtatConnexion;

import java.util.List;
import java.util.Locale;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosExterne {

    private ScenariosExterne() {
    }

    static void executerExterne(String hote, int port) {
        titre("Connexion TLS vers serveur autonome");
        executerExtConn01(hote, port);
        executerExtConn02(hote, port);
        titre("Inscription et authentification sur serveur autonome");
        executerExtAuth01(hote, port);
        executerExtAuth02(hote, port);
        executerExtAuth03(hote, port);
        titre("Numero de telephone sur serveur autonome");
        executerExtTel01(hote, port);
        titre("Presence et sessions sur serveur autonome");
        executerExtPres01(hote, port);
        executerExtSess01(hote, port);
        titre("Messagerie et accuses sur serveur autonome");
        executerExtMsg01(hote, port);
        executerExtMsg02(hote, port);
        executerExtMsg03(hote, port);
        titre("Signaux d'appel sur serveur autonome");
        executerExtSig01(hote, port);
        executerExtSig02(hote, port);
        titre("Transmission vocale sur serveur autonome");
        executerExtAud01(hote, port);
        titre("Latence et cycle de vie client sur serveur autonome");
        executerExtLat01(hote, port);
        executerExtApi01(hote, port);
    }

    private static ClientServiceImpl connecterInscrireAuthentifier(String hote, int port,
                                                                   ServeurTestSupport.EcouteurTest ecouteur,
                                                                   ConfigurationClient configuration,
                                                                   String nomComplet, String nom, String motDePasse)
            throws Exception {
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, configuration);
        boolean succes = false;
        try {
            client.connecter(hote, port);
            client.inscrire(nomComplet, nom, motDePasse);
            client.authentifier(nom, motDePasse);
            egal(nom, recevoir(ecouteur.connexions, 2_000L, "onConnexion pour " + nom), "onConnexion pour " + nom);
            succes = true;
            return client;
        } finally {
            if (!succes) {
                client.close();
            }
        }
    }

    private static ClientServiceImpl connecterCompteExistant(String hote, int port,
                                                             ServeurTestSupport.EcouteurTest ecouteur,
                                                             String nom, String motDePasse) throws Exception {
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
        boolean succes = false;
        try {
            client.connecter(hote, port);
            client.authentifier(nom, motDePasse);
            egal(nom, recevoir(ecouteur.connexions, 2_000L, "onConnexion pour " + nom), "onConnexion pour " + nom);
            succes = true;
            return client;
        } finally {
            if (!succes) {
                client.close();
            }
        }
    }

    private static boolean contient(List<UtilisateurConnecte> liste, String... noms) {
        for (String nom : noms) {
            boolean trouve = false;
            for (UtilisateurConnecte utilisateur : liste) {
                if (nom.equals(utilisateur.nomUtilisateur())) {
                    trouve = true;
                    break;
                }
            }
            if (!trouve) {
                return false;
            }
        }
        return true;
    }

    private static boolean absent(List<UtilisateurConnecte> liste, String nom) {
        for (UtilisateurConnecte utilisateur : liste) {
            if (nom.equals(utilisateur.nomUtilisateur())) {
                return false;
            }
        }
        return true;
    }

    private static UtilisateurConnecte trouver(List<UtilisateurConnecte> liste, String nom) {
        for (UtilisateurConnecte utilisateur : liste) {
            if (nom.equals(utilisateur.nomUtilisateur())) {
                return utilisateur;
            }
        }
        throw new AssertionError("Utilisateur absent de la liste : " + nom + " (liste=" + liste + ")");
    }

    private static void executerExtConn01(String hote, int port) {
        executer("EXT-CONN-01", "Connexion TLS, etat initial et latence avant authentification", () -> {
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                egal(-1L, client.derniereLatenceMs(), "latence initiale");
                client.connecter(hote, port);
                verifier(client.estConnecte(), "client connecte");
                verifier(!client.estAuthentifie(), "non authentifie");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres connexion");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites vides avant authentification");
                long latence = client.mesurerLatence();
                verifier(latence >= 0L, "latence positive");
                egal(latence, client.derniereLatenceMs(), "derniere latence mise a jour");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange apres ping");
                client.deconnecter();
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres deconnexion volontaire");
                verifier(!client.estConnecte(), "client deconnecte");
                aucunEvenement(ecouteur.deconnexions, 150L, "aucune notification pour deconnexion volontaire");
                aucunEvenement(ecouteur.reconnexions, 50L, "aucune reconnexion apres deconnexion volontaire");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerExtConn02(String hote, int port) {
        executer("EXT-CONN-02", "Connexion refusee : adresse ou port invalide puis connexion valide", () -> {
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur,
                    ServeurTestSupport.configurationReconnexionRapide());
            try {
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter("local host", port));
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres adresse invalide");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter(hote, 0));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter(hote, 70_000));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, () -> client.connecter(null, port));
                verifier(!client.estConnecte() && !client.estAuthentifie(), "toujours deconnecte apres refus");
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, client::mesurerLatence);
                aucunEvenement(ecouteur.deconnexions, 150L, "aucune notification de deconnexion");
                aucunEvenement(ecouteur.reconnexions, 50L, "aucune reconnexion apres echec initial");
                client.connecter(hote, port);
                verifier(client.estConnecte(), "connexion valide possible apres refus");
                verifier(client.mesurerLatence() >= 0L, "ping apres connexion valide");
                attendreErreur(CodeErreur.REQUETE_INVALIDE, () -> client.connecter(hote, port));
                verifier(client.estConnecte(), "toujours connecte apres double connexion");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerExtAuth01(String hote, int port) {
        executer("EXT-AUTH-01", "Inscription : validation, succes sans authentification, doublon refuse", () -> {
            String nom = nomUnique("ahlam");
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter(hote, port);
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire("   ", nom, "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire(null, nom, "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire("Ahlam", "ab", "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire("Ahlam", "ah lam", "motdepasse1"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire("Ahlam", nom, "court"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> client.inscrire("Ahlam", nom, "x".repeat(129)));
                client.inscrire("  Ahlam El Idrissi  ", " " + nom.toUpperCase(Locale.ROOT) + " ", "motdepasse1");
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres inscription");
                verifier(!client.estAuthentifie(), "inscription sans authentification automatique");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "aucune identite apres inscription");
                aucunEvenement(ecouteur.connexions, 150L, "pas de callback onConnexion");
                egal(0, ecouteur.notificationsListe.get(), "pas de diffusion de liste");
                attendreErreur(CodeErreur.UTILISATEUR_EXISTANT,
                        () -> client.inscrire("Autre Personne", " " + nom.toUpperCase(Locale.ROOT) + " ", "motdepasse2"));
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange apres doublon");
                aucunEvenement(ecouteur.connexions, 100L, "toujours pas de callback onConnexion");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerExtAuth02(String hote, int port) {
        executer("EXT-AUTH-02", "Identifiants invalides puis authentification reussie et liste des connectes", () -> {
            String nom = nomUnique("ahlam");
            String inconnu = nomUnique("inconnu");
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter(hote, port);
                client.inscrire("Ahlam El Idrissi", nom, "motdepasse1");
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier(nom, "mauvaisMotDePasse"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier(inconnu, "motdepasse1"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier("", "motdepasse1"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier(null, "motdepasse1"));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> client.authentifier("   ", "motdepasse1"));
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat apres echecs");
                verifier(!client.estAuthentifie(), "toujours non authentifie");
                verifier(client.nomUtilisateurCourant() == null, "aucun nom courant");
                aucunEvenement(ecouteur.connexions, 150L, "pas de callback onConnexion apres echecs");
                client.authentifier(" " + nom.toUpperCase(Locale.ROOT) + " ", "motdepasse1");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat authentifie");
                verifier(client.estAuthentifie() && client.estConnecte(), "client authentifie");
                egal(nom, client.nomUtilisateurCourant(), "nom normalise");
                egal("Ahlam El Idrissi", client.nomCompletCourant(), "nom complet");
                egal(nom, recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "callback onConnexion");
                ecouteur.attendreListe(liste -> contient(liste, nom), 3_000L);
                UtilisateurConnecte profil = trouver(ecouteur.derniersConnectes.get(), nom);
                egal("Ahlam El Idrissi", profil.nomComplet(), "nom complet dans la liste");
                verifier(profil.enLigne() && profil.connecteDepuis() > 0L, "profil en ligne");
                int avant = ecouteur.notificationsListe.get();
                client.demanderListeConnectes();
                attendre(() -> ecouteur.notificationsListe.get() > avant, 3_000L, "callback liste apres demande");
                verifier(contient(ecouteur.derniersConnectes.get(), nom), "liste demandee contient le client");
                verifier(client.mesurerLatence() >= 0L, "ping apres authentification");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerExtAuth03(String hote, int port) {
        executer("EXT-AUTH-03", "Requetes protegees, double authentification et deconnexion volontaire", () -> {
            String nom = nomUnique("ahlam");
            String autre = nomUnique("autre");
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
            try {
                client.connecter(hote, port);
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage(autre, "Bonjour"));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.marquerCommeLu(1L));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, client::demanderListeConnectes);
                attendreErreur(CodeErreur.NON_AUTHENTIFIE,
                        () -> client.envoyerSignalAppel(autre, "appel-1", TypeSignalAppel.INVITATION, true));
                client.inscrire("Ahlam El Idrissi", nom, "motdepasse1");
                client.authentifier(nom, "motdepasse1");
                egal(nom, recevoir(ecouteur.connexions, 2_000L, "onConnexion"), "onConnexion");
                attendreErreur(CodeErreur.REQUETE_INVALIDE, () -> client.authentifier(nom, "motdepasse1"));
                attendreErreur(CodeErreur.REQUETE_INVALIDE,
                        () -> client.inscrire("Autre Personne", nomUnique("autre"), "motdepasse2"));
                client.deconnecter();
                egal(EtatConnexion.DECONNECTE, client.etatConnexion(), "etat apres deconnexion");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client deconnecte");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites effacees");
                aucunEvenement(ecouteur.deconnexions, 200L, "pas de notification pour deconnexion volontaire");
                aucunEvenement(ecouteur.reconnexions, 50L, "pas de reconnexion automatique");
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> client.envoyerMessage(autre, "Bonjour"));
                attendreErreur(CodeErreur.REQUETE_INVALIDE, () -> client.authentifier(nom, "motdepasse1"));
                client.connecter(hote, port);
                verifier(client.estConnecte(), "re-connexion apres deconnexion");
                client.authentifier(nom, "motdepasse1");
                verifier(client.estAuthentifie(), "re-authentification apres deconnexion");
                egal(nom, recevoir(ecouteur.connexions, 2_000L, "second onConnexion"), "second onConnexion");
                verifier(client.mesurerLatence() >= 0L, "ping apres re-authentification");
                int avant = ecouteur.notificationsListe.get();
                client.demanderListeConnectes();
                attendre(() -> ecouteur.notificationsListe.get() > avant, 3_000L, "liste apres re-authentification");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerExtTel01(String hote, int port) {
        executer("EXT-TEL-01", "Inscription et connexion par telephone sur serveur autonome", () -> {
            String nom = nomUnique("tel");
            String autre = nomUnique("autre");
            String local = String.format("06%08d", Math.abs(System.nanoTime() % 100_000_000L));
            String e164 = "+212" + local.substring(1);
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            ClientServiceImpl client2 = null;
            try {
                client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
                client.connecter(hote, port);
                final ClientServiceImpl c = client;
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.inscrire("Telephone Invalide", nomUnique("inv"), "motdepasse1", "12345"));
                client.inscrire("Utilisateur Telephone", nom, "motdepasse1", local);
                verifier(!client.estAuthentifie(), "inscription sans authentification");
                attendreErreur(CodeErreur.TELEPHONE_EXISTANT,
                        () -> c.inscrire("Autre Personne", autre, "motdepasse2", e164));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> c.authentifierParTelephone(local, "mauvaisMotDePasse"));
                attendreErreur(CodeErreur.TELEPHONE_INVALIDE,
                        () -> c.authentifierParTelephone("12345", "motdepasse1"));
                String inconnu = String.format("06%08d", Math.abs((System.nanoTime() + 1234567L) % 100_000_000L));
                attendreErreur(CodeErreur.IDENTIFIANTS_INVALIDES,
                        () -> c.authentifierParTelephone(inconnu, "motdepasse1"));
                egal(EtatConnexion.CONNECTE, client.etatConnexion(), "etat inchange apres echecs");
                client.authentifierParTelephone(local, "motdepasse1");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "authentifie par telephone");
                egal(nom, client.nomUtilisateurCourant(), "nom utilisateur");
                egal(e164, client.numeroTelephoneCourant(), "numero normalise");
                verifier(!client.telephoneVerifie(), "telephone non verifie");
                egal(nom, recevoir(ecouteur.connexions, 2_000L, "onConnexion par telephone"), "callback");
                ecouteur.attendreListe(liste -> contient(liste, nom), 3_000L);
                UtilisateurConnecte profil = trouver(ecouteur.derniersConnectes.get(), nom);
                egal(e164, profil.numeroTelephone(), "numero dans la liste des connectes");
                verifier(!profil.telephoneVerifie(), "indicateur verifie dans la liste");
                client.deconnecter();
                client2 = new ClientServiceImpl(new ServeurTestSupport.EcouteurTest(),
                        ServeurTestSupport.configurationSansReconnexion());
                client2.connecter(hote, port);
                client2.authentifierParTelephone(e164, "motdepasse1");
                verifier(client2.estAuthentifie(), "reconnexion par telephone");
                egal(e164, client2.numeroTelephoneCourant(), "numero normalise apres reconnexion");
                verifier(client2.mesurerLatence() >= 0L, "ping apres authentification par telephone");
            } finally {
                nettoyer(null, client, client2);
            }
        });
    }

    private static void executerExtPres01(String hote, int port) {
        executer("EXT-PRES-01", "Liste des connectes : diffusion, tri, deconnexion d'un client", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            String nomC = nomUnique("sara");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurC = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            ClientServiceImpl clientC = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                ecouteurA.attendreListe(liste -> contient(liste, nomA, nomB), 3_000L);
                ecouteurB.attendreListe(liste -> contient(liste, nomA, nomB), 3_000L);
                List<UtilisateurConnecte> listeA = ecouteurA.derniersConnectes.get();
                UtilisateurConnecte profilA = trouver(listeA, nomA);
                UtilisateurConnecte profilB = trouver(listeA, nomB);
                egal("Ahlam El Idrissi", profilA.nomComplet(), "nom complet A");
                egal("Karim Bennani", profilB.nomComplet(), "nom complet B");
                verifier(profilA.enLigne() && profilB.enLigne(), "profils en ligne");
                verifier(profilA.connecteDepuis() > 0L && profilB.connecteDepuis() > 0L, "dates de connexion");
                verifier(listeA.size() >= 2, "liste non vide");
                boolean triee = true;
                for (int i = 1; i < listeA.size(); i++) {
                    if (listeA.get(i - 1).nomUtilisateur().compareTo(listeA.get(i).nomUtilisateur()) > 0) {
                        triee = false;
                        break;
                    }
                }
                verifier(triee, "liste triee par nom d'utilisateur");
                int avant = ecouteurB.notificationsListe.get();
                clientB.demanderListeConnectes();
                attendre(() -> ecouteurB.notificationsListe.get() > avant, 3_000L, "liste explicite chez B");
                verifier(contient(ecouteurB.derniersConnectes.get(), nomA, nomB), "liste explicite complete");
                clientB.deconnecter();
                ecouteurA.attendreListe(liste -> contient(liste, nomA) && absent(liste, nomB), 3_000L);
                egal(EtatConnexion.DECONNECTE, clientB.etatConnexion(), "client B deconnecte");
                verifier(!clientB.estConnecte() && !clientB.estAuthentifie(), "client B nettoye");
                clientB.close();
                ecouteurA.attendreListe(liste -> absent(liste, nomB), 2_000L);
                clientC = connecterInscrireAuthentifier(hote, port, ecouteurC,
                        ServeurTestSupport.configurationSansReconnexion(), "Sara Alaoui", nomC, "motdepasse3");
                ecouteurC.attendreListe(liste -> contient(liste, nomA, nomC) && absent(liste, nomB), 3_000L);
                clientA.deconnecter();
                ecouteurC.attendreListe(liste -> contient(liste, nomC) && absent(liste, nomA), 3_000L);
                egal(EtatConnexion.DECONNECTE, clientA.etatConnexion(), "client A deconnecte");
            } finally {
                nettoyer(null, clientA, clientB, clientC);
            }
        });
    }

    private static void executerExtSess01(String hote, int port) {
        executer("EXT-SESS-01", "Remplacement de session : ancien client remplace, nouveau operationnel", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            ServeurTestSupport.EcouteurTest ecouteurA1 = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurA2 = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA1 = null;
            ClientServiceImpl clientA2 = null;
            ClientServiceImpl clientB = null;
            try {
                clientA1 = connecterInscrireAuthentifier(hote, port, ecouteurA1,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                ecouteurA1.attendreListe(liste -> contient(liste, nomA, nomB), 3_000L);
                clientA2 = new ClientServiceImpl(ecouteurA2, ServeurTestSupport.configurationSansReconnexion());
                clientA2.connecter(hote, port);
                clientA2.authentifier(" " + nomA.toUpperCase(Locale.ROOT) + " ", "motdepasse1");
                egal(nomA, recevoir(ecouteurA2.connexions, 2_000L, "onConnexion A2"), "onConnexion A2");
                egal(EtatConnexion.AUTHENTIFIE, clientA2.etatConnexion(), "second client authentifie");
                egal(nomA, clientA2.nomUtilisateurCourant(), "nom du second client");
                egal("Ahlam El Idrissi", clientA2.nomCompletCourant(), "nom complet du second client");
                egal(CodeErreur.SESSION_REMPLACEE, recevoir(ecouteurA1.deconnexions, 3_000L, "SESSION_REMPLACEE"),
                        "raison de deconnexion du premier client");
                final ClientServiceImpl premierClient = clientA1;
                attendre(() -> premierClient.etatConnexion() == EtatConnexion.DECONNECTE, 3_000L,
                        "premier client deconnecte");
                verifier(!clientA1.estConnecte() && !clientA1.estAuthentifie(), "premier client nettoye");
                verifier(clientA1.nomUtilisateurCourant() == null && clientA1.nomCompletCourant() == null,
                        "identites effacees chez le premier client");
                aucunEvenement(ecouteurA1.reconnexions, 300L, "aucune reconnexion automatique apres remplacement");
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> premierClient.envoyerMessage(nomB, "Test"));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, premierClient::mesurerLatence);
                verifier(clientA2.mesurerLatence() >= 0L, "ping du nouveau client");
                clientB.envoyerMessage(nomA, "Message vers la nouvelle session");
                Long idLivre = recevoir(ecouteurB.livres, 3_000L, "accuse de livraison vers A2");
                DonneesMessage recu = recevoir(ecouteurA2.messages, 3_000L, "message recu par A2");
                egal(idLivre.longValue(), recu.id(), "identifiant du message");
                egal(nomB, recu.expediteur(), "expediteur");
                egal(nomA, recu.destinataire(), "destinataire");
                aucunEvenement(ecouteurA1.messages, 200L, "ancien client ne recoit plus les messages");
                clientA2.marquerCommeLu(recu.id());
                egal(recu.id(), recevoir(ecouteurB.lus, 3_000L, "accuse de lecture vers B"), "accuse de lecture");
                ecouteurB.attendreListe(liste -> contient(liste, nomA, nomB), 2_000L);
            } finally {
                nettoyer(null, clientA1, clientA2, clientB);
            }
        });
    }

    private static void executerExtMsg01(String hote, int port) {
        executer("EXT-MSG-01", "Messages bidirectionnels, accuses de livraison et de lecture", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                clientA.envoyerMessage(" " + nomB.toUpperCase(Locale.ROOT) + " ", "Bonjour Karim");
                Long idLivre = recevoir(ecouteurA.livres, 3_000L, "accuse de livraison pour A");
                DonneesMessage recu = recevoir(ecouteurB.messages, 3_000L, "message recu par B");
                egal(idLivre.longValue(), recu.id(), "identifiant du message");
                egal(nomA, recu.expediteur(), "expediteur");
                egal(nomB, recu.destinataire(), "destinataire normalise");
                egal("Bonjour Karim", recu.contenu(), "contenu");
                egal(DonneesMessage.STATUT_ENVOYE, recu.statut(), "statut");
                egal(DonneesMessage.TYPE_TEXTE, recu.type(), "type de message");
                verifier(recu.dateEnvoi() > 0L, "date d'envoi");
                aucunEvenement(ecouteurA.messages, 200L, "A ne recoit pas son propre message");
                aucunEvenement(ecouteurB.livres, 100L, "B ne recoit pas l'accuse de livraison de A");
                aucunEvenement(ecouteurA.lus, 150L, "pas d'accuse de lecture avant marquage");
                clientB.marquerCommeLu(recu.id());
                egal(recu.id(), recevoir(ecouteurA.lus, 3_000L, "accuse de lecture pour A"), "id lu");
                aucunEvenement(ecouteurB.lus, 150L, "B ne recoit pas son propre accuse de lecture");
                clientB.envoyerMessage(nomA, "Bien recu");
                Long idReponse = recevoir(ecouteurB.livres, 3_000L, "accuse de livraison pour B");
                DonneesMessage reponse = recevoir(ecouteurA.messages, 3_000L, "reponse recue par A");
                egal(idReponse.longValue(), reponse.id(), "identifiant de la reponse");
                egal(nomB, reponse.expediteur(), "expediteur de la reponse");
                egal(nomA, reponse.destinataire(), "destinataire de la reponse");
                egal("Bien recu", reponse.contenu(), "contenu de la reponse");
                clientA.marquerCommeLu(reponse.id());
                egal(reponse.id(), recevoir(ecouteurB.lus, 3_000L, "accuse de lecture de la reponse"), "id lu reponse");
                aucunEvenement(ecouteurA.livres, 100L, "A n'a envoye qu'un message");
            } finally {
                nettoyer(null, clientA, clientB);
            }
        });
    }

    private static void executerExtMsg02(String hote, int port) {
        executer("EXT-MSG-02", "Messages invalides, destinataire inconnu et soi-meme, message garde hors ligne", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            String nomD = nomUnique("horsligne");
            String inconnu = nomUnique("inconnu");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurD = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            ClientServiceImpl clientD = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                clientD = connecterInscrireAuthentifier(hote, port, ecouteurD,
                        ServeurTestSupport.configurationSansReconnexion(), "Utilisateur Hors Ligne", nomD, "motdepasse3");
                ecouteurA.attendreListe(liste -> contient(liste, nomA, nomB, nomD), 3_000L);
                clientD.deconnecter();
                ecouteurA.attendreListe(liste -> contient(liste, nomA, nomB) && absent(liste, nomD), 3_000L);
                final ClientServiceImpl a = clientA;
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.envoyerMessage(nomB, "   "));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.envoyerMessage(nomB, null));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.envoyerMessage(nomB, "x".repeat(4001)));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.envoyerMessage("ab", "Bonjour"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.envoyerMessage(null, "Bonjour"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.marquerCommeLu(0L));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> a.marquerCommeLu(-5L));
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> a.envoyerMessage(" " + nomA.toUpperCase(Locale.ROOT) + " ", "Note personnelle"));
                attendreErreur(CodeErreur.DESTINATAIRE_INTROUVABLE,
                        () -> a.envoyerMessage(inconnu, "Bonjour"));
                verifier(DonneesMessage.STATUT_ENVOYE.equals(a.envoyerMessage(nomD, "Bonjour").statut()),
                        "message garde pour plus tard");
                verifier(clientA.estAuthentifie(), "client A toujours authentifie");
                aucunEvenement(ecouteurA.livres, 200L, "aucun accuse de livraison");
                aucunEvenement(ecouteurB.messages, 150L, "aucun message transmis a B");
                aucunEvenement(ecouteurD.messages, 100L, "aucun message transmis a D");
            } finally {
                nettoyer(null, clientA, clientB, clientD);
            }
        });
    }

    private static void executerExtMsg03(String hote, int port) {
        executer("EXT-MSG-03", "Accuses de lecture refuses : mauvais expediteur ou message inconnu", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                clientA.envoyerMessage(nomB, "A lire");
                recevoir(ecouteurA.livres, 3_000L, "accuse de livraison");
                DonneesMessage recu = recevoir(ecouteurB.messages, 3_000L, "message recu");
                final ClientServiceImpl a = clientA;
                final ClientServiceImpl b = clientB;
                attendreErreur(CodeErreur.MESSAGE_INTROUVABLE, () -> a.marquerCommeLu(recu.id()));
                attendreErreur(CodeErreur.MESSAGE_INTROUVABLE, () -> b.marquerCommeLu(Long.MAX_VALUE));
                attendreErreur(CodeErreur.MESSAGE_INTROUVABLE, () -> b.marquerCommeLu(recu.id() + 1_000_000L));
                aucunEvenement(ecouteurA.lus, 200L, "aucun accuse de lecture pour A");
                aucunEvenement(ecouteurB.lus, 100L, "aucun accuse de lecture pour B");
                clientB.marquerCommeLu(recu.id());
                egal(recu.id(), recevoir(ecouteurA.lus, 3_000L, "accuse de lecture valide"), "id lu");
                verifier(clientA.estAuthentifie() && clientB.estAuthentifie(), "clients toujours authentifies");
            } finally {
                nettoyer(null, clientA, clientB);
            }
        });
    }

    private static void executerExtSig01(String hote, int port) {
        executer("EXT-SIG-01", "Signaux d'appel : types, champs, normalisation et cloisonnement", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            String nomC = nomUnique("sara");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurC = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            ClientServiceImpl clientC = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                clientC = connecterInscrireAuthentifier(hote, port, ecouteurC,
                        ServeurTestSupport.configurationSansReconnexion(), "Sara Alaoui", nomC, "motdepasse3");
                ecouteurA.attendreListe(liste -> contient(liste, nomA, nomB, nomC), 3_000L);
                boolean video = true;
                for (TypeSignalAppel type : TypeSignalAppel.values()) {
                    String appelId = "ext-" + type.name();
                    clientA.envoyerSignalAppel(" " + nomB.toUpperCase(Locale.ROOT) + " ", appelId, type, video);
                    DonneesSignalAppel recu = recevoir(ecouteurB.signaux, 3_000L, "signal " + type);
                    egal(appelId, recu.appelId(), "appelId " + type);
                    egal(type, recu.type(), "type " + type);
                    egal(nomA, recu.appelant(), "appelant " + type);
                    egal(nomB, recu.destinataire(), "destinataire " + type);
                    egal(video, recu.video(), "video " + type);
                    verifier(recu.horodatage() > 0L, "horodatage " + type);
                    video = !video;
                }
                clientB.envoyerSignalAppel(nomA, "ext-reverse", TypeSignalAppel.REFUSE, false);
                DonneesSignalAppel inverse = recevoir(ecouteurA.signaux, 3_000L, "signal inverse");
                egal("ext-reverse", inverse.appelId(), "appelId inverse");
                egal(TypeSignalAppel.REFUSE, inverse.type(), "type inverse");
                egal(nomB, inverse.appelant(), "appelant inverse");
                egal(nomA, inverse.destinataire(), "destinataire inverse");
                verifier(!inverse.video(), "video inverse");
                aucunEvenement(ecouteurA.signaux, 200L, "aucun echo chez A");
                aucunEvenement(ecouteurB.signaux, 150L, "aucun echo chez B");
                aucunEvenement(ecouteurC.signaux, 250L, "aucun signal chez C");
            } finally {
                nettoyer(null, clientA, clientB, clientC);
            }
        });
    }

    private static void executerExtSig02(String hote, int port) {
        executer("EXT-SIG-02", "Signaux invalides et destinataires indisponibles", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            String nomD = nomUnique("horsligne");
            String inconnu = nomUnique("inconnu");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurD = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            ClientServiceImpl clientD = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1");
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2");
                clientD = connecterInscrireAuthentifier(hote, port, ecouteurD,
                        ServeurTestSupport.configurationSansReconnexion(), "Utilisateur Hors Ligne", nomD, "motdepasse3");
                ecouteurA.attendreListe(liste -> contient(liste, nomA, nomB, nomD), 3_000L);
                clientD.deconnecter();
                ecouteurA.attendreListe(liste -> contient(liste, nomA, nomB) && absent(liste, nomD), 3_000L);
                final ClientServiceImpl a = clientA;
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(nomA, "appel-1", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(nomB, "appel 44!", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(nomB, "appel-2", null, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(nomB, null, TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(nomB, "a".repeat(65), TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("ab", "appel-3", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(null, "appel-4", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("   ", "appel-5", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.DESTINATAIRE_INTROUVABLE,
                        () -> a.envoyerSignalAppel(inconnu, "appel-46", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.DESTINATAIRE_HORS_LIGNE,
                        () -> a.envoyerSignalAppel(nomD, "appel-47", TypeSignalAppel.INVITATION, false));
                verifier(clientA.estAuthentifie(), "client A toujours authentifie");
                aucunEvenement(ecouteurB.signaux, 200L, "aucun signal invalide transmis");
                aucunEvenement(ecouteurD.signaux, 100L, "aucun signal transmis a D");
                aucunEvenement(ecouteurA.signaux, 100L, "aucun echo chez A");
            } finally {
                nettoyer(null, clientA, clientB, clientD);
            }
        });
    }

    private static void executerExtAud01(String hote, int port) {
        executer("EXT-AUD-01", "Flux vocal chiffre bidirectionnel et coupure micro sur serveur autonome", () -> {
            String nomA = nomUnique("ahlam");
            String nomB = nomUnique("karim");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            SupportAudioTest.CaptureAudioFactice sourceA = new SupportAudioTest.CaptureAudioFactice(0x11, 10L);
            SupportAudioTest.LectureAudioCapture sortieA = new SupportAudioTest.LectureAudioCapture();
            SupportAudioTest.CaptureAudioFactice sourceB = new SupportAudioTest.CaptureAudioFactice(0x22, 10L);
            SupportAudioTest.LectureAudioCapture sortieB = new SupportAudioTest.LectureAudioCapture();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(hote, port, ecouteurA,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nomA, "motdepasse1",
                        SupportAudioTest.fabrique(sourceA, sortieA));
                clientB = connecterInscrireAuthentifier(hote, port, ecouteurB,
                        ServeurTestSupport.configurationSansReconnexion(), "Karim Bennani", nomB, "motdepasse2",
                        SupportAudioTest.fabrique(sourceB, sortieB));
                String appelId = nomUnique("appel-");
                ma.ensi.messagerie.commun.service.SessionAudio sessionA = clientA.demarrerAppelAudio(nomB, appelId);
                ma.ensi.messagerie.commun.service.SessionAudio sessionB = clientB.demarrerAppelAudio(nomA, appelId);
                verifier(sessionA.estActif() && sessionB.estActif(), "sessions audio actives");
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "B recoit la voix de A");
                verifier(sortieA.attendreBloc((byte) 0x22, 3_000L), "A recoit la voix de B");
                clientA.couperMicrophone(true);
                Thread.sleep(120L);
                sortieB.vider();
                long envoyesAvant = sessionA.getPaquetsEnvoyes();
                verifier(sortieB.aucunBloc((byte) 0x11, 250L), "aucun flux de A micro coupe");
                egal(envoyesAvant, sessionA.getPaquetsEnvoyes(), "aucun paquet envoye micro coupe");
                clientA.couperMicrophone(false);
                sortieB.vider();
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "flux de A retabli apres demutage");
                clientA.envoyerSignalAppel(nomB, appelId, TypeSignalAppel.FIN, false);
                DonneesSignalAppel fin = recevoir(ecouteurB.signaux, 2_000L, "signal FIN");
                egal(appelId, fin.appelId(), "appelId du signal FIN");
                clientA.arreterAppelAudio();
                clientB.arreterAppelAudio();
                verifier(clientA.appelAudioActif() == null && clientB.appelAudioActif() == null,
                        "appels locaux arretes");
            } finally {
                nettoyer(null, clientA, clientB);
            }
        });
    }

    private static ClientServiceImpl connecterInscrireAuthentifier(String hote, int port,
                                                                   ServeurTestSupport.EcouteurTest ecouteur,
                                                                   ConfigurationClient configuration,
                                                                   String nomComplet, String nom, String motDePasse,
                                                                   FabriqueAudio fabrique) throws Exception {
        ClientServiceImpl client = new ClientServiceImpl(configuration, ecouteur,
                ma.ensi.messagerie.commun.protocole.TlsSupport.contexteClientParDefaut(), fabrique);
        boolean succes = false;
        try {
            client.connecter(hote, port);
            client.inscrire(nomComplet, nom, motDePasse);
            client.authentifier(nom, motDePasse);
            egal(nom, recevoir(ecouteur.connexions, 2_000L, "onConnexion pour " + nom), "onConnexion pour " + nom);
            succes = true;
            return client;
        } finally {
            if (!succes) {
                client.close();
            }
        }
    }

    private static void executerExtLat01(String hote, int port) {
        executer("EXT-LAT-01", "Latence explicite et ping periodique sur serveur autonome", () -> {
            String nom = nomUnique("ahlam");
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ConfigurationClient configuration = new ConfigurationClient(false, 3, 50L, 200L, 2_000L, 150L);
            ClientServiceImpl client = null;
            try {
                client = connecterInscrireAuthentifier(hote, port, ecouteur, configuration,
                        "Ahlam El Idrissi", nom, "motdepasse1");
                ClientServiceImpl actif = client;
                attendre(() -> actif.derniereLatenceMs() >= 0L, 3_000L, "ping periodique execute");
                verifier(client.derniereLatenceMs() <= 1_500L, "latence periodique plausible");
                long derniere = client.derniereLatenceMs();
                for (int i = 0; i < 3; i++) {
                    derniere = client.mesurerLatence();
                    verifier(derniere >= 0L, "latence explicite positive");
                    egal(derniere, client.derniereLatenceMs(), "derniere latence mise a jour");
                }
                Thread.sleep(400L);
                verifier(client.estAuthentifie(), "client authentifie apres plusieurs pings periodiques");
                egal(EtatConnexion.AUTHENTIFIE, client.etatConnexion(), "etat inchange");
                aucunEvenement(ecouteur.deconnexions, 100L, "aucune deconnexion pendant les pings");
                verifier(derniere >= 0L, "derniere latence valide");
            } finally {
                nettoyer(null, client);
            }
        });
    }

    private static void executerExtApi01(String hote, int port) {
        executer("EXT-API-01", "Fermeture definitive du client et operations refusees", () -> {
            String nom = nomUnique("ahlam");
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            try {
                client = connecterInscrireAuthentifier(hote, port, ecouteur,
                        ServeurTestSupport.configurationSansReconnexion(), "Ahlam El Idrissi", nom, "motdepasse1");
                client.close();
                egal(EtatConnexion.FERME, client.etatConnexion(), "etat ferme");
                verifier(!client.estConnecte() && !client.estAuthentifie(), "client ferme");
                verifier(client.nomUtilisateurCourant() == null && client.nomCompletCourant() == null,
                        "identites effacees apres fermeture");
                client.close();
                egal(EtatConnexion.FERME, client.etatConnexion(), "fermeture idempotente");
                final ClientServiceImpl ferme = client;
                attendreErreur(CodeErreur.SERVICE_FERME, () -> ferme.connecter(hote, port));
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> ferme.envoyerMessage(nomUnique("autre"), "Bonjour"));
                attendreErreur(CodeErreur.CONNEXION_ECHOUEE, ferme::mesurerLatence);
                aucunEvenement(ecouteur.deconnexions, 150L, "aucune notification pour fermeture volontaire");
                aucunEvenement(ecouteur.reconnexions, 50L, "aucune reconnexion apres fermeture");
            } finally {
                nettoyer(null, client);
            }
        });
    }
}

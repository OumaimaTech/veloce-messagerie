package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.Ports;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.Requete;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.GestionnaireSessions;
import ma.ensi.messagerie.serveur.reseau.Session;
import ma.ensi.messagerie.serveur.reseau.UtilisateurAuthentifie;

import javax.net.ssl.SSLContext;
import java.io.InvalidClassException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosProtocole {

    private ScenariosProtocole() {
    }

    static void executerProtocole() {
        titre("Protocole, configuration et securite");
        executerProto01();
        executerProto02();
        executerProto03();
        executerProto04();
        executerProto05();
        executerProto06();
        executerProto07();
        executerProto08();
    }

    private static void executerProto01() {
        executer("PROTO-01", "Ports et configuration audio conformes", () -> {
            egal(5000, Ports.CONTROLE, "port controle");
            egal(5001, Ports.AUDIO, "port audio");
            egal(5002, Ports.VIDEO, "port video");
            egal(16_000f, ConfigurationAudio.FREQUENCE_ECHANTILLONNAGE, "frequence");
            egal(16, ConfigurationAudio.RESOLUTION_BITS, "resolution");
            egal(1, ConfigurationAudio.CANAUX, "canaux");
            verifier(ConfigurationAudio.SIGNE, "audio signe");
            verifier(!ConfigurationAudio.BIG_ENDIAN, "little-endian");
            egal(20, ConfigurationAudio.TAILLE_BLOC_MS, "taille bloc ms");
            egal(320, ConfigurationAudio.ECHANTILLONS_PAR_BLOC, "echantillons par bloc");
            egal(640, ConfigurationAudio.OCTETS_PAR_BLOC, "octets par bloc");
        });
    }

    private static void executerProto02() {
        executer("PROTO-02", "Validation des noms, mots de passe, contenus, ports, adresses et signaux", () -> {
            egal("ahlam.01", ValidateurProtocole.normaliserNomUtilisateur("  Ahlam.01 "), "normalisation");
            ValidateurProtocole.validerNomUtilisateur("ahlam_01");
            ValidateurProtocole.validerNomUtilisateur("user-name.42");
            attendreIllegalArgument(() -> ValidateurProtocole.validerNomUtilisateur("ab"));
            attendreIllegalArgument(() -> ValidateurProtocole.validerNomUtilisateur("a b c"));
            attendreIllegalArgument(() -> ValidateurProtocole.normaliserNomUtilisateur(null));
            egal("Ahlam El Idrissi", ValidateurProtocole.validerNomComplet("  Ahlam El Idrissi  "), "nom complet");
            attendreIllegalArgument(() -> ValidateurProtocole.validerNomComplet("   "));
            attendreIllegalArgument(() -> ValidateurProtocole.validerNomComplet("nom\ninjecte"));
            ValidateurProtocole.validerMotDePasse("motdepasse1");
            attendreIllegalArgument(() -> ValidateurProtocole.validerMotDePasse("court"));
            attendreIllegalArgument(() -> ValidateurProtocole.validerMotDePasse("        "));
            ValidateurProtocole.validerContenu("Bonjour");
            attendreIllegalArgument(() -> ValidateurProtocole.validerContenu("   "));
            attendreIllegalArgument(() -> ValidateurProtocole.validerContenu("x".repeat(4001)));
            ValidateurProtocole.validerPort(5000);
            attendreIllegalArgument(() -> ValidateurProtocole.validerPort(0));
            attendreIllegalArgument(() -> ValidateurProtocole.validerPort(70_000));
            ValidateurProtocole.validerAdresse("localhost");
            attendreIllegalArgument(() -> ValidateurProtocole.validerAdresse("local host"));
            DonneesSignalAppel valide = new DonneesSignalAppel("appel-1", TypeSignalAppel.INVITATION, "ahlam",
                    "karim", true, System.currentTimeMillis());
            ValidateurProtocole.validerSignal(valide);
            DonneesSignalAppel versSoi = new DonneesSignalAppel("appel-1", TypeSignalAppel.INVITATION, "ahlam",
                    "Ahlam", true, System.currentTimeMillis());
            attendreIllegalArgument(() -> ValidateurProtocole.validerSignal(versSoi));
            DonneesSignalAppel idInvalide = new DonneesSignalAppel("appel 1!", TypeSignalAppel.FIN, "ahlam",
                    "karim", false, System.currentTimeMillis());
            attendreIllegalArgument(() -> ValidateurProtocole.validerSignal(idInvalide));
        });
    }

    private static void executerProto03() {
        executer("PROTO-03", "Aller-retour de serialisation filtree des trames", () -> {
            UtilisateurConnecte ahlam = UtilisateurConnecte.enLigne("ahlam", "Ahlam El Idrissi", 1_000L);
            UtilisateurConnecte karim = UtilisateurConnecte.enLigne("karim", "Karim Bennani", 2_000L);
            DonneesMessage message = DonneesMessage.texte(7L, "ahlam", "karim", "Bonjour Karim", 3_000L);
            Reponse messageRecu = Reponse.messageRecu(message);
            Reponse liste = Reponse.listeConnectes(List.of(ahlam, karim));
            DonneesSignalAppel signal = new DonneesSignalAppel("appel-42", TypeSignalAppel.INVITATION, "ahlam",
                    "karim", true, 4_000L);
            Requete requeteSignal = Requete.signalAppel(9L, signal);
            Requete requeteConnexion = Requete.connexion(11L, "ahlam", "motdepasse1");
            Reponse succes = Reponse.succesConnexion(12L, ahlam, List.of(ahlam, karim), "session-1");
            Reponse erreur = Reponse.erreur(13L, ma.ensi.messagerie.commun.protocole.CodeErreur.NON_AUTHENTIFIE);
            egal(messageRecu, deserialiser(serialiser(messageRecu)), "message recu");
            egal(liste, deserialiser(serialiser(liste)), "liste connectes");
            egal(requeteSignal, deserialiser(serialiser(requeteSignal)), "signal");
            egal(requeteConnexion, deserialiser(serialiser(requeteConnexion)), "connexion");
            egal(succes, deserialiser(serialiser(succes)), "succes connexion");
            egal(erreur, deserialiser(serialiser(erreur)), "erreur");
            egal(2, ((Reponse) deserialiser(serialiser(liste))).connectes().size(), "taille liste");
        });
    }

    private static void executerProto04() {
        executer("PROTO-04", "Filtre de deserialisation : refus des classes hors protocole", () -> {
            byte[] octets = serialiser(new HashMap<>(Map.of("cle", "valeur")));
            boolean refuse = false;
            try {
                deserialiser(octets);
            } catch (InvalidClassException e) {
                refuse = true;
            }
            verifier(refuse, "HashMap aurait du etre rejetee par le filtre");
        });
    }

    private static void executerProto05() {
        executer("PROTO-05", "Configurations serveur et client : valeurs par defaut et bornes", () -> {
            ConfigurationServeur serveur = ConfigurationServeur.parDefaut();
            verifier(serveur.port() == 5000 && serveur.maxClients() == 100 && serveur.maxRequetesParSeconde() == 100
                    && serveur.delaiInactiviteMs() == 300_000L && serveur.iterationsPbkdf2() == 120_000,
                    "valeurs par defaut serveur incorrectes");
            ConfigurationClient client = ConfigurationClient.parDefaut();
            verifier(client.reconnexionAutomatique() && client.tentativesReconnexion() == 10
                    && client.delaiInitialReconnexionMs() == 500L && client.delaiMaxReconnexionMs() == 10_000L
                    && client.delaiReponseMs() == 10_000L && client.intervallePingMs() == 15_000L,
                    "valeurs par defaut client incorrectes");
            verifier(!ConfigurationClient.sansReconnexion().reconnexionAutomatique(),
                    "sansReconnexion doit desactiver la reconnexion");
            attendreIllegalArgument(() -> serveur.avecPort(-1));
            attendreIllegalArgument(() -> serveur.avecPort(70_000));
            attendreIllegalArgument(() -> serveur.avecMaxClients(0));
            attendreIllegalArgument(() -> serveur.avecMaxRequetesParSeconde(0));
            attendreIllegalArgument(() -> serveur.avecDelaiInactiviteMs(999L));
            attendreIllegalArgument(() -> serveur.avecIterationsPbkdf2(999));
            attendreIllegalArgument(() -> new ConfigurationClient(true, -1, 500L, 1_000L, 1_000L, 1_000L));
            attendreIllegalArgument(() -> new ConfigurationClient(true, 3, 0L, 1_000L, 1_000L, 1_000L));
            attendreIllegalArgument(() -> new ConfigurationClient(true, 3, 500L, 0L, 1_000L, 1_000L));
            attendreIllegalArgument(() -> new ConfigurationClient(true, 3, 500L, 1_000L, 0L, 1_000L));
            attendreIllegalArgument(() -> new ConfigurationClient(true, 3, 500L, 1_000L, 1_000L, 0L));
            attendreIllegalArgument(() -> new ConfigurationClient(true, 3, 2_000L, 1_000L, 1_000L, 1_000L));
        });
    }

    private static void executerProto06() {
        executer("PROTO-06", "Authentification PBKDF2 : inscription, doublon, verification, comptes absents", () -> {
            GestionnaireAuthentification authentification = new GestionnaireAuthentification(1_000);
            verifier(authentification.inscrire("  Ahlam El Idrissi ", " Ahlam ", "motdepasse1"), "inscription");
            verifier(!authentification.inscrire("Autre Personne", "ahlam", "motdepasse2"), "doublon refuse");
            egal(1, authentification.nombreComptes(), "nombre de comptes");
            verifier(authentification.existe("AHLAM"), "existe insensible a la casse");
            verifier(!authentification.existe("inconnu"), "compte inconnu");
            verifier(!authentification.existe("a b"), "nom invalide");
            Optional<UtilisateurAuthentifie> profil = authentification.authentifier("AHLAM", "motdepasse1");
            verifier(profil.isPresent(), "authentification valide");
            egal("ahlam", profil.get().nomUtilisateur(), "nom utilisateur");
            egal("Ahlam El Idrissi", profil.get().nomComplet(), "nom complet");
            verifier(authentification.authentifier("ahlam", "mauvaisMotDePasse").isEmpty(), "mauvais mot de passe");
            verifier(authentification.authentifier("inconnu", "motdepasse1").isEmpty(), "utilisateur inconnu");
            verifier(authentification.authentifier(null, null).isEmpty(), "identifiants nuls");
            attendreIllegalArgument(() -> authentification.inscrire("Ahlam", "ab", "motdepasse1"));
            attendreIllegalArgument(() -> authentification.inscrire("Ahlam", "ahlam", "court"));
            attendreIllegalArgument(() -> new GestionnaireAuthentification(999));
        });
    }

    private static void executerProto07() {
        executer("PROTO-07", "Gestion des sessions : creation, activite, fermeture", () -> {
            GestionnaireSessions sessions = new GestionnaireSessions();
            Session premiere = sessions.creer("ahlam");
            Session seconde = sessions.creer("karim");
            verifier(!premiere.getId().equals(seconde.getId()), "identifiants de session uniques");
            verifier(sessions.estActive(premiere.getId()), "session active");
            egal(2, sessions.nombreSessionsActives(), "sessions actives");
            verifier(sessions.trouver(premiere.getId()).isPresent(), "trouver session");
            verifier(sessions.trouver("inconnue").isEmpty(), "session inconnue");
            long avant = premiere.getDerniereActivite();
            Thread.sleep(5L);
            sessions.toucher(premiere.getId());
            verifier(premiere.getDerniereActivite() >= avant, "toucher session");
            sessions.fermer(premiere.getId());
            verifier(!sessions.estActive(premiere.getId()), "session fermee");
            egal(1, sessions.nombreSessionsActives(), "sessions restantes");
            sessions.fermer(null);
            sessions.toucher("inconnue");
            egal(1, sessions.nombreSessionsActives(), "robustesse fermeture/toucher");
        });
    }

    private static void executerProto08() {
        executer("PROTO-08", "TLS : contextes serveur/client et protocoles modernes autorises", () -> {
            SSLContext serveur = TlsSupport.contexteServeurParDefaut();
            SSLContext client = TlsSupport.contexteClientParDefaut();
            verifier(serveur != null && client != null, "contextes TLS non nuls");
            String[] protocoles = TlsSupport.protocolesAutorises(serveur.getSupportedSSLParameters().getProtocols());
            egal(2, protocoles.length, "nombre de protocoles autorises");
            egal("TLSv1.3", protocoles[0], "protocole prefere");
            egal("TLSv1.2", protocoles[1], "second protocole");
            boolean refuse = false;
            try {
                TlsSupport.protocolesAutorises(new String[]{"SSLv3", "TLSv1.1"});
            } catch (IllegalStateException e) {
                refuse = true;
            }
            verifier(refuse, "les protocoles obsoletes doivent etre refuses");
        });
    }
}

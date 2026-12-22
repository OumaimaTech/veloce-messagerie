package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosSignaux {

    private ScenariosSignaux() {
    }

    static void executerSignaux() {
        titre("Signaux d'appel");
        executerSig01();
        executerSig02();
        executerSig03();
        executerSig04();
        executerSig05();
    }

    private static void executerSig01() {
        executer("SIG-01", "Invitation d'appel A vers B : champs du signal et absence d'echo", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                clientA.envoyerSignalAppel("KARIM", "appel-42", TypeSignalAppel.INVITATION, true);
                DonneesSignalAppel invitation = recevoir(ecouteurB.signaux, 3_000L, "invitation chez B");
                egal("appel-42", invitation.appelId(), "identifiant d'appel");
                egal(TypeSignalAppel.INVITATION, invitation.type(), "type du signal");
                egal("ahlam", invitation.appelant(), "appelant");
                egal("karim", invitation.destinataire(), "destinataire normalise");
                verifier(invitation.video(), "indicateur video");
                verifier(invitation.horodatage() > 0L, "horodatage");
                aucunEvenement(ecouteurA.signaux, 200L, "echo interdit chez l'appelant");
                aucunEvenement(ecouteurB.signaux, 100L, "un seul signal chez B");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerSig02() {
        executer("SIG-02", "Cycle complet INVITATION/ACCEPTE/REFUSE/FIN dans les deux sens", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                boolean video = true;
                for (TypeSignalAppel type : TypeSignalAppel.values()) {
                    String appelId = "cycle-" + type.name();
                    clientA.envoyerSignalAppel("karim", appelId, type, video);
                    DonneesSignalAppel recu = recevoir(ecouteurB.signaux, 3_000L, "signal " + type);
                    egal(appelId, recu.appelId(), "appelId " + type);
                    egal(type, recu.type(), "type " + type);
                    egal("ahlam", recu.appelant(), "appelant " + type);
                    egal("karim", recu.destinataire(), "destinataire " + type);
                    egal(video, recu.video(), "video " + type);
                    video = !video;
                }
                clientB.envoyerSignalAppel("AHLAM", "cycle-reverse", TypeSignalAppel.REFUSE, false);
                DonneesSignalAppel inverse = recevoir(ecouteurA.signaux, 3_000L, "signal inverse");
                egal("cycle-reverse", inverse.appelId(), "appelId inverse");
                egal(TypeSignalAppel.REFUSE, inverse.type(), "type inverse");
                egal("karim", inverse.appelant(), "appelant inverse");
                egal("ahlam", inverse.destinataire(), "destinataire inverse");
                verifier(!inverse.video(), "video inverse");
                aucunEvenement(ecouteurA.signaux, 150L, "pas d'echo pour les signaux de A");
                aucunEvenement(ecouteurB.signaux, 150L, "pas d'echo pour le signal de B");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerSig03() {
        executer("SIG-03", "Signaux invalides refuses cote client (SIGNAL_INVALIDE)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                final ClientServiceImpl a = clientA;
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("ahlam", "appel-1", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("karim", "appel 44!", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("karim", "appel-2", null, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("karim", null, TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("karim", "   ", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("karim", "a".repeat(65), TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("ab", "appel-3", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel(null, "appel-4", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.SIGNAL_INVALIDE,
                        () -> a.envoyerSignalAppel("   ", "appel-5", TypeSignalAppel.INVITATION, false));
                verifier(clientA.estAuthentifie(), "client A toujours authentifie");
                aucunEvenement(ecouteurB.signaux, 200L, "aucun signal invalide transmis");
                aucunEvenement(ecouteurA.signaux, 100L, "aucun echo cote A");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerSig04() {
        executer("SIG-04", "Signaux vers destinataire inconnu, hors ligne, puis connecte et deconnecte", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            verifier(serveur.getAuthentification().inscrire("Utilisateur Hors Ligne", "horsligne", "motdepasse3"),
                    "creation du compte hors ligne");
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurC = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientC = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                final ClientServiceImpl a = clientA;
                attendreErreur(CodeErreur.DESTINATAIRE_INTROUVABLE,
                        () -> a.envoyerSignalAppel("inconnu", "appel-46", TypeSignalAppel.INVITATION, false));
                attendreErreur(CodeErreur.DESTINATAIRE_HORS_LIGNE,
                        () -> a.envoyerSignalAppel("horsligne", "appel-47", TypeSignalAppel.INVITATION, false));
                clientC = new ClientServiceImpl(ecouteurC, ServeurTestSupport.configurationSansReconnexion());
                clientC.connecter("localhost", serveur.getPort());
                clientC.authentifier("horsligne", "motdepasse3");
                egal("horsligne", recevoir(ecouteurC.connexions, 2_000L, "onConnexion horsligne"), "connexion C");
                ecouteurA.attendreListe(liste -> liste.size() == 2, 3_000L);
                clientA.envoyerSignalAppel("HorsLigne", "appel-48", TypeSignalAppel.INVITATION, true);
                DonneesSignalAppel recu = recevoir(ecouteurC.signaux, 3_000L, "signal vers horsligne connecte");
                egal("appel-48", recu.appelId(), "appelId horsligne connecte");
                egal(TypeSignalAppel.INVITATION, recu.type(), "type horsligne connecte");
                egal("ahlam", recu.appelant(), "appelant horsligne connecte");
                egal("horsligne", recu.destinataire(), "destinataire horsligne connecte");
                verifier(recu.video(), "video horsligne connecte");
                aucunEvenement(ecouteurA.signaux, 150L, "aucun echo chez A");
                clientC.deconnecter();
                ecouteurA.attendreListe(liste -> liste.size() == 1, 3_000L);
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "horsligne deconnecte");
                attendreErreur(CodeErreur.DESTINATAIRE_HORS_LIGNE,
                        () -> a.envoyerSignalAppel("horsligne", "appel-49", TypeSignalAppel.INVITATION, false));
                aucunEvenement(ecouteurC.signaux, 200L, "aucun signal apres deconnexion");
                verifier(clientA.estAuthentifie(), "client A toujours authentifie");
            } finally {
                nettoyer(serveur, clientA, clientC);
            }
        });
    }

    private static void executerSig05() {
        executer("SIG-05", "Cloisonnement des signaux entre utilisateurs", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurC = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            ClientServiceImpl clientC = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                clientC = connecterInscrireAuthentifier(serveur, ecouteurC, "Sara Alaoui", "sara", "motdepasse3");
                clientA.envoyerSignalAppel("karim", "appel-prive", TypeSignalAppel.INVITATION, true);
                DonneesSignalAppel recu = recevoir(ecouteurB.signaux, 3_000L, "signal prive chez B");
                egal("appel-prive", recu.appelId(), "appelId");
                aucunEvenement(ecouteurC.signaux, 250L, "aucun signal chez C");
                aucunEvenement(ecouteurA.signaux, 250L, "aucun echo chez A");
            } finally {
                nettoyer(serveur, clientA, clientB, clientC);
            }
        });
    }
}

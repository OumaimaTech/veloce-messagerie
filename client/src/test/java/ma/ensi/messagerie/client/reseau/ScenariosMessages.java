package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosMessages {

    private ScenariosMessages() {
    }

    static void executerMessages() {
        titre("Messagerie et accuses");
        executerMsg01();
        executerMsg02();
        executerMsg03();
        executerMsg04();
        executerMsg05();
        executerMsg06();
        executerMsg07();
        executerMsg08();
    }

    private static void executerMsg01() {
        executer("MSG-01", "Envoi A vers B : message recu et accuse de livraison", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                attendre(() -> serveur.getNombreClientsConnectes() == 2, 3_000L, "deux clients connectes");
                clientA.envoyerMessage("KARIM", "Bonjour Karim");
                Long idLivre = recevoir(ecouteurA.livres, 3_000L, "accuse de livraison pour A");
                DonneesMessage recu = recevoir(ecouteurB.messages, 3_000L, "message recu par B");
                egal(idLivre.longValue(), recu.id(), "identifiant du message");
                egal("ahlam", recu.expediteur(), "expediteur");
                egal("karim", recu.destinataire(), "destinataire normalise");
                egal("Bonjour Karim", recu.contenu(), "contenu");
                egal(DonneesMessage.STATUT_ENVOYE, recu.statut(), "statut");
                egal(DonneesMessage.TYPE_TEXTE, recu.type(), "type de message");
                verifier(recu.dateEnvoi() > 0L, "date d'envoi");
                aucunEvenement(ecouteurA.messages, 200L, "A ne doit pas recevoir son propre message");
                aucunEvenement(ecouteurB.livres, 100L, "B ne doit pas recevoir l'accuse de livraison de A");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerMsg02() {
        executer("MSG-02", "Accuse de lecture : B marque lu, A est notifie", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                clientA.envoyerMessage("karim", "Message a lire");
                recevoir(ecouteurA.livres, 3_000L, "accuse de livraison");
                DonneesMessage recu = recevoir(ecouteurB.messages, 3_000L, "message recu");
                aucunEvenement(ecouteurA.lus, 200L, "pas d'accuse de lecture avant marquage");
                clientB.marquerCommeLu(recu.id());
                egal(recu.id(), recevoir(ecouteurA.lus, 3_000L, "accuse de lecture pour A"), "id lu");
                aucunEvenement(ecouteurB.lus, 200L, "B ne recoit pas son propre accuse de lecture");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerMsg03() {
        executer("MSG-03", "Envoi bidirectionnel B vers A et accuse de lecture", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                clientA.envoyerMessage("karim", "Question");
                recevoir(ecouteurA.livres, 3_000L, "livraison question");
                DonneesMessage question = recevoir(ecouteurB.messages, 3_000L, "question recue");
                clientB.envoyerMessage("ahlam", "Reponse");
                Long idReponse = recevoir(ecouteurB.livres, 3_000L, "livraison reponse");
                DonneesMessage reponse = recevoir(ecouteurA.messages, 3_000L, "reponse recue");
                egal(idReponse.longValue(), reponse.id(), "identifiant reponse");
                egal("karim", reponse.expediteur(), "expediteur reponse");
                egal("ahlam", reponse.destinataire(), "destinataire reponse");
                egal("Reponse", reponse.contenu(), "contenu reponse");
                clientA.marquerCommeLu(reponse.id());
                egal(reponse.id(), recevoir(ecouteurB.lus, 3_000L, "accuse de lecture reponse"), "id lu reponse");
                clientB.marquerCommeLu(question.id());
                egal(question.id(), recevoir(ecouteurA.lus, 3_000L, "accuse de lecture question"), "id lu question");
                aucunEvenement(ecouteurA.livres, 150L, "A n'a envoye que le premier message");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerMsg04() {
        executer("MSG-04", "Validation client des messages : contenu, destinataire, idMessage", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            try {
                client = connecterInscrireAuthentifier(serveur, ecouteur, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                final ClientServiceImpl actif = client;
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.envoyerMessage("karim", "   "));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.envoyerMessage("karim", null));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.envoyerMessage("karim", "x".repeat(4001)));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.envoyerMessage("ab", "Bonjour"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.envoyerMessage(null, "Bonjour"));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.marquerCommeLu(0L));
                attendreErreur(CodeErreur.DONNEES_INVALIDES, () -> actif.marquerCommeLu(-5L));
                verifier(client.estAuthentifie(), "client toujours authentifie");
                aucunEvenement(ecouteur.livres, 150L, "aucune livraison pour les messages invalides");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerMsg05() {
        executer("MSG-05", "Envoi a soi-meme refuse par le serveur (DONNEES_INVALIDES)", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            try {
                client = connecterInscrireAuthentifier(serveur, ecouteur, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                final ClientServiceImpl actif = client;
                attendreErreur(CodeErreur.DONNEES_INVALIDES,
                        () -> actif.envoyerMessage("Ahlam", "Note personnelle"));
                verifier(client.estAuthentifie(), "client toujours authentifie");
                aucunEvenement(ecouteur.livres, 200L, "aucun accuse de livraison");
                aucunEvenement(ecouteur.messages, 100L, "aucun message recu");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerMsg06() {
        executer("MSG-06", "Destinataire inconnu refuse, message garde pour un inscrit hors ligne", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl client = null;
            try {
                verifier(serveur.getAuthentification().inscrire("Utilisateur Hors Ligne", "horsligne", "motdepasse3"),
                        "creation du compte hors ligne");
                client = connecterInscrireAuthentifier(serveur, ecouteur, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                final ClientServiceImpl actif = client;
                attendreErreur(CodeErreur.DESTINATAIRE_INTROUVABLE,
                        () -> actif.envoyerMessage("inconnu", "Bonjour"));
                verifier(DonneesMessage.STATUT_ENVOYE.equals(actif.envoyerMessage("horsligne", "Bonjour").statut()),
                        "message garde pour plus tard");
                verifier(client.estAuthentifie(), "client toujours authentifie");
                aucunEvenement(ecouteur.livres, 200L, "aucune livraison");
            } finally {
                nettoyer(serveur, client);
            }
        });
    }

    private static void executerMsg07() {
        executer("MSG-07", "Message garde pour un destinataire deconnecte", () -> {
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
                attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "karim deconnecte");
                attendre(() -> serveur.getSessions().nombreSessionsActives() == 1, 3_000L, "une session restante");
                final ClientServiceImpl a = clientA;
                verifier(DonneesMessage.STATUT_ENVOYE.equals(a.envoyerMessage("karim", "Tu es la ?").statut()),
                        "message garde pour plus tard");
                aucunEvenement(ecouteurA.livres, 200L, "aucune livraison");
                aucunEvenement(ecouteurB.messages, 100L, "aucun message transmis a B");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerMsg08() {
        executer("MSG-08", "Accuses de lecture refuses : message inconnu ou mauvais destinataire", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = connecterInscrireAuthentifier(serveur, ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                clientB = connecterInscrireAuthentifier(serveur, ecouteurB, "Karim Bennani", "karim", "motdepasse2");
                clientA.envoyerMessage("karim", "A lire");
                recevoir(ecouteurA.livres, 3_000L, "livraison");
                DonneesMessage recu = recevoir(ecouteurB.messages, 3_000L, "message recu");
                final ClientServiceImpl a = clientA;
                final ClientServiceImpl b = clientB;
                attendreErreur(CodeErreur.MESSAGE_INTROUVABLE, () -> a.marquerCommeLu(recu.id()));
                attendreErreur(CodeErreur.MESSAGE_INTROUVABLE, () -> b.marquerCommeLu(999_999L));
                attendreErreur(CodeErreur.MESSAGE_INTROUVABLE,
                        () -> b.marquerCommeLu(recu.id() + 100_000L));
                aucunEvenement(ecouteurA.lus, 200L, "aucun accuse de lecture pour A");
                aucunEvenement(ecouteurB.lus, 100L, "aucun accuse de lecture pour B");
                clientB.marquerCommeLu(recu.id());
                egal(recu.id(), recevoir(ecouteurA.lus, 3_000L, "accuse de lecture valide"), "id lu");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }
}

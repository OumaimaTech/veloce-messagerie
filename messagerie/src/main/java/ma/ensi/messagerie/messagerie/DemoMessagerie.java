package ma.ensi.messagerie.messagerie;

import ma.ensi.messagerie.messagerie.modele.Conversation;
import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import ma.ensi.messagerie.messagerie.service.Envoi;
import ma.ensi.messagerie.messagerie.service.ServiceMessagerie;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * Demonstration en console de la partie 02, sans reseau ni interface :
 * messages prives, accuses, messages hors ligne, groupe et historique.
 * Lancer avec : mvn compile exec:java
 */
public final class DemoMessagerie {

    private DemoMessagerie() {
    }

    /** Fichier de la base, cree dans le dossier du projet. On peut l'ouvrir avec DB Browser for SQLite. */
    private static final String FICHIER_BASE = "messagerie.db";

    public static void main(String[] args) throws IOException {
        // On repart d'une base vide a chaque demo
        for (String suffixe : new String[]{"", "-wal", "-shm"}) {
            Files.deleteIfExists(Path.of(FICHIER_BASE + suffixe));
        }
        try (ConnectionBDD base = new ConnectionBDD(FICHIER_BASE)) {
            ServiceMessagerie service = new ServiceMessagerie(base);
            System.out.println("Base SQLite : " + Path.of(FICHIER_BASE).toAbsolutePath());

            titre("Inscription");
            for (String p : new String[]{"loubna", "ahlam", "oumaima", "akram", "achraf"}) {
                System.out.println("  + " + service.inscrireOuRetrouver(p, null));
            }

            titre("V1 - Message prive loubna -> ahlam");
            Envoi envoi = service.envoyerMessagePrive("loubna", "ahlam", "Salut Ahlam, le serveur marche ?");
            Message m = envoi.message();
            System.out.println("  enregistre   : " + m + " -> a transmettre a " + envoi.destinataires());
            service.marquerLivre(m.getId(), "ahlam")
                    .ifPresent(maj -> System.out.println("  livre        : " + maj));
            Conversation prive = service.conversationPrivee("loubna", "ahlam");
            service.marquerConversationLue(prive.getId(), "ahlam")
                    .forEach(maj -> System.out.println("  lu           : " + maj));

            titre("V1 - Akram est hors ligne");
            service.envoyerMessagePrive("loubna", "akram", "Tu as fini le micro ?");
            service.envoyerMessagePrive("achraf", "akram", "La webcam est prete");
            System.out.println("  a sa connexion, akram recoit :");
            for (Message attente : service.messagesEnAttente("akram")) {
                System.out.println("    " + attente);
                service.marquerLivre(attente.getId(), "akram");
            }
            System.out.println("  encore en attente : " + service.messagesEnAttente("akram").size());

            titre("V2 - Groupe");
            Conversation groupe = service.creerGroupe("loubna", "Projet Java", Set.of("ahlam", "oumaima"));
            System.out.println("  cree         : " + groupe + " (admin : " + groupe.getCreateur() + ")");
            groupe = service.ajouterMembre(groupe.getId(), "loubna", "akram");
            groupe = service.ajouterMembre(groupe.getId(), "loubna", "achraf");
            System.out.println("  membres      : " + groupe.getMembres());
            Envoi g = service.envoyerMessageGroupe("oumaima", groupe.getId(), "Les ecrans sont prets !");
            System.out.println("  envoye       : " + g.message() + " -> " + g.destinataires());
            service.envoyerMessageGroupe("akram", groupe.getId(), "Bravo");
            groupe = service.quitterGroupe(groupe.getId(), "achraf");
            System.out.println("  achraf quitte: " + groupe.getMembres());

            titre("V2 - Historique du groupe vu par ahlam");
            service.historique(groupe.getId(), "ahlam").forEach(h -> System.out.println("    " + h));
            System.out.println("  non lus pour ahlam : " + service.nombreNonLus(groupe.getId(), "ahlam"));

            titre("Conversations de loubna");
            for (Conversation c : service.conversationsDe("loubna")) {
                System.out.println("  - " + c.titrePour("loubna"));
            }
        }
    }

    private static void titre(String texte) {
        System.out.println();
        System.out.println("== " + texte);
    }
}

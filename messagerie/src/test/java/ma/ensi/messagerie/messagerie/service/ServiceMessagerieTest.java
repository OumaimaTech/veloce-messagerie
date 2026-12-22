package ma.ensi.messagerie.messagerie.service;

import ma.ensi.messagerie.messagerie.modele.Conversation;
import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.PieceJointe;
import ma.ensi.messagerie.messagerie.modele.StatutMessage;
import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class ServiceMessagerieTest {

    private ConnectionBDD base;
    private ServiceMessagerie service;

    @BeforeEach
    void preparer() {
        base = ConnectionBDD.enMemoire();
        service = new ServiceMessagerie(base);
        for (String p : List.of("loubna", "ahlam", "oumaima", "akram")) {
            service.inscrireOuRetrouver(p, null);
        }
    }

    @AfterEach
    void fermer() {
        base.close();
    }

    // ------------------------------------------------------------ utilisateurs

    @Test
    void inscriptionIdempotente() {
        service.inscrireOuRetrouver("loubna", "Autre nom");
        assertEquals(4, service.tousLesUtilisateurs().size());
        assertEquals("loubna", service.utilisateur("loubna").orElseThrow().getNomAffiche());
    }

    @Test
    void pseudoInvalideDonneErreurMessagerie() {
        assertThrows(ErreurMessagerie.class, () -> service.inscrireOuRetrouver("x", null));
    }

    // ------------------------------------------------------------ V1 prive

    @Test
    void messagePriveEnregistreLivreEtLu() {
        Envoi envoi = service.envoyerMessagePrive("loubna", "ahlam", "Salut");
        Message m = envoi.message();
        assertTrue(m.getId() > 0);
        assertEquals(StatutMessage.ENVOYE, m.getStatut());
        assertEquals(List.of("ahlam"), envoi.destinataires());

        Message livre = service.marquerLivre(m.getId(), "ahlam").orElseThrow();
        assertEquals(StatutMessage.LIVRE, livre.getStatut());
        assertTrue(service.marquerLivre(m.getId(), "ahlam").isEmpty(), "deja livre");

        Message lu = service.marquerLu(m.getId(), "ahlam").orElseThrow();
        assertEquals(StatutMessage.LU, lu.getStatut());
        assertTrue(service.marquerLivre(m.getId(), "ahlam").isEmpty(), "pas de retour en arriere");
        assertEquals(StatutMessage.LU, service.message(m.getId()).orElseThrow().getStatut());
    }

    @Test
    void expediteurNePeutPasAccuserSonPropreMessage() {
        Message m = service.envoyerMessagePrive("loubna", "ahlam", "Salut").message();
        assertTrue(service.marquerLu(m.getId(), "loubna").isEmpty());
        assertEquals(StatutMessage.ENVOYE, service.message(m.getId()).orElseThrow().getStatut());
    }

    @Test
    void erreursMessagePrive() {
        assertThrows(ErreurMessagerie.class, () -> service.envoyerMessagePrive("loubna", "inconnu", "x"));
        assertThrows(ErreurMessagerie.class, () -> service.envoyerMessagePrive("loubna", "loubna", "x"));
        assertThrows(ErreurMessagerie.class, () -> service.envoyerMessagePrive("loubna", "ahlam", "   "));
        // aucune conversation n'a ete creee par les essais rates
        assertTrue(service.conversationsDe("loubna").isEmpty());
    }

    @Test
    void uneSeuleConversationPriveeParPaire() {
        service.envoyerMessagePrive("loubna", "ahlam", "1");
        service.envoyerMessagePrive("ahlam", "loubna", "2");
        assertEquals(1, service.conversationsDe("loubna").size());
        List<Message> h = service.historiquePrive("ahlam", "loubna");
        assertEquals(List.of("1", "2"), h.stream().map(Message::getContenu).toList());
    }

    @Test
    void messagesHorsLigneLivresALaConnexion() {
        service.envoyerMessagePrive("loubna", "akram", "a");
        service.envoyerMessagePrive("ahlam", "akram", "b");
        service.envoyerMessagePrive("akram", "loubna", "c"); // pas pour akram
        List<Message> attente = service.messagesEnAttente("akram");
        assertEquals(List.of("a", "b"), attente.stream().map(Message::getContenu).toList());
        attente.forEach(m -> service.marquerLivre(m.getId(), "akram"));
        assertTrue(service.messagesEnAttente("akram").isEmpty());
    }

    @Test
    void marquerConversationLueEtNonLus() {
        service.envoyerMessagePrive("loubna", "ahlam", "1");
        service.envoyerMessagePrive("loubna", "ahlam", "2");
        service.envoyerMessagePrive("ahlam", "loubna", "3");
        String id = Conversation.idPrivee("loubna", "ahlam");
        assertEquals(2, service.nombreNonLus(id, "ahlam"));
        assertEquals(1, service.nombreNonLus(id, "loubna"));

        List<Message> changes = service.marquerConversationLue(id, "ahlam");
        assertEquals(2, changes.size());
        assertTrue(changes.stream().allMatch(m -> m.getStatut() == StatutMessage.LU));
        assertEquals(0, service.nombreNonLus(id, "ahlam"));
        assertTrue(service.marquerConversationLue(id, "ahlam").isEmpty());
    }

    @Test
    void historiquePagine() {
        for (int i = 1; i <= 120; i++) {
            service.envoyerMessagePrive("loubna", "ahlam", "m" + i);
        }
        String id = Conversation.idPrivee("loubna", "ahlam");
        List<Message> derniere = service.historique(id, "ahlam");
        assertEquals(ServiceMessagerie.TAILLE_PAGE, derniere.size());
        assertEquals("m71", derniere.get(0).getContenu());
        assertEquals("m120", derniere.get(derniere.size() - 1).getContenu());

        List<Message> precedente = service.historique(id, "ahlam", 50, derniere.get(0).getId());
        assertEquals("m21", precedente.get(0).getContenu());
        assertEquals("m70", precedente.get(49).getContenu());

        assertThrows(ErreurMessagerie.class, () -> service.historique(id, "akram"), "pas membre");
    }

    @Test
    void pieceJointeEnregistree() {
        byte[] image = new byte[2048];
        image[0] = 42;
        PieceJointe pj = new PieceJointe("photo.png", "image/png", image);
        Message m = service.envoyerFichierPrive("loubna", "ahlam", "regarde", pj).message();
        Message relu = service.message(m.getId()).orElseThrow();
        assertTrue(relu.aPieceJointe());
        assertEquals("photo.png", relu.getPieceJointe().getNomFichier());
        assertEquals(2048, relu.getPieceJointe().getTaille());
        assertEquals(42, relu.getPieceJointe().getDonnees()[0]);
        assertEquals("regarde", relu.getContenu());
    }

    // ------------------------------------------------------------ V2 groupes

    @Test
    void creerGroupeEtDiscuter() {
        Conversation g = service.creerGroupe("loubna", "Projet", Set.of("ahlam", "oumaima"));
        assertEquals(Set.of("loubna", "ahlam", "oumaima"), g.getMembres());

        Envoi envoi = service.envoyerMessageGroupe("ahlam", g.getId(), "Bonjour");
        assertEquals(Set.of("loubna", "oumaima"), Set.copyOf(envoi.destinataires()));

        // statut global = le moins avance des destinataires
        long id = envoi.message().getId();
        assertEquals(StatutMessage.ENVOYE, service.marquerLivre(id, "loubna").orElseThrow().getStatut());
        assertEquals(StatutMessage.LIVRE, service.marquerLivre(id, "oumaima").orElseThrow().getStatut());
        assertEquals(StatutMessage.LIVRE, service.marquerLu(id, "loubna").orElseThrow().getStatut());
        assertEquals(StatutMessage.LU, service.statutPour(id, "loubna").orElseThrow());
        assertEquals(StatutMessage.LU, service.marquerLu(id, "oumaima").orElseThrow().getStatut());

        assertThrows(ErreurMessagerie.class, () -> service.envoyerMessageGroupe("akram", g.getId(), "intrus"));
    }

    @Test
    void reglesDeGroupe() {
        assertThrows(ErreurMessagerie.class, () -> service.creerGroupe("loubna", "Seule", Set.of("loubna")));
        assertThrows(ErreurMessagerie.class, () -> service.creerGroupe("loubna", "X", Set.of("inconnu")));
        assertThrows(ErreurMessagerie.class, () -> service.creerGroupe("loubna", "  ", Set.of("ahlam")));

        Conversation g = service.creerGroupe("loubna", "Projet", Set.of("ahlam"));
        String id = g.getId();
        assertThrows(ErreurMessagerie.class, () -> service.ajouterMembre(id, "ahlam", "akram"), "pas admin");
        assertThrows(ErreurMessagerie.class, () -> service.ajouterMembre(id, "loubna", "ahlam"), "deja membre");

        g = service.ajouterMembre(id, "loubna", "akram");
        assertTrue(g.estMembre("akram"));
        assertThrows(ErreurMessagerie.class, () -> service.retirerMembre(id, "ahlam", "akram"), "pas admin");
        assertThrows(ErreurMessagerie.class, () -> service.quitterGroupe(id, "loubna"), "admin ne quitte pas");

        g = service.retirerMembre(id, "loubna", "akram");
        assertFalse(g.estMembre("akram"));
        g = service.quitterGroupe(id, "ahlam");
        assertEquals(Set.of("loubna"), g.getMembres());

        g = service.renommerGroupe(id, "loubna", "Nouveau nom");
        assertEquals("Nouveau nom", g.getNom());
    }

    @Test
    void membreRetireNeRecoitPlusRien() {
        Conversation g = service.creerGroupe("loubna", "Projet", Set.of("ahlam", "akram"));
        service.envoyerMessageGroupe("loubna", g.getId(), "avant");
        service.retirerMembre(g.getId(), "loubna", "akram");
        Envoi apres = service.envoyerMessageGroupe("loubna", g.getId(), "apres");

        assertEquals(List.of("ahlam"), apres.destinataires());
        assertTrue(service.messagesEnAttente("akram").isEmpty());
        assertThrows(ErreurMessagerie.class, () -> service.historique(g.getId(), "akram"));
    }

    @Test
    void historiqueDeGroupeEtSuppression() {
        Conversation g = service.creerGroupe("loubna", "Projet", Set.of("ahlam", "oumaima"));
        service.envoyerMessageGroupe("loubna", g.getId(), "1");
        service.envoyerMessageGroupe("ahlam", g.getId(), "2");
        service.envoyerMessageGroupe("oumaima", g.getId(), "3");
        assertEquals(List.of("1", "2", "3"),
                service.historique(g.getId(), "oumaima").stream().map(Message::getContenu).toList());

        assertThrows(ErreurMessagerie.class, () -> service.supprimerGroupe(g.getId(), "ahlam"));
        assertEquals(Set.of("loubna", "ahlam", "oumaima"), service.supprimerGroupe(g.getId(), "loubna"));
        assertTrue(service.conversation(g.getId()).isEmpty());
        assertTrue(service.messagesEnAttente("ahlam").isEmpty());
    }

    @Test
    void conversationsTrieesParActivite() {
        Conversation g = service.creerGroupe("loubna", "Projet", Set.of("ahlam"));
        service.envoyerMessagePrive("loubna", "akram", "vieux");
        attendreUneMilliseconde();
        service.envoyerMessageGroupe("ahlam", g.getId(), "recent");
        List<Conversation> liste = service.conversationsDe("loubna");
        assertEquals(List.of("Projet", "akram"), liste.stream().map(c -> c.titrePour("loubna")).toList());
    }

    // ------------------------------------------------------------ robustesse

    @Test
    void donneesConserveesApresRedemarrage(@TempDir Path dossier) {
        String fichier = dossier.resolve("test.db").toString();
        String groupeId;
        try (ConnectionBDD b = new ConnectionBDD(fichier)) {
            ServiceMessagerie s = new ServiceMessagerie(b);
            s.inscrireOuRetrouver("loubna", null);
            s.inscrireOuRetrouver("ahlam", null);
            s.envoyerMessagePrive("loubna", "ahlam", "persistant");
            groupeId = s.creerGroupe("loubna", "G", Set.of("ahlam")).getId();
        }
        try (ConnectionBDD b = new ConnectionBDD(fichier)) {
            ServiceMessagerie s = new ServiceMessagerie(b);
            assertEquals("persistant", s.historiquePrive("loubna", "ahlam").get(0).getContenu());
            assertEquals("G", s.conversation(groupeId).orElseThrow().getNom());
            assertEquals(1, s.messagesEnAttente("ahlam").size());
        }
    }

    @Test
    void envoisSimultanesDepuisPlusieursThreads() throws Exception {
        Conversation g = service.creerGroupe("loubna", "Charge", Set.of("ahlam", "oumaima", "akram"));
        List<String> auteurs = List.of("loubna", "ahlam", "oumaima", "akram");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> taches = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                String auteur = auteurs.get(t % auteurs.size());
                taches.add(pool.submit(() -> {
                    for (int i = 0; i < 25; i++) {
                        service.envoyerMessageGroupe(auteur, g.getId(), auteur + " " + i);
                    }
                }));
            }
            for (Future<?> f : taches) {
                f.get();
            }
        } finally {
            pool.shutdown();
        }
        assertEquals(200, service.historique(g.getId(), "loubna", 1000, 0).size());
        assertEquals(150, service.messagesEnAttente("loubna").size());
    }

    private static void attendreUneMilliseconde() {
        long debut = System.currentTimeMillis();
        while (System.currentTimeMillis() == debut) {
            Thread.onSpinWait();
        }
    }
}

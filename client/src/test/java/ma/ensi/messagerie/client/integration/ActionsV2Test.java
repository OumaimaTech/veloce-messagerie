package ma.ensi.messagerie.client.integration;

import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.Discussion;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.commun.protocole.Commande.ActionGroupe;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import ma.ensi.messagerie.video.FabriqueSessionVideo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** Groupes, fichiers, réactions, répertoire… : trois utilisateurs reliés par le vrai serveur TLS. */
class ActionsV2Test {

    private static final String MOT_DE_PASSE = "motdepasse1";
    private static final String TEL_C = "+212633333333";

    /** L'état qu'un écran afficherait, construit à partir des événements. */
    private static final class Poste implements EcouteurFacade {
        final FacadeReseau service = new FacadeReseau(null, FabriqueSessionVideo.factice());
        final Map<String, MessageChat> messages = new ConcurrentHashMap<>();
        final Map<String, Discussion> discussions = new ConcurrentHashMap<>();
        final Map<String, byte[]> photos = new ConcurrentHashMap<>();
        final Map<String, Integer> nonLus = new ConcurrentHashMap<>();
        volatile Set<String> repertoire = Set.of();
        volatile String information = "";
        volatile Contact moi;

        Poste() {
            service.setListener(this);
        }

        String nom() {
            return moi.nomUtilisateur();
        }

        MessageChat texte(String texte) {
            return messages.values().stream().filter(m -> m.texte().equals(texte) && !m.estLocal())
                    .findFirst().orElse(null);
        }

        MessageChat recevoir(String texte) throws InterruptedException {
            attendre("message " + texte, () -> texte(texte) != null);
            return texte(texte);
        }

        @Override public void onConnexionReussie(Contact c) { moi = c; }
        @Override public void onConnexionEchouee(String raison) { information = raison; }
        @Override public void onInformation(String texte) { information = texte; }
        @Override public void onMessageRecu(MessageChat m) { messages.put(m.id(), m); }
        @Override public void onMessageEnvoye(MessageChat m) { messages.put(m.id(), m); }
        @Override public void onMessageConfirme(String id, MessageChat m) { messages.put(m.id(), m); }
        @Override public void onMessageModifie(MessageChat m) { messages.put(m.id(), m); }
        @Override public void onStatutMessage(String id, MessageChat.Statut s) { messages.computeIfPresent(id, (k, m) -> m.avecStatut(s)); }
        @Override public void onHistorique(String c, List<MessageChat> liste, boolean encore) { liste.forEach(m -> messages.put(m.id(), m)); }
        @Override public void onNonLus(String c, int n) { nonLus.put(c, n); }
        @Override public void onDiscussion(Discussion d) { discussions.put(d.contact().nomUtilisateur(), d); }
        @Override public void onDiscussionSupprimee(String c) { discussions.remove(c); }
        @Override public void onRepertoire(Set<String> noms) { repertoire = noms; }
        @Override public void onPhoto(String nom, byte[] image) { photos.put(nom, image); }
    }

    private static void attendre(String quoi, BooleanSupplier condition) throws InterruptedException {
        long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > fin) fail("Attendu : " + quoi);
            Thread.sleep(10);
        }
    }

    private static <T> T resultat(java.util.concurrent.CompletableFuture<T> f) throws Exception {
        return f.get(8, TimeUnit.SECONDS);
    }

    private Serveur serveur;
    private final Poste a = new Poste();
    private final Poste b = new Poste();
    private final Poste c = new Poste();

    @BeforeEach
    void ouvrir() throws InterruptedException {
        serveur = new Serveur(TlsSupport.contexteServeurParDefaut(),
                new ConfigurationServeur(0, 100, 10_000, 60_000, 1_000), new GestionnaireAuthentification(1_000));
        serveur.demarrer();
        a.service.inscrire("localhost", serveur.getPort(), "Alia", "Un", "+212611111111", MOT_DE_PASSE);
        b.service.inscrire("localhost", serveur.getPort(), "Badr", "Deux", "+212622222222", MOT_DE_PASSE);
        c.service.inscrire("localhost", serveur.getPort(), "Chama", "Trois", TEL_C, MOT_DE_PASSE);
        for (Poste p : List.of(a, b, c)) attendre("session", () -> p.moi != null);
    }

    @AfterEach
    void fermer() {
        for (Poste p : List.of(a, b, c)) p.service.deconnecter();
        serveur.arreter();
    }

    private void reconnecterC() throws InterruptedException {
        c.moi = null;
        c.messages.clear();
        c.discussions.clear();
        c.nonLus.clear();
        c.repertoire = Set.of();
        c.service.seConnecter("localhost", serveur.getPort(), TEL_C, MOT_DE_PASSE);
        attendre("session de C", () -> c.moi != null);
    }

    private String creerGroupe() throws InterruptedException {
        a.service.creerGroupe("Projet Java", List.of(b.nom(), c.nom()));
        for (Poste p : List.of(a, b, c)) attendre("groupe", () -> !p.discussions.isEmpty());
        return a.discussions.keySet().iterator().next();
    }

    @Test
    void messageDeGroupeRecuParTousEtLuQuandTousLOntLu() throws Exception {
        String groupe = creerGroupe();
        assertEquals("Projet Java", b.discussions.get(groupe).contact().nomComplet());
        assertEquals(3, c.discussions.get(groupe).groupe().membres().size());

        a.service.envoyerMessage(groupe, "réunion à 14 h");
        assertEquals(groupe, b.recevoir("réunion à 14 h").conversation(b.nom()));
        c.recevoir("réunion à 14 h");
        String id = a.recevoir("réunion à 14 h").id();
        attendre("livré à tous", () -> a.messages.get(id).statut() == MessageChat.Statut.LIVRE);

        b.service.marquerConversationLue(groupe);
        resultat(b.service.messagesImportants());
        resultat(a.service.messagesImportants());
        assertEquals(MessageChat.Statut.LIVRE, a.messages.get(id).statut(), "C n'a pas encore lu");
        c.service.marquerConversationLue(groupe);
        attendre("lu par tous", () -> a.messages.get(id).statut() == MessageChat.Statut.LU);
    }

    @Test
    void groupeEtMessagesRetrouvesApresReconnexion() throws Exception {
        String groupe = creerGroupe();
        c.service.deconnecter();
        attendre("C parti", () -> serveur.getNombreClientsConnectes() == 2);
        a.service.envoyerMessage(groupe, "pendant ton absence");
        b.recevoir("pendant ton absence");
        reconnecterC();
        c.recevoir("pendant ton absence");
        attendre("non lu", () -> c.nonLus.getOrDefault(groupe, 0) == 1);
        assertEquals("Projet Java", c.discussions.get(groupe).contact().nomComplet());
    }

    @Test
    void seulLAdministrateurGereLeGroupe() throws Exception {
        String groupe = creerGroupe();
        b.service.modifierGroupe(groupe, ActionGroupe.RENOMMER, "Piraté");
        attendre("refus", () -> b.information.contains("administrateur"));

        a.service.modifierGroupe(groupe, ActionGroupe.RENOMMER, "Veloce");
        attendre("nouveau nom", () -> c.discussions.get(groupe).contact().nomComplet().equals("Veloce"));
        a.service.modifierGroupe(groupe, ActionGroupe.RETIRER, c.nom());
        attendre("C retiré", () -> !c.discussions.containsKey(groupe));
        attendre("B prévenu", () -> b.discussions.get(groupe).groupe().membres().size() == 2);

        c.service.envoyerMessage(groupe, "je suis encore là ?");
        attendre("envoi refusé", () -> c.information.startsWith("Message non envoyé"));
        assertThrows(ExecutionException.class, () -> resultat(c.service.messagesEpingles(groupe).thenApply(l -> {
            if (l.isEmpty()) throw new IllegalStateException("rien à voir");
            return l;
        })));

        b.service.modifierGroupe(groupe, ActionGroupe.QUITTER, "");
        attendre("B a quitté", () -> !b.discussions.containsKey(groupe));
        a.service.modifierGroupe(groupe, ActionGroupe.AJOUTER, b.nom());
        attendre("B de retour", () -> b.discussions.containsKey(groupe));
        a.service.modifierGroupe(groupe, ActionGroupe.SUPPRIMER, "");
        attendre("groupe supprimé", () -> a.discussions.isEmpty() && b.discussions.isEmpty());
    }

    @Test
    void reponseReactionEpingleEtEtoile() throws Exception {
        a.service.envoyerMessage(b.nom(), "on se voit demain ?");
        MessageChat question = b.recevoir("on se voit demain ?");
        b.service.envoyer(a.nom(), "oui !", null, question, null);
        MessageChat reponse = a.recevoir("oui !");
        assertEquals("on se voit demain ?", reponse.details().extraitReponse());
        assertEquals(a.nom(), reponse.details().auteurReponse());

        b.service.reagir(question.id(), "👍");
        attendre("réaction", () -> !a.messages.get(question.id()).details().reactions().isEmpty());
        assertEquals("👍", a.messages.get(question.id()).details().reactions().get(0).emoji());
        b.service.reagir(question.id(), "");
        attendre("réaction retirée", () -> a.messages.get(question.id()).details().reactions().isEmpty());

        a.service.epingler(question.id(), true);
        attendre("épinglé chez B", () -> b.messages.get(question.id()).details().epingle());
        assertEquals(1, resultat(b.service.messagesEpingles(a.nom())).size());

        a.service.etoiler(question.id(), true);
        assertEquals(1, resultat(a.service.messagesImportants()).size());
        assertTrue(resultat(b.service.messagesImportants()).isEmpty(), "l'étoile est personnelle");

        a.service.supprimerPourTous(question.id());
        assertTrue(resultat(a.service.messagesImportants()).isEmpty());
        assertTrue(resultat(a.service.messagesEpingles(b.nom())).isEmpty());
    }

    @Test
    void unMessageDesAutresResteInaccessible() throws Exception {
        a.service.envoyer(b.nom(), "secret", new DonneesFichier("plan.pdf", "application/pdf", new byte[]{1, 2, 3}),
                null, null);
        String id = b.recevoir("secret").id();
        assertThrows(ExecutionException.class, () -> resultat(c.service.telecharger(id)));
        c.service.transferer(id, List.of(b.nom()));
        attendre("transfert refusé", () -> c.information.startsWith("Transfert impossible"));
        c.information = "";
        c.service.reagir(id, "👍");
        attendre("réaction refusée", () -> c.information.startsWith("Réaction impossible"));
        assertTrue(resultat(c.service.rechercher("secret")).isEmpty());
        assertTrue(a.messages.get(id).details().reactions().isEmpty());
    }

    @Test
    void fichierEnvoyeTelechargeEtTransfere() throws Exception {
        byte[] contenu = new byte[ConstantesProtocole.TAILLE_MAX_FICHIER];
        Arrays.fill(contenu, (byte) 7);
        a.service.envoyer(b.nom(), "la photo", new DonneesFichier("photo.png", "image/png", contenu), null, null);
        MessageChat recu = b.recevoir("la photo");
        assertTrue(recu.estImage());
        assertEquals(contenu.length, recu.details().piece().taille());
        assertArrayEquals(contenu, resultat(b.service.telecharger(recu.id())));

        b.service.transferer(recu.id(), List.of(c.nom()));
        MessageChat transfere = c.recevoir("la photo");
        assertTrue(transfere.details().transfere());
        assertArrayEquals(contenu, resultat(c.service.telecharger(transfere.id())));
    }

    @Test
    void contactPartageEtRepertoireConserve() throws Exception {
        b.service.envoyer(c.nom(), "", null, null, a.moi);
        MessageChat partage = c.recevoir(a.moi.nomComplet());
        assertEquals(a.nom(), partage.details().contact());

        c.service.ajouterContact("+212699999999");
        attendre("inconnu", () -> c.information.startsWith("Contact non ajouté"));
        c.service.ajouterContact("0611111111");
        attendre("ajouté", () -> c.repertoire.equals(Set.of(a.nom())));
        c.service.deconnecter();
        reconnecterC();
        attendre("retrouvé", () -> c.repertoire.equals(Set.of(a.nom())));
        c.service.retirerContact(a.nom());
        attendre("retiré", () -> c.repertoire.isEmpty());
    }

    @Test
    void archiveEtNonLueConservees() throws Exception {
        a.service.envoyerMessage(c.nom(), "bonjour");
        c.recevoir("bonjour");
        c.service.marquerConversationLue(a.nom());
        c.service.archiver(a.nom(), true);
        c.service.marquerNonLue(a.nom());
        resultat(c.service.messagesImportants());
        c.service.deconnecter();
        reconnecterC();
        attendre("réglages", () -> c.discussions.containsKey(a.nom()));
        assertTrue(c.discussions.get(a.nom()).archivee());
        assertTrue(c.discussions.get(a.nom()).nonLue());

        c.service.marquerConversationLue(a.nom());
        c.service.viderConversation(a.nom());
        resultat(c.service.messagesImportants());
        c.service.deconnecter();
        reconnecterC();
        resultat(c.service.messagesImportants());
        assertFalse(c.discussions.containsKey(a.nom()), "la discussion vidée a disparu chez C");
        assertEquals(1, resultat(a.service.rechercher("bonjour")).size(), "elle reste chez A");
    }

    @Test
    void rechercheDansToutesMesDiscussions() throws Exception {
        a.service.envoyerMessage(b.nom(), "la remise est de 100% demain");
        b.recevoir("la remise est de 100% demain");
        a.service.envoyerMessage(c.nom(), "à demain");
        c.recevoir("à demain");
        assertEquals(2, resultat(a.service.rechercher("DEMAIN")).size());
        assertEquals(1, resultat(a.service.rechercher("%")).size(), "% est un caractère comme un autre");
        assertEquals(1, resultat(b.service.rechercher("demain")).size());
        assertTrue(resultat(b.service.rechercher("  ")).isEmpty());
    }

    @Test
    void photoDeProfilVisibleParLesAutres() throws Exception {
        a.service.changerPhoto(new byte[]{9, 8, 7});
        for (Poste p : List.of(a, b, c)) attendre("photo", () -> p.photos.containsKey(a.nom()));
        assertArrayEquals(new byte[]{9, 8, 7}, b.photos.get(a.nom()));
        a.service.changerPhoto(new byte[0]);
        attendre("photo retirée", () -> b.photos.get(a.nom()).length == 0);
        a.service.changerPhoto(new byte[ConstantesProtocole.TAILLE_MAX_PHOTO_PROFIL + 1]);
        attendre("photo refusée", () -> a.information.startsWith("Photo non enregistrée"));
    }
}

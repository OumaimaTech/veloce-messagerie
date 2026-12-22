package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagerieEtSignauxTest {

    private Serveur serveur;
    private final List<ClientServiceImpl> clients = new ArrayList<>();

    @BeforeEach
    void demarrerServeur() {
        serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
        assertTrue(serveur.getAuthentification().inscrire("Utilisateur Hors Ligne", "horsligne", "motdepasse3"));
    }

    @AfterEach
    void arreterServeur() {
        for (ClientServiceImpl client : clients) {
            client.close();
        }
        clients.clear();
        serveur.arreter();
    }

    private ClientServiceImpl creerClient(ServeurTestSupport.EcouteurTest ecouteur) {
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, ServeurTestSupport.configurationSansReconnexion());
        clients.add(client);
        return client;
    }

    private ClientServiceImpl connecterEtAuthentifier(ServeurTestSupport.EcouteurTest ecouteur, String nomComplet,
                                                      String nom, String motDePasse, String adresse) throws Exception {
        ClientServiceImpl client = creerClient(ecouteur);
        client.connecter(adresse, serveur.getPort());
        client.inscrire(nomComplet, nom, motDePasse);
        client.authentifier(nom, motDePasse);
        assertEquals(nom, ecouteur.connexions.poll(2, TimeUnit.SECONDS));
        return client;
    }

    @Test
    void transmetMessagesEtAccusesDeLivraisonEtDeLecture() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
        ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl clientA = connecterEtAuthentifier(ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1",
                "localhost");
        ClientServiceImpl clientB = connecterEtAuthentifier(ecouteurB, "Karim Bennani", "karim", "motdepasse2",
                "127.0.0.1");
        attendre(() -> serveur.getNombreClientsConnectes() == 2, 3_000L, "deux clients connectes");

        ServiceClientException messageInconnu = assertThrows(ServiceClientException.class,
                () -> clientB.marquerCommeLu(999_999L));
        assertEquals(CodeErreur.MESSAGE_INTROUVABLE, messageInconnu.getCode());

        clientA.envoyerMessage("KARIM", "Bonjour Karim");
        Long idLivre = ecouteurA.livres.poll(3, TimeUnit.SECONDS);
        assertNotNull(idLivre);
        DonneesMessage recu = ecouteurB.messages.poll(3, TimeUnit.SECONDS);
        assertNotNull(recu);
        assertEquals(idLivre.longValue(), recu.id());
        assertEquals("ahlam", recu.expediteur());
        assertEquals("karim", recu.destinataire());
        assertEquals("Bonjour Karim", recu.contenu());
        assertEquals(DonneesMessage.STATUT_ENVOYE, recu.statut());
        assertEquals(DonneesMessage.TYPE_TEXTE, recu.type());
        assertTrue(recu.dateEnvoi() > 0L);
        assertNull(ecouteurA.messages.poll(200L, TimeUnit.MILLISECONDS));
        assertNull(ecouteurB.livres.poll(200L, TimeUnit.MILLISECONDS));

        ServiceClientException mauvaisDestinataire = assertThrows(ServiceClientException.class,
                () -> clientA.marquerCommeLu(recu.id()));
        assertEquals(CodeErreur.MESSAGE_INTROUVABLE, mauvaisDestinataire.getCode());

        clientB.marquerCommeLu(recu.id());
        Long idLu = ecouteurA.lus.poll(3, TimeUnit.SECONDS);
        assertEquals(recu.id(), idLu);
        assertNull(ecouteurB.lus.poll(200L, TimeUnit.MILLISECONDS));

        clientB.envoyerMessage("ahlam", "Bien recu, merci");
        Long idReponse = ecouteurB.livres.poll(3, TimeUnit.SECONDS);
        assertNotNull(idReponse);
        DonneesMessage reponse = ecouteurA.messages.poll(3, TimeUnit.SECONDS);
        assertNotNull(reponse);
        assertEquals(idReponse, Long.valueOf(reponse.id()));
        assertEquals("karim", reponse.expediteur());
        assertEquals("ahlam", reponse.destinataire());
        assertEquals("Bien recu, merci", reponse.contenu());
        clientA.marquerCommeLu(reponse.id());
        assertEquals(Long.valueOf(reponse.id()), ecouteurB.lus.poll(3, TimeUnit.SECONDS));
    }

    @Test
    void refuseLesMessagesInvalidesOuVersDestinatairesIndisponibles() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
        ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl clientA = connecterEtAuthentifier(ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1",
                "localhost");
        ClientServiceImpl clientB = connecterEtAuthentifier(ecouteurB, "Karim Bennani", "karim", "motdepasse2",
                "localhost");

        ServiceClientException contenuVide = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("karim", "   "));
        assertEquals(CodeErreur.DONNEES_INVALIDES, contenuVide.getCode());
        ServiceClientException destinataireCourt = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("ab", "Bonjour"));
        assertEquals(CodeErreur.DONNEES_INVALIDES, destinataireCourt.getCode());
        ServiceClientException contenuTropLong = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("karim", "x".repeat(4001)));
        assertEquals(CodeErreur.DONNEES_INVALIDES, contenuTropLong.getCode());

        ServiceClientException versSoiMeme = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("ahlam", "Note pour moi-meme"));
        assertEquals(CodeErreur.DONNEES_INVALIDES, versSoiMeme.getCode());
        ServiceClientException inconnu = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("inconnu", "Bonjour"));
        assertEquals(CodeErreur.DESTINATAIRE_INTROUVABLE, inconnu.getCode());
        ServiceClientException horsLigne = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("horsligne", "Bonjour"));
        assertEquals(CodeErreur.DESTINATAIRE_HORS_LIGNE, horsLigne.getCode());

        clientB.deconnecter();
        attendre(() -> serveur.getNombreClientsConnectes() == 1, 3_000L, "karim deconnecte");
        ServiceClientException deconnecte = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerMessage("karim", "Tu es la ?"));
        assertEquals(CodeErreur.DESTINATAIRE_HORS_LIGNE, deconnecte.getCode());
        assertNull(ecouteurB.messages.poll(200L, TimeUnit.MILLISECONDS));
        assertNull(ecouteurA.livres.poll(200L, TimeUnit.MILLISECONDS));
        assertEquals(1, serveur.listeConnectes().size());
        assertEquals("ahlam", serveur.listeConnectes().get(0).nomUtilisateur());
    }

    @Test
    void transmetLesSignauxAppelEntreUtilisateurs() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
        ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl clientA = connecterEtAuthentifier(ecouteurA, "Ahlam El Idrissi", "ahlam", "motdepasse1",
                "localhost");
        connecterEtAuthentifier(ecouteurB, "Karim Bennani", "karim", "motdepasse2", "localhost");

        clientA.envoyerSignalAppel("KARIM", "appel-42", TypeSignalAppel.INVITATION, true);
        DonneesSignalAppel invitation = ecouteurB.signaux.poll(3, TimeUnit.SECONDS);
        assertNotNull(invitation);
        assertEquals("appel-42", invitation.appelId());
        assertEquals(TypeSignalAppel.INVITATION, invitation.type());
        assertEquals("ahlam", invitation.appelant());
        assertEquals("karim", invitation.destinataire());
        assertTrue(invitation.video());
        assertTrue(invitation.horodatage() > 0L);
        assertNull(ecouteurA.signaux.poll(200L, TimeUnit.MILLISECONDS));

        clientA.envoyerSignalAppel("karim", "appel-42", TypeSignalAppel.FIN, true);
        DonneesSignalAppel fin = ecouteurB.signaux.poll(3, TimeUnit.SECONDS);
        assertNotNull(fin);
        assertEquals(TypeSignalAppel.FIN, fin.type());
        assertEquals("ahlam", fin.appelant());

        ServeurTestSupport.EcouteurTest ecouteurHorsLigne = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl clientHorsLigne = creerClient(ecouteurHorsLigne);
        clientHorsLigne.connecter("localhost", serveur.getPort());
        clientHorsLigne.authentifier("horsligne", "motdepasse3");
        assertEquals("horsligne", ecouteurHorsLigne.connexions.poll(2, TimeUnit.SECONDS));
        attendre(() -> serveur.getNombreClientsConnectes() == 3, 3_000L, "trois clients connectes");
        clientA.envoyerSignalAppel("horsligne", "appel-43", TypeSignalAppel.INVITATION, false);
        DonneesSignalAppel horsLigneSignal = ecouteurHorsLigne.signaux.poll(3, TimeUnit.SECONDS);
        assertNotNull(horsLigneSignal);
        assertEquals(TypeSignalAppel.INVITATION, horsLigneSignal.type());
        assertFalse(horsLigneSignal.video());
        assertEquals("ahlam", horsLigneSignal.appelant());
        assertEquals("horsligne", horsLigneSignal.destinataire());

        clientHorsLigne.deconnecter();
        attendre(() -> serveur.getNombreClientsConnectes() == 2, 3_000L, "horsligne deconnecte");

        ServiceClientException versSoiMeme = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerSignalAppel("ahlam", "appel-44", TypeSignalAppel.INVITATION, false));
        assertEquals(CodeErreur.SIGNAL_INVALIDE, versSoiMeme.getCode());
        ServiceClientException identifiantInvalide = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerSignalAppel("karim", "appel 44!", TypeSignalAppel.INVITATION, false));
        assertEquals(CodeErreur.SIGNAL_INVALIDE, identifiantInvalide.getCode());
        ServiceClientException typeAbsent = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerSignalAppel("karim", "appel-45", null, false));
        assertEquals(CodeErreur.SIGNAL_INVALIDE, typeAbsent.getCode());
        ServiceClientException appelIdAbsent = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerSignalAppel("karim", null, TypeSignalAppel.INVITATION, false));
        assertEquals(CodeErreur.SIGNAL_INVALIDE, appelIdAbsent.getCode());
        ServiceClientException inconnu = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerSignalAppel("inconnu", "appel-46", TypeSignalAppel.INVITATION, false));
        assertEquals(CodeErreur.DESTINATAIRE_INTROUVABLE, inconnu.getCode());
        ServiceClientException horsLigne = assertThrows(ServiceClientException.class,
                () -> clientA.envoyerSignalAppel("horsligne", "appel-47", TypeSignalAppel.INVITATION, false));
        assertEquals(CodeErreur.DESTINATAIRE_HORS_LIGNE, horsLigne.getCode());
        assertNull(ecouteurB.signaux.poll(200L, TimeUnit.MILLISECONDS));

        clientA.envoyerSignalAppel("karim", "appel-48", TypeSignalAppel.INVITATION, false);
        DonneesSignalAppel dernier = ecouteurB.signaux.poll(3, TimeUnit.SECONDS);
        assertNotNull(dernier);
        assertEquals("appel-48", dernier.appelId());
        assertEquals(TypeSignalAppel.INVITATION, dernier.type());
    }

    @Test
    void mesureLaLatenceEtPublieLaListeDesConnectes() throws Exception {
        ServeurTestSupport.EcouteurTest ecouteur = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client = creerClient(ecouteur);
        assertEquals(-1L, client.derniereLatenceMs());
        client.connecter("localhost", serveur.getPort());
        long latenceAvantAuth = client.mesurerLatence();
        assertTrue(latenceAvantAuth >= 0L);
        assertEquals(latenceAvantAuth, client.derniereLatenceMs());

        client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1");
        client.authentifier("ahlam", "motdepasse1");
        assertEquals("ahlam", ecouteur.connexions.poll(2, TimeUnit.SECONDS));
        long latence = client.mesurerLatence();
        assertTrue(latence >= 0L);
        assertEquals(latence, client.derniereLatenceMs());
        assertTrue(client.derniereLatenceMs() >= 0L);

        client.demanderListeConnectes();
        ecouteur.attendreListe(liste -> liste.size() == 1 && "ahlam".equals(liste.get(0).nomUtilisateur()),
                3_000L);
        List<UtilisateurConnecte> connectes = ecouteur.derniersConnectes.get();
        UtilisateurConnecte ahlam = connectes.get(0);
        assertEquals("ahlam", ahlam.nomUtilisateur());
        assertEquals("Ahlam El Idrissi", ahlam.nomComplet());
        assertTrue(ahlam.enLigne());
        assertTrue(ahlam.connecteDepuis() > 0L);
        assertTrue(ecouteur.notificationsListe.get() >= 2);
    }
}

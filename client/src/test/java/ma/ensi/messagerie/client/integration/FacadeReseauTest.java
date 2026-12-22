package ma.ensi.messagerie.client.integration;

import ma.ensi.messagerie.audio.GestionnaireAudio;
import ma.ensi.messagerie.serveur.reseau.GestionnaireCodesSms;
import ma.ensi.messagerie.serveur.reseau.FournisseurSmsConsole;
import ma.ensi.messagerie.serveur.persistance.DepotComptesSqlite;
import ma.ensi.messagerie.serveur.persistance.DepotComptes;
import ma.ensi.messagerie.messagerie.service.ServiceMessagerie;
import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import ma.ensi.messagerie.client.reseau.FabriqueAudio;
import ma.ensi.messagerie.video.FabriqueSessionVideo;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.audio.CaptureAudio;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.audio.LectureAudio;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.LineUnavailableException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.fail;

/** Deux interfaces reliées par le vrai serveur TLS, sans écran ni micro. */
class FacadeReseauTest {

    private static final String MOT_DE_PASSE = "motdepasse1";
    private static final String TEL_A = "+212612345678";
    private static final String TEL_B = "+212698765432";

    private Serveur serveur;
    private Poste a;
    private Poste b;

    /** Un client et la suite des événements qu'un écran aurait reçus. */
    private static final class Poste implements EcouteurFacade {
        final BlockingQueue<String> evenements = new LinkedBlockingQueue<>();
        final BlockingQueue<Byte> sons = new LinkedBlockingQueue<>();
        final Map<String, String> idServeur = new ConcurrentHashMap<>();
        final FacadeReseau service;
        volatile MessageChat dernierRecu;
        volatile List<MessageChat> dernierHistorique;
        volatile InfoAppel dernierAppel;
        final BlockingQueue<String> images = new LinkedBlockingQueue<>();

        @Override public void onImageVideoDistante(String id, java.awt.image.BufferedImage image) {
            images.add(id + ":" + image.getWidth() + "x" + image.getHeight());
        }

        Poste(int motif) {
            service = new FacadeReseau(FabriqueAudio.systeme(this::onInformation,
                    () -> new GestionnaireAudio(micro((byte) motif), sortie()) {}), FabriqueSessionVideo.factice());
            service.setListener(this);
        }

        void attendre(String attendu) throws InterruptedException {
            long fin = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            StringBuilder vus = new StringBuilder();
            while (System.nanoTime() < fin) {
                String e = evenements.poll(100, TimeUnit.MILLISECONDS);
                if (e == null) continue;
                if (e.equals(attendu)) return;
                vus.append('\n').append(e);
            }
            fail("Attendu : " + attendu + "\nReçu :" + vus);
        }

        @Override public void onConnexionReussie(Contact moi) { evenements.add("session " + moi.nomUtilisateur()); }
        @Override public void onConnexionEchouee(String raison) { evenements.add("echec " + raison); }
        @Override public void onDeconnexion(String raison) { evenements.add("deconnexion"); }
        @Override public void onInformation(String texte) { evenements.add("info " + texte); }
        @Override public void onStatutMessage(String id, MessageChat.Statut s) { evenements.add(s + " " + id); }
        @Override public void onMessageConfirme(String id, MessageChat m) { evenements.add("confirme " + id); idServeur.put(id, m.id()); }
        @Override public void onMessageSupprime(String id) { evenements.add("supprime " + id); }
        @Override public void onNonLus(String c, int n) { evenements.add(n + " non lus de " + c); }
        @Override public void onHistorique(String c, List<MessageChat> m, boolean encore) {
            dernierHistorique = m;
            evenements.add("historique " + c + " " + m.size() + (encore ? "+" : ""));
        }
        @Override public void onAppelAccepte(InfoAppel x) { evenements.add("accepte"); }
        @Override public void onAppelRefuse(InfoAppel x) { evenements.add("refuse"); }
        @Override public void onAppelTermine(String id) { evenements.add("termine"); }

        @Override
        public void onListeUtilisateurs(List<Contact> liste) {
            liste.forEach(c -> evenements.add(c.nomUtilisateur() + (c.enLigne() ? " en ligne" : " hors ligne")));
        }

        @Override
        public void onMessageRecu(MessageChat m) {
            dernierRecu = m;
            evenements.add("message " + m.texte());
        }

        @Override
        public void onAppelEntrant(InfoAppel x) {
            dernierAppel = x;
            evenements.add("sonne");
        }

        final BlockingQueue<String> materiel = new LinkedBlockingQueue<>();
        boolean sansMicro;
        boolean sansSortie;

        private CaptureAudio micro(byte motif) {
            return new CaptureAudio() {
                private volatile boolean actif;

                @Override public void demarrer() throws LineUnavailableException {
                    if (sansMicro) throw new LineUnavailableException();
                    actif = true;
                    materiel.add("micro ouvert");
                }
                @Override public boolean estActif() { return actif; }
                @Override public void arreter() {
                    if (actif) materiel.add("micro fermé");
                    actif = false;
                }
                @Override public int lire(byte[] t) {
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return 0;
                    }
                    Arrays.fill(t, motif);
                    return t.length;
                }
            };
        }

        private LectureAudio sortie() {
            return new LectureAudio() {
                @Override public void demarrer() {
                    if (sansSortie) throw new IllegalArgumentException();
                }
                @Override public int ecrire(byte[] d, int n) {
                    sons.add(d[0]);
                    return n;
                }
                @Override public void close() { materiel.add("sortie fermée"); }
            };
        }
    }

    @BeforeEach
    void demarrer() {
        ConfigurationServeur config = new ConfigurationServeur(0, 20, 100, 60_000L, 1_000);
        serveur = new Serveur(TlsSupport.contexteServeurParDefaut(), config,
                new GestionnaireAuthentification(config.iterationsPbkdf2()));
        serveur.demarrer();
        a = new Poste(7);
        b = new Poste(9);
    }

    @AfterEach
    void arreter() {
        a.service.deconnecter();
        b.service.deconnecter();
        serveur.arreter();
    }

    private void ouvrirLesDeux() throws InterruptedException {
        a.service.inscrire("localhost", serveur.getPort(), "Oumaima", "Alami", TEL_A, MOT_DE_PASSE);
        a.attendre("session oumaima.alami");
        b.service.inscrire("localhost", serveur.getPort(), "Karim", "Bennani", TEL_B, MOT_DE_PASSE);
        b.attendre("session karim.bennani");
        a.attendre("karim.bennani en ligne");
        b.attendre("oumaima.alami en ligne");
    }

    @Test
    void inscriptionPuisConnexionParTelephone() throws Exception {
        a.service.seConnecter("localhost", serveur.getPort(), TEL_A, MOT_DE_PASSE);
        a.attendre("echec Numéro ou mot de passe incorrect.");
        a.service.inscrire("localhost", serveur.getPort(), "Oumaima", "Alami", TEL_A, MOT_DE_PASSE);
        a.attendre("session oumaima.alami");

        a.service.deconnecter();
        a.service.seConnecter("localhost", serveur.getPort(), TEL_A, "mauvaismotdepasse");
        a.attendre("echec Numéro ou mot de passe incorrect.");
        a.service.seConnecter("localhost", serveur.getPort(), TEL_A, MOT_DE_PASSE);
        a.attendre("session oumaima.alami");

        b.service.inscrire("localhost", serveur.getPort(), "Autre", "Personne", TEL_A, MOT_DE_PASSE);
        b.attendre("echec Ce numéro est déjà associé à un compte.");
    }

    @Test
    void messageSupprimePourTousDisparaitDesDeuxCotes() throws Exception {
        ouvrirLesDeux();
        String local = a.service.envoyerMessage("karim.bennani", "erreur").id();
        b.attendre("message erreur");
        a.attendre("confirme " + local);
        String id = a.idServeur.get(local);

        b.service.supprimerPourTous(id);
        b.attendre("info Suppression impossible : le serveur ne connaît plus ce message.");

        a.service.supprimerPourTous(id);
        a.attendre("supprime " + id);
        b.attendre("supprime " + id);
    }

    @Test
    void messageSupprimePourUnContactHorsLigne() throws Exception {
        ouvrirLesDeux();
        String local = a.service.envoyerMessage("karim.bennani", "trop tard").id();
        a.attendre("confirme " + local);
        b.service.deconnecter();
        a.attendre("karim.bennani hors ligne");

        a.service.supprimerPourTous(a.idServeur.get(local));
        a.attendre("supprime " + a.idServeur.get(local));

        reconnecterB();
        b.service.chargerHistorique("oumaima.alami");
        b.attendre("historique oumaima.alami 1");
        assertTrue(b.dernierHistorique.get(0).estSupprime());
        assertEquals("", b.dernierHistorique.get(0).texte());
    }

    @Test
    void serveurArreteDonneUneErreurClaire() throws Exception {
        int port = serveur.getPort();
        serveur.arreter();
        a.service.seConnecter("localhost", port, TEL_A, MOT_DE_PASSE);
        a.attendre("echec Serveur injoignable sur localhost:" + port + ". Vérifie qu'il est démarré.");
    }

    @Test
    void messagesAvecLivraisonLectureEtEchec() throws Exception {
        ouvrirLesDeux();
        MessageChat premier = a.service.envoyerMessage("karim.bennani", "Salut");
        MessageChat second = a.service.envoyerMessage("karim.bennani", "Ça va ?");
        b.attendre("message Salut");
        MessageChat recu = b.dernierRecu;
        b.service.marquerLu(recu.id());
        a.attendre("confirme " + premier.id());
        b.attendre("message Ça va ?");
        a.attendre("confirme " + second.id());
        b.service.marquerLu(b.dernierRecu.id());
        a.attendre("LU " + b.dernierRecu.id());
        assertEquals(b.dernierRecu.id(), a.idServeur.get(second.id()));

        b.service.deconnecter();
        a.attendre("karim.bennani hors ligne");
        MessageChat perdu = a.service.envoyerMessage("inconnu", "Tu es là ?");
        a.attendre("ECHEC " + perdu.id());
        a.attendre("info Message non envoyé : ce compte n'existe pas.");
    }

    private void reconnecterB() throws InterruptedException {
        b.service.seConnecter("localhost", serveur.getPort(), TEL_B, MOT_DE_PASSE);
        b.attendre("session karim.bennani");
    }

    @Test
    void messageHorsLigneLivreALaConnexion() throws Exception {
        ouvrirLesDeux();
        b.service.deconnecter();
        a.attendre("karim.bennani hors ligne");
        String un = a.service.envoyerMessage("karim.bennani", "Rappelle-moi").id();
        String deux = a.service.envoyerMessage("karim.bennani", "C'est urgent").id();
        a.attendre("confirme " + un);
        a.attendre("confirme " + deux);

        reconnecterB();
        a.attendre("LIVRE " + a.idServeur.get(deux));
        b.attendre("historique oumaima.alami 1+");
        assertEquals("C'est urgent", b.dernierHistorique.get(0).texte());
        b.attendre("2 non lus de oumaima.alami");
        b.service.chargerHistorique("oumaima.alami");
        b.attendre("historique oumaima.alami 2");
        assertEquals(List.of("Rappelle-moi", "C'est urgent"),
                b.dernierHistorique.stream().map(MessageChat::texte).toList());

        b.service.marquerConversationLue("oumaima.alami");
        a.attendre("LU " + a.idServeur.get(un));
        a.attendre("LU " + a.idServeur.get(deux));

        b.service.deconnecter();
        reconnecterB();
        b.attendre("historique oumaima.alami 1+");
        assertTrue(b.evenements.stream().noneMatch(e -> e.contains("non lus")));
    }

    @Test
    void suppressionPourMoiResteApresReconnexion() throws Exception {
        ouvrirLesDeux();
        a.service.envoyerMessage("karim.bennani", "à garder");
        a.service.envoyerMessage("karim.bennani", "à cacher");
        b.attendre("message à cacher");
        b.service.supprimerPourMoi(b.dernierRecu.id());
        b.service.chargerHistorique("oumaima.alami");
        b.attendre("historique oumaima.alami 1");
        b.service.deconnecter();
        reconnecterB();
        b.service.chargerHistorique("oumaima.alami");
        b.attendre("historique oumaima.alami 1");
        assertEquals("à garder", b.dernierHistorique.get(0).texte());
        a.service.chargerHistorique("karim.bennani");
        a.attendre("historique karim.bennani 2");
    }

    @Test
    void historiqueParPagesSurUneLongueSession() throws Exception {
        ouvrirLesDeux();
        for (int i = 1; i <= 60; i++) a.service.envoyerMessage("karim.bennani", "n" + i);
        b.attendre("message n60");
        b.service.chargerHistorique("oumaima.alami");
        b.attendre("historique oumaima.alami 50+");
        MessageChat premier = b.dernierHistorique.get(0);
        assertEquals("n11", premier.texte());
        b.service.chargerPlusAncien("oumaima.alami", premier.id());
        b.attendre("historique oumaima.alami 10");
        assertEquals("n1", b.dernierHistorique.get(0).texte());
        // Au-delà de 10 000 objets reçus, l'ancien filtre coupait la connexion.
        for (int i = 0; i < 60; i++) b.service.chargerHistorique("oumaima.alami");
        for (int i = 0; i < 60; i++) b.attendre("historique oumaima.alami 50+");
    }

    @Test
    void historiqueRetrouveApresRedemarrageDuServeur(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dossier)
            throws Exception {
        String fichier = dossier.resolve("essai.db").toString();
        serveur.arreter();
        try (var depot = new DepotComptesSqlite(fichier); var base = new ConnectionBDD(fichier)) {
            demarrerAvec(depot, base);
            ouvrirLesDeux();
            a.service.envoyerMessage("karim.bennani", "Je survis");
            b.attendre("message Je survis");
            a.service.deconnecter();
            b.service.deconnecter();
            serveur.arreter();
        }
        try (var depot = new DepotComptesSqlite(fichier); var base = new ConnectionBDD(fichier)) {
            demarrerAvec(depot, base);
            reconnecterB();
            b.attendre("oumaima.alami hors ligne");
            b.attendre("1 non lus de oumaima.alami");
            b.service.chargerHistorique("oumaima.alami");
            b.attendre("historique oumaima.alami 1");
            assertEquals("Je survis", b.dernierHistorique.get(0).texte());
            b.service.deconnecter();
            serveur.arreter();
        }
    }

    private void demarrerAvec(DepotComptes depot, ConnectionBDD base) {
        ConfigurationServeur config = new ConfigurationServeur(0, 20, 100, 60_000L, 1_000);
        serveur = new Serveur(TlsSupport.contexteServeurParDefaut(), config,
                new GestionnaireAuthentification(config.iterationsPbkdf2(), depot), new FournisseurSmsConsole(),
                new GestionnaireCodesSms(), new ServiceMessagerie(base));
        serveur.demarrer();
    }

    @Test
    void lesMessagesArriventDansLOrdre() throws Exception {
        ouvrirLesDeux();
        for (int i = 1; i <= 20; i++) a.service.envoyerMessage("karim.bennani", "n" + i);
        for (int i = 1; i <= 20; i++) {
            String e;
            do {
                e = b.evenements.poll(8, TimeUnit.SECONDS);
                assertNotNull(e, "message n" + i + " manquant");
            } while (!e.startsWith("message "));
            assertEquals("message n" + i, e);
        }
    }

    @Test
    void historiqueApresReconnexion() throws Exception {
        ouvrirLesDeux();
        a.service.envoyerMessage("karim.bennani", "Bonjour");
        b.attendre("message Bonjour");
        b.service.deconnecter();
        a.attendre("karim.bennani hors ligne");
        b.service.seConnecter("localhost", serveur.getPort(), TEL_B, MOT_DE_PASSE);
        b.attendre("session karim.bennani");
        b.service.chargerHistorique("oumaima.alami");
        b.attendre("historique oumaima.alami 1");
        var messages = b.dernierHistorique;
        assertEquals("Bonjour", messages.get(0).texte());
    }

    @Test
    void appelAudioDansLesDeuxSens() throws Exception {
        ouvrirLesDeux();
        InfoAppel appel = a.service.lancerAppel("karim.bennani", false);
        b.attendre("sonne");
        assertEquals(appel, b.dernierAppel);
        b.service.accepterAppel(appel.id());
        a.attendre("accepte");
        assertEquals((byte) 9, a.sons.poll(8, TimeUnit.SECONDS));
        assertEquals((byte) 7, b.sons.poll(8, TimeUnit.SECONDS));
        b.service.raccrocher(appel.id());
        a.attendre("termine");
    }

    @Test
    void couperEcouterReprendrePuisRappeler() throws Exception {
        ouvrirLesDeux();
        for (int essai = 0; essai < 2; essai++) {
            a.sons.clear();
            b.sons.clear();
            InfoAppel appel = a.service.lancerAppel("karim.bennani", false);
            b.attendre("sonne");
            b.service.accepterAppel(appel.id());
            a.attendre("accepte");
            assertEquals("micro ouvert", a.materiel.poll(5, TimeUnit.SECONDS));
            assertEquals((byte) 7, b.sons.poll(5, TimeUnit.SECONDS));
            a.service.couperMicro(true);
            assertEquals("micro fermé", a.materiel.poll(5, TimeUnit.SECONDS));
            a.sons.clear();
            assertEquals((byte) 9, a.sons.poll(5, TimeUnit.SECONDS));
            b.sons.clear();
            assertNull(b.sons.poll(200, TimeUnit.MILLISECONDS));
            a.service.couperMicro(false);
            assertEquals("micro ouvert", a.materiel.poll(5, TimeUnit.SECONDS));
            assertEquals((byte) 7, b.sons.poll(5, TimeUnit.SECONDS));
            b.service.raccrocher(appel.id());
            a.attendre("termine");
            assertEquals("micro fermé", a.materiel.poll(5, TimeUnit.SECONDS));
            assertEquals("sortie fermée", a.materiel.poll(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void microCoupeAvantAcceptationPermetDecouter() throws Exception {
        ouvrirLesDeux();
        InfoAppel appel = a.service.lancerAppel("karim.bennani", false);
        a.service.couperMicro(true);
        b.attendre("sonne");
        b.service.accepterAppel(appel.id());
        a.attendre("accepte");
        assertEquals((byte) 9, a.sons.poll(5, TimeUnit.SECONDS));
        assertTrue(b.sons.stream().allMatch(octet -> octet == 0));
        a.service.couperMicro(false);
        b.sons.clear();
        assertEquals((byte) 7, b.sons.poll(5, TimeUnit.SECONDS));
        a.service.raccrocher(appel.id());
        b.attendre("termine");
    }

    @Test
    void ecouterSansMicroEtParlerSansSortie() throws Exception {
        ouvrirLesDeux();
        a.sansMicro = true;
        b.sansSortie = true;
        InfoAppel appel = a.service.lancerAppel("karim.bennani", false);
        b.attendre("sonne");
        b.service.accepterAppel(appel.id());
        a.attendre("accepte");
        a.attendre("info Micro indisponible, ton contact ne t’entendra pas.");
        b.attendre("info Haut-parleurs indisponibles, tu n’entendras pas ton contact.");
        assertEquals((byte) 9, a.sons.poll(5, TimeUnit.SECONDS));
        a.service.raccrocher(appel.id());
        b.attendre("termine");
    }

    @Test
    void appelVideoAvecSonEtRepriseCamera() throws Exception {
        ouvrirLesDeux();
        InfoAppel appel = a.service.lancerAppel("karim.bennani", true);
        b.attendre("sonne");
        b.service.accepterAppel(appel.id());
        a.attendre("accepte");
        String image = appel.id() + ":320x240";
        assertEquals(image, a.images.poll(6, TimeUnit.SECONDS));
        assertEquals(image, b.images.poll(6, TimeUnit.SECONDS));
        assertEquals((byte) 7, b.sons.poll(3, TimeUnit.SECONDS));
        assertEquals((byte) 9, a.sons.poll(3, TimeUnit.SECONDS));
        a.service.couperCamera(true);
        Thread.sleep(400);
        b.images.clear();
        a.images.clear();
        assertNull(b.images.poll(350, TimeUnit.MILLISECONDS));
        assertEquals(image, a.images.poll(3, TimeUnit.SECONDS));
        a.service.couperCamera(false);
        assertEquals(image, b.images.poll(3, TimeUnit.SECONDS));
        a.service.raccrocher(appel.id());
        b.attendre("termine");
        for (int i = 0; i < 50 && serveur.getVideo().appelExiste(appel.id()); i++) Thread.sleep(20);
        assertEquals(0, serveur.getVideo().nombreAppelsActifs());
    }

    @Test
    void appelRefusePuisInterrompu() throws Exception {
        ouvrirLesDeux();
        InfoAppel appel = a.service.lancerAppel("karim.bennani", true);
        b.attendre("sonne");
        b.service.refuserAppel(appel.id());
        a.attendre("refuse");

        InfoAppel suivant = a.service.lancerAppel("karim.bennani", false);
        b.attendre("sonne");
        assertTrue(!suivant.id().equals(appel.id()));
        b.service.accepterAppel(suivant.id());
        a.attendre("accepte");
        b.service.deconnecter();
        a.attendre("termine");
    }
}
